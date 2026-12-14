package dev.marsphone.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Drawing helpers. Colors are 0xAARRGGBB.
 * Nothing here uses scissor: lists skip rows outside their area and images are clipped by UV,
 * which also works when the whole phone is drawn scaled down in the corner view.
 */
public final class Gfx {
	// palette
	public static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
	public static final int BG = 0xFFF2F2F7, CARD = 0xFFFFFFFF, TEXT = 0xFF000000, SEC = 0xFF8E8E93, SEP = 0xFFE5E5EA;
	public static final int BLUE = 0xFF007AFF, GREEN = 0xFF34C759, RED = 0xFFFF3B30, ORANGE = 0xFFFF9500;
	public static final int PURPLE = 0xFFAF52DE, BUBBLE = 0xFFE9E9EB, DARK = 0xFF1C1C1E, MARS = 0xFFE0613A;

	private Gfx() {}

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

	/** Paints the area outside rounded corners (rounds off a picture or the screen). */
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

	public static void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int thickness, int color, int inside) {
		circle(g, cx, cy, r, color);
		circle(g, cx, cy, r - thickness, inside);
	}

	public static void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(font(), s, x, y, color, false);
	}

	public static void bold(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(font(), Component.literal(s).withStyle(ChatFormatting.BOLD), x, y, color, false);
	}

	public static int width(String s) {
		return font().width(s);
	}

	public static int boldWidth(String s) {
		return font().width(Component.literal(s).withStyle(ChatFormatting.BOLD));
	}

	public static void center(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font(), s, cx - font().width(s) / 2, y, color, false);
	}

	public static void boldCenter(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		bold(g, s, cx - boldWidth(s) / 2, y, color);
	}

	/** Text drawn bigger, centered on cx. */
	public static void big(GuiGraphicsExtractor g, String s, int cx, int y, float scale, int color, boolean isBold) {
		Component c = isBold ? Component.literal(s).withStyle(ChatFormatting.BOLD) : Component.literal(s);
		int w = font().width(c);
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(scale, scale);
		g.text(font(), c, -w / 2, 0, color, false);
		g.pose().popMatrix();
	}

	public static String trim(String s, int width) {
		if (s == null) return "";
		if (font().width(s) <= width) return s;
		return font().plainSubstrByWidth(s, Math.max(0, width - font().width("…"))) + "…";
	}

	/** Splits text into lines that fit the width (hard-breaks very long words). */
	public static java.util.List<String> wrap(String s, int width) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		if (s == null || s.isEmpty()) {
			lines.add("");
			return lines;
		}
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (font().width(candidate) <= width) {
				line.setLength(0);
				line.append(candidate);
				continue;
			}
			if (!line.isEmpty()) lines.add(line.toString());
			line.setLength(0);
			String w = word;
			while (font().width(w) > width) {
				String part = font().plainSubstrByWidth(w, width);
				if (part.isEmpty()) part = w.substring(0, 1);
				lines.add(part);
				w = w.substring(part.length());
			}
			line.append(w);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}

	public static PlayerInfo info(UUID id) {
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		return conn == null || id == null ? null : conn.getPlayerInfo(id);
	}

	public static boolean online(UUID id) {
		return info(id) != null || dev.marsphone.msg.Relay.isOnline(id);
	}

	/** Player face from their skin, or a colored initial if they're not online. */
	public static void face(GuiGraphicsExtractor g, UUID id, String name, int x, int y, int size) {
		PlayerInfo info = info(id);
		if (info != null) {
			Identifier skin = info.getSkin().body().texturePath();
			g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8, 8, size, size, 8, 8, 64, 64);
			g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 40, 8, size, size, 8, 8, 64, 64);
			return;
		}
		int[] colors = {0xFF5E5CE6, 0xFFFF9F0A, 0xFF30D158, 0xFF64D2FF, 0xFFFF375F, 0xFFBF5AF2};
		int hue = name == null ? 0 : Math.abs(name.hashCode() % colors.length);
		g.fill(x, y, x + size, y + size, colors[hue]);
		String letter = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
		big(g, letter, x + size / 2, y + size / 2 - Math.round(4 * size / 16f), size / 16f, WHITE, true);
	}

	/** Round face: the face with corners painted in the background color. */
	public static void roundFace(GuiGraphicsExtractor g, UUID id, String name, int x, int y, int size, int bg) {
		face(g, id, name, x, y, size);
		cornerMask(g, x, y, x + size, y + size, size / 2, bg);
	}

	/**
	 * Draws a texture into a box, keeping aspect ratio (fit inside), clipped to the clip rectangle.
	 * texW/texH: texture size in pixels.
	 */
	public static void imageFit(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, int x1, int y1, int x2, int y2,
								int clipTop, int clipBottom) {
		int bw = x2 - x1, bh = y2 - y1;
		if (bw <= 0 || bh <= 0 || texW <= 0 || texH <= 0) return;
		float s = Math.min((float) bw / texW, (float) bh / texH);
		int w = Math.max(1, Math.round(texW * s)), h = Math.max(1, Math.round(texH * s));
		int x = x1 + (bw - w) / 2, y = y1 + (bh - h) / 2;
		image(g, tex, texW, texH, 0, 0, texW, texH, x, y, w, h, clipTop, clipBottom);
	}

	/** Draws a texture covering the box (center crop), clipped vertically. */
	public static void imageCover(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, int x1, int y1, int x2, int y2,
								  int clipTop, int clipBottom) {
		int bw = x2 - x1, bh = y2 - y1;
		if (bw <= 0 || bh <= 0 || texW <= 0 || texH <= 0) return;
		float boxAspect = (float) bw / bh, texAspect = (float) texW / texH;
		int rw = texW, rh = texH, u = 0, v = 0;
		if (texAspect > boxAspect) {
			rw = Math.max(1, Math.round(texH * boxAspect));
			u = (texW - rw) / 2;
		} else {
			rh = Math.max(1, Math.round(texW / boxAspect));
			v = (texH - rh) / 2;
		}
		image(g, tex, texW, texH, u, v, rw, rh, x1, y1, bw, bh, clipTop, clipBottom);
	}

	/** Blits a region (u,v,rw,rh) of a texture to (x,y,w,h), cutting off whatever is outside clipTop..clipBottom. */
	public static void image(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, float u, float v, int rw, int rh,
							 int x, int y, int w, int h, int clipTop, int clipBottom) {
		if (h <= 0 || w <= 0) return;
		int top = Math.max(y, clipTop), bottom = Math.min(y + h, clipBottom);
		if (bottom <= top) return;
		float pxPerGui = (float) rh / h;
		float nv = v + (top - y) * pxPerGui;
		int nrh = Math.max(1, Math.round((bottom - top) * pxPerGui));
		g.blit(RenderPipelines.GUI_TEXTURED, tex, x, top, u, nv, w, bottom - top, rw, nrh, texW, texH);
	}

	/* ---------- pixel icons (the font draws most symbols as boxes, so these are drawn by hand) ---------- */

	private static final Map<String, String[]> ICONS = new HashMap<>();

	static {
		ICONS.put("camera", new String[]{
			"...###...", "#########", "###...###", "##.....##", "##.....##", "###...###", "#########"});
		ICONS.put("photos", new String[]{
			"#########", "#.......#", "#.##....#", "#.##..#.#", "#....###.", "#.#######", "#########"});
		ICONS.put("messages", new String[]{
			".#######.", "#########", "#########", "#########", "#########", ".#######.", "..##.....", ".#......."});
		ICONS.put("contacts", new String[]{
			"...###...", "..#####..", "..#####..", "...###...", ".........", ".#######.", "#########", "#########"});
		ICONS.put("settings", new String[]{
			"...#.#...", ".#######.", ".##...##.", "###...###", ".##...##.", ".#######.", "...#.#..."});
		ICONS.put("gif", new String[]{
			"###.#.###", "#...#.#..", "#.#.#.##.", "#.#.#.#..", "###.#.#.."});
		ICONS.put("send", new String[]{
			"...#...", "..###..", ".#####.", "###.###", "...#...", "...#...", "...#..."});
		ICONS.put("back", new String[]{
			"...##", "..##.", ".##..", "##...", ".##..", "..##.", "...##"});
		ICONS.put("plus", new String[]{
			"...#...", "...#...", "...#...", "#######", "...#...", "...#...", "...#..."});
		ICONS.put("check", new String[]{
			"......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."});
		ICONS.put("power", new String[]{
			"...#...", ".#.#.#.", "#..#..#", "#.....#", "#.....#", ".#...#.", "..###.."});
		ICONS.put("search", new String[]{
			".###...", "#...#..", "#...#..", "#...#..", ".###...", "....##.", ".....##"});
		ICONS.put("flip", new String[]{
			"..###..", ".#...#.", "#.....#", "#..#..#", "#.....#", ".#...#.", "..###.."});
		ICONS.put("expand", new String[]{
			"###.###", "##...##", "#.....#", ".......", "#.....#", "##...##", "###.###"});
		ICONS.put("trash", new String[]{
			"..###..", "#######", ".#####.", ".#.#.#.", ".#.#.#.", ".#.#.#.", "..###.."});
	}

	/** Draws an icon centered on cx,cy. scale = size of one icon pixel. Unknown keys draw as text. */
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
			for (int c = 0; c < Math.min(w, row.length()); c++) {
				if (row.charAt(c) == '#') g.fill(x0 + c * scale, y0 + r * scale, x0 + (c + 1) * scale, y0 + (r + 1) * scale, color);
			}
		}
	}

	/** Real-world time as H:MM, like a phone's status bar. */
	public static String clock() {
		java.time.LocalTime t = java.time.LocalTime.now();
		return t.getHour() + ":" + String.format("%02d", t.getMinute());
	}

	public static String ago(long time) {
		long s = (System.currentTimeMillis() - time) / 1000;
		if (s < 60) return "now";
		if (s < 3600) return (s / 60) + "m";
		if (s < 86400) return (s / 3600) + "h";
		return (s / 86400) + "d";
	}

	public static int alpha(int color, float a) {
		int base = (color >>> 24) & 0xFF;
		return ((int) (base * Math.max(0, Math.min(1, a))) << 24) | (color & 0xFFFFFF);
	}
}
