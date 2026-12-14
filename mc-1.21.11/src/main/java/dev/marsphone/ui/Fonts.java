package dev.marsphone.ui;

import dev.marsphone.MarsPhoneClient;

import java.awt.Font;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** The bundled Inter font (OFL) in four weights, loaded once from assets/marsphone/fonts. */
public final class Fonts {
	private static final Map<Integer, Font> BASE = new HashMap<>();
	private static final Map<Long, Font> SIZED = new HashMap<>();

	private Fonts() {}

	public static Font get(int weight, float size) {
		long key = ((long) weight << 32) | Float.floatToIntBits(size);
		Font f = SIZED.get(key);
		if (f == null) {
			f = base(weight).deriveFont(size);
			SIZED.put(key, f);
		}
		return f;
	}

	private static Font base(int weight) {
		int w = weight >= 700 ? 700 : weight >= 600 ? 600 : weight >= 500 ? 500 : 400;
		return BASE.computeIfAbsent(w, k -> {
			String file = switch (k) {
				case 700 -> "Inter-Bold.otf";
				case 600 -> "Inter-SemiBold.otf";
				case 500 -> "Inter-Medium.otf";
				default -> "Inter-Regular.otf";
			};
			try (InputStream in = Fonts.class.getResourceAsStream("/assets/marsphone/fonts/" + file)) {
				if (in == null) throw new java.io.FileNotFoundException(file);
				return Font.createFont(Font.TRUETYPE_FONT, in);
			} catch (Exception e) {
				MarsPhoneClient.LOG.warn("Couldn't load {}, using SansSerif", file, e);
				return new Font(Font.SANS_SERIF, k >= 600 ? Font.BOLD : Font.PLAIN, 12);
			}
		});
	}
}
