package dev.smpphone.server;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;

import java.util.UUID;

/**
 * Talks to Simple Voice Chat. Only loaded when that mod is installed, so the phone
 * still works without it (calls connect, but without voice).
 */
final class VoiceBridge {
	static volatile VoicechatServerApi api;

	private VoiceBridge() {}

	static boolean available() {
		return api != null;
	}

	/** Puts both players in a private, isolated voice group. Returns true if at least one could join. */
	static boolean join(UUID a, UUID b) {
		VoicechatServerApi voice = api;
		if (voice == null) return false;
		Group group = voice.groupBuilder()
			.setName("Phone call")
			.setPassword(UUID.randomUUID().toString())
			.setPersistent(false)
			.setType(Group.Type.ISOLATED)
			.build();
		boolean joined = false;
		for (UUID id : new UUID[]{a, b}) {
			VoicechatConnection connection = voice.getConnectionOf(id);
			if (connection != null) {
				connection.setGroup(group);
				joined = true;
			}
		}
		return joined;
	}

	/** Takes both players out of the call group. The group is removed automatically once empty. */
	static void leave(UUID a, UUID b) {
		VoicechatServerApi voice = api;
		if (voice == null) return;
		for (UUID id : new UUID[]{a, b}) {
			VoicechatConnection connection = voice.getConnectionOf(id);
			if (connection != null) connection.setGroup(null);
		}
	}
}
