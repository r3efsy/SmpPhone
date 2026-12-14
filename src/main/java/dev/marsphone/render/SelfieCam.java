package dev.marsphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Vector4f;

import java.awt.image.BufferedImage;

/**
 * A real second camera in front of your face, like a phone's front camera, while you keep playing in
 * first person.
 *
 * A few times a second, just before the normal frame is built, the game is asked to draw the world once
 * more from the selfie spot (Minecraft's own F5 front view, pulled in close): your actual player with
 * armor, held items and the phone in your hand, and the real world behind you. That extra frame is read
 * back into a small picture and then completely redrawn over by the normal first-person frame, so you
 * never see it. Costs one extra world render per captured frame, only while a FaceTime video call with
 * the front camera is running.
 *
 * If anything about the extra pass fails, it switches itself off for the session (FaceTime falls back to
 * the drawn selfie) instead of touching your game.
 */
public final class SelfieCam {
	/** Distance from your face, in blocks (vanilla F5 is 4). */
	public static final float DISTANCE = 1.3f;
	private static final long INTERVAL_NS = 140_000_000L; // ~7 captures a second (what FaceTime sends)

	private static boolean capturing, broken;
	private static volatile boolean pending;
	private static long lastCapture, wantedUntil;
	private static volatile BufferedImage frame;
	private static volatile long frameAt;
	private static int outW = 192, outH = 256;
	private static int failures;
	private static long pendingSince;

	private SelfieCam() {}

	/** Ask for frames (call while the image is needed); returns the newest one, or null. */
	public static BufferedImage request(int w, int h) {
		outW = w;
		outH = h;
		wantedUntil = System.currentTimeMillis() + 500;
		return System.currentTimeMillis() - frameAt < 3000 ? frame : null; // keep the last real frame: no flashing
	}

	/** True while the extra (selfie) world pass is running: no first-person hands, no phone picking. */
	public static boolean capturing() {
		return capturing;
	}

	public static boolean working() {
		return !broken;
	}

	/** GameRenderer.extract HEAD: run the selfie pass first, if one is due. */
	public static void beforeExtract(GameRenderer renderer, DeltaTracker delta, boolean flag) {
		if (pending && System.nanoTime() - pendingSince > 1_500_000_000L) pending = false; // a lost readback never blocks it
		if (capturing || broken || pending) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || System.currentTimeMillis() > wantedUntil) return;
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON) return; // already showing yourself
		long now = System.nanoTime();
		if (now - lastCapture < INTERVAL_NS) return;
		lastCapture = now;

		CameraType before = mc.options.getCameraType();
		capturing = true;
		boolean ok = false;
		try {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			renderer.mainCamera().update(delta);
			renderer.extract(delta, flag);
			var target = renderer.mainRenderTarget();
			RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
				target.getColorTexture(), new Vector4f(0, 0, 0, 1), target.getDepthTexture(), 1.0);
			renderer.renderLevel(delta); // read back in onHandPass, before hands would be drawn
			ok = true;
		} catch (Throwable t) {
			if (++failures >= 3) {
				broken = true;
				System.err.println("[Mars Phone] selfie camera turned off: " + t);
			}
		} finally {
			capturing = false;
			mc.options.setCameraType(before);
			try {
				renderer.mainCamera().update(delta); // back to your eyes before the real frame is built
			} catch (Throwable ignored) {
			}
		}
		if (ok) failures = 0;
	}

	/** Called at the hand pass of the selfie world render: the target holds just the world (and you). */
	public static void onHandPass(Minecraft mc) {
		if (pending) return;
		pending = true;
		pendingSince = System.nanoTime();
		int w = outW, h = outH;
		try {
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
				try {
					frame = sample(img, w, h);
					frameAt = System.currentTimeMillis();
				} catch (Throwable ignored) {
				} finally {
					img.close();
					pending = false;
				}
			});
		} catch (Throwable t) {
			pending = false;
		}
	}

	/** Center crop to the portrait frame (slightly zoomed so your face fills it), box-filtered down. */
	private static BufferedImage sample(NativeImage img, int w, int h) {
		int[] r = WorldFeed.region(img.getWidth(), img.getHeight(), (float) w / h, 1.15f);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		int[] row = new int[w];
		float sx = (float) r[2] / w, sy = (float) r[3] / h;
		int step = Math.max(1, (int) (sx / 2)); // a few samples per output pixel: no shimmer
		for (int y = 0; y < h; y++) {
			int y0 = r[1] + (int) (y * sy);
			for (int x = 0; x < w; x++) {
				int x0 = r[0] + (int) (x * sx);
				int rr = 0, gg = 0, bb = 0, n = 0;
				for (int dy = 0; dy < sy; dy += step) {
					for (int dx = 0; dx < sx; dx += step) {
						int c = img.getPixel(Math.min(img.getWidth() - 1, x0 + dx), Math.min(img.getHeight() - 1, y0 + dy));
						rr += (c >> 16) & 0xFF; // ARGB, same as the camera feed
						gg += (c >> 8) & 0xFF;
						bb += c & 0xFF;
						n++;
					}
				}
				row[x] = n == 0 ? 0 : ((rr / n) << 16) | ((gg / n) << 8) | (bb / n);
			}
			out.setRGB(0, y, w, 1, row, 0, w);
		}
		return out;
	}
}
