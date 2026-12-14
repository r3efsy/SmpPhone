package dev.marsphone.ui;

import java.util.function.Consumer;

/**
 * What an app gets each frame: the canvas (390x844 points, the whole screen; content normally starts
 * below the status bar at y=54), the pointer position, and ways to make things clickable and to place
 * the phone's text field.
 */
public final class Ctx {
	public static final double W = Canvas.W, H = Canvas.H, TOP = 54, BOTTOM = 34;

	public final Canvas c;
	public final PhoneOS os;
	public final double mx, my;

	Ctx(Canvas c, PhoneOS os, double mx, double my) {
		this.c = c;
		this.os = os;
		this.mx = mx;
		this.my = my;
	}

	public boolean hover(double x, double y, double w, double h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	public void hit(double x, double y, double w, double h, Runnable action) {
		os.addHit(x, y, w, h, action, null);
	}

	public void hit(double x, double y, double w, double h, Runnable left, Runnable right) {
		os.addHit(x, y, w, h, left, right);
	}

	/** Same as hit() but only the part between top and bottom (for scrolled lists). */
	public void hitIn(double x, double y, double w, double h, double top, double bottom, Runnable left, Runnable right) {
		double a = Math.max(y, top), b = Math.min(y + h, bottom);
		if (b > a) os.addHit(x, a, w, b - a, left, right);
	}

	/**
	 * Draws the phone's text field (text, hint, blinking caret) in the given box and makes it focusable.
	 * Enter calls onSubmit. The key identifies the field: a new key starts empty.
	 */
	public void field(String key, double x, double y, double w, double h, String hint, float size, int color, Consumer<String> onSubmit) {
		os.declareField(key, onSubmit);
		String value = os.fieldValue();
		boolean focused = os.fieldFocused();
		double ty = y + (h - size * 1.2) / 2;
		c.clipRect(x, y, w, h);
		if (value.isEmpty()) {
			c.text(hint, x, ty, size, Canvas.REGULAR, 0xFF8E8E93);
			if (focused && blink()) c.fill(x, ty, 1.6, size * 1.2, 0xFF007AFF);
		} else {
			double tw = c.width(value, size, Canvas.REGULAR);
			double off = Math.max(0, tw - (w - 4));
			c.text(value, x - off, ty, size, Canvas.REGULAR, color);
			if (focused && blink()) c.fill(x - off + tw + 1, ty, 1.6, size * 1.2, 0xFF007AFF);
		}
		c.unclip();
		hit(x - 4, y, w + 8, h, os::focusField);
	}

	private static boolean blink() {
		return (System.currentTimeMillis() / 530) % 2 == 0;
	}
}
