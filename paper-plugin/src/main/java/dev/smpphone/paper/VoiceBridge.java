package dev.smpphone.paper;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

import java.util.UUID;

/**
 * Optional Simple Voice Chat support: callers get a private, isolated voice group.
 * Only touched when Simple Voice Chat is installed; everything is a no-op otherwise.
 */
final class VoiceBridge {
	private static volatile Object api; // VoicechatServerApi, kept as Object so this class loads without SVC

	private VoiceBridge() {}

	static void register(SmpPhonePlugin plugin) {
		BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
		if (service != null) service.registerPlugin(new Hook());
	}

	static boolean available() {
		return api != null;
	}

	static boolean join(UUID a, UUID b) {
		if (api == null) return false;
		VoicechatServerApi voice = (VoicechatServerApi) api;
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

	static void leave(UUID a, UUID b) {
		if (api == null) return;
		VoicechatServerApi voice = (VoicechatServerApi) api;
		for (UUID id : new UUID[]{a, b}) {
			VoicechatConnection connection = voice.getConnectionOf(id);
			if (connection != null) connection.setGroup(null);
		}
	}

	private static final class Hook implements VoicechatPlugin {
		@Override
		public String getPluginId() {
			return "smpphone";
		}

		@Override
		public void initialize(de.maxhenkel.voicechat.api.VoicechatApi voicechatApi) {
			// grab the API right away, in case voice chat already started before we hooked in
			if (voicechatApi instanceof VoicechatServerApi server) api = server;
		}

		@Override
		public void registerEvents(EventRegistration registration) {
			registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
			registration.registerEvent(VoicechatServerStoppedEvent.class, e -> api = null);
		}
	}
}
