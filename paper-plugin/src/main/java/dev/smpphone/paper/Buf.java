package dev.smpphone.paper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Reads and writes the exact byte format the Fabric mod uses (Minecraft's FriendlyByteBuf):
 * UUIDs as two longs, VarInts, strings as VarInt length + UTF-8, big-endian numbers.
 */
final class Buf {
	private Buf() {}

	static final class Reader {
		private final DataInputStream in;

		Reader(byte[] data) {
			in = new DataInputStream(new ByteArrayInputStream(data));
		}

		UUID uuid() throws IOException {
			return new UUID(in.readLong(), in.readLong());
		}

		int varInt() throws IOException {
			int value = 0, shift = 0;
			byte b;
			do {
				b = in.readByte();
				value |= (b & 0x7F) << shift;
				shift += 7;
				if (shift > 35) throw new IOException("VarInt too big");
			} while ((b & 0x80) != 0);
			return value;
		}

		String utf(int maxChars) throws IOException {
			int len = varInt();
			if (len < 0 || len > maxChars * 3) throw new IOException("String too long");
			byte[] bytes = in.readNBytes(len);
			if (bytes.length != len) throw new IOException("String cut off");
			String s = new String(bytes, StandardCharsets.UTF_8);
			if (s.length() > maxChars) throw new IOException("String too long");
			return s;
		}

		boolean bool() throws IOException {
			return in.readBoolean();
		}

		byte[] bytes(int max) throws IOException {
			int len = varInt();
			if (len < 0 || len > max) throw new IOException("Byte array too long");
			byte[] b = in.readNBytes(len);
			if (b.length != len) throw new IOException("Byte array cut off");
			return b;
		}
	}

	static final class Writer {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private final DataOutputStream out = new DataOutputStream(bytes);

		Writer uuid(UUID id) {
			try {
				out.writeLong(id.getMostSignificantBits());
				out.writeLong(id.getLeastSignificantBits());
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer varInt(int value) {
			try {
				while ((value & ~0x7F) != 0) {
					out.writeByte((value & 0x7F) | 0x80);
					value >>>= 7;
				}
				out.writeByte(value);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer utf(String s, int maxChars) {
			if (s.length() > maxChars) s = s.substring(0, maxChars);
			byte[] b = s.getBytes(StandardCharsets.UTF_8);
			varInt(b.length);
			try {
				out.write(b);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer bool(boolean v) {
			try {
				out.writeBoolean(v);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer f32(float v) {
			try {
				out.writeFloat(v);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer i64(long v) {
			try {
				out.writeLong(v);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		Writer bytes(byte[] data) {
			varInt(data.length);
			try {
				out.write(data);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return this;
		}

		byte[] bytes() {
			return bytes.toByteArray();
		}
	}
}
