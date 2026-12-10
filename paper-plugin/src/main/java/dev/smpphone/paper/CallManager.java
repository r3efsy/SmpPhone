package dev.smpphone.paper;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;

/** Calls and FaceTime: ringing, accepting, hanging up and the live FaceTime feed. Same rules as the mod. */
final class CallManager {
	static final int STATE_ENDED = 0, STATE_OUTGOING = 1, STATE_INCOMING = 2, STATE_CONNECTED = 3;
	static final int ACTION_REQUEST = 0, ACTION_ACCEPT = 1, ACTION_DECLINE = 2, ACTION_HANGUP = 3;
	static final int DIM_OVERWORLD = 0, DIM_NETHER = 1, DIM_END = 2;
	private static final int RING_TIMEOUT_TICKS = 20 * 30;

	private static final class Call {
		final UUID caller, callee;
		final String callerName, calleeName;
		final boolean video;
		boolean connected;
		boolean callerCam = true, calleeCam = true;
		int ticks;

		Call(UUID caller, String callerName, UUID callee, String calleeName, boolean video) {
			this.caller = caller;
			this.callerName = callerName;
			this.callee = callee;
			this.calleeName = calleeName;
			this.video = video;
		}
	}

	private final SmpPhonePlugin plugin;
	private final Map<UUID, Call> calls = new HashMap<>();
	private final Map<UUID, Long> lastFrame = new HashMap<>();

	CallManager(SmpPhonePlugin plugin) {
		this.plugin = plugin;
	}

	void handle(Player player, UUID target, int action, boolean video) {
		switch (action) {
			case ACTION_REQUEST -> request(player, target, video);
			case ACTION_ACCEPT -> accept(player);
			case ACTION_DECLINE -> decline(player);
			case ACTION_HANGUP -> hangup(player);
			default -> { }
		}
	}

	private void request(Player caller, UUID targetId, boolean video) {
		if (targetId.equals(caller.getUniqueId())) {
			plugin.notice(caller, "You can't call yourself");
			return;
		}
		if (calls.containsKey(caller.getUniqueId())) {
			plugin.notice(caller, "You're already in a call");
			return;
		}
		Player target = plugin.getServer().getPlayer(targetId);
		if (target == null) {
			sendState(caller, targetId, "", STATE_ENDED, video, false, "Unavailable");
			return;
		}
		if (!SmpPhonePlugin.hasPhone(target)) {
			sendState(caller, targetId, target.getName(), STATE_ENDED, video, false, "They don't have the phone mod");
			return;
		}
		if (calls.containsKey(targetId)) {
			sendState(caller, targetId, target.getName(), STATE_ENDED, video, false, "Busy");
			return;
		}
		Call call = new Call(caller.getUniqueId(), caller.getName(), targetId, target.getName(), video);
		calls.put(call.caller, call);
		calls.put(call.callee, call);
		boolean voice = VoiceBridge.available();
		sendState(caller, call.callee, call.calleeName, STATE_OUTGOING, video, voice, "");
		sendState(target, call.caller, call.callerName, STATE_INCOMING, video, voice, "");
	}

	private void accept(Player player) {
		Call call = calls.get(player.getUniqueId());
		if (call == null || call.connected || !call.callee.equals(player.getUniqueId())) return;
		call.connected = true;
		call.ticks = 0;
		boolean voice = false;
		try {
			voice = VoiceBridge.join(call.caller, call.callee);
		} catch (Throwable t) {
			plugin.getLogger().warning("Couldn't put the call into a voice chat group: " + t);
		}
		sendTo(call.caller, call.callee, call.calleeName, STATE_CONNECTED, call.video, voice, "");
		sendTo(call.callee, call.caller, call.callerName, STATE_CONNECTED, call.video, voice, "");
	}

	private void decline(Player player) {
		Call call = calls.get(player.getUniqueId());
		if (call == null || call.connected || !call.callee.equals(player.getUniqueId())) return;
		end(call, "Declined", "Declined");
	}

	private void hangup(Player player) {
		Call call = calls.get(player.getUniqueId());
		if (call == null) return;
		if (!call.connected && call.caller.equals(player.getUniqueId())) end(call, "Cancelled", "Missed call");
		else end(call, "Call ended", "Call ended");
	}

	/** Passes a FaceTime frame on to the other person (only in a connected FaceTime with the camera on). */
	void relayVideo(Player player, int w, int h, byte[] data) {
		Call call = calls.get(player.getUniqueId());
		if (call == null || !call.connected || !call.video) return;
		boolean isCaller = call.caller.equals(player.getUniqueId());
		if (!(isCaller ? call.callerCam : call.calleeCam)) return;
		if (w <= 0 || h <= 0 || w * h > 16384) return;
		long now = System.currentTimeMillis();
		Long last = lastFrame.get(player.getUniqueId());
		if (last != null && now - last < 120) return; // at most ~8 frames a second
		lastFrame.put(player.getUniqueId(), now);
		Player other = plugin.getServer().getPlayer(isCaller ? call.callee : call.caller);
		if (other != null) {
			plugin.send(other, SmpPhonePlugin.VIDEO_FEED,
				new Buf.Writer().uuid(player.getUniqueId()).varInt(w).varInt(h).bytes(data).bytes());
		}
	}

	void setCamera(Player player, boolean on) {
		Call call = calls.get(player.getUniqueId());
		if (call == null) return;
		if (call.caller.equals(player.getUniqueId())) call.callerCam = on;
		else call.calleeCam = on;
	}

	void onQuit(Player player) {
		Call call = calls.get(player.getUniqueId());
		if (call == null) return;
		String info = call.connected ? "Call dropped"
			: (call.caller.equals(player.getUniqueId()) ? "Missed call" : "Unavailable");
		end(call, info, info);
	}

	void endAll() {
		for (Call call : new ArrayList<>(new LinkedHashSet<>(calls.values()))) end(call, "Call ended", "Call ended");
	}

	private void end(Call call, String callerInfo, String calleeInfo) {
		calls.remove(call.caller);
		calls.remove(call.callee);
		if (call.connected) {
			try {
				VoiceBridge.leave(call.caller, call.callee);
			} catch (Throwable t) {
				plugin.getLogger().warning("Couldn't remove players from the call group: " + t);
			}
		}
		sendTo(call.caller, call.callee, call.calleeName, STATE_ENDED, call.video, false, callerInfo);
		sendTo(call.callee, call.caller, call.callerName, STATE_ENDED, call.video, false, calleeInfo);
	}

	void tick() {
		if (calls.isEmpty()) return;
		for (Call call : new ArrayList<>(new LinkedHashSet<>(calls.values()))) {
			call.ticks++;
			if (!call.connected) {
				if (call.ticks > RING_TIMEOUT_TICKS) end(call, "No answer", "Missed call");
				continue;
			}
			if (call.video && call.ticks % 2 == 0) {
				Player a = plugin.getServer().getPlayer(call.caller);
				Player b = plugin.getServer().getPlayer(call.callee);
				if (a == null || b == null) continue;
				plugin.send(a, SmpPhonePlugin.FACE_FEED, feedOf(b, call.calleeCam));
				plugin.send(b, SmpPhonePlugin.FACE_FEED, feedOf(a, call.callerCam));
			}
		}
	}

	/** Same layout as the mod's FaceFeed packet. */
	private static byte[] feedOf(Player p, boolean cameraOn) {
		Location loc = p.getLocation();
		World world = p.getWorld();
		int dim = switch (world.getEnvironment()) {
			case NETHER -> DIM_NETHER;
			case THE_END -> DIM_END;
			default -> DIM_OVERWORLD;
		};
		String biome;
		try {
			biome = loc.getBlock().getBiome().getKey().toString();
		} catch (Throwable t) {
			biome = "minecraft:plains";
		}
		double maxHealth = 20;
		try {
			AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
			if (attr != null) maxHealth = attr.getValue();
		} catch (Throwable ignored) {
		}
		String held;
		try {
			held = p.getInventory().getItemInMainHand().getType().getKey().toString();
		} catch (Throwable t) {
			held = "minecraft:air";
		}
		return new Buf.Writer()
			.uuid(p.getUniqueId())
			.f32(loc.getYaw())
			.f32(loc.getPitch())
			.f32((float) p.getHealth())
			.f32((float) maxHealth)
			.varInt(dim)
			.utf(biome, 128)
			.i64(world.getTime())
			.bool(world.hasStorm())
			.bool(p.isSneaking())
			.bool(cameraOn)
			.utf(held, 256)
			.bytes();
	}

	private void sendTo(UUID playerId, UUID partner, String partnerName, int state, boolean video, boolean voice, String info) {
		Player p = plugin.getServer().getPlayer(playerId);
		if (p != null) sendState(p, partner, partnerName, state, video, voice, info);
	}

	private void sendState(Player p, UUID partner, String partnerName, int state, boolean video, boolean voice, String info) {
		plugin.send(p, SmpPhonePlugin.CALL_STATE, new Buf.Writer()
			.uuid(partner).utf(partnerName, 64).varInt(state).bool(video).bool(voice).utf(info, 128).bytes());
	}
}
