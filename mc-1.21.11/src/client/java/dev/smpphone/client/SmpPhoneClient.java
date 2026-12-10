package dev.smpphone.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.smpphone.network.Payloads;
import dev.smpphone.network.Payloads.CallAction;
import dev.smpphone.network.Payloads.CallState;
import dev.smpphone.network.Payloads.FaceFeed;
import dev.smpphone.network.Payloads.IncomingMessage;
import dev.smpphone.network.Payloads.Notice;
import dev.smpphone.network.Payloads.SendMessage;
import dev.smpphone.network.Payloads.SetCamera;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.UUID;

public class SmpPhoneClient implements ClientModInitializer {
	public static final KeyMapping.Category CATEGORY =
		KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Payloads.MOD_ID, "phone"));
	public static KeyMapping openKey, awayKey;

	/** AWAY: put away. HELD: in your hand, you can walk and look around. CURSOR: cursor out to tap things. */
	public enum Mode { AWAY, HELD, CURSOR }

	public static Mode mode = Mode.AWAY;
	public static PhoneScreen phone;
	private static net.minecraft.client.CameraType viewBeforeSelfie;

	public record Ringtone(String name, Holder<SoundEvent> sound) {}

	public static final List<Ringtone> RINGTONES = List.of(
		new Ringtone("Bell", SoundEvents.NOTE_BLOCK_BELL),
		new Ringtone("Chime", SoundEvents.NOTE_BLOCK_CHIME),
		new Ringtone("Pling", SoundEvents.NOTE_BLOCK_PLING),
		new Ringtone("Flute", SoundEvents.NOTE_BLOCK_FLUTE),
		new Ringtone("Xylophone", SoundEvents.NOTE_BLOCK_XYLOPHONE),
		new Ringtone("Retro", SoundEvents.NOTE_BLOCK_BIT)
	);
	private static final float[] MELODY = {1.0f, 1.26f, 1.5f, 1.26f};

	private int ticks;

	@Override
	public void onInitializeClient() {
		openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.smpphone.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, CATEGORY));
		awayKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.smpphone.away", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_BACKSPACE, CATEGORY));

		ClientPlayNetworking.registerGlobalReceiver(IncomingMessage.TYPE, (payload, context) -> onMessage(payload));
		ClientPlayNetworking.registerGlobalReceiver(Notice.TYPE, (payload, context) -> onNotice(payload));
		ClientPlayNetworking.registerGlobalReceiver(CallState.TYPE, (payload, context) -> onCallState(payload));
		ClientPlayNetworking.registerGlobalReceiver(FaceFeed.TYPE, (payload, context) -> {
			PhoneState st = PhoneState.get();
			if (payload.player().equals(st.callId)) st.feed = payload;
		});

		ClientPlayNetworking.registerGlobalReceiver(Payloads.VideoDown.TYPE, (payload, context) -> VideoCam.receive(payload));

		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> PhoneState.get().load(serverKey(client)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PhoneState.get().onDisconnect();
			mode = Mode.AWAY;
			restoreView();
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(Payloads.MOD_ID, "phone_banner"), PhoneHud::render);
	}

	private static String serverKey(Minecraft mc) {
		ServerData server = mc.getCurrentServer();
		if (server != null) return server.ip;
		return "singleplayer";
	}

	private void tick(Minecraft mc) {
		ticks++;
		// M: take the phone out (walk and look around) -> M again: cursor -> M again: back to holding it
		while (openKey.consumeClick()) {
			if (mc.screen != null || mc.player == null) continue;
			PhoneState st0 = PhoneState.get();
			if (mode == Mode.AWAY) {
				phone = new PhoneScreen(st0.inCall());
				// a ringing call goes straight to the cursor so you can answer
				mode = st0.callState == Payloads.STATE_INCOMING ? Mode.CURSOR : Mode.HELD;
			} else {
				mode = Mode.CURSOR;
			}
			if (mode == Mode.CURSOR) mc.setScreen(phone);
		}
		// Backspace while just holding it: put it away
		while (awayKey.consumeClick()) {
			if (mc.screen == null && mode == Mode.HELD) mode = Mode.AWAY;
		}
		if (mc.player == null) mode = Mode.AWAY;

		PhoneState st = PhoneState.get();
		if (st.callState == Payloads.STATE_INCOMING && ticks % 6 == 0) {
			// Ringtone: the caller's ringtone plays a little 4 note melody, then a pause
			int step = (ticks / 6) % 8;
			if (step < 4) {
				PhoneState.Contact c = st.contact(st.callId, st.callName);
				Ringtone tone = RINGTONES.get(Math.floorMod(c.ringtone, RINGTONES.size()));
				play(mc, tone.sound(), MELODY[step]);
			}
		} else if (st.callState == Payloads.STATE_OUTGOING && ticks % 50 == 0) {
			play(mc, SoundEvents.NOTE_BLOCK_BIT, 0.8f);
		}
		VideoCam.tick(mc);
		if (ticks % 100 == 0) st.save();
	}

	public static void play(Minecraft mc, Holder<SoundEvent> sound, float pitch) {
		mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
	}

	private static void onMessage(IncomingMessage p) {
		Minecraft mc = Minecraft.getInstance();
		PhoneState st = PhoneState.get();
		st.addMessage(p.from(), p.fromName(), p.text(), false);
		if (mc.screen instanceof PhoneScreen phone && phone.isChattingWith(p.from())) {
			st.markRead(st.convo(p.from(), p.fromName()));
			play(mc, SoundEvents.NOTE_BLOCK_HAT, 1.6f);
		} else {
			st.banner(p.from(), p.fromName(), p.text());
			play(mc, SoundEvents.NOTE_BLOCK_PLING, 1.8f);
		}
	}

	private static void onNotice(Notice p) {
		Minecraft mc = Minecraft.getInstance();
		PhoneState st = PhoneState.get();
		if (mc.screen instanceof PhoneScreen) st.toast(p.text());
		else st.banner(null, "Phone", p.text());
	}

	private static void onCallState(CallState p) {
		Minecraft mc = Minecraft.getInstance();
		PhoneState st = PhoneState.get();
		st.onCallState(p);
		if (p.state() == Payloads.STATE_INCOMING) {
			// don't force the phone open (that would stop them moving); the HUD banner says to press M
		} else if (p.state() == Payloads.STATE_CONNECTED) {
			play(mc, SoundEvents.NOTE_BLOCK_CHIME, 1.4f);
			if (p.video() && st.cameraOn && !selfieOn()) toggleSelfie(); // front camera
			// call connected: hide the cursor so you can look around while you talk
			if (mc.screen instanceof PhoneScreen open) open.backToHeld();
		} else if (p.state() == Payloads.STATE_ENDED) {
			play(mc, SoundEvents.NOTE_BLOCK_BASS, 0.7f);
			restoreView();
		}
	}

	/* ---------- actions used by the UI ---------- */

	public static boolean serverHasPhone() {
		return ClientPlayNetworking.canSend(SendMessage.TYPE);
	}

	public static void sendMessage(UUID to, String name, String text) {
		PhoneState st = PhoneState.get();
		if (!serverHasPhone()) {
			st.toast("This server doesn't have SMP Phone");
			return;
		}
		ClientPlayNetworking.send(new SendMessage(to, text));
		st.addMessage(to, name, text, true);
	}

	/** Texts your coordinates to someone. */
	public static void shareLocation(UUID to, String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		String dim = mc.level.dimension() == Level.NETHER ? "Nether"
			: mc.level.dimension() == Level.END ? "End" : "Overworld";
		var pos = mc.player.blockPosition();
		sendMessage(to, name, "My location: " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + " (" + dim + ")");
		PhoneState.get().toast("Location sent");
	}

	public static void startCall(UUID to, String name, boolean video) {
		PhoneState st = PhoneState.get();
		if (!serverHasPhone()) {
			st.toast("This server doesn't have SMP Phone");
			return;
		}
		if (st.inCall()) {
			st.toast("You're already in a call");
			return;
		}
		st.beginOutgoing(to, name, video);
		ClientPlayNetworking.send(new CallAction(to, Payloads.ACTION_REQUEST, video));
	}

	public static void callAction(int action) {
		PhoneState st = PhoneState.get();
		if (st.callId == null || !serverHasPhone()) return;
		ClientPlayNetworking.send(new CallAction(st.callId, action, st.callVideo));
	}

	/** Selfie: switches your own game camera to the F5 front view, so you see yourself like they do. */
	public static boolean selfieOn() {
		return viewBeforeSelfie != null;
	}

	public static void toggleSelfie() {
		var options = Minecraft.getInstance().options;
		if (viewBeforeSelfie != null) {
			restoreView();
		} else {
			viewBeforeSelfie = options.getCameraType();
			options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
		}
	}

	public static void restoreView() {
		if (viewBeforeSelfie == null) return;
		Minecraft.getInstance().options.setCameraType(viewBeforeSelfie);
		viewBeforeSelfie = null;
	}

	public static void toggleCamera() {
		PhoneState st = PhoneState.get();
		st.cameraOn = !st.cameraOn;
		if (!st.cameraOn) restoreView();
		else if (!selfieOn()) toggleSelfie();
		if (serverHasPhone()) ClientPlayNetworking.send(new SetCamera(st.cameraOn));
	}
}
