package dev.marsphone.apps;

import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shared bits of app UI: headers, buttons, clipped fills. */
public final class AppUi {
	public static final int HEADER_H = 22;

	private AppUi() {}

	/** iOS-style header: optional back chevron, centered title, optional right button. Returns the y below it. */
	public static int header(AppContext c, String title, Runnable back, String rightIcon, Runnable right) {
		GuiGraphicsExtractor g = c.g;
		int y = c.y;
		g.fill(c.x, y, c.right(), y + HEADER_H, Gfx.alpha(c.os.app() == null ? Gfx.BG : c.os.app().background(), 0.96f));
		g.fill(c.x, y + HEADER_H - 1, c.right(), y + HEADER_H, Gfx.SEP);
		Gfx.boldCenter(g, Gfx.trim(title, c.w - 60), c.cx(), y + 7, Gfx.TEXT);
		if (back != null) {
			boolean hover = c.hover(c.x, y, c.x + 28, y + HEADER_H);
			Gfx.icon(g, "back", c.x + 10, y + 11, 1, hover ? 0xFF3395FF : Gfx.BLUE);
			c.hit(c.x, y, c.x + 28, y + HEADER_H, back);
		}
		if (right != null) {
			boolean hover = c.hover(c.right() - 26, y, c.right(), y + HEADER_H);
			Gfx.icon(g, rightIcon, c.right() - 12, y + 11, 1, hover ? 0xFF3395FF : Gfx.BLUE);
			c.hit(c.right() - 26, y, c.right(), y + HEADER_H, right);
		}
		return y + HEADER_H;
	}

	/** Large left-aligned title (list screens). Returns the y below it. */
	public static int bigTitle(AppContext c, String title, String rightIcon, Runnable right) {
		c.g.pose().pushMatrix();
		c.g.pose().translate(c.x + 10, c.y + 5);
		c.g.pose().scale(1.6f, 1.6f);
		Gfx.bold(c.g, title, 0, 0, Gfx.TEXT);
		c.g.pose().popMatrix();
		if (right != null) {
			int bx = c.right() - 22, by = c.y + 4;
			boolean hover = c.hover(bx, by, bx + 16, by + 16);
			Gfx.circle(c.g, bx + 8, by + 8, 8, hover ? 0xFFD6E8FF : 0xFFE5F0FF);
			Gfx.icon(c.g, rightIcon, bx + 8, by + 8, 1, Gfx.BLUE);
			c.hit(bx, by, bx + 16, by + 16, right);
		}
		return c.y + 24;
	}

	/** Rounded pill button. */
	public static void button(AppContext c, int x1, int y1, int x2, int y2, String label, int bg, int fg, Runnable action) {
		boolean hover = c.hover(x1, y1, x2, y2);
		Gfx.rrect(c.g, x1, y1, x2, y2, (y2 - y1) / 2, hover ? darker(bg) : bg);
		Gfx.center(c.g, label, (x1 + x2) / 2, (y1 + y2) / 2 - 4, fg);
		if (action != null) c.hit(x1, y1, x2, y2, action);
	}

	public static int darker(int color) {
		int a = color >>> 24, r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
		return a << 24 | (r * 85 / 100) << 16 | (g * 85 / 100) << 8 | (b * 85 / 100);
	}

	/** fill() clipped vertically to top..bottom. */
	public static void fillClip(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int top, int bottom, int color) {
		int a = Math.max(y1, top), b = Math.min(y2, bottom);
		if (b > a) g.fill(x1, a, x2, b, color);
	}

	/** Rounded rect that is drawn square-cut when it pokes out of top..bottom. */
	public static void rrectClip(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int top, int bottom, int color) {
		if (y1 >= top && y2 <= bottom) Gfx.rrect(g, x1, y1, x2, y2, r, color);
		else fillClip(g, x1, y1, x2, y2, top, bottom, color);
	}

	/** Text only if its line is fully inside top..bottom. */
	public static void textClip(GuiGraphicsExtractor g, String s, int x, int y, int top, int bottom, int color) {
		if (y >= top && y + 9 <= bottom) Gfx.text(g, s, x, y, color);
	}

	/** Gray shimmer box shown while an image loads. */
	public static void loading(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int top, int bottom) {
		float t = (System.currentTimeMillis() % 1200) / 1200f;
		int shade = 0xFFD9D9DE + (int) (Math.abs(t - 0.5f) * 30) * 0x010101;
		fillClip(g, x1, y1, x2, y2, top, bottom, shade);
	}
}
