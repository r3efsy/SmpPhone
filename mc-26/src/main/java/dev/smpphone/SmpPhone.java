package dev.smpphone;

import dev.smpphone.network.Payloads;
import dev.smpphone.network.Payloads.CallAction;
import dev.smpphone.network.Payloads.CallState;
import dev.smpphone.network.Payloads.FaceFeed;
import dev.smpphone.network.Payloads.IncomingMessage;
import dev.smpphone.network.Payloads.Notice;
import dev.smpphone.network.Payloads.SendMessage;
import dev.smpphone.network.Payloads.SetCamera;
import dev.smpphone.network.Payloads.VideoDown;
import dev.smpphone.network.Payloads.VideoUp;
import dev.smpphone.server.CallManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SmpPhone implements ModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("SMP Phone");

	private static final Map<UUID, Long> LAST_MESSAGE = new HashMap<>();

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(SendMessage.TYPE, SendMessage.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CallAction.TYPE, CallAction.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetCamera.TYPE, SetCamera.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(VideoUp.TYPE, VideoUp.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VideoDown.TYPE, VideoDown.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(IncomingMessage.TYPE, IncomingMessage.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Notice.TYPE, Notice.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CallState.TYPE, CallState.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FaceFeed.TYPE, FaceFeed.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(SendMessage.TYPE,
			(payload, context) -> handleMessage(context.server(), context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(CallAction.TYPE,
			(payload, context) -> CallManager.handle(context.server(), context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(SetCamera.TYPE,
			(payload, context) -> CallManager.setCamera(context.player(), payload.on()));
		ServerPlayNetworking.registerGlobalReceiver(VideoUp.TYPE,
			(payload, context) -> CallManager.relayVideo(context.server(), context.player(), payload));

		ServerTickEvents.END_SERVER_TICK.register(CallManager::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CallManager.onDisconnect(server, handler.getPlayer());
			LAST_MESSAGE.remove(handler.getPlayer().getUUID());
		});

		LOG.info("SMP Phone loaded");
	}

	public static void notice(ServerPlayer player, String text) {
		if (ServerPlayNetworking.canSend(player, Notice.TYPE)) {
			ServerPlayNetworking.send(player, new Notice(text));
		} else {
			player.sendSystemMessage(Component.literal("[Phone] " + text).withStyle(ChatFormatting.AQUA));
		}
	}

	private static void handleMessage(MinecraftServer server, ServerPlayer from, SendMessage payload) {
		String text = payload.text().replace('§', ' ').strip();
		if (text.isEmpty()) return;
		if (text.length() > Payloads.MAX_MESSAGE) text = text.substring(0, Payloads.MAX_MESSAGE);

		long now = System.currentTimeMillis();
		Long last = LAST_MESSAGE.get(from.getUUID());
		if (last != null && now - last < 250) {
			notice(from, "Slow down!");
			return;
		}
		LAST_MESSAGE.put(from.getUUID(), now);

		ServerPlayer to = server.getPlayerList().getPlayer(payload.to());
		if (to == null) {
			notice(from, "Not delivered: that player is offline");
			return;
		}

		String fromName = from.getName().getString();
		if (ServerPlayNetworking.canSend(to, IncomingMessage.TYPE)) {
			ServerPlayNetworking.send(to, new IncomingMessage(from.getUUID(), fromName, text));
		} else {
			// They don't have the mod, so the text goes to their chat instead.
			to.sendSystemMessage(Component.literal("[Phone] ").withStyle(ChatFormatting.AQUA)
				.append(Component.literal(fromName + ": ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(text).withStyle(ChatFormatting.GRAY)));
			notice(from, to.getName().getString() + " has no phone mod, sent to their chat");
		}
	}
}
