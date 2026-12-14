package dev.marsphone.apps;

import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.camera.PhotoStore;
import dev.marsphone.camera.PhotoStore.Photo;
import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Photos (gallery): a grid of thumbnails, a full-resolution viewer, and a fullscreen view that fills
 * the game window so you can check the real quality. Delete asks for a second tap.
 */
public final class PhotosApp implements PhoneApp {
	private enum Mode { GRID, VIEW, FULL }

	private static PhotosApp instance;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault());

	private Mode mode = Mode.GRID;
	private Photo open;
	private double scroll;
	private int maxScroll;
	private long deleteArmedAt;

	public PhotosApp() {
		instance = this;
	}

	@Override public String id() { return "photos"; }
	@Override public String name() { return "Photos"; }
	@Override public int color() { return 0xFFFFFFFF; }
	@Override public String icon() { return "photos"; }
	@Override public boolean lightBackground() { return mode == Mode.GRID; }
	@Override public int background() { return mode == Mode.GRID ? Gfx.CARD : Gfx.BLACK; }
	@Override public boolean fullscreen() { return mode == Mode.FULL; }

	@Override
	public void drawIcon(GuiGraphicsExtractor g, int x, int y, int size) {
		Gfx.rrect(g, x, y, x + size, y + size, Math.max(3, size / 4), Gfx.WHITE);
		int[] petals = {0xFFFF9500, 0xFFFFCC00, 0xFF34C759, 0xFF5AC8FA, 0xFF007AFF, 0xFFAF52DE, 0xFFFF2D55, 0xFFFF3B30};
		int cx = x + size / 2, cy = y + size / 2, r = Math.max(2, size / 7);
		for (int i = 0; i < petals.length; i++) {
			double a = Math.PI * 2 * i / petals.length;
			Gfx.circle(g, cx + (int) Math.round(Math.cos(a) * r * 1.3), cy + (int) Math.round(Math.sin(a) * r * 1.3), r, petals[i]);
		}
	}

	@Override
	public String modelState() {
		return "photos";
	}

	/** Opens the newest photo (from the camera's thumbnail). */
	public static void openLatest(PhoneOS os) {
		Photo p = PhotoStore.latest();
		os.open(instance);
		if (p != null) {
			instance.open = p;
			instance.mode = Mode.VIEW;
		}
	}

	@Override
	public void onClose(PhoneOS os) {
		PhotoStore.closeFull();
		mode = Mode.GRID;
		open = null;
	}

	@Override
	public boolean back(PhoneOS os) {
		switch (mode) {
			case FULL -> mode = Mode.VIEW;
			case VIEW -> {
				mode = Mode.GRID;
				open = null;
				PhotoStore.closeFull();
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	public void scroll(double amount) {
		scroll = Mth.clamp(scroll - amount * 18, 0, maxScroll);
	}

	@Override
	public void render(AppContext c) {
		if (mode != Mode.GRID && open != null) renderViewer(c);
		else renderGrid(c);
	}

	private void renderGrid(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		List<Photo> photos = PhotoStore.photos();
		int top = AppUi.bigTitle(c, "Photos", null, null);
		Gfx.text(g, photos.size() + (photos.size() == 1 ? " photo" : " photos"), c.x + 10, top - 2, Gfx.SEC);
		top += 10;
		int bottom = c.bottom();
		if (photos.isEmpty()) {
			Gfx.center(g, "No photos yet", c.cx(), top + 30, Gfx.SEC);
			AppUi.button(c, c.x + 24, top + 44, c.right() - 24, top + 60, "Open Camera", Gfx.BLUE, Gfx.WHITE,
				() -> c.os.open("camera"));
			return;
		}
		int cols = 3, gap = 1;
		int cell = (c.w - gap * (cols - 1)) / cols;
		int rows = (photos.size() + cols - 1) / cols;
		maxScroll = Math.max(0, rows * (cell + gap) - (bottom - top));
		for (int i = 0; i < photos.size(); i++) {
			Photo p = photos.get(i);
			int x1 = c.x + (i % cols) * (cell + gap);
			int y1 = top + (i / cols) * (cell + gap) - (int) scroll;
			if (y1 + cell <= top || y1 >= bottom) continue;
			Identifier tex = PhotoStore.thumb(p);
			if (tex != null) Gfx.imageCover(g, tex, p.thumbW, p.thumbH, x1, y1, x1 + cell, y1 + cell, top, bottom);
			else AppUi.loading(g, x1, y1, x1 + cell, y1 + cell, top, bottom);
			c.hitClipped(x1, y1, x1 + cell, y1 + cell, top, bottom, () -> {
				open = p;
				mode = Mode.VIEW;
			}, null);
		}
	}

	private void renderViewer(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = c.y + 18, bottom = c.bottom() - 26;
		// top bar
		Gfx.icon(g, "back", c.x + 10, c.y + 8, 1, Gfx.WHITE);
		c.hit(c.x, c.y, c.x + 28, c.y + 18, () -> back(c.os));
		Gfx.center(g, DATE.format(Instant.ofEpochMilli(open.time)), c.cx(), c.y + 4, Gfx.WHITE);

		Identifier full = c.interactive ? PhotoStore.full(open) : null;
		if (full != null) {
			Gfx.imageFit(g, full, PhotoStore.fullW(), PhotoStore.fullH(), c.x, top, c.right(), bottom, top, bottom);
		} else {
			Identifier thumb = PhotoStore.thumb(open);
			if (thumb != null) Gfx.imageFit(g, thumb, open.thumbW, open.thumbH, c.x, top, c.right(), bottom, top, bottom);
			if (c.interactive) Gfx.center(g, "Loading full resolution…", c.cx(), bottom - 12, 0xFFAAAAAA);
		}

		// bottom toolbar: size, fullscreen, delete
		int by = c.bottom() - 22;
		String size = open.width > 0 ? open.width + "×" + open.height : "";
		Gfx.text(g, size, c.x + 8, by + 7, 0xFFAAAAAA);
		int fx = c.cx() + 10;
		boolean fh = c.hover(fx - 9, by, fx + 9, by + 20);
		Gfx.icon(g, "expand", fx, by + 10, 1, fh ? Gfx.WHITE : 0xFFDDDDDD);
		c.hit(fx - 9, by, fx + 9, by + 20, () -> mode = Mode.FULL);
		int tx = c.right() - 14;
		boolean armed = System.currentTimeMillis() - deleteArmedAt < 3000;
		Gfx.icon(g, "trash", tx, by + 10, 1, armed ? Gfx.RED : 0xFFDDDDDD);
		if (armed) Gfx.text(g, "Tap again", tx - 10 - Gfx.width("Tap again"), by + 7, Gfx.RED);
		c.hit(tx - 9, by, tx + 9, by + 20, () -> {
			if (System.currentTimeMillis() - deleteArmedAt < 3000) {
				PhotoStore.delete(open);
				deleteArmedAt = 0;
				mode = Mode.GRID;
				open = null;
			} else {
				deleteArmedAt = System.currentTimeMillis();
			}
		});
	}

	/** The photo across the whole game window, at full resolution. Click anywhere to go back. */
	@Override
	public void renderFullscreen(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		g.fill(0, 0, c.w, c.h, 0xF5000000);
		if (open == null) {
			mode = Mode.GRID;
			return;
		}
		Identifier full = PhotoStore.full(open);
		if (full != null) Gfx.imageFit(g, full, PhotoStore.fullW(), PhotoStore.fullH(), 0, 0, c.w, c.h, 0, c.h);
		else Gfx.center(g, "Loading…", c.w / 2, c.h / 2, Gfx.WHITE);
		String hint = "Click to go back · " + (open.width > 0 ? open.width + "×" + open.height : "")
			+ " · " + PhotoCapture.folder().getFileName() + "/" + open.path.getFileName();
		Gfx.center(g, hint, c.w / 2, c.h - 12, 0xAAFFFFFF);
		c.hit(0, 0, c.w, c.h, () -> mode = Mode.VIEW);
	}
}
