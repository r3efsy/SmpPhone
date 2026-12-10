package dev.smpphone.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/** Every packet the phone sends between client and server. */
public final class Payloads {
	public static final String MOD_ID = "smpphone";

	// Call states (server -> client)
	public static final int STATE_ENDED = 0;
	public static final int STATE_OUTGOING = 1;
	public static final int STATE_INCOMING = 2;
	public static final int STATE_CONNECTED = 3;

	// Call actions (client -> server)
	public static final int ACTION_REQUEST = 0;
	public static final int ACTION_ACCEPT = 1;
	public static final int ACTION_DECLINE = 2;
	public static final int ACTION_HANGUP = 3;

	// Dimensions sent in the FaceTime feed
	public static final int DIM_OVERWORLD = 0;
	public static final int DIM_NETHER = 1;
	public static final int DIM_END = 2;

	public static final int MAX_MESSAGE = 256;
	public static final int MAX_VIDEO_BYTES = 30000;
	public static final int VIDEO_W = 64, VIDEO_H = 128;

	private Payloads() {}

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/* ---------------- client -> server ---------------- */

	public record SendMessage(UUID to, String text) implements CustomPacketPayload {
		public static final Type<SendMessage> TYPE = new Type<>(id("send_message"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SendMessage> CODEC =
			StreamCodec.ofMember(SendMessage::write, SendMessage::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(to);
			buf.writeUtf(text, MAX_MESSAGE * 2);
		}

		private static SendMessage read(RegistryFriendlyByteBuf buf) {
			return new SendMessage(buf.readUUID(), buf.readUtf(MAX_MESSAGE * 2));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record CallAction(UUID target, int action, boolean video) implements CustomPacketPayload {
		public static final Type<CallAction> TYPE = new Type<>(id("call_action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CallAction> CODEC =
			StreamCodec.ofMember(CallAction::write, CallAction::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(target);
			buf.writeVarInt(action);
			buf.writeBoolean(video);
		}

		private static CallAction read(RegistryFriendlyByteBuf buf) {
			return new CallAction(buf.readUUID(), buf.readVarInt(), buf.readBoolean());
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record SetCamera(boolean on) implements CustomPacketPayload {
		public static final Type<SetCamera> TYPE = new Type<>(id("set_camera"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SetCamera> CODEC =
			StreamCodec.ofMember(SetCamera::write, SetCamera::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(on);
		}

		private static SetCamera read(RegistryFriendlyByteBuf buf) {
			return new SetCamera(buf.readBoolean());
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** One small frame of what the player's game shows, for FaceTime. Deflated RGB565, w*h pixels. */
	public record VideoUp(int w, int h, byte[] data) implements CustomPacketPayload {
		public static final Type<VideoUp> TYPE = new Type<>(id("video_frame"));
		public static final StreamCodec<RegistryFriendlyByteBuf, VideoUp> CODEC =
			StreamCodec.ofMember(VideoUp::write, VideoUp::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(w);
			buf.writeVarInt(h);
			buf.writeByteArray(data);
		}

		private static VideoUp read(RegistryFriendlyByteBuf buf) {
			return new VideoUp(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_VIDEO_BYTES));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/* ---------------- server -> client ---------------- */

	/** A FaceTime frame from the other person, relayed by the server. */
	public record VideoDown(UUID from, int w, int h, byte[] data) implements CustomPacketPayload {
		public static final Type<VideoDown> TYPE = new Type<>(id("video_feed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, VideoDown> CODEC =
			StreamCodec.ofMember(VideoDown::write, VideoDown::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(from);
			buf.writeVarInt(w);
			buf.writeVarInt(h);
			buf.writeByteArray(data);
		}

		private static VideoDown read(RegistryFriendlyByteBuf buf) {
			return new VideoDown(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_VIDEO_BYTES));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record IncomingMessage(UUID from, String fromName, String text) implements CustomPacketPayload {
		public static final Type<IncomingMessage> TYPE = new Type<>(id("incoming_message"));
		public static final StreamCodec<RegistryFriendlyByteBuf, IncomingMessage> CODEC =
			StreamCodec.ofMember(IncomingMessage::write, IncomingMessage::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(from);
			buf.writeUtf(fromName, 64);
			buf.writeUtf(text, MAX_MESSAGE * 2);
		}

		private static IncomingMessage read(RegistryFriendlyByteBuf buf) {
			return new IncomingMessage(buf.readUUID(), buf.readUtf(64), buf.readUtf(MAX_MESSAGE * 2));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record Notice(String text) implements CustomPacketPayload {
		public static final Type<Notice> TYPE = new Type<>(id("notice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC =
			StreamCodec.ofMember(Notice::write, Notice::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(text, 256);
		}

		private static Notice read(RegistryFriendlyByteBuf buf) {
			return new Notice(buf.readUtf(256));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record CallState(UUID partner, String partnerName, int state, boolean video, boolean voice, String info)
		implements CustomPacketPayload {
		public static final Type<CallState> TYPE = new Type<>(id("call_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CallState> CODEC =
			StreamCodec.ofMember(CallState::write, CallState::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(partner);
			buf.writeUtf(partnerName, 64);
			buf.writeVarInt(state);
			buf.writeBoolean(video);
			buf.writeBoolean(voice);
			buf.writeUtf(info, 128);
		}

		private static CallState read(RegistryFriendlyByteBuf buf) {
			return new CallState(buf.readUUID(), buf.readUtf(64), buf.readVarInt(), buf.readBoolean(),
				buf.readBoolean(), buf.readUtf(128));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Live state of the other person on a FaceTime call, sent 10 times a second.
	 * Only plain values and an item ID, so it reads the same on every Minecraft version.
	 */
	public record FaceFeed(UUID player, float yaw, float pitch, float health, float maxHealth, int dimension,
						   String biome, long dayTime, boolean raining, boolean sneaking, boolean cameraOn, String heldItem)
		implements CustomPacketPayload {
		public static final Type<FaceFeed> TYPE = new Type<>(id("face_feed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, FaceFeed> CODEC =
			StreamCodec.ofMember(FaceFeed::write, FaceFeed::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUUID(player);
			buf.writeFloat(yaw);
			buf.writeFloat(pitch);
			buf.writeFloat(health);
			buf.writeFloat(maxHealth);
			buf.writeVarInt(dimension);
			buf.writeUtf(biome, 128);
			buf.writeLong(dayTime);
			buf.writeBoolean(raining);
			buf.writeBoolean(sneaking);
			buf.writeBoolean(cameraOn);
			buf.writeUtf(heldItem, 256);
		}

		private static FaceFeed read(RegistryFriendlyByteBuf buf) {
			return new FaceFeed(buf.readUUID(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readVarInt(), buf.readUtf(128), buf.readLong(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
				buf.readUtf(256));
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
