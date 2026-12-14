package dev.marsphone.apps;

import dev.marsphone.camera.PhotoStore;
import dev.marsphone.camera.PhotoStore.Photo;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.Transport;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;

import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Photos: library grid, viewer (date, time and biome where it was taken), Send to… (shares the photo
 * with a Mars Phone contact in Messages) and delete.
 */
public final class PhotosApp implements PhoneApp {
	private static PhotosApp instance;
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US).withZone(ZoneId.systemDefault());

	private Photo open;
	private boolean share;
	private long deleteArmed;
	private double scroll, maxScroll;

	public PhotosApp() {
		instance = this;
	}

	@Override public String id() { return "photos"; }
	@Override public String name() { return "Photos"; }
	@Override public String icon() { return "app_photos"; }

	@Override
	public boolean darkStatusText() {
		return open == null;
	}

	public static void openPhoto(PhoneOS os, Photo p) {
		os.open(instance);
		instance.open = p;
		instance.share = false;
	}

	@Override
	public void onClose(PhoneOS os) {
		PhotoStore.dropPreviews();
	}

	@Override
	public boolean back(PhoneOS os) {
		if (share) {
			share = false;
			return true;
		}
		if (open != null) {
			open = null;
			return true;
		}
		return false;
	}

	@Override
	public void scroll(double amount) {
		scroll = AppUi.clamp(scroll - amount * 46, 0, maxScroll);
	}

	@Override
	public void render(Ctx x) {
		if (open != null) viewer(x);
		else library(x);
	}

	private void library(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		List<Photo> photos = PhotoStore.photos();
		AppUi.largeTitle(x, "Library", 92);
		c.text(photos.size() + (photos.size() == 1 ? " Photo" : " Photos"), 20, 134, 14, Canvas.REGULAR, AppUi.GRAY);
		double top = 160, bottom = Ctx.H;
		if (photos.isEmpty()) {
			c.textC("No Photos", Ctx.W / 2, 330, 20, Canvas.SEMIBOLD, 0xFF3C3C43);
			AppUi.pill(x, Ctx.W / 2, 364, "Open Camera", AppUi.BLUE, 0xFFFFFFFF, () -> x.os.open("camera"));
			return;
		}
		double gap = 2, cell = (Ctx.W - gap * 2) / 3;
		maxScroll = Math.max(0, ((photos.size() + 2) / 3) * (cell + gap) - (bottom - top) + 40);
		c.clipRect(0, top, Ctx.W, bottom - top);
		for (int i = 0; i < photos.size(); i++) {
			Photo p = photos.get(i);
			double px = (i % 3) * (cell + gap), py = top + (i / 3) * (cell + gap) - scroll;
			if (py + cell < top || py > bottom) continue;
			BufferedImage t = PhotoStore.thumb(p);
			if (t != null) c.cover(t, px, py, cell, cell, 0);
			else c.fill(px, py, cell, cell, 0xFFE5E5EA);
			x.hitIn(px, py, cell, cell, top, bottom, () -> open = p, null);
		}
		c.unclip();
	}

	private void viewer(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFF000000);
		BufferedImage img = PhotoStore.preview(open);
		if (img != null) c.fit(img, 0, 120, Ctx.W, Ctx.H - 230, 0);
		else c.textC("Loading…", Ctx.W / 2, Ctx.H / 2, 15, Canvas.MEDIUM, 0x99FFFFFF);

		AppUi.backButton(x, null, 0xFFFFFFFF, () -> open = null);
		PhotoStore.Meta meta = open.meta();
		c.textC(DAY.format(Instant.ofEpochMilli(open.time)), Ctx.W / 2, 60, 16, Canvas.BOLD, 0xFFFFFFFF);
		String sub = AppUi.time(open.time) + (meta.biome.isEmpty() ? "" : " · " + meta.biome);
		c.textC(sub, Ctx.W / 2, 82, 12, Canvas.MEDIUM, 0xB3FFFFFF);

		double by = Ctx.H - 70;
		AppUi.iconButton(x, "g_share", 44, by, 26, AppUi.BLUE, () -> share = true);
		String size = meta.w > 0 ? meta.w + " × " + meta.h : "";
		c.textC(size, Ctx.W / 2, by - 8, 13, Canvas.MEDIUM, 0x99FFFFFF);
		boolean armed = System.currentTimeMillis() - deleteArmed < 3000;
		if (armed) c.textR("Tap again to delete", Ctx.W - 70, by - 8, 13, Canvas.MEDIUM, AppUi.RED);
		AppUi.iconButton(x, "g_trash", Ctx.W - 44, by, 26, armed ? AppUi.RED : AppUi.BLUE, () -> {
			if (System.currentTimeMillis() - deleteArmed < 3000) {
				PhotoStore.delete(open);
				open = null;
				deleteArmed = 0;
			} else {
				deleteArmed = System.currentTimeMillis();
			}
		});
		if (share) sendTo(x);
	}

	/** "Send to…" sheet: your Mars Phone contacts. */
	private void sendTo(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0x55000000);
		x.hit(0, 0, Ctx.W, Ctx.H, () -> share = false);
		List<Contact> list = new ArrayList<>();
		for (Contact ct : MessageStore.contacts()) if (ct.hasMod) list.add(ct);
		double rowH = 52, listH = Math.max(1, list.size()) * rowH;
		double h = 78 + listH + 40, y0 = Ctx.H - h;
		c.rrect(8, y0, Ctx.W - 16, h + 30, 26, 0xFFF2F2F7);
		x.hit(8, y0, Ctx.W - 16, h, () -> {});
		c.rrect(Ctx.W / 2 - 18, y0 + 8, 36, 5, 2.5, 0xFFC7C7CC);
		c.text("Send to…", 26, y0 + 28, 17, Canvas.BOLD, AppUi.TEXT);
		double ly = y0 + 64;
		c.rrect(22, ly, Ctx.W - 44, listH, 14, 0xFFFFFFFF);
		if (list.isEmpty()) {
			c.text("No Mars Phone contacts yet", 40, ly + 16, 15, Canvas.REGULAR, AppUi.GRAY);
			return;
		}
		for (int i = 0; i < list.size(); i++) {
			Contact ct = list.get(i);
			double ry = ly + i * rowH;
			if (x.hover(22, ry, Ctx.W - 44, rowH)) c.fill(22, ry, Ctx.W - 44, rowH, 0x0F000000);
			c.rrect(36, ry + 12, 28, 28, 7, AppUi.BLUE);
			c.iconC("g_person", 50, ry + 26, 18, 0xFFFFFFFF);
			c.text(ct.name, 78, ry + 16, 16, Canvas.REGULAR, AppUi.TEXT);
			if (i < list.size() - 1) c.fill(78, ry + rowH - 0.6, Ctx.W - 100, 0.6, AppUi.SEP);
			x.hit(22, ry, Ctx.W - 44, rowH, () -> {
				BufferedImage img = PhotoStore.preview(open);
				if (img == null) return;
				if (Transport.sendPhoto(ct.id, ct.name, img) != null) Notifications.toast("Sending to " + ct.name + "…");
				share = false;
			});
		}
	}
}
