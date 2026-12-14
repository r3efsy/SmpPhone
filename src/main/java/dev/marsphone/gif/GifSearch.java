package dev.marsphone.gif;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.marsphone.config.MarsConfig;
import net.minecraft.client.Minecraft;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * GIF search. Tenor's public API was shut down on June 30, 2026, so this supports:
 *   - KLIPY (free key from klipy.com/developers): https://api.klipy.com/api/v1/{key}/gifs/search
 *   - GIPHY (key from developers.giphy.com):       https://api.giphy.com/v1/gifs/search
 * Keys are set in the phone's Settings app. Without a key you can still paste any GIF link.
 */
public final class GifSearch {
	/** preview: small GIF for the picker grid; url: the GIF that gets sent. */
	public record Result(String preview, String url) {}

	private GifSearch() {}

	public static boolean available() {
		MarsConfig c = MarsConfig.get();
		return !c.klipyKey.isBlank() || !c.giphyKey.isBlank();
	}

	public static String provider() {
		MarsConfig c = MarsConfig.get();
		if (!c.klipyKey.isBlank()) return "KLIPY";
		if (!c.giphyKey.isBlank()) return "GIPHY";
		return "none";
	}

	/** Searches (or loads trending for a blank query). The callback runs on the game thread. */
	public static void search(String query, Consumer<List<Result>> done, Consumer<String> error) {
		MarsConfig c = MarsConfig.get();
		String q = URLEncoder.encode(query == null ? "" : query.strip(), StandardCharsets.UTF_8);
		boolean trending = q.isEmpty();
		String url;
		boolean klipy = !c.klipyKey.isBlank();
		if (klipy) {
			String key = URLEncoder.encode(c.klipyKey.strip(), StandardCharsets.UTF_8);
			url = "https://api.klipy.com/api/v1/" + key + "/gifs/" + (trending ? "trending?" : "search?q=" + q + "&")
				+ "per_page=24&customer_id=" + c.customerId;
		} else if (!c.giphyKey.isBlank()) {
			String key = URLEncoder.encode(c.giphyKey.strip(), StandardCharsets.UTF_8);
			url = "https://api.giphy.com/v1/gifs/" + (trending ? "trending?" : "search?q=" + q + "&")
				+ "api_key=" + key + "&limit=24&rating=pg-13";
		} else {
			error.accept("Add a KLIPY or GIPHY key in Settings");
			return;
		}
		Http.POOL.execute(() -> {
			try {
				byte[] body = Http.get(url, 4 * 1024 * 1024);
				JsonElement json = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
				List<Result> results = klipy ? parseKlipy(json) : parseGiphy(json);
				Minecraft.getInstance().execute(() -> done.accept(results));
			} catch (Throwable t) {
				Minecraft.getInstance().execute(() -> error.accept("Search failed: " + t.getMessage()));
			}
		});
	}

	/** KLIPY: { data: { data: [ { file: { sm|md|hd|xs: { gif: { url } } } } ] } } */
	private static List<Result> parseKlipy(JsonElement json) {
		List<Result> out = new ArrayList<>();
		JsonArray items = null;
		JsonElement d = obj(json, "data");
		if (d != null && d.isJsonObject()) {
			JsonElement inner = obj(d, "data");
			if (inner != null && inner.isJsonArray()) items = inner.getAsJsonArray();
		} else if (d != null && d.isJsonArray()) {
			items = d.getAsJsonArray();
		}
		if (items == null) return out;
		for (JsonElement item : items) {
			JsonElement file = obj(item, "file");
			String preview = sized(file, "xs", "sm", "md");
			String full = sized(file, "md", "sm", "hd");
			if (preview == null) preview = anyGif(item);
			if (full == null) full = preview;
			if (preview != null) out.add(new Result(preview, full));
		}
		return out;
	}

	private static String sized(JsonElement file, String... sizes) {
		if (file == null) return null;
		for (String s : sizes) {
			JsonElement url = obj(obj(obj(file, s), "gif"), "url");
			if (url != null && url.isJsonPrimitive()) return url.getAsString();
		}
		return null;
	}

	/** GIPHY: { data: [ { images: { fixed_width_small: { url }, fixed_width: { url } } } ] } */
	private static List<Result> parseGiphy(JsonElement json) {
		List<Result> out = new ArrayList<>();
		JsonElement d = obj(json, "data");
		if (d == null || !d.isJsonArray()) return out;
		for (JsonElement item : d.getAsJsonArray()) {
			JsonElement images = obj(item, "images");
			String preview = str(obj(obj(images, "fixed_width_small"), "url"));
			String full = str(obj(obj(images, "fixed_width"), "url"));
			if (preview == null) preview = full;
			if (full == null) full = preview;
			if (preview != null) out.add(new Result(preview, full));
		}
		return out;
	}

	private static JsonElement obj(JsonElement e, String key) {
		if (e == null || !e.isJsonObject()) return null;
		JsonObject o = e.getAsJsonObject();
		return o.has(key) ? o.get(key) : null;
	}

	private static String str(JsonElement e) {
		return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
	}

	/** Fallback for unexpected layouts: the first string anywhere in the item that looks like a .gif URL. */
	private static String anyGif(JsonElement e) {
		if (e == null) return null;
		if (e.isJsonPrimitive()) {
			String s = e.getAsString();
			return s.startsWith("https://") && s.contains(".gif") ? s : null;
		}
		if (e.isJsonArray()) {
			for (JsonElement c : e.getAsJsonArray()) {
				String s = anyGif(c);
				if (s != null) return s;
			}
		} else if (e.isJsonObject()) {
			for (var en : e.getAsJsonObject().entrySet()) {
				String s = anyGif(en.getValue());
				if (s != null) return s;
			}
		}
		return null;
	}
}
