package dev.marsphone.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What an app gets each frame: where to draw, the mouse, and ways to register clicks and request the text box. */
public final class AppContext {
	public final GuiGraphicsExtractor g;
	/** Content area (below the status bar, above the home indicator). */
	public final int x, y, w, h;
	public final int mx, my;
	/** False when drawn as a preview (corner view): no clicks, no text box. */
	public final boolean interactive;
	public final PhoneOS os;

	AppContext(GuiGraphicsExtractor g, int x, int y, int w, int h, int mx, int my, boolean interactive, PhoneOS os) {
		this.g = g;
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		this.mx = mx;
		this.my = my;
		this.interactive = interactive;
		this.os = os;
	}

	public int right() {
		return x + w;
	}

	public int bottom() {
		return y + h;
	}

	public int cx() {
		return x + w / 2;
	}

	public boolean hover(int x1, int y1, int x2, int y2) {
		return interactive && mx >= x1 && mx < x2 && my >= y1 && my < y2;
	}

	/** Left-click area. Later hits win over earlier ones (draw order = click priority). */
	public void hit(int x1, int y1, int x2, int y2, Runnable action) {
		if (interactive) os.addHit(x1, y1, x2, y2, action, null);
	}

	/** Left and right click area (right click for context actions such as edit/delete). */
	public void hit(int x1, int y1, int x2, int y2, Runnable left, Runnable right) {
		if (interactive) os.addHit(x1, y1, x2, y2, left, right);
	}

	/** Same as hit() but only the part inside top..bottom is clickable (for scrolling lists). */
	public void hitClipped(int x1, int y1, int x2, int y2, int top, int bottom, Runnable left, Runnable right) {
		int a = Math.max(y1, top), b = Math.min(y2, bottom);
		if (b > a) hit(x1, a, x2, b, left, right);
	}

	public void input(InputSpec spec) {
		if (interactive) os.requestInput(spec);
	}
}
