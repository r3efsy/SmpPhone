package dev.marsphone;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.apps.AppRegistry;
import dev.marsphone.apps.PhoneApp;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.gif.GifCache;
import dev.marsphone.msg.CallManager;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.Transport;
import dev.marsphone.render.Selfie;
import dev.marsphone.ui.PhoneHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mars Phone, client entrypoint.
 *   core/    PhoneController: K / Esc state machine (CLOSED, FOCUS, HELD, CORNER)
 *   render/  PhoneRenderer (3D phone + live screen in the hand pass), ScreenTexture, WorldFeed (camera),
 *            Selfie (front camera), HeldPhone (off-hand stack, shield priority)
 *   mixin/   hand renderer, game renderer, third-person arm item
 *   ui/      PhoneOS (shell, home, status bar, notifications), Canvas (Java2D), PhoneScreen (focus input),
 *            PhoneHud (in-game notification), Skins, Icons, Fonts
 *   apps/    Messages, FaceTime, Camera, Photos, Contacts, Clock, Settings (PhoneApp + AppRegistry)
 *   camera/  full-resolution capture + photo library
 *   msg/     contacts/chats/calls store, /msg transport, call signalling, photo codec
 *   gif/     GIF download/decoding/search
 */
public class MarsPhoneClient implements ClientModInitializer {
	public static final String MOD_ID = "marsphone";
	public static final Logger LOG = LoggerFactory.getLogger("MarsPhone");

	public static final KeyMapping.Category CATEGORY =
		KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "phone"));
	public static KeyMapping toggleKey;
	public static KeyMapping awayKey;

	@Override
	public void onInitializeClient() {
		System.setProperty("java.awt.headless", "true");
		MarsConfig.load();
		AppRegistry.registerDefaults();

		toggleKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.marsphone.toggle", InputConstants.Type.KEYSYM, InputConstants.KEY_K, CATEGORY));
		awayKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.marsphone.away", InputConstants.Type.KEYSYM, InputConstants.KEY_BACKSPACE, CATEGORY));

		Transport.register();
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "notification"), PhoneHud::render);

		ClientTickEvents.END_CLIENT_TICK.register(MarsPhoneClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> MessageStore.load(serverKey(client)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			CallManager.reset();
			Selfie.set(false);
			MessageStore.save();
			Transport.reset();
			PhoneController.reset();
			GifCache.clear();
		});
		LOG.info("Mars Phone ready. Press K.");
	}

	private static String serverKey(Minecraft mc) {
		ServerData server = mc.getCurrentServer();
		return server != null ? server.ip : "singleplayer";
	}

	private static int ticks;

	private static void tick(Minecraft mc) {
		ticks++;
		while (toggleKey.consumeClick()) {
			if (mc.gui.screen() == null && mc.player != null) PhoneController.onToggleKey();
		}
		while (awayKey.consumeClick()) {
			if (mc.gui.screen() == null) PhoneController.putAway();
		}
		PhoneController.tick(mc);
		CallManager.tick();
		Transport.tick(mc);

		// front camera: only while the phone is out, in first-person hand view, and the open app wants it
		PhoneApp app = PhoneController.OS.app();
		boolean selfie = mc.player != null && PhoneController.view() != PhoneView.CLOSED && app != null && app.wantsSelfie();
		Selfie.tick(selfie);

		if (ticks % 100 == 0) MessageStore.saveIfDirty();
	}
}
