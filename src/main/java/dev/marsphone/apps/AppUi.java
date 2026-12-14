package dev.marsphone.apps;

import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shared iOS-style pieces: navigation bars, large titles, list rows, switches, time formats. */
public final class AppUi {
	public static final int BLUE = 0xFF007AFF, GREEN = 0xFF34C759, RED = 0xFFFF3B30, GRAY = 0xFF8E8E93;
	public static final int BG = 0xFFF2F2F7, CARD = 0xFFFFFFFF, SEP = 0xFFE5E5EA, TEXT = 0xFF000000;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(ZoneId.systemDefault());

	private AppUi() {}

	/** Large title (y = top of the title). */
	public static void largeTitle(Ctx x, String title, double y) {
		x.c.text(title, 20, y, 33, Canvas.BOLD, TEXT);
	}

	/** Back chevron + label at the top left; returns nothing, registers the tap. */
	public static void backButton(Ctx x, String label, int color, Runnable action) {
		Canvas c = x.c;
		boolean hover = x.hover(6, 52, 120, 40);
		int col = hover ? 0xFF4DA2FF : color;
		c.iconC("g_back", 22, 72, 20, col);
		if (label != null) c.text(label, 34, 62, 17, Canvas.REGULAR, col);
		x.hit(6, 52, 120, 40, action);
	}

	/** Round icon button. */
	public static void iconButton(Ctx x, String glyph, double cx, double cy, double size, int color, Runnable action) {
		boolean hover = x.hover(cx - size, cy - size, size * 2, size * 2);
		x.c.iconC(glyph, cx, cy, size, hover ? 0xFF4DA2FF : color);
		x.hit(cx - size, cy - size, size * 2, size * 2, action);
	}

	public static void pill(Ctx x, double cx, double y, String label, int bg, int fg, Runnable action) {
		Canvas c = x.c;
		double w = c.width(label, 16, Canvas.SEMIBOLD) + 40;
		boolean hover = x.hover(cx - w / 2, y, w, 44);
		c.rrect(cx - w / 2, y, w, 44, 22, hover ? Canvas.mix(bg, 0xFF000000, 0.12f) : bg);
		c.textC(label, cx, y + 13, 16, Canvas.SEMIBOLD, fg);
		x.hit(cx - w / 2, y, w, 44, action);
	}

	public static void toggle(Canvas c, double x, double y, boolean on) {
		c.rrect(x, y, 51, 31, 15.5, on ? GREEN : 0xFFE9E9EA);
		c.circle(on ? x + 35.5 : x + 15.5, y + 15.5, 13.5, 0xFFFFFFFF);
	}

	public static String time(long millis) {
		return TIME.format(Instant.ofEpochMilli(millis));
	}

	/** iOS list style: time today, "Yesterday", weekday or date. */
	public static String when(long millis) {
		LocalDate d = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate();
		LocalDate today = LocalDate.now();
		if (d.equals(today)) return time(millis);
		if (d.equals(today.minusDays(1))) return "Yesterday";
		if (d.isAfter(today.minusDays(7))) return d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.US);
		return d.format(DateTimeFormatter.ofPattern("d/M/yy"));
	}

	public static String ago(long millis) {
		long s = (System.currentTimeMillis() - millis) / 1000;
		if (s < 60) return "now";
		if (s < 3600) return (s / 60) + "m ago";
		if (s < 86400) return (s / 3600) + "h ago";
		return (s / 86400) + "d ago";
	}

	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
