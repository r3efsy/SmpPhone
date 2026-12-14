package dev.marsphone.ui;

import dev.marsphone.apps.AppRegistry;
import dev.marsphone.apps.PhoneApp;
import dev.marsphone.camera.PhotoStore;
import dev.marsphone.msg.CallManager;
import dev.marsphone.msg.MessageStore;

import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The phone's operating system shell, drawn with Java2D onto the screen texture of the 3D phone.
 * Home screen, status bar (clock, Dynamic Island with the green call pill, signal/wifi/battery),
 * the open app, in-phone notification banners, toasts, Notification Center (tap the clock),
 * the home indicator, and input routing (taps, right-clicks, scrolling, the text field).
 */
public final class PhoneOS {
	private record Hit(double x, double y, double w, double h, Runnable left, Runnable right) {
		boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	private PhoneApp app;
	private long openedAt;
	private final List<Hit> hits = new ArrayList<>();
	private List<Hit> clickable = new ArrayList<>();
	private double mx = -1, my = -1;
	private boolean notificationCenter;

	// the single text field
	private String fieldKey, drawnKey;
	private final StringBuilder field = new StringBuilder();
	private Consumer<String> fieldSubmit;
	private boolean fieldFocused;

	/* =========================== navigation =========================== */

	public PhoneApp app() {
		return app;
	}

	public void open(String id) {
		open(AppRegistry.get(id));
	}

	public void open(PhoneApp next) {
		notificationCenter = false;
		if (next == app) return;
		if (app != null) app.onClose(this);
		app = next;
		openedAt = System.currentTimeMillis();
		fieldFocused = false;
		if (app != null) app.onOpen(this);
	}

	public void home() {
		open((PhoneApp) null);
	}

	public void back() {
		if (notificationCenter) {
			notificationCenter = false;
			return;
		}
		if (app != null && !app.back(this)) home();
	}

	public void onPutAway() {
		fieldFocused = false;
		notificationCenter = false;
	}

	/* =========================== input =========================== */

	void addHit(double x, double y, double w, double h, Runnable left, Runnable right) {
		hits.add(new Hit(x, y, w, h, left, right));
	}

	/** Pointer position in screen points (or -1 when off the phone). */
	public void hover(double x, double y) {
		mx = x;
		my = y;
	}

	public boolean click(double x, double y, int button) {
		for (int i = clickable.size() - 1; i >= 0; i--) {
			Hit h = clickable.get(i);
			if (!h.contains(x, y)) continue;
			Runnable r = button == 1 && h.right() != null ? h.right() : button == 0 ? h.left() : null;
			if (r == null) continue;
			Notifications.click();
			r.run();
			return true;
		}
		fieldFocused = false; // tapping elsewhere closes the keyboard
		return false;
	}

	public void scroll(double amount) {
		if (app != null && !notificationCenter) app.scroll(amount);
	}

	public boolean keyPressed(int key) {
		return app != null && app.keyPressed(key);
	}

	/* ---------- text field ---------- */

	void declareField(String key, Consumer<String> onSubmit) {
		if (!key.equals(fieldKey)) {
			fieldKey = key;
			field.setLength(0);
		}
		drawnKey = key;
		fieldSubmit = onSubmit;
	}

	String fieldValue() {
		return field.toString();
	}

	boolean fieldFocused() {
		return fieldFocused;
	}

	void focusField() {
		fieldFocused = true;
	}

	/** True while a text field is on screen and focused: keys go to it (so K types a "k"). */
	public boolean typing() {
		return fieldFocused && drawnKey != null;
	}

	public void unfocus() {
		fieldFocused = false;
	}

	/** Puts text in a field (editing a message) and focuses it. */
	public void setField(String key, String text) {
		fieldKey = key;
		field.setLength(0);
		field.append(text);
		fieldFocused = true;
	}

	public String fieldText() {
		return field.toString();
	}

	public void clearField() {
		field.setLength(0);
	}

	public void type(String s) {
		if (!typing()) return;
		if (field.length() + s.length() <= 600) field.append(s);
	}

	public void backspace(boolean word) {
		if (!typing() || field.isEmpty()) return;
		if (word) {
			int i = field.length() - 1;
			while (i > 0 && field.charAt(i - 1) != ' ') i--;
			field.setLength(Math.max(0, i));
		} else {
			field.setLength(field.length() - 1);
		}
	}

	public void submit() {
		if (typing() && fieldSubmit != null) fieldSubmit.accept(field.toString());
	}

	/* =========================== rendering =========================== */

	public void render(Canvas c) {
		hits.clear();
		drawnKey = null;
		Ctx x = new Ctx(c, this, mx, my);

		// app (with a short zoom-in when it opens) or home screen
		float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
		float ease = 1 - (1 - t) * (1 - t) * (1 - t);
		if (app != null) {
			c.fill(0, 0, Canvas.W, Canvas.H, 0xFF000000);
			if (ease < 1) {
				double s = 0.9 + 0.1 * ease;
				c.g.translate(Canvas.W / 2.0, Canvas.H / 2.0);
				c.g.scale(s, s);
				c.g.translate(-Canvas.W / 2.0, -Canvas.H / 2.0);
				c.alpha(ease);
			}
			app.render(x);
			if (ease < 1) {
				c.opaque();
				c.g.setTransform(new java.awt.geom.AffineTransform());
				c.g.scale(Canvas.SCALE, Canvas.SCALE);
			}
		} else {
			home(x);
		}

		boolean dark = app != null && app.darkStatusText() && !notificationCenter;
		if (notificationCenter) notificationCenter(x);
		statusBar(x, dark);
		banner(x);
		toast(c);
		if (app != null || notificationCenter) {
			int bar = dark ? 0xFF000000 : 0xFFFFFFFF;
			c.rrect(Canvas.W / 2.0 - 67, Canvas.H - 13, 134, 5, 2.5, bar);
			x.hit(Canvas.W / 2.0 - 90, Canvas.H - 30, 180, 30, this::home);
		}
		// round the screen's corners into the bezel
		cornerMask(c, 48, 0xFF0B0B0C);
		clickable = new ArrayList<>(hits);
		if (drawnKey == null) fieldFocused = false;
	}

	private static void cornerMask(Canvas c, double r, int color) {
		java.awt.geom.Area outside = new java.awt.geom.Area(new java.awt.geom.Rectangle2D.Double(-1, -1, Canvas.W + 2, Canvas.H + 2));
		outside.subtract(new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Double(0, 0, Canvas.W, Canvas.H, r * 2, r * 2)));
		c.g.setColor(Canvas.color(color));
		c.g.fill(outside);
	}

	private void statusBar(Ctx x, boolean dark) {
		Canvas c = x.c;
		int fg = dark ? 0xFF000000 : 0xFFFFFFFF;
		LocalTime now = LocalTime.now();
		int h12 = now.getHour() % 12 == 0 ? 12 : now.getHour() % 12;
		String time = h12 + ":" + String.format("%02d", now.getMinute());
		c.textC(time, 64, 17, 16.5f, Canvas.SEMIBOLD, fg);
		x.hit(20, 0, 100, 48, () -> notificationCenter = !notificationCenter);

		// Dynamic Island (green call pill while a call runs and FaceTime isn't on screen)
		double iw = 124, ih = 36, ix = (Canvas.W - iw) / 2, iy = 11;
		boolean callPill = CallManager.inCall() && (app == null || !"facetime".equals(app.id()));
		if (callPill) {
			iw = 150;
			ix = (Canvas.W - iw) / 2;
			c.rrect(ix, iy, iw, ih, ih / 2, 0xFF000000);
			c.rrect(ix + 10, iy + 9, 52, 18, 9, 0xFF30D158);
			c.iconC("g_video", ix + 23, iy + 18, 12, 0xFFFFFFFF);
			c.text(CallManager.state() == CallManager.State.ACTIVE ? CallManager.timer() : "…", ix + 32, iy + 11, 11, Canvas.SEMIBOLD, 0xFFFFFFFF);
			x.hit(ix, iy, iw, ih, () -> open("facetime"));
		} else {
			c.rrect(ix, iy, iw, ih, ih / 2, 0xFF000000);
		}
		c.circle(ix + iw - 18, iy + ih / 2, 5, 0xFF141428);

		// signal, wifi, battery
		double rx = Canvas.W - 30;
		c.rrect(rx - 25, 20, 25, 12, 3.5, Canvas.withAlpha(fg, 0.4f));
		c.rrect(rx - 23, 22, 18, 8, 2, fg);
		c.rrect(rx + 1, 24, 2, 4, 1, Canvas.withAlpha(fg, 0.4f));
		if (dev.marsphone.msg.Relay.enabled() && !dev.marsphone.msg.Relay.connected()) {
			// like a real phone with no signal
			c.textR(dev.marsphone.msg.Relay.status() == dev.marsphone.msg.Relay.Status.CONNECTING ? "Searching…" : "No Service",
				rx - 32, 18, 13.5f, Canvas.SEMIBOLD, fg);
		} else {
			c.iconC("g_wifi", rx - 40, 26, 17, fg);
			for (int i = 0; i < 4; i++) {
				double bh = 4 + i * 2.6;
				c.rrect(rx - 76 + i * 5, 31 - bh, 3.2, bh, 1, fg);
			}
		}
	}

	private void banner(Ctx x) {
		Notifications.Banner b = Notifications.banner();
		if (b == null || notificationCenter) return;
		if (app instanceof dev.marsphone.apps.MessagesApp m && b.from() != null && b.from().equals(m.openPeer())) return;
		Canvas c = x.c;
		long age = System.currentTimeMillis() - b.at();
		float t = Math.min(1f, age / 260f);
		if (age > Notifications.BANNER_MS - 300) t = (Notifications.BANNER_MS - age) / 300f;
		float e = 1 - (1 - t) * (1 - t);
		double y = 8 + (1 - e) * -90;
		double bx = 10, bw = Canvas.W - 20, bh = 70;
		c.rrect(bx, y, bw, bh, 22, 0xF2F4F4F7);
		if (b.from() != null) c.head(b.from(), b.title(), bx + 14, y + 13, 42);
		else c.icon("app_messages", bx + 14, y + 13, 42, 0);
		c.text(c.trim(b.title(), bw - 120, 15, Canvas.SEMIBOLD), bx + 66, y + 15, 15, Canvas.SEMIBOLD, 0xFF000000);
		c.textR("now", bx + bw - 14, y + 16, 13, Canvas.REGULAR, 0xFF8E8E93);
		c.text(c.trim(b.text(), bw - 84, 15, Canvas.REGULAR), bx + 66, y + 37, 15, Canvas.REGULAR, 0xFF1C1C1E);
		if (b.from() != null) {
			java.util.UUID from = b.from();
			String name = b.title();
			x.hit(bx, y, bw, bh, () -> {
				Notifications.dismissBanner();
				if (b.text().startsWith("Incoming FaceTime")) open("facetime");
				else dev.marsphone.apps.MessagesApp.openThread(this, from, name);
			});
		}
	}

	private void toast(Canvas c) {
		String t = Notifications.toast();
		if (t == null) return;
		long age = Notifications.toastAge();
		float a = age < 150 ? age / 150f : age > Notifications.TOAST_MS - 300 ? (Notifications.TOAST_MS - age) / 300f : 1f;
		double w = c.width(t, 14, Canvas.MEDIUM) + 32;
		c.alpha(Math.max(0, a));
		c.rrect((Canvas.W - w) / 2, Canvas.H - 120, w, 36, 18, 0xE6202024);
		c.textC(t, Canvas.W / 2.0, Canvas.H - 111, 14, Canvas.MEDIUM, 0xFFFFFFFF);
		c.opaque();
	}

	private void notificationCenter(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Canvas.W, Canvas.H, 0xF0101014);
		c.textC(LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", "
			+ LocalDate.now().getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + LocalDate.now().getDayOfMonth(),
			Canvas.W / 2.0, 70, 18, Canvas.SEMIBOLD, 0xFFFFFFFF);
		LocalTime now = LocalTime.now();
		c.textC((now.getHour() % 12 == 0 ? 12 : now.getHour() % 12) + ":" + String.format("%02d", now.getMinute()),
			Canvas.W / 2.0, 92, 78, Canvas.SEMIBOLD, 0xFFFFFFFF);
		double y = 210;
		var list = Notifications.history();
		if (list.isEmpty()) {
			c.textC("No Older Notifications", Canvas.W / 2.0, y + 20, 15, Canvas.MEDIUM, 0xFF8E8E93);
			return;
		}
		c.text("Notification Centre", 22, y - 34, 20, Canvas.BOLD, 0xFFFFFFFF);
		c.textR("Clear", Canvas.W - 22, y - 30, 15, Canvas.MEDIUM, 0xFF8E8E93);
		x.hit(Canvas.W - 80, y - 40, 70, 30, Notifications::clearHistory);
		for (Notifications.Banner b : list) {
			if (y > Canvas.H - 100) break;
			c.rrect(12, y, Canvas.W - 24, 66, 20, 0xCC2C2C2E);
			if (b.from() != null) c.head(b.from(), b.title(), 26, y + 12, 40);
			else c.icon("app_messages", 26, y + 12, 40, 0);
			c.text(c.trim(b.title(), 200, 15, Canvas.SEMIBOLD), 78, y + 13, 15, Canvas.SEMIBOLD, 0xFFFFFFFF);
			c.textR(dev.marsphone.apps.AppUi.ago(b.at()), Canvas.W - 28, y + 14, 13, Canvas.REGULAR, 0xFF8E8E93);
			c.text(c.trim(b.text(), Canvas.W - 120, 14, Canvas.REGULAR), 78, y + 35, 14, Canvas.REGULAR, 0xFFD1D1D6);
			if (b.from() != null) {
				java.util.UUID from = b.from();
				String name = b.title();
				x.hit(12, y, Canvas.W - 24, 66, () -> dev.marsphone.apps.MessagesApp.openThread(this, from, name));
			}
			y += 74;
		}
	}

	/* =========================== home screen =========================== */

	private void home(Ctx x) {
		Canvas c = x.c;
		c.backdrop(wallpaper());

		String[] grid = {"facetime", "contacts", "clock", "photos"};
		String[] dock = {"camera", "messages", "settings"};
		double icon = 62, colW = (Canvas.W - 28) / 4.0;
		for (int i = 0; i < grid.length; i++) {
			PhoneApp a = AppRegistry.get(grid[i]);
			if (a == null) continue;
			double ix = 14 + i * colW + (colW - icon) / 2;
			appIcon(x, a, ix, 72, icon, true);
		}

		// widget: latest photo, like the media widget on a real home screen
		double wy = 182, wh = 420;
		PhotoStore.Photo p = PhotoStore.latest();
		BufferedImage img = p == null ? null : PhotoStore.preview(p);
		c.rrect(22, wy, Canvas.W - 44, wh, 24, 0x33FFFFFF);
		if (img != null) {
			c.cover(img, 22, wy, Canvas.W - 44, wh, 24);
			c.gradient(22, wy + wh - 80, Canvas.W - 44, 80, 0x00000000, 0x99000000);
			c.text("Memories", 40, wy + wh - 50, 13, Canvas.SEMIBOLD, 0xCCFFFFFF);
			c.text(PhotoStore.pretty(p.meta().biome).isEmpty() ? "Recent" : p.meta().biome, 40, wy + wh - 32, 18, Canvas.BOLD, 0xFFFFFFFF);
			x.hit(22, wy, Canvas.W - 44, wh, () -> dev.marsphone.apps.PhotosApp.openPhoto(this, p));
		} else {
			c.icon("app_photos", Canvas.W / 2.0 - 30, wy + 110, 60, 0);
			c.textC("Take a photo with Camera", Canvas.W / 2.0, wy + 186, 15, Canvas.MEDIUM, 0xDDFFFFFF);
			x.hit(22, wy, Canvas.W - 44, wh, () -> open("camera"));
		}
		c.text("Photos", 28, wy + wh + 8, 12, Canvas.MEDIUM, 0xDDFFFFFF);

		// search pill
		double sy = Canvas.H - 160;
		c.rrect(Canvas.W / 2.0 - 46, sy, 92, 30, 15, 0x4DFFFFFF);
		c.iconC("g_search", Canvas.W / 2.0 - 22, sy + 15, 12, 0xFFFFFFFF);
		c.text("Search", Canvas.W / 2.0 - 12, sy + 7, 13, Canvas.MEDIUM, 0xFFFFFFFF);

		// dock
		double dy = Canvas.H - 116, dh = 92;
		c.rrect(12, dy, Canvas.W - 24, dh, 34, 0x4DFFFFFF);
		double dcol = (Canvas.W - 24) / (double) dock.length;
		for (int i = 0; i < dock.length; i++) {
			PhoneApp a = AppRegistry.get(dock[i]);
			if (a == null) continue;
			appIcon(x, a, 12 + i * dcol + (dcol - icon) / 2, dy + (dh - icon) / 2, icon, false);
		}
	}

	private static BufferedImage wallpaper;

	/** Martian dusk wallpaper, drawn once. */
	private static BufferedImage wallpaper() {
		if (wallpaper != null) return wallpaper;
		BufferedImage img = new BufferedImage(Canvas.PX_W, Canvas.PX_H, BufferedImage.TYPE_INT_ARGB);
		Canvas c = new Canvas();
		c.begin(img);
		c.gradient(0, 0, Canvas.W, Canvas.H, 0xFF120C26, 0xFF8E3A2A);
		c.circle(Canvas.W + 40, Canvas.H + 60, 330, 0x40F08A4B);
		c.circle(Canvas.W - 10, Canvas.H - 10, 230, 0xFFB94A2C);
		for (int i = 0; i < 40; i++) {
			double sx = (i * 97L % 390), sy = 60 + (i * 53L % 360);
			c.circle(sx, sy, i % 5 == 0 ? 1.4 : 0.8, 0x99FFFFFF);
		}
		c.end();
		return wallpaper = img;
	}

	private void appIcon(Ctx x, PhoneApp a, double ix, double iy, double size, boolean label) {
		Canvas c = x.c;
		boolean hover = x.hover(ix, iy, size, size);
		c.icon(a.icon(), ix, iy, size, 0);
		if (hover) c.rrect(ix, iy, size, size, size * 0.225, 0x26000000);
		int badge = a.badge();
		if (badge > 0) {
			String s = badge > 99 ? "99+" : String.valueOf(badge);
			double bw = Math.max(24, c.width(s, 14, Canvas.MEDIUM) + 14);
			c.rrect(ix + size - bw + 8, iy - 8, bw, 24, 12, 0xFFFF3B30);
			c.textC(s, ix + size - bw / 2 + 8, iy - 4, 14, Canvas.MEDIUM, 0xFFFFFFFF);
		}
		if (label) {
			String name = c.trim(a.name(), size + 24, 12, Canvas.MEDIUM);
			c.textC(name, ix + size / 2 + 0.6, iy + size + 7.6, 12, Canvas.MEDIUM, 0x66000000);
			c.textC(name, ix + size / 2, iy + size + 7, 12, Canvas.MEDIUM, 0xFFFFFFFF);
		}
		x.hit(ix, iy, size, size, () -> open(a));
	}

	public static int unread() {
		return MessageStore.totalUnread();
	}
}
