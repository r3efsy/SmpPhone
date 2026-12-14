package dev.marsphone.camera;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * The photo library: PNGs in screenshots/marsphone (newest first), small thumbnails for grids and a
 * screen-sized preview of the open photo, decoded on a background thread. Where and when each photo was
 * taken (biome) is kept in config/marsphone/photos.json for the viewer header.
 */
public final class PhotoStore {
	private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Mars Phone photo loader");
		t.setDaemon(true);
		return t;
	});
	private static final Gson GSON = new Gson();

	public static final class Meta {
		public String biome = "";
		public int w, h;
	}

	public static final class Photo {
		public final Path path;
		public final long time;
		public BufferedImage thumb, preview;
		boolean thumbLoading, previewLoading;

		Photo(Path path, long time) {
			this.path = path;
			this.time = time;
		}

		public Meta meta() {
			return META.getOrDefault(path.getFileName().toString(), new Meta());
		}
	}

	private static final List<Photo> PHOTOS = new ArrayList<>();
	private static Map<String, Meta> META = new HashMap<>();
	private static boolean scanned;

	private PhotoStore() {}

	public static List<Photo> photos() {
		if (!scanned) rescan();
		return PHOTOS;
	}

	public static Photo latest() {
		List<Photo> p = photos();
		return p.isEmpty() ? null : p.get(0);
	}

	public static void rescan() {
		scanned = true;
		PHOTOS.clear();
		try {
			Path m = MarsConfig.dir().resolve("photos.json");
			if (Files.exists(m)) {
				Map<String, Meta> loaded = GSON.fromJson(Files.readString(m), new TypeToken<Map<String, Meta>>() {}.getType());
				if (loaded != null) META = loaded;
			}
		} catch (Exception ignored) {
		}
		Path dir = PhotoCapture.folder();
		if (!Files.isDirectory(dir)) return;
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(p -> p.toString().toLowerCase().endsWith(".png")).forEach(p -> {
				long t = 0;
				try {
					t = Files.getLastModifiedTime(p).toMillis();
				} catch (Exception ignored) {
				}
				PHOTOS.add(new Photo(p, t));
			});
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't list photos", e);
		}
		PHOTOS.sort(Comparator.comparingLong((Photo p) -> p.time).reversed());
		while (PHOTOS.size() > 300) PHOTOS.remove(PHOTOS.size() - 1);
	}

	public static void added(Path file, String biome, int w, int h) {
		if (!scanned) rescan();
		else PHOTOS.add(0, new Photo(file, System.currentTimeMillis()));
		Meta meta = new Meta();
		meta.biome = biome;
		meta.w = w;
		meta.h = h;
		META.put(file.getFileName().toString(), meta);
		saveMeta();
	}

	private static void saveMeta() {
		try {
			Files.createDirectories(MarsConfig.dir());
			Files.writeString(MarsConfig.dir().resolve("photos.json"), GSON.toJson(META));
		} catch (Exception ignored) {
		}
	}

	public static void delete(Photo p) {
		try {
			Files.deleteIfExists(p.path);
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't delete {}", p.path, e);
		}
		PHOTOS.remove(p);
		META.remove(p.path.getFileName().toString());
		saveMeta();
	}

	/** Small square-ish thumbnail (max 220 px), loading in the background. */
	public static BufferedImage thumb(Photo p) {
		if (p.thumb == null && !p.thumbLoading) {
			p.thumbLoading = true;
			LOADER.execute(() -> {
				BufferedImage t = load(p.path, 220);
				Minecraft.getInstance().execute(() -> p.thumb = t);
			});
		}
		return p.thumb;
	}

	/** Screen-sized version (max 900 px) for the viewer. */
	public static BufferedImage preview(Photo p) {
		if (p.preview == null && !p.previewLoading) {
			p.previewLoading = true;
			LOADER.execute(() -> {
				BufferedImage t = load(p.path, 900);
				Minecraft.getInstance().execute(() -> p.preview = t);
			});
		}
		return p.preview != null ? p.preview : p.thumb;
	}

	public static void dropPreviews() {
		for (Photo p : PHOTOS) {
			p.preview = null;
			p.previewLoading = false;
		}
	}

	public static BufferedImage load(Path path, int max) {
		try {
			BufferedImage raw = ImageIO.read(path.toFile());
			if (raw == null) return null;
			return scale(raw, max);
		} catch (Exception e) {
			return null;
		}
	}

	public static BufferedImage scale(BufferedImage raw, int max) {
		float s = Math.min(1f, (float) max / Math.max(raw.getWidth(), raw.getHeight()));
		int w = Math.max(1, Math.round(raw.getWidth() * s)), h = Math.max(1, Math.round(raw.getHeight() * s));
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(raw, 0, 0, w, h, null);
		g.dispose();
		return out;
	}

	/** "Plains", "Dark Forest", ... where the player is now. */
	public static String currentBiome() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return "";
		try {
			String id = mc.level.getBiome(mc.player.blockPosition()).getRegisteredName();
			return pretty(id);
		} catch (Throwable t) {
			return "";
		}
	}

	public static String pretty(String id) {
		if (id == null) return "";
		String s = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		StringBuilder out = new StringBuilder();
		for (String part : s.split("[_/]")) {
			if (part.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return out.toString();
	}
}
