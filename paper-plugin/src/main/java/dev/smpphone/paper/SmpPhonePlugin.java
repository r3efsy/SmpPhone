package dev.smpphone.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of SMP Phone for Paper. Players use the SMP Phone Fabric mod as the phone;
 * this plugin speaks the same plugin channels and byte format as the mod's own server side.
 */
public final class SmpPhonePlugin extends JavaPlugin implements Listener, PluginMessageListener {
	// client -> server
	static final String SEND_MESSAGE = "smpphone:send_message";
	static final String CALL_ACTION = "smpphone:call_action";
	static final String SET_CAMERA = "smpphone:set_camera";
	static final String VIDEO_FRAME = "smpphone:video_frame";
	// server -> client
	static final String INCOMING_MESSAGE = "smpphone:incoming_message";
	static final String NOTICE = "smpphone:notice";
	static final String CALL_STATE = "smpphone:call_state";
	static final String FACE_FEED = "smpphone:face_feed";
	static final String VIDEO_FEED = "smpphone:video_feed";
	static final int MAX_VIDEO_BYTES = 30000;

	static final int MAX_MESSAGE = 256;

	private final Map<UUID, Long> lastMessage = new HashMap<>();
	private CallManager calls;

	@Override
	public void onEnable() {
		calls = new CallManager(this);
		var messenger = getServer().getMessenger();
		for (String ch : new String[]{SEND_MESSAGE, CALL_ACTION, SET_CAMERA, VIDEO_FRAME}) {
			messenger.registerIncomingPluginChannel(this, ch, this);
		}
		for (String ch : new String[]{INCOMING_MESSAGE, NOTICE, CALL_STATE, FACE_FEED, VIDEO_FEED}) {
			messenger.registerOutgoingPluginChannel(this, ch);
		}
		getServer().getPluginManager().registerEvents(this, this);
		getServer().getScheduler().runTaskTimer(this, calls::tick, 1L, 1L);

		if (getServer().getPluginManager().getPlugin("voicechat") != null) {
			try {
				VoiceBridge.register(this);
				getLogger().info("Simple Voice Chat found: calls will have voice");
			} catch (Throwable t) {
				getLogger().warning("Couldn't hook into Simple Voice Chat: " + t);
			}
		}
		getLogger().info("SMP Phone loaded. Players need the SMP Phone Fabric mod.");
	}

	@Override
	public void onDisable() {
		calls.endAll();
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		calls.onQuit(event.getPlayer());
		lastMessage.remove(event.getPlayer().getUniqueId());
	}

	@Override
	public void onPluginMessageReceived(String channel, Player player, byte[] message) {
		try {
			Buf.Reader in = new Buf.Reader(message);
			switch (channel) {
				case SEND_MESSAGE -> handleMessage(player, in.uuid(), in.utf(MAX_MESSAGE * 2));
				case CALL_ACTION -> calls.handle(player, in.uuid(), in.varInt(), in.bool());
				case SET_CAMERA -> calls.setCamera(player, in.bool());
				case VIDEO_FRAME -> calls.relayVideo(player, in.varInt(), in.varInt(), in.bytes(MAX_VIDEO_BYTES));
				default -> { }
			}
		} catch (IOException e) {
			getLogger().fine("Bad phone packet from " + player.getName() + ": " + e.getMessage());
		}
	}

	/* ---------- sending ---------- */

	static boolean hasPhone(Player p) {
		return p.getListeningPluginChannels().contains(CALL_STATE);
	}

	void send(Player p, String channel, byte[] data) {
		if (p.isOnline() && p.getListeningPluginChannels().contains(channel)) {
			p.sendPluginMessage(this, channel, data);
		}
	}

	void notice(Player p, String text) {
		if (p.getListeningPluginChannels().contains(NOTICE)) {
			send(p, NOTICE, new Buf.Writer().utf(text, 256).bytes());
		} else {
			p.sendMessage(Component.text("[Phone] " + text, NamedTextColor.AQUA));
		}
	}

	/* ---------- messages ---------- */

	private void handleMessage(Player from, UUID toId, String raw) {
		String text = raw.replace('§', ' ').strip();
		if (text.isEmpty()) return;
		if (text.length() > MAX_MESSAGE) text = text.substring(0, MAX_MESSAGE);

		long now = System.currentTimeMillis();
		Long last = lastMessage.get(from.getUniqueId());
		if (last != null && now - last < 250) {
			notice(from, "Slow down!");
			return;
		}
		lastMessage.put(from.getUniqueId(), now);

		Player to = getServer().getPlayer(toId);
		if (to == null) {
			notice(from, "Not delivered: that player is offline");
			return;
		}
		if (to.getListeningPluginChannels().contains(INCOMING_MESSAGE)) {
			send(to, INCOMING_MESSAGE, new Buf.Writer()
				.uuid(from.getUniqueId()).utf(from.getName(), 64).utf(text, MAX_MESSAGE * 2).bytes());
		} else {
			// They don't have the mod, so the text goes to their chat instead.
			to.sendMessage(Component.text("[Phone] ", NamedTextColor.AQUA)
				.append(Component.text(from.getName() + ": ", NamedTextColor.WHITE))
				.append(Component.text(text, NamedTextColor.GRAY)));
			notice(from, to.getName() + " has no phone mod, sent to their chat");
		}
	}
}
