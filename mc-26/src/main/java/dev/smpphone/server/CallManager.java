package dev.smpphone.server;

import dev.smpphone.SmpPhone;
import dev.smpphone.network.Payloads.CallAction;
import dev.smpphone.network.Payloads.CallState;
import dev.smpphone.network.Payloads.FaceFeed;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;

import static dev.smpphone.network.Payloads.*;

/** Server side of calls and FaceTime: ringing, accepting, hanging up and the live FaceTime feed. */
public final class CallManager {
	private static final int RING_TIMEOUT_TICKS = 20 * 30;
	private static final boolean VOICECHAT = FabricLoader.getInstance().isModLoaded("voicechat");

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

	private static final Map<UUID, Call> CALLS = new HashMap<>();
	private static final Map<UUID, Long> LAST_FRAME = new HashMap<>();

	private CallManager() {}

	public static void handle(MinecraftServer server, ServerPlayer player, CallAction action) {
		switch (action.action()) {
			case ACTION_REQUEST -> request(server, player, action.target(), action.video());
			case ACTION_ACCEPT -> accept(server, player);
			case ACTION_DECLINE -> decline(server, player);
			case ACTION_HANGUP -> hangup(server, player);
			default -> { }
		}
	}

	private static void request(MinecraftServer server, ServerPlayer caller, UUID targetId, boolean video) {
		if (targetId.equals(caller.getUUID())) {
			SmpPhone.notice(caller, "You can't call yourself");
			return;
		}
		if (CALLS.containsKey(caller.getUUID())) {
			SmpPhone.notice(caller, "You're already in a call");
			return;
		}
		ServerPlayer target = server.getPlayerList().getPlayer(targetId);
		if (target == null) {
			send(caller, new CallState(targetId, "", STATE_ENDED, video, false, "Unavailable"));
			return;
		}
		String targetName = target.getName().getString();
		if (!ServerPlayNetworking.canSend(target, CallState.TYPE)) {
			send(caller, new CallState(targetId, targetName, STATE_ENDED, video, false, "They don't have the phone mod"));
			return;
		}
		if (CALLS.containsKey(targetId)) {
			send(caller, new CallState(targetId, targetName, STATE_ENDED, video, false, "Busy"));
			return;
		}

		Call call = new Call(caller.getUUID(), caller.getName().getString(), targetId, targetName, video);
		CALLS.put(call.caller, call);
		CALLS.put(call.callee, call);
		boolean voice = voiceAvailable();
		send(caller, new CallState(call.callee, call.calleeName, STATE_OUTGOING, video, voice, ""));
		send(target, new CallState(call.caller, call.callerName, STATE_INCOMING, video, voice, ""));
	}

	private static void accept(MinecraftServer server, ServerPlayer player) {
		Call call = CALLS.get(player.getUUID());
		if (call == null || call.connected || !call.callee.equals(player.getUUID())) return;
		call.connected = true;
		call.ticks = 0;

		boolean voice = false;
		if (VOICECHAT) {
			try {
				voice = VoiceBridge.join(call.caller, call.callee);
			} catch (Throwable t) {
				SmpPhone.LOG.warn("Couldn't put the call into a voice chat group", t);
			}
		}
		sendTo(server, call.caller, new CallState(call.callee, call.calleeName, STATE_CONNECTED, call.video, voice, ""));
		sendTo(server, call.callee, new CallState(call.caller, call.callerName, STATE_CONNECTED, call.video, voice, ""));
	}

	private static void decline(MinecraftServer server, ServerPlayer player) {
		Call call = CALLS.get(player.getUUID());
		if (call == null || call.connected || !call.callee.equals(player.getUUID())) return;
		end(server, call, "Declined", "Declined");
	}

	private static void hangup(MinecraftServer server, ServerPlayer player) {
		Call call = CALLS.get(player.getUUID());
		if (call == null) return;
		if (!call.connected && call.caller.equals(player.getUUID())) {
			end(server, call, "Cancelled", "Missed call");
		} else {
			end(server, call, "Call ended", "Call ended");
		}
	}

	public static void onDisconnect(MinecraftServer server, ServerPlayer player) {
		Call call = CALLS.get(player.getUUID());
		if (call == null) return;
		String info = call.connected ? "Call dropped" : (call.caller.equals(player.getUUID()) ? "Missed call" : "Unavailable");
		end(server, call, info, info);
	}

	private static void end(MinecraftServer server, Call call, String callerInfo, String calleeInfo) {
		CALLS.remove(call.caller);
		CALLS.remove(call.callee);
		if (VOICECHAT && call.connected) {
			try {
				VoiceBridge.leave(call.caller, call.callee);
			} catch (Throwable t) {
				SmpPhone.LOG.warn("Couldn't remove players from the call group", t);
			}
		}
		sendTo(server, call.caller, new CallState(call.callee, call.calleeName, STATE_ENDED, call.video, false, callerInfo));
		sendTo(server, call.callee, new CallState(call.caller, call.callerName, STATE_ENDED, call.video, false, calleeInfo));
	}

	public static void tick(MinecraftServer server) {
		if (CALLS.isEmpty()) return;
		for (Call call : new ArrayList<>(new LinkedHashSet<>(CALLS.values()))) {
			call.ticks++;
			if (!call.connected) {
				if (call.ticks > RING_TIMEOUT_TICKS) end(server, call, "No answer", "Missed call");
				continue;
			}
			if (call.video && call.ticks % 2 == 0) {
				ServerPlayer a = server.getPlayerList().getPlayer(call.caller);
				ServerPlayer b = server.getPlayerList().getPlayer(call.callee);
				if (a == null || b == null) continue;
				send(a, feedOf(b, call.calleeCam));
				send(b, feedOf(a, call.callerCam));
			}
		}
	}

	/** Passes a FaceTime frame on to the other person (only in a connected FaceTime with the camera on). */
	public static void relayVideo(MinecraftServer server, ServerPlayer player, dev.smpphone.network.Payloads.VideoUp frame) {
		Call call = CALLS.get(player.getUUID());
		if (call == null || !call.connected || !call.video) return;
		boolean isCaller = call.caller.equals(player.getUUID());
		if (!(isCaller ? call.callerCam : call.calleeCam)) return;
		if (frame.w() <= 0 || frame.h() <= 0 || frame.w() * frame.h() > 16384) return;
		long now = System.currentTimeMillis();
		Long last = LAST_FRAME.get(player.getUUID());
		if (last != null && now - last < 120) return; // at most ~8 frames a second
		LAST_FRAME.put(player.getUUID(), now);
		ServerPlayer other = server.getPlayerList().getPlayer(isCaller ? call.callee : call.caller);
		if (other != null) {
			send(other, new dev.smpphone.network.Payloads.VideoDown(player.getUUID(), frame.w(), frame.h(), frame.data()));
		}
	}

	public static void setCamera(ServerPlayer player, boolean on) {
		Call call = CALLS.get(player.getUUID());
		if (call == null) return;
		if (call.caller.equals(player.getUUID())) call.callerCam = on;
		else call.calleeCam = on;
	}

	private static FaceFeed feedOf(ServerPlayer p, boolean cameraOn) {
		Level level = p.level();
		int dim = level.dimension() == Level.NETHER ? DIM_NETHER
			: level.dimension() == Level.END ? DIM_END : DIM_OVERWORLD;
		String biome = level.getBiome(p.blockPosition()).getRegisteredName();
		return new FaceFeed(p.getUUID(), p.getYHeadRot(), p.getXRot(), p.getHealth(), p.getMaxHealth(), dim, biome,
			level.getDefaultClockTime(), level.isRaining(), p.isShiftKeyDown(), cameraOn,
			BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString());
	}

	private static boolean voiceAvailable() {
		if (!VOICECHAT) return false;
		try {
			return VoiceBridge.available();
		} catch (Throwable t) {
			return false;
		}
	}

	private static void sendTo(MinecraftServer server, UUID id, CallState state) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p != null) send(p, state);
	}

	private static void send(ServerPlayer p, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(p, payload.type())) ServerPlayNetworking.send(p, payload);
	}
}
