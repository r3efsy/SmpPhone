package dev.marsphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Uploads CPU images (photos, GIF frames) as GPU textures the GUI can draw.
 * Must be called on the render thread (use Minecraft.execute from background threads).
 */
public final class Textures {
	private static final AtomicInteger COUNTER = new AtomicInteger();

	private Textures() {}

	/** Uploads the image. The texture takes ownership of the image (it's closed when the texture is released). */
	public static Identifier upload(String name, NativeImage image) {
		String clean = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
		Identifier id = Identifier.fromNamespaceAndPath("marsphone", "dynamic/" + clean + "_" + COUNTER.incrementAndGet());
		DynamicTexture texture = new DynamicTexture(() -> "Mars Phone " + clean, image);
		texture.upload();
		Minecraft.getInstance().getTextureManager().register(id, texture);
		return id;
	}

	public static void release(Identifier id) {
		if (id != null) Minecraft.getInstance().getTextureManager().release(id);
	}

	/** Box-filter downscale so the longest side is at most maxSide. Returns the input if already small. */
	public static NativeImage downscale(NativeImage src, int maxSide) {
		int w = src.getWidth(), h = src.getHeight();
		int longest = Math.max(w, h);
		if (longest <= maxSide) return src;
		float s = (float) maxSide / longest;
		int nw = Math.max(1, Math.round(w * s)), nh = Math.max(1, Math.round(h * s));
		NativeImage out = new NativeImage(nw, nh, false);
		for (int y = 0; y < nh; y++) {
			int sy0 = y * h / nh, sy1 = Math.max(sy0 + 1, (y + 1) * h / nh);
			for (int x = 0; x < nw; x++) {
				int sx0 = x * w / nw, sx1 = Math.max(sx0 + 1, (x + 1) * w / nw);
				long a = 0, r = 0, gr = 0, b = 0;
				int n = 0;
				// sample at most a 4x4 grid inside the source block: fast and smooth enough for thumbnails
				int stepY = Math.max(1, (sy1 - sy0) / 4), stepX = Math.max(1, (sx1 - sx0) / 4);
				for (int yy = sy0; yy < sy1; yy += stepY) {
					for (int xx = sx0; xx < sx1; xx += stepX) {
						int c = src.getPixel(xx, yy);
						a += (c >>> 24) & 0xFF;
						r += (c >> 16) & 0xFF;
						gr += (c >> 8) & 0xFF;
						b += c & 0xFF;
						n++;
					}
				}
				out.setPixel(x, y, (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (gr / n) << 8 | (int) (b / n));
			}
		}
		return out;
	}
}
