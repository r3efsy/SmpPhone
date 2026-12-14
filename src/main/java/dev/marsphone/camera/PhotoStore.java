package dev.marsphone.camera;

import com.mojang.blaze3d.platform.NativeImage;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.render.Textures;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * The photo library: every PNG in screenshots/marsphone, newest first.
 * Thumbnails (max 192 px) are decoded on a background thread and uploaded lazily as they scroll into view.
 * The photo you open is loaded at its full resolution, one at a time.
 */
public final class PhotoStore {
	private static final int THUMB = 192;
	private static final int MAX_THUMBS = 150;
	private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Mars Phone photo loader");
		t.setDaemon(true);
		return t;
	});

	public static final class Photo {
		public final Path path;
		public final long time;
		public Identifier thumb;
		public int thumbW, thumbH;
		/** Size of the original file in pixels, known once the thumbnail is loaded. */
		public int width, height;
		boolean loading;
		boolean failed;

		Photo(Path path, long time) {
			this.path = path;
			this.time = time;
		}
	}

	private static final List<Photo> PHOTOS = new ArrayList<>();
	private static boolean scanned;

	// the photo being viewed at full resolution
	private static Photo fullOf;
	private static Identifier fullTex;
	private static int fullW, fullH;
	private static boolean fullLoading;

	private PhotoStore() {}

	public static List<Photo> photos() {
		if (!scanned) rescan();
		return PHOTOS;
	}

	public static void rescan() {
		scanned = true;
		for (Photo p : PHOTOS) Textures.release(p.thumb);
		PHOTOS.clear();
		Path dir = PhotoCapture.folder();
		if (!Files.isDirectory(dir)) return;
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png")).forEach(p -> {
				long t;
				try {
					t = Files.getLastModifiedTime(p).toMillis();
				} catch (Exception e) {
					t = 0;
				}
				PHOTOS.add(new Photo(p, t));
			});
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't list photos", e);
		}
		PHOTOS.sort(Comparator.comparingLong((Photo p) -> p.time).reversed());
		while (PHOTOS.size() > MAX_THUMBS) PHOTOS.remove(PHOTOS.size() - 1);
	}

	/** A new photo was just saved. */
	public static void added(Path file) {
		if (!scanned) rescan();
		else {
			PHOTOS.add(0, new Photo(file, System.currentTimeMillis()));
			while (PHOTOS.size() > MAX_THUMBS) {
				Photo old = PHOTOS.remove(PHOTOS.size() - 1);
				Textures.release(old.thumb);
			}
		}
	}

	public static Photo latest() {
		List<Photo> list = photos();
		return list.isEmpty() ? null : list.get(0);
	}

	/** Returns the thumbnail texture, starting to load it if needed (null until ready). */
	public static Identifier thumb(Photo p) {
		if (p.thumb != null || p.loading || p.failed) return p.thumb;
		p.loading = true;
		LOADER.execute(() -> {
			try (InputStream in = Files.newInputStream(p.path)) {
				NativeImage full = NativeImage.read(in);
				int w = full.getWidth(), h = full.getHeight();
				NativeImage small = Textures.downscale(full, THUMB);
				if (small != full) full.close();
				Minecraft.getInstance().execute(() -> {
					p.width = w;
					p.height = h;
					p.thumbW = small.getWidth();
					p.thumbH = small.getHeight();
					p.thumb = Textures.upload("thumb/" + p.path.getFileName(), small);
					p.loading = false;
				});
			} catch (Throwable t) {
				p.failed = true;
				p.loading = false;
			}
		});
		return null;
	}

	/** Full resolution texture of the photo, loading it if needed (null until ready). */
	public static Identifier full(Photo p) {
		if (p == fullOf) return fullTex;
		closeFull();
		fullOf = p;
		fullLoading = true;
		LOADER.execute(() -> {
			try (InputStream in = Files.newInputStream(p.path)) {
				NativeImage img = NativeImage.read(in);
				Minecraft.getInstance().execute(() -> {
					if (fullOf != p) {
						img.close();
						return;
					}
					fullW = img.getWidth();
					fullH = img.getHeight();
					p.width = fullW;
					p.height = fullH;
					fullTex = Textures.upload("photo/" + p.path.getFileName(), img);
					fullLoading = false;
				});
			} catch (Throwable t) {
				Minecraft.getInstance().execute(() -> fullLoading = false);
			}
		});
		return null;
	}

	public static int fullW() {
		return fullW;
	}

	public static int fullH() {
		return fullH;
	}

	public static boolean fullLoading() {
		return fullLoading;
	}

	public static void closeFull() {
		Textures.release(fullTex);
		fullTex = null;
		fullOf = null;
		fullLoading = false;
	}

	public static void delete(Photo p) {
		if (p == fullOf) closeFull();
		try {
			Files.deleteIfExists(p.path);
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't delete {}", p.path, e);
		}
		Textures.release(p.thumb);
		PHOTOS.remove(p);
	}
}
