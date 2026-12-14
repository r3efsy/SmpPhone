package dev.marsphone.ui;


import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * HD icons (256 px app icons, 128 px white glyphs) from assets/marsphone/textures/ui.
 * Glyphs ("g_" files) can be tinted to any color; tinted copies are cached.
 */
public final class Icons {
	private static final Map<String, BufferedImage> CACHE = new HashMap<>();

	private Icons() {}

	public static BufferedImage get(String name, int tint) {
		String key = name + "#" + Integer.toHexString(tint);
		BufferedImage img = CACHE.get(key);
		if (img != null || CACHE.containsKey(key)) return img;
		BufferedImage base = load(name);
		if (base != null && tint != 0) {
			BufferedImage t = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_ARGB);
			int tr = (tint >> 16) & 255, tg = (tint >> 8) & 255, tb = tint & 255, ta = tint >>> 24;
			for (int y = 0; y < base.getHeight(); y++) {
				for (int x = 0; x < base.getWidth(); x++) {
					int p = base.getRGB(x, y);
					int a = ((p >>> 24) * ta) / 255;
					int lum = (p >> 16) & 255; // glyphs are white: use red channel as brightness
					t.setRGB(x, y, a << 24 | (tr * lum / 255) << 16 | (tg * lum / 255) << 8 | (tb * lum / 255));
				}
			}
			base = t;
		}
		CACHE.put(key, base);
		return base;
	}

	private static BufferedImage load(String name) {
		String key = name + "#0";
		if (CACHE.containsKey(key)) return CACHE.get(key);
		BufferedImage img = null;
		try (InputStream in = Icons.class.getResourceAsStream("/assets/marsphone/textures/ui/" + name + ".png")) {
			BufferedImage raw = in == null ? null : ImageIO.read(in);
			if (raw == null) throw new java.io.FileNotFoundException(name);
			img = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
			img.getGraphics().drawImage(raw, 0, 0, null);
		} catch (Exception ignored) {
		}
		CACHE.put(key, img);
		return img;
	}
}
