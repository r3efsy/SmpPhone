package dev.marsphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.marsphone.camera.PhotoCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.awt.image.BufferedImage;

/**
 * The live camera feed shown inside the phone (Camera viewfinder, FaceTime self view).
 *
 * At the start of the first-person hand pass the frame contains only the world (no hand, no phone,
 * no HUD), so that is where we read the main render target back (Minecraft's own async Screenshot
 * readback), about 20 times a second. The frame is center-cropped to the requested aspect ratio,
 * digitally zoomed and scaled into a small image the phone OS draws. Full-resolution photos are taken
 * at the same moment (PhotoCapture), so photos never contain the UI and nothing flickers.
 */
public final class WorldFeed {
	private static final long INTERVAL_NS = 50_000_000L;

	private static volatile boolean pending;
	private static long lastRequest;
	private static BufferedImage feed;
	private static long feedAt;

	// what the open app asked for this frame
	private static boolean wanted;
	private static float wantAspect = 0.75f, wantZoom = 1f;
	private static int wantW = 360;

	private WorldFeed() {}

	/** Apps call this while drawing to keep the feed running (aspect = width/height). */
	public static BufferedImage request(float aspect, float zoom, int width) {
		wanted = true;
		wantAspect = aspect;
		wantZoom = Math.max(1f, zoom);
		wantW = width;
		return System.currentTimeMillis() - feedAt < 1000 ? feed : null;
	}

	public static void onHandPass() {
		Minecraft mc = Minecraft.getInstance();
		PhotoCapture.onHandPass(mc);
		boolean want = wanted;
		wanted = false;
		long now = System.nanoTime();
		if (!want || pending || now - lastRequest < INTERVAL_NS) return;
		lastRequest = now;
		pending = true;
		float aspect = wantAspect, zoom = wantZoom;
		int outW = wantW, outH = Math.max(1, Math.round(wantW / aspect));
		try {
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
				try {
					feed = sample(img, aspect, zoom, outW, outH, feed);
					feedAt = System.currentTimeMillis();
				} finally {
					img.close();
					pending = false;
				}
			});
		} catch (Throwable t) {
			pending = false;
		}
	}

	/** Region of the frame used for a given aspect and zoom: {x, y, w, h}. */
	public static int[] region(int iw, int ih, float aspect, float zoom) {
		float rh = Math.min(ih, iw / aspect) / zoom, rw = rh * aspect;
		int w = Math.max(1, Math.round(rw)), h = Math.max(1, Math.round(rh));
		return new int[]{(iw - w) / 2, (ih - h) / 2, w, h};
	}

	private static BufferedImage sample(NativeImage img, float aspect, float zoom, int outW, int outH, BufferedImage reuse) {
		int[] r = region(img.getWidth(), img.getHeight(), aspect, zoom);
		BufferedImage out = reuse != null && reuse.getWidth() == outW && reuse.getHeight() == outH
			? new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB) : new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
		int[] row = new int[outW];
		for (int y = 0; y < outH; y++) {
			int sy = r[1] + (int) ((y + 0.5f) * r[3] / outH);
			for (int x = 0; x < outW; x++) {
				int sx = r[0] + (int) ((x + 0.5f) * r[2] / outW);
				row[x] = img.getPixel(sx, sy) | 0xFF000000;
			}
			out.setRGB(0, y, outW, 1, row, 0, outW);
		}
		return out;
	}
}
