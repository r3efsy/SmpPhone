package dev.marsphone.ui;

import dev.marsphone.config.MarsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Minecraft's own font on the phone screen: glyphs come straight from the game's
 * textures/font/ascii.png (so resource-pack fonts work too), drawn pixel-perfect at any size with
 * nearest-neighbour scaling and snapped to whole device pixels. Bold works like Minecraft's
 * (glyph drawn twice, one pixel apart). Characters ascii.png doesn't have (emoji, symbols) fall back
 * to the smooth font. Turn it off in Settings (Minecraft font) to use the smooth Inter font everywhere.
 */
public final class PixelFont {
	private static BufferedImage atlas;
	private static boolean tried;
	private static int cell;
	private static final int[] WIDTHS = new int[128];
	private static final Map<Integer, BufferedImage> TINTED = new HashMap<>();

	private PixelFont() {}

	public static boolean active() {
		return MarsConfig.get().minecraftFont && load();
	}

	private static boolean load() {
		if (tried) return atlas != null;
		tried = true;
		BufferedImage raw = null;
		try (InputStream in = Minecraft.getInstance().getResourceManager()
			.open(Identifier.withDefaultNamespace("textures/font/ascii.png"))) {
			raw = ImageIO.read(in);
		} catch (Throwable t) {
			try (InputStream in = PixelFont.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png")) {
				if (in != null) raw = ImageIO.read(in);
			} catch (Throwable ignored) {
			}
		}
		if (raw == null) return false;
		BufferedImage img = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
		img.getGraphics().drawImage(raw, 0, 0, null);
		cell = img.getWidth() / 16;
		// glyph widths: rightmost column with any pixel (rows 2-7 are ASCII 0x20-0x7F)
		for (int ch = 0x20; ch < 0x7F; ch++) {
			int cx = (ch % 16) * cell, cy = (ch / 16) * cell, w = 0;
			for (int x = cell - 1; x >= 0 && w == 0; x--) {
				for (int y = 0; y < cell; y++) {
					if ((img.getRGB(cx + x, cy + y) >>> 24) > 0) {
						w = x + 1;
						break;
					}
				}
			}
			WIDTHS[ch] = ch == ' ' ? cell * 3 / 8 : Math.max(1, w);
		}
		atlas = img;
		return true;
	}

	static boolean has(int cp) {
		return cp >= 0x20 && cp < 0x7F;
	}

	/** Size of one font pixel in points, snapped so it's a whole number of device pixels. */
	private static double unit(float size) {
		double dev = Math.max(1, Math.round(size / 8.5 * Canvas.SCALE * 8.0 / cell));
		return dev / Canvas.SCALE;
	}

	private static double advance(int ch, double u, boolean bold) {
		return (WIDTHS[ch] + 1 + (bold ? 1 : 0)) * u * 8.0 / cell;
	}

	public static double width(Canvas c, String s, float size, int weight) {
		double u = unit(size);
		boolean bold = weight >= Canvas.SEMIBOLD;
		double w = 0;
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			int n = Character.charCount(cp);
			if (has(cp)) w += advance(cp, u, bold);
			else w += c.smoothWidth(s.substring(i, i + n), size, weight);
			i += n;
		}
		return w;
	}

	public static double draw(Canvas c, String s, double x, double y, float size, int weight, int color) {
		double u = unit(size);
		boolean bold = weight >= Canvas.SEMIBOLD;
		BufferedImage tinted = tint(color);
		var g = c.g;
		Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		double top = snap(y + size * 0.16);
		double px = snap(x);
		double scale = u * 8.0 / cell; // points per atlas pixel
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			int n = Character.charCount(cp);
			if (has(cp)) {
				if (cp != ' ') {
					int sx = (cp % 16) * cell, sy = (cp / 16) * cell;
					drawGlyph(g, tinted, sx, sy, px, top, scale);
					if (bold) drawGlyph(g, tinted, sx, sy, px + scale, top, scale);
				}
				px += advance(cp, u, bold);
			} else {
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : hint);
				px += c.smoothText(s.substring(i, i + n), px, y, size, weight, color);
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			}
			i += n;
		}
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : hint);
		return px - x;
	}

	private static void drawGlyph(java.awt.Graphics2D g, BufferedImage img, int sx, int sy, double x, double y, double scale) {
		var t = new java.awt.geom.AffineTransform();
		t.translate(x, y);
		t.scale(scale, scale);
		t.translate(-sx, -sy);
		java.awt.Shape clip = g.getClip();
		g.clip(new java.awt.geom.Rectangle2D.Double(x, y, cell * scale, cell * scale));
		g.drawImage(img, t, null);
		g.setClip(clip);
	}

	private static double snap(double v) {
		return Math.round(v * Canvas.SCALE) / (double) Canvas.SCALE;
	}

	private static BufferedImage tint(int color) {
		return TINTED.computeIfAbsent(color, col -> {
			BufferedImage out = new BufferedImage(atlas.getWidth(), atlas.getHeight(), BufferedImage.TYPE_INT_ARGB);
			int a0 = col >>> 24, r = (col >> 16) & 255, gr = (col >> 8) & 255, b = col & 255;
			for (int yy = 0; yy < atlas.getHeight(); yy++) {
				for (int xx = 0; xx < atlas.getWidth(); xx++) {
					int p = atlas.getRGB(xx, yy);
					int a = (p >>> 24) * a0 / 255;
					if (a == 0) continue;
					int lum = (p >> 16) & 255;
					out.setRGB(xx, yy, a << 24 | (r * lum / 255) << 16 | (gr * lum / 255) << 8 | (b * lum / 255));
				}
			}
			if (TINTED.size() > 48) TINTED.clear();
			return out;
		});
	}
}
