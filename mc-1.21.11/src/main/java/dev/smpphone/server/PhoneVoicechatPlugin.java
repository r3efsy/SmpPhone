package dev.smpphone.server;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

/** Picked up by Simple Voice Chat through the "voicechat" entrypoint. Ignored if it isn't installed. */
public class PhoneVoicechatPlugin implements VoicechatPlugin {
	@Override
	public String getPluginId() {
		return "smpphone";
	}

	@Override
	public void initialize(de.maxhenkel.voicechat.api.VoicechatApi api) {
		// grab the API right away, in case voice chat already started before we hooked in
		if (api instanceof de.maxhenkel.voicechat.api.VoicechatServerApi server) VoiceBridge.api = server;
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		registration.registerEvent(VoicechatServerStartedEvent.class, event -> VoiceBridge.api = event.getVoicechat());
		registration.registerEvent(VoicechatServerStoppedEvent.class, event -> VoiceBridge.api = null);
	}
}
