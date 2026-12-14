package dev.marsphone.msg;

import dev.marsphone.core.PhoneController;
import dev.marsphone.msg.MessageStore.Call;
import dev.marsphone.ui.Notifications;
import net.minecraft.sounds.SoundEvents;

import java.util.UUID;

/**
 * FaceTime calls between two Mars Phone players, signalled over the hidden /msg transport:
 *   C offer -> (K accept | N decline) -> X end, U status (muted / camera on / front camera).
 * A call that isn't answered in 30 s is a missed call for them and "No Answer" for you.
 *
 * Note: /msg carries only ~150 bytes/s, far too little for real video or voice, so without a server mod
 * the call shows the other player as their live skin, with their mute/camera state. Your own camera feed
 * (front = selfie view, back = what you see) is real and shown picture-in-picture.
 */
public final class CallManager {
	public enum State { IDLE, OUTGOING, INCOMING, ACTIVE }

	private static final long RING_TIMEOUT = 30_000;

	private static State state = State.IDLE;
	private static UUID peer;
	private static String peerName, callId;
	private static long startedAt, connectedAt;
	private static boolean incoming;
	public static boolean muted, speaker = true, cameraOn = true, front = true;
	public static boolean remoteMuted, remoteCamera = true;
	private static int ticks;
	private static long endedAt;
	private static String endedText;

	// voice through Simple Voice Chat
	private static boolean voiceInGroup;
	private static String voicePassword;
	private static long voiceRequestedAt;
	private static String voiceStatus = "";

	private CallManager() {}

	public static State state() {
		return state;
	}

	public static boolean inCall() {
		return state != State.IDLE;
	}

	public static UUID peer() {
		return peer;
	}

	public static String peerName() {
		return peerName;
	}

	/** "00:42" once connected. */
	public static String timer() {
		long s = state == State.ACTIVE ? (System.currentTimeMillis() - connectedAt) / 1000 : 0;
		return String.format("%02d:%02d", s / 60, s % 60);
	}

	/** Short text shown after a call ends ("Call Ended", "Declined", ...), for 2 s. */
	public static String endedText() {
		return System.currentTimeMillis() - endedAt < 2000 ? endedText : null;
	}

	/** FaceTime needs service when the relay is used. */
	public static boolean available() {
		return !Relay.enabled() || Relay.connected();
	}

	public static void start(UUID to, String name) {
		if (state != State.IDLE) return;
		if (!available()) {
			dev.marsphone.ui.Notifications.toast("No Service: FaceTime unavailable");
			return;
		}
		peer = to;
		peerName = name;
		callId = MessageStore.newId();
		state = State.OUTGOING;
		incoming = false;
		startedAt = System.currentTimeMillis();
		muted = false;
		cameraOn = true;
		front = true;
		Transport.call(to, name, "C", callId, "video");
		PhoneController.OS.open("facetime");
	}

	public static void accept() {
		if (state != State.INCOMING) return;
		Transport.call(peer, peerName, "K", callId, "");
		connect();
	}

	public static void decline() {
		if (state != State.INCOMING) return;
		Transport.call(peer, peerName, "N", callId, "");
		finish("declined", "Declined");
	}

	public static void end() {
		if (state == State.IDLE) return;
		if (state == State.INCOMING) {
			decline();
			return;
		}
		Transport.call(peer, peerName, "X", callId, "");
		finish(state == State.OUTGOING ? "cancelled" : "answered", "Call Ended");
	}

	public static void toggleSpeaker() {
		speaker = !speaker;
		CallAudio.setLoud(speaker);
	}

	public static void toggleMute() {
		muted = !muted;
		CallAudio.setMuted(muted);
		if (voiceInGroup) VoiceBridge.setMuted(muted);
		sendStatus();
	}

	/** Shown under the timer: whether the call has voice. */
	public static String voiceStatus() {
		if (CallAudio.running() && CallAudio.error() != null) return CallAudio.error();
		return voiceStatus;
	}

	public static void toggleCamera() {
		cameraOn = !cameraOn;
		sendStatus();
	}

	public static void flip() {
		front = !front;
		sendStatus();
	}

	private static void sendStatus() {
		if (state == State.ACTIVE) Transport.call(peer, peerName, "U", callId, (muted ? "m1" : "m0") + (cameraOn ? "c1" : "c0"));
	}

	private static void connect() {
		state = State.ACTIVE;
		connectedAt = System.currentTimeMillis();
		voiceInGroup = false;
		CallVideo.start(peer, callId);
		if (Relay.connected()) {
			// voice straight from your microphone through the relay (works across servers, no other mods)
			CallAudio.start(peer, callId);
			CallAudio.setMuted(muted);
			CallAudio.setLoud(speaker);
			voiceStatus = "";
		} else if (!VoiceBridge.available() || dev.marsphone.ui.Gfx.info(peer) == null) {
			voiceStatus = Relay.enabled() ? "No voice · no service" : "No voice · needs Simple Voice Chat";
		} else if (!incoming) {
			// the caller makes the private voice group, then tells the other phone how to join
			voicePassword = Long.toString(Math.abs(java.util.concurrent.ThreadLocalRandom.current().nextLong()), 36);
			voiceStatus = "Connecting voice…";
			if (VoiceBridge.createGroup("Mars Phone call", voicePassword)) voiceRequestedAt = System.currentTimeMillis();
			else voiceStatus = "No voice";
		} else {
			voiceStatus = "Connecting voice…";
		}
		Notifications.play(SoundEvents.NOTE_BLOCK_CHIME, 1.4f);
		PhoneController.OS.open("facetime");
	}

	private static void finish(String result, String text) {
		CallAudio.stop();
		CallVideo.stop();
		if (voiceInGroup || voiceRequestedAt != 0) VoiceBridge.leave();
		voiceInGroup = false;
		voiceRequestedAt = 0;
		voiceStatus = "";
		Call c = new Call();
		c.peer = peer;
		c.name = peerName;
		c.incoming = incoming;
		c.result = result;
		c.time = startedAt;
		c.seconds = state == State.ACTIVE ? (int) ((System.currentTimeMillis() - connectedAt) / 1000) : 0;
		MessageStore.addCall(c);
		state = State.IDLE;
		endedAt = System.currentTimeMillis();
		endedText = text;
		remoteMuted = false;
		remoteCamera = true;
		Notifications.play(SoundEvents.NOTE_BLOCK_BASS, 0.7f);
	}

	/** Incoming signal from the transport (sender verified by the server). */
	static void onSignal(UUID from, String name, String op, String id, String data) {
		switch (op) {
			case "C" -> {
				if (state != State.IDLE) {
					Transport.call(from, name, "N", id, "busy"); // already in a call
					return;
				}
				peer = from;
				peerName = name;
				callId = id;
				incoming = true;
				state = State.INCOMING;
				startedAt = System.currentTimeMillis();
				muted = false;
				cameraOn = true;
				front = true;
				PhoneController.OS.open("facetime");
				Notifications.post(from, name, "Incoming FaceTime Video", null);
			}
			case "K" -> {
				if (state == State.OUTGOING && from.equals(peer) && id.equals(callId)) connect();
			}
			case "N" -> {
				if (state == State.OUTGOING && from.equals(peer) && id.equals(callId)) {
					finish("declined", "busy".equals(data) ? "Busy" : "Declined");
				}
			}
			case "X" -> {
				if (state != State.IDLE && from.equals(peer) && id.equals(callId)) {
					finish(state == State.INCOMING ? "missed" : "answered", "Call Ended");
				}
			}
			case "V" -> {
				// the caller's voice group: "<group uuid> <password>"
				if (state == State.ACTIVE && from.equals(peer) && VoiceBridge.available()) {
					String[] parts = data.split(" ", 2);
					try {
						VoiceBridge.join(UUID.fromString(parts[0]), parts.length > 1 ? parts[1] : null);
						voiceInGroup = true;
						voiceStatus = "";
						if (muted) VoiceBridge.setMuted(true);
					} catch (IllegalArgumentException ignored) {
					}
				}
			}
			case "U" -> {
				if (state == State.ACTIVE && from.equals(peer)) {
					remoteMuted = data.contains("m1");
					remoteCamera = !data.contains("c0");
				}
			}
			default -> {
			}
		}
	}

	/** Every client tick: ringtones and timeouts. */
	public static void tick() {
		ticks++;
		if (state != State.IDLE && Relay.enabled() && !Relay.connected() && ticks % 20 == 0) {
			finish("answered", "No Service");
			return;
		}
		if (state == State.INCOMING) {
			if (ticks % 6 == 0) {
				int step = (ticks / 6) % 10;
				float[] melody = {1.0f, 1.26f, 1.5f, 1.26f};
				if (step < 4) Notifications.play(SoundEvents.NOTE_BLOCK_BELL, melody[step]);
			}
			if (System.currentTimeMillis() - startedAt > RING_TIMEOUT + 5000) finish("missed", "Missed Call");
		} else if (state == State.ACTIVE && voiceRequestedAt != 0) {
			// wait for SVC to put us in the new group, then share it
			UUID group = VoiceBridge.currentGroup();
			if (group != null) {
				Transport.call(peer, peerName, "V", callId, group + " " + voicePassword);
				voiceRequestedAt = 0;
				voiceInGroup = true;
				voiceStatus = "";
				if (muted) VoiceBridge.setMuted(true);
			} else if (System.currentTimeMillis() - voiceRequestedAt > 8000) {
				voiceRequestedAt = 0;
				voiceStatus = "No voice · voice chat not connected";
			}
		} else if (state == State.OUTGOING) {
			if (ticks % 50 == 0) Notifications.play(SoundEvents.NOTE_BLOCK_BIT, 0.8f);
			if (System.currentTimeMillis() - startedAt > RING_TIMEOUT) {
				Transport.call(peer, peerName, "X", callId, "");
				finish("no answer", "No Answer");
			}
		}
	}

	public static void reset() {
		if (state != State.IDLE) finish(state == State.INCOMING ? "missed" : "answered", "Call Ended");
	}
}
