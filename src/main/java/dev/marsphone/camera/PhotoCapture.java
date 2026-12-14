package dev.marsphone.camera;

import com.mojang.blaze3d.platform.NativeImage;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.ui.Notifications;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Takes photos at the game's real render resolution.
 *
 * How: the shutter hides the HUD, hand and phone UI (like F1), waits until at least two frames have
 * been drawn without them, then reads the game's main render target with Minecraft's own
 * Screenshot.takeScreenshot, which gives a NativeImage at the framebuffer's full pixel size
 * (e.g. 2560x1440 on a 1440p window). Optionally it's center-cropped (portrait 3:4 or square) at full
 * resolution, never scaled down. The PNG is written on a background thread into
 * .minecraft/screenshots/marsphone/.
 */
public final class PhotoCapture {
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Mars Phone photo writer");
		t.setDaemon(true);
		return t;
	});
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

	private enum Stage { IDLE, HIDING, CAPTURING }

	private static Stage stage = Stage.IDLE;
	private static boolean hideGuiBefore;
	private static int framesHidden;
	private static int ticksHidden;
	private static long flashAt;
	public static String lastError;

	private PhotoCapture() {}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots").resolve("marsphone");
	}

	/** Shutter pressed. */
	public static void request() {
		if (stage != Stage.IDLE) return;
		Minecraft mc = Minecraft.getInstance();
		// 26.2: the F1 "hide HUD" state lives in Gui.hud; hiding it also hides the first-person hand
		hideGuiBefore = mc.gui.hud.isHidden();
		if (!hideGuiBefore) mc.gui.hud.toggle();
		stage = Stage.HIDING;
		framesHidden = 0;
		ticksHidden = 0;
	}

	/** True while the phone UI must draw nothing (so it isn't in the picture). */
	public static boolean hidingUi() {
		return stage != Stage.IDLE;
	}

	/** Called by the phone screen each frame it would have drawn, so we know clean frames exist. */
	public static void onFrame() {
		if (stage == Stage.HIDING) framesHidden++;
	}

	/** White flash after a photo: 0..1. */
	public static float flash() {
		long age = System.currentTimeMillis() - flashAt;
		return age > 260 ? 0f : 1f - age / 260f;
	}

	public static void tick(Minecraft mc) {
		if (stage != Stage.HIDING) return;
		ticksHidden++;
		// two clean frames are enough; at very low FPS (or if the screen isn't redrawn) wait at most 6 ticks
		if (framesHidden < 2 && ticksHidden < 6) return;
		stage = Stage.CAPTURING;
		try {
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
				// callback may run later: restore the UI right away on the game thread
				mc.execute(PhotoCapture::finish);
				IO.execute(() -> save(image));
			});
		} catch (Throwable t) {
			MarsPhoneClient.LOG.error("Photo capture failed", t);
			lastError = "Capture failed";
			finish();
		}
	}

	private static void finish() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.hud.isHidden() != hideGuiBefore) mc.gui.hud.toggle();
		stage = Stage.IDLE;
		flashAt = System.currentTimeMillis();
	}

	private static void save(NativeImage full) {
		NativeImage out = full;
		try {
			out = crop(full, MarsConfig.get().photoCrop);
			Path dir = folder();
			Files.createDirectories(dir);
			String base = "MarsPhone_" + LocalDateTime.now().format(NAME);
			Path file = dir.resolve(base + ".png");
			for (int i = 1; Files.exists(file); i++) file = dir.resolve(base + "_" + i + ".png");
			out.writeToFile(file);
			int w = out.getWidth(), h = out.getHeight();
			Path saved = file;
			Minecraft.getInstance().execute(() -> {
				PhotoStore.added(saved);
				Notifications.toast("Photo saved " + w + "x" + h);
			});
		} catch (Throwable t) {
			MarsPhoneClient.LOG.error("Couldn't save photo", t);
			Minecraft.getInstance().execute(() -> Notifications.toast("Couldn't save photo"));
		} finally {
			if (out != full) out.close();
			full.close();
		}
	}

	/** Center crop at full resolution (no scaling). */
	private static NativeImage crop(NativeImage src, String mode) {
		int w = src.getWidth(), h = src.getHeight();
		int cw = w, ch = h;
		if ("portrait".equals(mode)) {
			cw = Math.min(w, h * 3 / 4);
		} else if ("square".equals(mode)) {
			cw = ch = Math.min(w, h);
		} else {
			return src;
		}
		int x0 = (w - cw) / 2, y0 = (h - ch) / 2;
		NativeImage out = new NativeImage(cw, ch, false);
		for (int y = 0; y < ch; y++) {
			for (int x = 0; x < cw; x++) out.setPixel(x, y, src.getPixel(x0 + x, y0 + y));
		}
		return out;
	}
}
