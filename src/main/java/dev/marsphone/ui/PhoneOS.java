package dev.marsphone.ui;

import dev.marsphone.apps.AppRegistry;
import dev.marsphone.apps.MessagesApp;
import dev.marsphone.apps.PhoneApp;
import dev.marsphone.core.PhoneController;
import dev.marsphone.msg.MessageStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's operating system shell: draws the phone body, status bar, home screen, the open app,
 * the home indicator, banners and toasts; routes clicks, scrolling and the text box to the open app.
 *
 * It draws into whatever rectangle it is given, so the same code renders the big focus view, and
 * (scaled down by the HUD) the corner view. Remembers the open app between views, like a real phone.
 */
public final class PhoneOS {
	/** Provided by the focus screen: the real text box. */
	public interface InputHost {
		String value();

		void setValue(String value);

		void focus();
	}

	private record Hit(int x1, int y1, int x2, int y2, Runnable left, Runnable right) {
		boolean contains(double x, double y) {
			return x >= x1 && x < x2 && y >= y1 && y < y2;
		}
	}

	public static final int STATUS_H = 17;
	public static final int INDICATOR_H = 9;

	private PhoneApp app; // null = home screen
	private final List<Hit> hits = new ArrayList<>();
	private InputSpec inputThisFrame;
	private InputHost host;
	private String pendingInput;
	private boolean wantFocus;

	// last drawn rectangles (phone body and screen)
	public int px, py, pw, ph, sx, sy, sw, sh;

	/* =========================== navigation =========================== */

	public PhoneApp app() {
		return app;
	}

	public void open(String id) {
		open(AppRegistry.get(id));
	}

	public void open(PhoneApp next) {
		if (next == app) return;
		if (app != null) app.onClose(this);
		app = next;
		if (app != null) app.onOpen(this);
	}

	public void home() {
		open((PhoneApp) null);
	}

	public void back() {
		if (app == null) return;
		if (!app.back(this)) home();
	}

	public void onPutAway() {
		// keep the open app (like a real phone), but leave fullscreen modes
		if (app != null && app.fullscreen()) app.back(this);
	}

	/** Texture state for the 3D phone in your hand. */
	public String modelState() {
		if (Notifications.banner() != null) return "notify";
		if (app == null) return "home";
		return app.modelState();
	}

	public boolean fullscreenActive() {
		return app != null && app.fullscreen();
	}

	public boolean dragToLook() {
		return app != null && app.fullscreen() && app.dragToLook();
	}

	/* =========================== text box =========================== */

	public void setInputHost(InputHost host) {
		this.host = host;
	}

	void requestInput(InputSpec spec) {
		inputThisFrame = spec;
	}

	/** The text box requested by the app this frame, or null. */
	public InputSpec input() {
		return inputThisFrame;
	}

	public String inputText() {
		return host == null ? "" : host.value();
	}

	/** Puts text in the box (e.g. editing a message) and focuses it. */
	public void setInputText(String text) {
		pendingInput = text;
		wantFocus = true;
	}

	public void focusInput() {
		wantFocus = true;
	}

	/** Called by the focus screen after rendering, to apply pending text/focus. */
	public String takePendingInput() {
		String s = pendingInput;
		pendingInput = null;
		return s;
	}

	public boolean takeWantFocus() {
		boolean f = wantFocus;
		wantFocus = false;
		return f;
	}

	/* =========================== input routing =========================== */

	void addHit(int x1, int y1, int x2, int y2, Runnable left, Runnable right) {
		hits.add(new Hit(x1, y1, x2, y2, left, right));
	}

	/** Returns true if a click landed on something. */
	public boolean click(double x, double y, int button) {
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (!h.contains(x, y)) continue;
			Runnable r = button == 1 && h.right() != null ? h.right() : button == 0 ? h.left() : null;
			if (r == null) continue;
			Notifications.click();
			r.run();
			return true;
		}
		return false;
	}

	public boolean insidePhone(double x, double y) {
		return x >= px && x < px + pw && y >= py && y < py + ph;
	}

	public void scroll(double amount) {
		if (app != null) app.scroll(amount);
	}

	/* =========================== rendering =========================== */

	/**
	 * Draws the phone. screenW/H: game window in GUI units (for fullscreen apps).
	 * interactive: false for the corner preview (no clicks or text box).
	 */
	public void render(GuiGraphicsExtractor g, int screenW, int screenH, int px, int py, int pw, int ph,
					   int mx, int my, boolean interactive) {
		hits.clear();
		inputThisFrame = null;
		if (interactive && app != null && app.fullscreen()) {
			app.renderFullscreen(new AppContext(g, 0, 0, screenW, screenH, mx, my, true, this));
			drawToast(g, screenW / 2, 10);
			return;
		}

		this.px = px;
		this.py = py;
		this.pw = pw;
		this.ph = ph;
		int radius = Math.max(8, pw / 7);
		drawBody(g, px, py, pw, ph, radius, interactive);

		int inset = Math.max(4, pw / 30);
		sx = px + inset;
		sy = py + inset;
		sw = pw - inset * 2;
		sh = ph - inset * 2;
		int screenR = radius - inset + 1;

		boolean light = app == null ? false : app.lightBackground();
		int bg = app == null ? 0xFF2A1430 : app.background();
		g.fill(sx, sy, sx + sw, sy + sh, bg);

		int contentTop = sy + STATUS_H;
		int contentBottom = sy + sh - INDICATOR_H;
		AppContext c = new AppContext(g, sx, contentTop, sw, contentBottom - contentTop, mx, my, interactive, this);
		if (app == null) drawHome(c);
		else app.render(c);

		drawStatusBar(g, light);
		drawIndicator(g, light, interactive);
		drawBanner(g, interactive);
		drawToast(g, sx + sw / 2, sy + sh - INDICATOR_H - 22);
		Gfx.cornerMask(g, sx, sy, sx + sw, sy + sh, screenR, 0xFF0B0B0D);
	}

	/** Titanium frame, black bezel, side buttons. The power button puts the phone away. */
	private void drawBody(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, boolean interactive) {
		// side buttons (behind the frame)
		g.fill(x - 2, y + h / 5, x + 1, y + h / 5 + h / 14, 0xFF4A4A52);          // action button
		g.fill(x - 2, y + h / 5 + h / 11, x + 1, y + h / 5 + h / 11 + h / 10, 0xFF4A4A52); // volume up
		g.fill(x - 2, y + h / 5 + h / 11 + h / 8, x + 1, y + h / 5 + h / 11 + h / 8 + h / 10, 0xFF4A4A52); // volume down
		int powerTop = y + h / 4, powerBottom = y + h / 4 + h / 8;
		g.fill(x + w - 1, powerTop, x + w + 2, powerBottom, 0xFF4A4A52);
		if (interactive) addHit(x + w - 2, powerTop - 2, x + w + 5, powerBottom + 2, PhoneController::putAway, null);

		Gfx.rrect(g, x, y, x + w, y + h, r, 0xFF55555E);          // titanium edge
		Gfx.rrect(g, x + 1, y + 1, x + w - 1, y + h - 1, r - 1, 0xFF2E2E34);
		Gfx.rrect(g, x + 2, y + 2, x + w - 2, y + h - 2, r - 2, 0xFF0B0B0D); // glass bezel
		// subtle glass highlight along the top
		g.fillGradient(x + r, y + 2, x + w - r, y + 4, 0x30FFFFFF, 0x00FFFFFF);
	}

	private void drawStatusBar(GuiGraphicsExtractor g, boolean light) {
		int color = light ? Gfx.BLACK : Gfx.WHITE;
		Gfx.bold(g, Gfx.clock(), sx + 12, sy + 5, color);
		// dynamic island
		int iw = Math.max(30, sw / 3), ih = 10;
		Gfx.rrect(g, sx + (sw - iw) / 2, sy + 3, sx + (sw + iw) / 2, sy + 3 + ih, ih / 2, Gfx.BLACK);
		Gfx.circle(g, sx + (sw + iw) / 2 - 6, sy + 3 + ih / 2, 2, 0xFF1A1A2E);
		// signal bars, battery
		int bx = sx + sw - 12;
		Gfx.rrect(g, bx - 15, sy + 5, bx - 1, sy + 12, 2, Gfx.alpha(color, 0.45f));
		Gfx.rrect(g, bx - 14, sy + 6, bx - 4, sy + 11, 1, color);
		g.fill(bx, sy + 7, bx + 1, sy + 10, Gfx.alpha(color, 0.45f));
		for (int i = 0; i < 4; i++) {
			int h = 2 + i * 2;
			g.fill(bx - 34 + i * 4, sy + 12 - h, bx - 32 + i * 4, sy + 12, color);
		}
	}

	private void drawIndicator(GuiGraphicsExtractor g, boolean light, boolean interactive) {
		int w = sw / 3;
		int x1 = sx + (sw - w) / 2, y = sy + sh - 5;
		Gfx.rrect(g, x1, y - 1, x1 + w, y + 2, 1, light ? 0xFF000000 : 0xFFFFFFFF);
		if (interactive && app != null) addHit(x1 - 10, y - 7, x1 + w + 10, y + 5, this::home, null);
	}

	private void drawBanner(GuiGraphicsExtractor g, boolean interactive) {
		Notifications.Banner b = Notifications.banner();
		if (b == null) return;
		if (app instanceof MessagesApp m && b.from() != null && b.from().equals(m.openPeer())) return;
		long age = System.currentTimeMillis() - b.at();
		float t = Math.min(1f, age / 200f);
		if (age > Notifications.BANNER_MS - 250) t = (Notifications.BANNER_MS - age) / 250f;
		int bh = 30;
		int y = sy + 4 - Math.round((1 - ease(t)) * (bh + 8));
		int x1 = sx + 5, x2 = sx + sw - 5;
		Gfx.rrect(g, x1, y, x2, y + bh, 9, 0xF0F2F2F7);
		if (b.from() != null) Gfx.roundFace(g, b.from(), b.title(), x1 + 6, y + 7, 16, 0xF0F2F2F7);
		Gfx.bold(g, Gfx.trim(b.title(), x2 - x1 - 50), x1 + 27, y + 5, Gfx.TEXT);
		Gfx.text(g, "now", x2 - 6 - Gfx.width("now"), y + 5, Gfx.SEC);
		Gfx.text(g, Gfx.trim(b.text(), x2 - x1 - 34), x1 + 27, y + 17, 0xFF3C3C43);
		if (interactive && b.from() != null) {
			java.util.UUID from = b.from();
			String name = b.title();
			addHit(x1, y, x2, y + bh, () -> {
				Notifications.dismissBanner();
				MessagesApp.openThread(this, from, name);
			}, null);
		}
	}

	private void drawToast(GuiGraphicsExtractor g, int cx, int y) {
		String t = Notifications.toast();
		if (t == null) return;
		long age = Notifications.toastAge();
		float a = age < 150 ? age / 150f : age > Notifications.TOAST_MS - 300 ? (Notifications.TOAST_MS - age) / 300f : 1f;
		int w = Gfx.width(t) + 16;
		Gfx.rrect(g, cx - w / 2, y, cx + w / 2, y + 16, 8, Gfx.alpha(0xE0202024, a));
		if (a > 0.1f) Gfx.center(g, t, cx, y + 4, Gfx.alpha(Gfx.WHITE, a));
	}

	/* =========================== home screen =========================== */

	private void drawHome(AppContext c) {
		var g = c.g;
		// Mars wallpaper: dusk gradient with the red planet rising
		g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF2A1430, 0xFFC0532E);
		int pr = sw / 2;
		Gfx.circle(g, sx + sw - pr / 3, sy + sh - pr / 2, pr, 0xFFCD5C34);
		Gfx.circle(g, sx + sw - pr / 2, sy + sh - pr / 2 - pr / 3, pr / 6, 0xFFB44B2A);
		for (int i = 0; i < 14; i++) {
			int x = sx + (int) ((i * 73L + 11) % Math.max(1, sw)), y = sy + 20 + (int) ((i * 41L + 7) % Math.max(1, sh / 3));
			g.fill(x, y, x + 1, y + 1, 0x99FFFFFF);
		}

		// clock widget
		LocalDate d = LocalDate.now();
		String date = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", "
			+ d.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + d.getDayOfMonth();
		Gfx.center(g, date, c.cx(), c.y + 6, 0xDDFFFFFF);
		Gfx.big(g, Gfx.clock(), c.cx(), c.y + 17, Math.max(2f, sw / 55f), Gfx.WHITE, true);

		List<PhoneApp> apps = AppRegistry.all();
		int cols = 4;
		int icon = Math.max(16, Math.min(30, sw / 5 - 4));
		int cellW = sw / cols;
		int gridTop = c.y + 17 + Math.round(9 * Math.max(2f, sw / 55f)) + 14;
		for (int i = 0; i < apps.size(); i++) {
			PhoneApp a = apps.get(i);
			int col = i % cols, row = i / cols;
			int ix = sx + col * cellW + (cellW - icon) / 2;
			int iy = gridTop + row * (icon + 16);
			drawAppIcon(c, a, ix, iy, icon, true);
		}

		// dock with the first four apps
		int dockH = icon + 12;
		int dy = c.bottom() - dockH - 2;
		Gfx.rrect(g, sx + 5, dy, sx + sw - 5, dy + dockH, 10, 0x55FFFFFF);
		int dockApps = Math.min(4, apps.size());
		int dw = (sw - 10) / Math.max(1, dockApps);
		for (int i = 0; i < dockApps; i++) {
			drawAppIcon(c, apps.get(i), sx + 5 + i * dw + (dw - icon) / 2, dy + 6, icon, false);
		}
	}

	private void drawAppIcon(AppContext c, PhoneApp a, int x, int y, int size, boolean label) {
		boolean hover = c.hover(x, y, x + size, y + size);
		a.drawIcon(c.g, x, y, size);
		if (hover) Gfx.rrect(c.g, x, y, x + size, y + size, Math.max(3, size / 4), 0x30000000);
		int badge = a.badge();
		if (badge > 0) {
			String s = badge > 99 ? "99+" : String.valueOf(badge);
			int bw = Math.max(10, Gfx.width(s) + 5);
			Gfx.rrect(c.g, x + size - bw + 3, y - 3, x + size + 3, y + 7, 5, Gfx.RED);
			Gfx.center(c.g, s, x + size - bw / 2 + 3, y - 2, Gfx.WHITE);
		}
		if (label) Gfx.center(c.g, Gfx.trim(a.name(), size + 12), x + size / 2, y + size + 3, Gfx.WHITE);
		c.hit(x, y, x + size, y + size, () -> open(a));
	}

	public static float ease(float t) {
		t = Math.max(0, Math.min(1, t));
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** Total unread messages, for the Messages icon. */
	public static int unread() {
		return MessageStore.totalUnread();
	}
}
