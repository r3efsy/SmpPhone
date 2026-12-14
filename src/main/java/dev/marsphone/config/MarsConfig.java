package dev.marsphone.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.marsphone.MarsPhoneClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Settings saved in config/marsphone/config.json. Editable from the Settings app. */
public final class MarsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static MarsConfig instance = new MarsConfig();

	/** Photo framing: "full" = whole game window, "portrait" = 3:4 center crop, "square" = 1:1 center crop. */
	public String photoCrop = "full";
	/** Optional GIF search keys. Paste-a-link works without any key. */
	public String klipyKey = "";
	public String giphyKey = "";
	/** By default GIFs are only downloaded from well-known GIF hosts. */
	public boolean anyGifHost = false;
	/** Minimum gap between hidden /msg commands, so servers' spam filters never kick you. */
	public int sendIntervalMs = 1100;
	/** Mars Phone relay (cross-server messages, calls and voice). Empty = same-server /msg only. */
	public String relayAddress = "78.154.103.51:12361";
	/** Phone text in Minecraft's own font (like the phone in the videos); off = smooth Inter font. */
	public boolean minecraftFont = true;
	/** Show the in-game banner when a message arrives. */
	public boolean banners = true;
	/** Random ID used as the GIF providers' anonymous "customer id". */
	public String customerId = UUID.randomUUID().toString();

	public static MarsConfig get() {
		return instance;
	}

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("marsphone");
	}

	public static void load() {
		Path file = dir().resolve("config.json");
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				MarsConfig c = GSON.fromJson(r, MarsConfig.class);
				if (c != null) instance = c;
			} catch (Exception e) {
				MarsPhoneClient.LOG.warn("Couldn't read Mars Phone config, using defaults", e);
			}
		}
		if (instance.customerId == null || instance.customerId.isBlank()) instance.customerId = UUID.randomUUID().toString();
		instance.sendIntervalMs = Math.max(600, instance.sendIntervalMs);
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(dir());
			try (Writer w = Files.newBufferedWriter(dir().resolve("config.json"), StandardCharsets.UTF_8)) {
				GSON.toJson(instance, w);
			}
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't save Mars Phone config", e);
		}
	}
}
