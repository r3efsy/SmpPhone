package dev.marsphone.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.gif.Http;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Real player skins for avatars, as CPU images for the phone screen.
 *
 * Lookup order: the skin URL in the player's game profile ("textures" property, which the server sends
 * for everyone in the tab list) -> Mojang's session server by UUID -> the default Steve/Alex skin that
 * Minecraft itself picks for that UUID (shown while the real skin downloads). Downloaded skins are cached
 * in config/marsphone/skins/.
 */
public final class Skins {
	private static final Map<UUID, BufferedImage> SKINS = new HashMap<>();
	private static final Map<UUID, BufferedImage> HEADS = new HashMap<>();
	private static final Map<UUID, Boolean> LOADING = new HashMap<>();

	private Skins() {}

	/** 16x16 face with hat layer (each skin pixel 2x2) — draw with nearest-neighbour scaling. */
	public static BufferedImage head(UUID id, String name) {
		if (id == null) return defaultHead(null);
		BufferedImage h = HEADS.get(id);
		if (h != null) return h;
		BufferedImage skin = skin(id);
		if (skin == null) return defaultHead(id);
		h = compose(skin, 8, 8, 40, 8, 8, 8);
		HEADS.put(id, h);
		return h;
	}

	/** Full 64x64 skin, or the default skin while loading. */
	public static BufferedImage skin(UUID id) {
		BufferedImage s = SKINS.get(id);
		if (s != null) return s;
		if (!LOADING.containsKey(id)) {
			LOADING.put(id, true);
			startLoad(id);
		}
		return defaultSkin(id);
	}

	private static final Map<UUID, BufferedImage> DEFAULT_HEADS = new HashMap<>();

	private static BufferedImage defaultHead(UUID id) {
		UUID key = id == null ? new UUID(0, 0) : id;
		return DEFAULT_HEADS.computeIfAbsent(key, k -> {
			BufferedImage s = defaultSkin(id);
			return s == null ? null : compose(s, 8, 8, 40, 8, 8, 8);
		});
	}

	private static final Map<Identifier, BufferedImage> DEFAULT_SKINS = new HashMap<>();

	public static BufferedImage defaultSkin(UUID id) {
		Identifier tex = id == null ? DefaultPlayerSkin.getDefaultTexture() : DefaultPlayerSkin.get(id).body().texturePath();
		return DEFAULT_SKINS.computeIfAbsent(tex, t -> {
			try (InputStream in = Minecraft.getInstance().getResourceManager().open(t)) {
				return argb(ImageIO.read(in));
			} catch (Exception e) {
				return null;
			}
		});
	}

	/** Base layer region + overlay region composited, scaled 2x. */
	public static BufferedImage compose(BufferedImage skin, int bx, int by, int ox, int oy, int w, int h) {
		BufferedImage out = new BufferedImage(w * 2, h * 2, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = skin.getRGB(bx + x, by + y) | 0xFF000000;
				if (oy + y < skin.getHeight()) {
					int o = skin.getRGB(ox + x, oy + y);
					if ((o >>> 24) > 128) c = o | 0xFF000000;
				}
				for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) out.setRGB(x * 2 + dx, y * 2 + dy, c);
			}
		}
		return out;
	}

	private static BufferedImage argb(BufferedImage raw) {
		if (raw == null) return null;
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		// legacy 64x32 skins: copy the top half
		img.getGraphics().drawImage(raw, 0, 0, 64, raw.getHeight() == 32 ? 32 : 64, null);
		return img;
	}

	private static void startLoad(UUID id) {
		String profileTextures = null;
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn != null) {
			PlayerInfo info = conn.getPlayerInfo(id);
			if (info != null) profileTextures = texturesProperty(info.getProfile());
		}
		String fromProfile = profileTextures;
		Http.POOL.execute(() -> {
			try {
				Path cache = MarsConfig.dir().resolve("skins").resolve(id + ".png");
				BufferedImage img = null;
				String url = fromProfile == null ? null : skinUrl(fromProfile);
				if (url == null) {
					// not in the tab list: ask Mojang's session server for the profile
					byte[] body = Http.get("https://sessionserver.mojang.com/session/minecraft/profile/" + id.toString().replace("-", ""), 64 * 1024);
					JsonObject o = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
					for (var p : o.getAsJsonArray("properties")) {
						JsonObject po = p.getAsJsonObject();
						if ("textures".equals(po.get("name").getAsString())) url = skinUrl(po.get("value").getAsString());
					}
				}
				if (url != null) {
					byte[] png = Http.get(url.replace("http://", "https://"), 512 * 1024);
					img = argb(ImageIO.read(new ByteArrayInputStream(png)));
					if (img != null) {
						Files.createDirectories(cache.getParent());
						Files.write(cache, png);
					}
				} else if (Files.exists(cache)) {
					img = argb(ImageIO.read(cache.toFile()));
				}
				BufferedImage result = img;
				if (result != null) Minecraft.getInstance().execute(() -> {
					SKINS.put(id, result);
					HEADS.remove(id);
				});
			} catch (Throwable t) {
				// offline or unknown player: try the disk cache, otherwise keep the default skin
				try {
					Path cache = MarsConfig.dir().resolve("skins").resolve(id + ".png");
					if (Files.exists(cache)) {
						BufferedImage img = argb(ImageIO.read(cache.toFile()));
						Minecraft.getInstance().execute(() -> SKINS.put(id, img));
					}
				} catch (Throwable ignored) {
				}
			}
		});
	}

	private static String texturesProperty(GameProfile profile) {
		try {
			Collection<Property> props = profile.properties().get("textures");
			for (Property p : props) return p.value();
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static String skinUrl(String base64) {
		try {
			String json = new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			return o.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
		} catch (Exception e) {
			return null;
		}
	}
}
