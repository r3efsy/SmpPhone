package dev.marsphone.msg;

import java.io.ByteArrayOutputStream;

/**
 * Packs binary data (photos) into chat-safe text: 14 bits per character, using CJK ideographs
 * U+4E00..U+8DFF (allowed in chat and commands). That's 2.3x denser than base64, so a small JPEG
 * fits in far fewer /msg commands. Format: "<byte count>:<characters>".
 */
public final class Codec {
	private static final int BASE = 0x4E00;

	private Codec() {}

	public static String encode(byte[] data) {
		StringBuilder sb = new StringBuilder(data.length * 8 / 14 + 12);
		sb.append(data.length).append(':');
		int acc = 0, bits = 0;
		for (byte b : data) {
			acc = (acc << 8) | (b & 0xFF);
			bits += 8;
			while (bits >= 14) {
				bits -= 14;
				sb.append((char) (BASE + ((acc >> bits) & 0x3FFF)));
			}
		}
		if (bits > 0) sb.append((char) (BASE + ((acc << (14 - bits)) & 0x3FFF)));
		return sb.toString();
	}

	public static byte[] decode(String s) {
		int colon = s.indexOf(':');
		if (colon < 1) return null;
		int len;
		try {
			len = Integer.parseInt(s.substring(0, colon));
		} catch (NumberFormatException e) {
			return null;
		}
		if (len < 0 || len > 200_000) return null;
		ByteArrayOutputStream out = new ByteArrayOutputStream(len);
		int acc = 0, bits = 0;
		for (int i = colon + 1; i < s.length() && out.size() < len; i++) {
			int v = s.charAt(i) - BASE;
			if (v < 0 || v > 0x3FFF) return null;
			acc = (acc << 14) | v;
			bits += 14;
			while (bits >= 8 && out.size() < len) {
				bits -= 8;
				out.write((acc >> bits) & 0xFF);
			}
			acc &= (1 << bits) - 1;
		}
		return out.size() == len ? out.toByteArray() : null;
	}
}
