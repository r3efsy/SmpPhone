package dev.marsphone.gif;

import com.mojang.blaze3d.platform.NativeImage;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.render.Textures;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Downloads, decodes and uploads animated GIFs, keyed by URL. get() never blocks: it returns null
 * while loading (the UI shows a shimmer) and the animation once it's ready.
 * Least recently used GIFs are freed when more than MAX_LOADED are in memory.
 */
public final class GifCache {
	private static final int MAX_BYTES = 8 * 1024 * 1024;
	private static final int MAX_SIDE = 160;
	private static final int MAX_FRAMES = 90;
	private static final int MAX_LOADED = 48;

	/** Well-known GIF hosts. Others only if "Allow GIFs from any site" is on. */
	private static final String[] HOSTS = {"klipy.com", "klipy.co", "giphy.com", "tenor.com", "tenor.co", "imgur.com",
		"discordapp.net", "discordapp.com", "gifer.com", "redd.it", "gfycat.com"};

	public static final class Anim {
		public final Identifier[] frames;
		public final int[] delays;
		public final int width, height;
		private final int total;

		Anim(Identifier[] frames, int[] delays, int width, int height) {
			this.frames = frames;
			this.delays = delays;
			this.width = width;
			this.height = height;
			int t = 0;
			for (int d : delays) t += d;
			this.total = Math.max(1, t);
		}

		/** The frame to show right now. */
		public Identifier frame() {
			if (frames.length == 1) return frames[0];
			long t = System.currentTimeMillis() % total;
			for (int i = 0; i < frames.length; i++) {
				t -= delays[i];
				if (t < 0) return frames[i];
			}
			return frames[frames.length - 1];
		}

		void release() {
			for (Identifier f : frames) Textures.release(f);
		}
	}

	private static final class Entry {
		Anim anim;
		boolean failed;
	}

	private static final LinkedHashMap<String, Entry> CACHE = new LinkedHashMap<>(64, 0.75f, true);

	private GifCache() {}

	/** True for an https URL the user may send (any https; receiving is checked against the host list). */
	public static boolean isSendableUrl(String url) {
		if (url == null || url.length() > 600 || url.contains(" ")) return false;
		try {
			URI u = URI.create(url);
			return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null;
		} catch (Exception e) {
			return false;
		}
	}

	/** Whether we'll download from this URL (protects players from being pinged by arbitrary servers). */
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
		e = new Entry();
		CACHE.put(url, e);
		if (!allowedToLoad(url)) {
			e.failed = true;
			return null;
		}
		Entry entry = e;
		Http.POOL.execute(() -> {
			try {
				byte[] bytes = Http.get(url, MAX_BYTES);
				GifDecoder.Result r = GifDecoder.decode(bytes, MAX_SIDE, MAX_FRAMES);
				Minecraft.getInstance().execute(() -> entry.anim = upload(url, r));
			} catch (Throwable t) {
				MarsPhoneClient.LOG.debug("GIF failed {}: {}", url, t.toString());
				entry.failed = true;
			}
		});
		evict();
		return null;
	}

	private static Anim upload(String url, GifDecoder.Result r) {
		Identifier[] ids = new Identifier[r.frames.size()];
		int[] delays = new int[ids.length];
		for (int i = 0; i < ids.length; i++) {
			int[] px = r.frames.get(i);
			NativeImage img = new NativeImage(r.width, r.height, false);
			for (int y = 0; y < r.height; y++) {
				for (int x = 0; x < r.width; x++) img.setPixel(x, y, px[y * r.width + x]);
			}
			ids[i] = Textures.upload("gif/" + Integer.toHexString(url.hashCode()) + "_" + i, img);
			delays[i] = r.delaysMs.get(i);
		}
		return new Anim(ids, delays, r.width, r.height);
	}

	private static void evict() {
		Iterator<Map.Entry<String, Entry>> it = CACHE.entrySet().iterator();
		while (CACHE.size() > MAX_LOADED && it.hasNext()) {
			Entry e = it.next().getValue();
			if (e.anim == null && !e.failed) continue; // still loading
			if (e.anim != null) e.anim.release();
			it.remove();
		}
	}

	public static void clear() {
		for (Entry e : CACHE.values()) if (e.anim != null) e.anim.release();
		CACHE.clear();
	}
}
