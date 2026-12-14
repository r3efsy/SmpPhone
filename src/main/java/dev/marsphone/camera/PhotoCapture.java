package dev.marsphone.camera;

import com.mojang.blaze3d.platform.NativeImage;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.render.WorldFeed;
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
 * Full-resolution photos. The shutter sets a request; at the start of the next first-person hand pass
 * (world drawn, hand/phone/HUD not yet) the main render target is read back at its real pixel size,
 * cropped to what the viewfinder shows (aspect + digital zoom, never scaled up) and written as PNG to
 * .minecraft/screenshots/marsphone/ on a background thread. Nothing is hidden or toggled, so the game
 * never flickers. The selfie camera captures the F5 front view the same way.
 */
public final class PhotoCapture {
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Mars Phone photo writer");
		t.setDaemon(true);
		return t;
	});
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

	private static boolean requested;
	private static float aspect = 0.75f, zoom = 1f;
	private static long flashAt;

	private PhotoCapture() {}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots").resolve("marsphone");
	}

	public static void request(float viewAspect, float viewZoom) {
		requested = true;
		aspect = viewAspect;
		zoom = viewZoom;
		flashAt = System.currentTimeMillis();
	}

	/** White flash after the shutter, 0..1. */
	public static float flash() {
		long age = System.currentTimeMillis() - flashAt;
		return age > 250 ? 0 : 1 - age / 250f;
	}

	public static void onHandPass(Minecraft mc) {
		if (!requested) return;
		requested = false;
		float a = aspect, z = zoom;
		String biome = PhotoStore.currentBiome();
		try {
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), full -> {
				int[] r = WorldFeed.region(full.getWidth(), full.getHeight(), a, z);
				NativeImage crop = new NativeImage(r[2], r[3], false);
				full.copyRect(crop, r[0], r[1], 0, 0, r[2], r[3], false, false);
				full.close();
				IO.execute(() -> save(crop, biome));
			});
		} catch (Throwable t) {
			MarsPhoneClient.LOG.error("Photo capture failed", t);
		}
	}

	private static void save(NativeImage img, String biome) {
		try {
			Path dir = folder();
			Files.createDirectories(dir);
			String base = "MarsPhone_" + LocalDateTime.now().format(NAME);
			Path file = dir.resolve(base + ".png");
			for (int i = 1; Files.exists(file); i++) file = dir.resolve(base + "_" + i + ".png");
			img.writeToFile(file);
			int w = img.getWidth(), h = img.getHeight();
			Path saved = file;
			Minecraft.getInstance().execute(() -> {
				PhotoStore.added(saved, biome, w, h);
				Notifications.toast("Saved " + w + " × " + h);
			});
		} catch (Throwable t) {
			MarsPhoneClient.LOG.error("Couldn't save photo", t);
			Minecraft.getInstance().execute(() -> Notifications.toast("Couldn't save photo"));
		} finally {
			img.close();
		}
	}
}
