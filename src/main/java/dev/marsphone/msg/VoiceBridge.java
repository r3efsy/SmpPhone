package dev.marsphone.msg;

import dev.marsphone.MarsPhoneClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * Real voice for FaceTime calls through Simple Voice Chat (SVC), if the server and both players have it.
 *
 * Mars Phone can't carry audio itself (no server mod), but SVC can: when a call connects, the caller's
 * client creates a private, isolated SVC voice group with a random password, sends the group id and
 * password to the other phone over the hidden /msg channel, and the other client joins it. Both leave
 * the group when the call ends. Mute in FaceTime mutes your SVC microphone.
 *
 * Everything goes through reflection on SVC's own packet classes, so Mars Phone has no hard dependency:
 * without SVC, calls still work, just without voice.
 */
public final class VoiceBridge {
	private static final String NET = "de.maxhenkel.voicechat.net.";
	private static Boolean present;

	private VoiceBridge() {}

	/** SVC installed on this client and the server accepts its packets. */
	public static boolean available() {
		try {
			if (present == null) {
				Class.forName(NET + "CreateGroupPacket");
				present = true;
			}
			if (!present) return false;
			Object type = Class.forName(NET + "CreateGroupPacket").getField("CREATE_GROUP").get(null);
			return ClientPlayNetworking.canSend((CustomPacketPayload.Type<?>) type);
		} catch (Throwable t) {
			present = false;
			return false;
		}
	}

	private static void send(Object packet) {
		ClientPlayNetworking.send((CustomPacketPayload) packet);
	}

	/** Creates (and joins) an isolated group: only members hear each other. */
	public static boolean createGroup(String name, String password) {
		try {
			Class<?> typeClass = Class.forName("de.maxhenkel.voicechat.api.Group$Type");
			Object isolated = typeClass.getField("ISOLATED").get(null);
			Object packet = Class.forName(NET + "CreateGroupPacket")
				.getConstructor(String.class, String.class, typeClass).newInstance(name, password, isolated);
			send(packet);
			return true;
		} catch (Throwable t) {
			MarsPhoneClient.LOG.warn("Couldn't create a voice group", t);
			return false;
		}
	}

	public static void join(UUID group, String password) {
		try {
			send(Class.forName(NET + "JoinGroupPacket").getConstructor(UUID.class, String.class).newInstance(group, password));
		} catch (Throwable t) {
			MarsPhoneClient.LOG.warn("Couldn't join the voice group", t);
		}
	}

	public static void leave() {
		try {
			send(Class.forName(NET + "LeaveGroupPacket").getConstructor().newInstance());
		} catch (Throwable t) {
			MarsPhoneClient.LOG.debug("Couldn't leave the voice group: {}", t.toString());
		}
	}

	/** The SVC group this client is in, or null. */
	public static UUID currentGroup() {
		try {
			Object api = Class.forName("de.maxhenkel.voicechat.plugins.impl.VoicechatClientApiImpl").getMethod("instance").invoke(null);
			Object group = api.getClass().getMethod("getGroup").invoke(api);
			if (group == null) return null;
			return (UUID) Class.forName("de.maxhenkel.voicechat.api.Group").getMethod("getId").invoke(group);
		} catch (Throwable t) {
			return null;
		}
	}

	public static void setMuted(boolean muted) {
		try {
			Object states = Class.forName("de.maxhenkel.voicechat.voice.client.ClientManager").getMethod("getPlayerStateManager").invoke(null);
			states.getClass().getMethod("setMuted", boolean.class).invoke(states, muted);
		} catch (Throwable t) {
			MarsPhoneClient.LOG.debug("Couldn't change SVC mute: {}", t.toString());
		}
	}
}
