package dev.marsphone.gif;

import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;
import net.minecraft.client.Minecraft;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Downloads and decodes animated GIFs (keyed by URL) into frames the phone screen draws.
 * get() never blocks: null while loading. Least recently used GIFs are dropped beyond MAX_LOADED.
 */
public final class GifCache {
	private static final int MAX_BYTES = 8 * 1024 * 1024, MAX_SIDE = 220, MAX_FRAMES = 90, MAX_LOADED = 40;
	private static final String[] HOSTS = {"klipy.com", "klipy.co", "giphy.com", "tenor.com", "tenor.co", "imgur.com",
		"discordapp.net", "discordapp.com", "gifer.com", "redd.it"};

	public static final class Anim {
		public final BufferedImage[] frames;
		public final int[] delays;
		private final int total;

		Anim(BufferedImage[] frames, int[] delays) {
			this.frames = frames;
			this.delays = delays;
			int t = 0;
			for (int d : delays) t += d;
			total = Math.max(1, t);
		}

		public BufferedImage frame() {
			if (frames.length == 1) return frames[0];
			long t = System.currentTimeMillis() % total;
			for (int i = 0; i < frames.length; i++) {
				t -= delays[i];
				if (t < 0) return frames[i];
			}
			return frames[frames.length - 1];
		}

		public int width() {
			return frames[0].getWidth();
		}

		public int height() {
			return frames[0].getHeight();
		}
	}

	private static final class Entry {
		volatile Anim anim;
		volatile boolean failed;
	}

	private static final LinkedHashMap<String, Entry> CACHE = new LinkedHashMap<>(64, 0.75f, true);

	private GifCache() {}

	public static boolean isSendableUrl(String url) {
		if (url == null || url.length() > 600 || url.contains(" ")) return false;
		try {
			URI u = URI.create(url);
			return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null;
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean allowedToLoad(String url) {
		if (!isSendableUrl(url)) return false;
		if (MarsConfig.get().anyGifHost) return true;
		String host = URI.create(url).getHost().toLowerCase(Locale.ROOT);
		for (String h : HOSTS) if (host.equals(h) || host.endsWith("." + h)) return true;
		return false;
	}

	public static boolean failed(String url) {
		Entry e = CACHE.get(url);
		return e != null && e.failed;
	}

	public static Anim get(String url) {
		if (url == null) return null;
		Entry e = CACHE.get(url);
		if (e != null) return e.anim;
		Entry entry = new Entry();
		CACHE.put(url, entry);
		if (!allowedToLoad(url)) {
			entry.failed = true;
			return null;
		}
		Http.POOL.execute(() -> {
			try {
				byte[] bytes = Http.get(url, MAX_BYTES);
				GifDecoder.Result r = GifDecoder.decode(bytes, MAX_SIDE, MAX_FRAMES);
				BufferedImage[] frames = new BufferedImage[r.frames.size()];
				int[] delays = new int[frames.length];
				for (int i = 0; i < frames.length; i++) {
					BufferedImage img = new BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_ARGB);
					img.setRGB(0, 0, r.width, r.height, r.frames.get(i), 0, r.width);
					frames[i] = img;
					delays[i] = r.delaysMs.get(i);
				}
				entry.anim = new Anim(frames, delays);
			} catch (Throwable t) {
				MarsPhoneClient.LOG.debug("GIF failed {}: {}", url, t.toString());
				entry.failed = true;
			}
		});
		Minecraft.getInstance().execute(GifCache::evict);
		return null;
	}

	private static void evict() {
		Iterator<Map.Entry<String, Entry>> it = CACHE.entrySet().iterator();
		while (CACHE.size() > MAX_LOADED && it.hasNext()) {
			Entry e = it.next().getValue();
			if (e.anim == null && !e.failed) continue;
			it.remove();
		}
	}

	public static void clear() {
		CACHE.clear();
	}
}
