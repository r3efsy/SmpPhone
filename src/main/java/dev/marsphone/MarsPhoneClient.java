package dev.marsphone;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.apps.AppRegistry;
import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.core.PhoneController;
import dev.marsphone.gif.GifCache;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.Transport;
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
 * Mars Phone, client entrypoint. Wires the pieces together:
 *   core/     PhoneController: the K / Esc state machine (CLOSED, FOCUS, HELD, CORNER)
 *   render/   HeldPhone + mixins: the 3D phone in the off hand, first and third person, shield yield
 *   ui/       PhoneOS shell, PhoneScreen (focus), PhoneHud (corner + banners), drawing helpers
 *   apps/     the apps (PhoneApp interface + AppRegistry) — add new apps here
 *   camera/   full-resolution capture and the photo library
 *   msg/      contacts, conversations and the /msg transport (no server mod needed)
 *   gif/      GIF download, decoding and search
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
		MarsConfig.load();
		AppRegistry.registerDefaults();

		// 26.2 uses InputConstants.Type.KEYSYM for keyboard keys
		toggleKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.marsphone.toggle", InputConstants.Type.KEYSYM, InputConstants.KEY_K, CATEGORY));
		awayKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.marsphone.away", InputConstants.Type.KEYSYM, InputConstants.KEY_BACKSPACE, CATEGORY));

		Transport.register();
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "phone"), PhoneHud::render);

		ClientTickEvents.END_CLIENT_TICK.register(MarsPhoneClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> MessageStore.load(serverKey(client)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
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
		// K / put-away keys while no screen is open (inside the phone screen, PhoneScreen handles them)
		while (toggleKey.consumeClick()) {
			if (mc.gui.screen() == null && mc.player != null) PhoneController.onToggleKey();
		}
		while (awayKey.consumeClick()) {
			if (mc.gui.screen() == null) PhoneController.putAway();
		}
		PhoneController.tick(mc);
		PhotoCapture.tick(mc);
		Transport.tick(mc);
		if (ticks % 100 == 0) MessageStore.saveIfDirty();
	}
}
