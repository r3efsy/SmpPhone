package dev.smpphone.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.player.RemotePlayer;

import java.util.UUID;

/** Small drawing helpers: rounded boxes, circles, faces and text. Colors are 0xAARRGGBB. */
public final class Ui {
	// iOS-style dark palette
	public static final int BLACK = 0xFF000000;
	public static final int BG = 0xFF000000;
	public static final int CARD = 0xFF1C1C1E;
	public static final int CARD2 = 0xFF2C2C2E;
	public static final int SEP = 0xFF38383A;
	public static final int WHITE = 0xFFFFFFFF;
	public static final int GRAY = 0xFF8E8E93;
	public static final int BLUE = 0xFF0A84FF;
	public static final int GREEN = 0xFF30D158;
	public static final int RED = 0xFFFF453A;
	public static final int ORANGE = 0xFFFF9F0A;
	public static final int YELLOW = 0xFFFFCC00;

	// Light theme (the phone's apps)
	public static final int L_BG = 0xFFF2F2F7;
	public static final int L_CARD = 0xFFFFFFFF;
	public static final int L_TEXT = 0xFF000000;
	public static final int L_SEC = 0xFF8E8E93;
	public static final int L_SEP = 0xFFE5E5EA;
	public static final int L_BUBBLE = 0xFFE9E9EB;
	public static final int L_BLUE = 0xFF007AFF;
	public static final int L_GREEN = 0xFF34C759;
	public static final int L_RED = 0xFFFF3B30;

	/** The game's own title screen panorama, used as the wallpaper. */
	public static final Identifier WALLPAPER = Identifier.withDefaultNamespace("textures/gui/title/background/panorama_0.png");

	private Ui() {}

	public static Font font() {
		return Minecraft.getInstance().font;
	}

	public static void rrect(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
		int w = x2 - x1, h = y2 - y1;
		if (w <= 0 || h <= 0) return;
		r = Math.min(r, Math.min(w / 2, h / 2));
		if (r <= 0) {
			g.fill(x1, y1, x2, y2, color);
			return;
		}
		g.fill(x1, y1 + r, x2, y2 - r, color);
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			g.fill(x1 + inset, y1 + i, x2 - inset, y1 + i + 1, color);
			g.fill(x1 + inset, y2 - i - 1, x2 - inset, y2 - i, color);
		}
	}

	/** Paints the area outside rounded corners, used to round off the phone's screen. */
	public static void cornerMask(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			if (inset <= 0) continue;
			g.fill(x1, y1 + i, x1 + inset, y1 + i + 1, color);
			g.fill(x2 - inset, y1 + i, x2, y1 + i + 1, color);
			g.fill(x1, y2 - i - 1, x1 + inset, y2 - i, color);
			g.fill(x2 - inset, y2 - i - 1, x2, y2 - i, color);
		}
	}

	public static void circle(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
		rrect(g, cx - r, cy - r, cx + r, cy + r, r, color);
	}

	public static void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(font(), s, x, y, color, false);
	}

	public static void bold(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(font(), Component.literal(s).withStyle(ChatFormatting.BOLD), x, y, color, false);
	}

	public static int boldWidth(String s) {
		return font().width(Component.literal(s).withStyle(ChatFormatting.BOLD));
	}

	public static void center(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font(), s, cx - font().width(s) / 2, y, color, false);
	}

	/** Text drawn bigger, centered on cx. */
	public static void bigCenter(GuiGraphicsExtractor g, String s, int cx, int y, float scale, int color, boolean isBold) {
		Component c = isBold ? Component.literal(s).withStyle(ChatFormatting.BOLD) : Component.literal(s);
		int w = font().width(c);
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(scale, scale);
		g.text(font(), c, -w / 2, 0, color, false);
		g.pose().popMatrix();
	}

	public static String trim(String s, int width) {
		if (font().width(s) <= width) return s;
		return font().plainSubstrByWidth(s, Math.max(0, width - font().width("…"))) + "…";
	}

	public static PlayerInfo info(UUID id) {
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		return conn == null || id == null ? null : conn.getPlayerInfo(id);
	}

	/** Draws a player's face from their skin, or a colored letter if they're not online. */
	public static void face(GuiGraphicsExtractor g, UUID id, String name, int x, int y, int size) {
		PlayerInfo info = info(id);
		if (info != null) {
			Identifier skin = info.getSkin().body().texturePath();
			g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8, 8, size, size, 8, 8, 64, 64);
			g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 40, 8, size, size, 8, 8, 64, 64);
			return;
		}
		int hue = name == null ? 0 : Math.abs(name.hashCode());
		int[] colors = {0xFF5E5CE6, 0xFFFF9F0A, 0xFF30D158, 0xFF64D2FF, 0xFFFF375F, 0xFFBF5AF2};
		g.fill(x, y, x + size, y + size, colors[hue % colors.length]);
		String letter = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
		bigCenter(g, letter, x + size / 2, y + size / 2 - (int) (4 * size / 16f), size / 16f, WHITE, true);
	}

	/** A round head with an optional online dot. bg is the color behind it, used to round the corners. */
	public static void roundFace(GuiGraphicsExtractor g, UUID id, String name, int x, int y, int size, int bg, boolean online) {
		face(g, id, name, x, y, size);
		int r = size / 2;
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			if (inset <= 0) continue;
			g.fill(x, y + i, x + inset, y + i + 1, bg);
			g.fill(x + size - inset, y + i, x + size, y + i + 1, bg);
			g.fill(x, y + size - i - 1, x + inset, y + size - i, bg);
			g.fill(x + size - inset, y + size - i - 1, x + size, y + size - i, bg);
		}
		if (online) {
			int d = Math.max(3, size / 7);
			circle(g, x + size - d, y + size - d, d + 1, bg);
			circle(g, x + size - d, y + size - d, d, L_GREEN);
		}
	}

	/** Fills an area with the wallpaper, cropped to fit. Works whatever size the texture is. */
	public static void wallpaper(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
		int w = x2 - x1, h = y2 - y1;
		if (w <= 0 || h <= 0) return;
		float aspect = (float) w / h;
		int regionW = Math.min(1000, Math.round(1000 * aspect));
		int u = (1000 - regionW) / 2;
		g.blit(RenderPipelines.GUI_TEXTURED, WALLPAPER, x1, y1, u, 0, w, h, regionW, 1000, 1000, 1000);
	}

	private static RemotePlayer stand;
	private static UUID standId;

	/**
	 * The player's entity for the 3D model: the real one if they're nearby, otherwise a stand-in copy
	 * made from their tab list entry. Null if they aren't online.
	 */
	public static LivingEntity modelOf(UUID id) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || id == null) return null;
		if (mc.player != null && id.equals(mc.player.getUUID())) return mc.player;
		Player near = mc.level.getPlayerByUUID(id);
		if (near != null) return near;
		PlayerInfo info = info(id);
		if (info == null) return null;
		if (stand == null || !id.equals(standId) || stand.level() != mc.level) {
			stand = new RemotePlayer(mc.level, info.getProfile());
			standId = id;
		}
		return stand;
	}

	public static boolean isStandIn(LivingEntity e) {
		return e != null && e == stand;
	}

	/**
	 * Draws a live 3D player model in the box. lookX/lookY steer the head like the inventory
	 * preview does with the mouse (0,0 = looking straight at you). Returns false if it couldn't draw.
	 */
	public static boolean model(GuiGraphicsExtractor g, LivingEntity e, int x1, int y1, int x2, int y2, int scale, float yOffset, float lookX, float lookY) {
		if (e == null) return false;
		try {
			float cx = (x1 + x2) / 2f, cy = (y1 + y2) / 2f;
			InventoryScreen.extractEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, scale, yOffset, cx + lookX, cy + lookY, e);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Turns an item ID like "minecraft:diamond_sword" back into an item. Unknown IDs become empty. */
	public static ItemStack itemFromId(String id) {
		Identifier key = id == null ? null : Identifier.tryParse(id);
		if (key == null) return ItemStack.EMPTY;
		Item item = BuiltInRegistries.ITEM.getValue(key);
		return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
	}


	/* ---------- pixel icons (the font draws these symbols as boxes, so they're drawn by hand) ---------- */

	private static final java.util.Map<String, String[]> ICONS = new java.util.HashMap<>();
	static {
		ICONS.put("✉", new String[]{
			".#######.",
			"#########",
			"#########",
			"#########",
			"#########",
			".#######.",
			"..##.....",
			".#.......",
		});
		ICONS.put("☎", new String[]{
			"##.......",
			"###......",
			"###......",
			".##......",
			".###.....",
			"..###..##",
			"...######",
			"....#####",
			"......##.",
		});
		ICONS.put("▶", new String[]{
			"######...",
			"#######.#",
			"#######.#",
			"#########",
			"#######.#",
			"#######.#",
			"######...",
		});
		ICONS.put("⌂", new String[]{
			"....#....",
			"...###...",
			"..#####..",
			".#######.",
			"#########",
			".##...##.",
			".##...##.",
			".##...##.",
		});
		ICONS.put("✕", new String[]{
			"##.....##",
			"###...###",
			".###.###.",
			"..#####..",
			"...###...",
			"..#####..",
			".###.###.",
			"###...###",
			"##.....##",
		});
		ICONS.put("◉", new String[]{
			"..###....",
			"#########",
			"###...###",
			"##.....##",
			"##.....##",
			"###...###",
			"#########",
		});
		ICONS.put("⊘", new String[]{
			"#.###...#",
			"########.",
			"###...#..",
			"##...#.##",
			"##..#..##",
			"###....##",
			"#.#######",
		});
		ICONS.put("☺", new String[]{
			"...###...",
			"..#####..",
			"..#####..",
			"...###...",
			".........",
			".#######.",
			"#########",
			"#########",
		});
		ICONS.put("⌖", new String[]{
			"..#####..",
			".##...##.",
			".##...##.",
			".##...##.",
			"..#####..",
			"...###...",
			"....#....",
		});
		ICONS.put("★", new String[]{
			"....#....",
			"...###...",
			"#########",
			".#######.",
			"..#####..",
			".###.###.",
			".##...##.",
		});
		ICONS.put("↑", new String[]{
			"...#...",
			"..###..",
			".#####.",
			"###.###",
			"...#...",
			"...#...",
			"...#...",
		});
	}

	/** Draws an icon centered on cx,cy. scale = size of one icon pixel in GUI pixels. Falls back to text. */
	public static void icon(GuiGraphicsExtractor g, String key, int cx, int cy, int scale, int color) {
		String[] rows = ICONS.get(key);
		if (rows == null) {
			center(g, key, cx + 1, cy - 4, color);
			return;
		}
		int h = rows.length, w = rows[0].length();
		int x0 = cx - (w * scale) / 2, y0 = cy - (h * scale) / 2;
		for (int r = 0; r < h; r++) {
			String row = rows[r];
			for (int c = 0; c < w; c++) {
				if (row.charAt(c) == '#') g.fill(x0 + c * scale, y0 + r * scale, x0 + (c + 1) * scale, y0 + (r + 1) * scale, color);
			}
		}
	}

	public static String ago(long time) {
		long s = (System.currentTimeMillis() - time) / 1000;
		if (s < 60) return "now";
		if (s < 3600) return (s / 60) + "m";
		return (s / 3600) + "h";
	}

	/** Minecraft time of day as HH:MM. */
	public static String clock(long dayTime) {
		long t = Math.floorMod(dayTime, 24000L);
		int hours = (int) ((t / 1000 + 6) % 24);
		int minutes = (int) (t % 1000 * 60 / 1000);
		return String.format("%d:%02d", hours, minutes);
	}

	public static String worldClock() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? "9:41" : clock(mc.level.getDefaultClockTime());
	}

	public static String prettyBiome(String id) {
		if (id == null || id.isEmpty()) return "";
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
