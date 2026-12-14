package dev.marsphone.apps;

import dev.marsphone.camera.PhotoStore;
import dev.marsphone.gif.GifCache;
import dev.marsphone.gif.GifSearch;
import dev.marsphone.msg.CallManager;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.MessageStore.Convo;
import dev.marsphone.msg.MessageStore.Msg;
import dev.marsphone.msg.Transport;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * iMessage-style Messages: conversation list, threads with blue/gray bubbles, GIFs and photos,
 * "Delivered" / "Read 6:29 PM" receipts, edit and undo send (click or right-click your bubble),
 * a GIF picker (KLIPY/GIPHY search or paste a link) and a photo picker. Video icon starts FaceTime.
 */
public final class MessagesApp implements PhoneApp {
	private enum Mode { LIST, NEW, THREAD }

	private enum Sheet { NONE, PLUS, GIFS, PHOTOS, ACTIONS, VIEW }

	private static MessagesApp instance;
	private static final Map<String, BufferedImage> PHOTO_CACHE = new HashMap<>();

	private Mode mode = Mode.LIST;
	private Sheet sheet = Sheet.NONE;
	private UUID peer;
	private String peerName;
	private double scroll, maxScroll;
	private String actionFor, editing, viewing;
	private List<GifSearch.Result> gifs = new ArrayList<>();
	private String gifStatus = "";
	private PhoneOS os;

	public MessagesApp() {
		instance = this;
	}

	@Override public String id() { return "messages"; }
	@Override public String name() { return "Messages"; }
	@Override public String icon() { return "app_messages"; }
	@Override public int badge() { return MessageStore.totalUnread(); }

	@Override
	public void onOpen(PhoneOS os) {
		this.os = os;
	}

	public UUID openPeer() {
		return mode == Mode.THREAD ? peer : null;
	}

	public static boolean isReading(UUID from) {
		return instance != null && instance.os != null && instance.os.app() == instance && from.equals(instance.openPeer());
	}

	public static void openThread(PhoneOS os, UUID id, String name) {
		os.open(instance);
		instance.enter(id, name);
	}

	/** Marks the conversation read and sends a read receipt for their latest message. */
	public static void markRead(UUID id, String name) {
		Convo c = MessageStore.existingConvo(id);
		if (c == null) return;
		c.unread = 0;
		for (int i = c.msgs.size() - 1; i >= 0; i--) {
			Msg m = c.msgs.get(i);
			if (!m.mine) {
				if (!m.id.equals(c.readSent)) {
					c.readSent = m.id;
					Contact ct = MessageStore.contact(id);
					if (ct != null && ct.hasMod) Transport.read(id, name, m.id);
				}
				break;
			}
		}
		MessageStore.markDirty();
	}

	private void enter(UUID id, String name) {
		mode = Mode.THREAD;
		sheet = Sheet.NONE;
		peer = id;
		peerName = name;
		scroll = 0;
		editing = null;
		markRead(id, name);
	}

	@Override
	public boolean back(PhoneOS os) {
		if (sheet != Sheet.NONE) {
			sheet = Sheet.NONE;
			return true;
		}
		if (editing != null) {
			editing = null;
			os.clearField();
			return true;
		}
		if (mode != Mode.LIST) {
			mode = Mode.LIST;
			scroll = 0;
			return true;
		}
		return false;
	}

	@Override
	public void scroll(double amount) {
		if (mode == Mode.THREAD && sheet == Sheet.NONE) scroll = AppUi.clamp(scroll + amount * 46, 0, maxScroll);
		else scroll = AppUi.clamp(scroll - amount * 46, 0, maxScroll);
	}

	@Override
	public void render(Ctx x) {
		os = x.os;
		switch (mode) {
			case LIST -> list(x);
			case NEW -> newMessage(x);
			case THREAD -> thread(x);
		}
	}

	/* =========================== list =========================== */

	private void list(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		c.text("Edit", 20, 62, 17, Canvas.REGULAR, AppUi.BLUE);
		AppUi.iconButton(x, "g_plus", Ctx.W - 30, 72, 22, AppUi.BLUE, () -> {
			mode = Mode.NEW;
			scroll = 0;
		});
		AppUi.largeTitle(x, "Messages", 92);
		c.rrect(16, 140, Ctx.W - 32, 38, 11, 0xFFEEEEF0);
		c.iconC("g_search", 36, 159, 16, AppUi.GRAY);
		x.field("msg-search", 50, 140, Ctx.W - 80, 38, "Search", 17, AppUi.TEXT, s -> {});
		String filter = x.os.fieldText().toLowerCase();

		List<Convo> convos = new ArrayList<>();
		for (Convo cv : MessageStore.convos()) if (filter.isEmpty() || (cv.name != null && cv.name.toLowerCase().contains(filter))) convos.add(cv);
		double top = 190, bottom = Ctx.H - Ctx.BOTTOM, rowH = 78;
		if (convos.isEmpty()) {
			c.textC(filter.isEmpty() ? "No Messages" : "No Results", Ctx.W / 2, 330, 20, Canvas.SEMIBOLD, 0xFF3C3C43);
			if (filter.isEmpty()) c.textC("Tap + to message a contact.", Ctx.W / 2, 360, 15, Canvas.REGULAR, AppUi.GRAY);
			maxScroll = 0;
			return;
		}
		maxScroll = Math.max(0, convos.size() * rowH - (bottom - top));
		c.clipRect(0, top, Ctx.W, bottom - top);
		double y = top - scroll;
		for (Convo cv : convos) {
			if (y + rowH > top && y < bottom) {
				if (x.hover(0, Math.max(y, top), Ctx.W, rowH)) c.fill(0, y, Ctx.W, rowH, 0xFFF2F2F7);
				if (cv.unread > 0) c.circle(9, y + rowH / 2, 5, AppUi.BLUE);
				c.head(cv.peer, cv.name, 20, y + 12, 54);
				if (Gfx.online(cv.peer)) c.onlineDot(66, y + 58, 6, 0xFFFFFFFF);
				String when = AppUi.when(cv.last);
				double tw = c.width(when, 15, Canvas.REGULAR);
				c.text(c.trim(cv.name, Ctx.W - 140 - tw, 17, Canvas.SEMIBOLD), 88, y + 12, 17, Canvas.SEMIBOLD, AppUi.TEXT);
				c.textR(when, Ctx.W - 34, y + 13, 15, Canvas.REGULAR, AppUi.GRAY);
				c.iconC("g_chevron", Ctx.W - 20, y + 22, 12, 0xFFC4C4C6);
				List<String> lines = c.wrap(preview(cv), Ctx.W - 120, 15, Canvas.REGULAR);
				for (int i = 0; i < Math.min(2, lines.size()); i++) {
					String l = i == 1 && lines.size() > 2 ? c.trim(lines.get(1) + "…", Ctx.W - 120, 15, Canvas.REGULAR) : lines.get(i);
					c.text(l, 88, y + 36 + i * 19, 15, Canvas.REGULAR, AppUi.GRAY);
				}
				c.fill(88, y + rowH - 0.6, Ctx.W - 88, 0.6, AppUi.SEP);
				UUID id = cv.peer;
				String name = cv.name;
				x.hitIn(0, y, Ctx.W, rowH, top, bottom, () -> enter(id, name), null);
			}
			y += rowH;
		}
		c.unclip();
	}

	private static String preview(Convo cv) {
		if (cv.msgs.isEmpty()) return "";
		Msg m = cv.msgs.get(cv.msgs.size() - 1);
		if (m.deleted) return m.mine ? "You unsent a message" : "Message unsent";
		if (m.gif != null) return "GIF";
		if (m.photo != null) return "Photo";
		return m.text;
	}

	/* =========================== new message =========================== */

	private void newMessage(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		c.textC("New Message", Ctx.W / 2, 62, 17, Canvas.SEMIBOLD, AppUi.TEXT);
		c.textR("Cancel", Ctx.W - 18, 62, 17, Canvas.REGULAR, AppUi.BLUE);
		x.hit(Ctx.W - 90, 52, 90, 40, () -> mode = Mode.LIST);
		c.text("To:", 18, 106, 16, Canvas.REGULAR, AppUi.GRAY);
		c.fill(0, 134, Ctx.W, 0.6, AppUi.SEP);
		List<Contact> list = new ArrayList<>();
		for (Contact ct : MessageStore.contacts()) if (ct.hasMod) list.add(ct);
		if (list.isEmpty()) {
			c.textC("No contacts with Mars Phone yet", Ctx.W / 2, 220, 16, Canvas.MEDIUM, AppUi.GRAY);
			AppUi.pill(x, Ctx.W / 2, 250, "Open Contacts", AppUi.BLUE, 0xFFFFFFFF, () -> x.os.open("contacts"));
			return;
		}
		double y = 146;
		for (Contact ct : list) {
			if (y > Ctx.H - 90) break;
			if (x.hover(0, y, Ctx.W, 58)) c.fill(0, y, Ctx.W, 58, 0xFFF2F2F7);
			c.head(ct.id, ct.name, 18, y + 9, 40);
			c.text(ct.name, 72, y + 18, 17, Canvas.REGULAR, AppUi.TEXT);
			if (Gfx.online(ct.id)) c.circle(Ctx.W - 28, y + 29, 5, AppUi.GREEN);
			c.fill(72, y + 57.4, Ctx.W - 72, 0.6, AppUi.SEP);
			UUID id = ct.id;
			String name = ct.name;
			x.hit(0, y, Ctx.W, 58, () -> enter(id, name));
			y += 58;
		}
	}

	/* =========================== thread =========================== */

	private void thread(Ctx x) {
		Canvas c = x.c;
		Convo cv = MessageStore.convo(peer, peerName);
		Contact contact = MessageStore.contact(peer);
		boolean canSend = contact != null && contact.hasMod;
		if (cv.unread > 0) markRead(peer, peerName);

		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		double composerY = Ctx.H - Ctx.BOTTOM - 50;
		double top = 140, bottom = composerY - (editing != null ? 30 : 0) - 6;
		bubbles(x, cv, top, bottom);

		// header (translucent like iOS)
		c.fill(0, 0, Ctx.W, top, 0xF5F9F9F9);
		c.fill(0, top - 0.6, Ctx.W, 0.6, 0xFFD8D8DC);
		int unreadElse = MessageStore.totalUnread();
		AppUi.backButton(x, unreadElse > 0 ? String.valueOf(unreadElse) : null, AppUi.BLUE, () -> back(x.os));
		c.head(peer, peerName, Ctx.W / 2 - 27, 58, 54);
		if (Gfx.online(peer)) c.onlineDot(Ctx.W / 2 + 20, 106, 6, 0xFFF9F9F9);
		String title = c.trim(peerName, 200, 12, Canvas.MEDIUM);
		double tw = c.width(title, 12, Canvas.MEDIUM);
		c.text(title, Ctx.W / 2 - tw / 2 - 4, 116, 12, Canvas.MEDIUM, AppUi.TEXT);
		c.iconC("g_chevron", Ctx.W / 2 + tw / 2 + 5, 123, 9, AppUi.GRAY);
		x.hit(Ctx.W / 2 - 80, 54, 160, 80, () -> x.os.open("contacts"));
		AppUi.iconButton(x, "g_video", Ctx.W - 74, 86, 26, AppUi.BLUE, () -> {
			if (canSend) CallManager.start(peer, peerName);
		});
		AppUi.iconButton(x, "g_phone", Ctx.W - 30, 86, 22, AppUi.BLUE, () -> {
			if (canSend) CallManager.start(peer, peerName);
		});

		// composer
		c.fill(0, composerY - 8, Ctx.W, Ctx.H - composerY + 8, 0xFFFFFFFF);
		if (editing != null) {
			c.fill(0, composerY - 34, Ctx.W, 30, 0xFFF2F2F7);
			c.text("Editing", 18, composerY - 27, 14, Canvas.SEMIBOLD, AppUi.BLUE);
			c.textR("Cancel", Ctx.W - 18, composerY - 27, 14, Canvas.REGULAR, AppUi.RED);
			x.hit(Ctx.W - 90, composerY - 34, 90, 30, () -> {
				editing = null;
				x.os.clearField();
			});
		}
		if (!canSend) {
			c.textC(contact == null ? "Add them in Contacts to message" : "Waiting for them to accept…", Ctx.W / 2, composerY + 10, 14, Canvas.REGULAR, AppUi.GRAY);
		} else {
			boolean plusHover = x.hover(10, composerY, 38, 38);
			c.circle(29, composerY + 19, 17, plusHover ? 0xFFDCDCE0 : 0xFFEEEEF0);
			c.iconC("g_plus", 29, composerY + 19, 16, 0xFF8E8E93);
			if (editing == null) x.hit(10, composerY, 38, 38, () -> sheet = sheet == Sheet.PLUS ? Sheet.NONE : Sheet.PLUS);
			double fx = 56, fw = Ctx.W - fx - 12;
			c.rrect(fx, composerY + 1, fw, 36, 18, 0xFFFFFFFF);
			c.rrectStroke(fx, composerY + 1, fw, 36, 18, 1, 0xFFC7C7CC);
			String key = editing != null ? "edit:" + editing : "chat:" + peer;
			x.field(key, fx + 14, composerY + 1, fw - 52, 36, "iMessage", 17, AppUi.TEXT, this::submit);
			boolean ready = !x.os.fieldText().isBlank();
			if (ready) {
				c.circle(fx + fw - 19, composerY + 19, 14, AppUi.BLUE);
				c.iconC(editing != null ? "g_check" : "g_send", fx + fw - 19, composerY + 19, 15, 0xFFFFFFFF);
				x.hit(fx + fw - 36, composerY, 36, 38, () -> submit(x.os.fieldText()));
			} else {
				c.iconC("g_mic", fx + fw - 19, composerY + 19, 18, 0xFFAEAEB2);
			}
		}

		switch (sheet) {
			case PLUS -> plusMenu(x, composerY);
			case GIFS -> gifSheet(x);
			case PHOTOS -> photoSheet(x);
			case ACTIONS -> actions(x, cv);
			case VIEW -> photoView(x);
			default -> {
			}
		}
	}

	private void submit(String text) {
		if (text == null || text.isBlank() || os == null) return;
		if (editing != null) {
			Transport.edit(peer, peerName, MessageStore.find(MessageStore.existingConvo(peer), editing), text);
			editing = null;
		} else {
			String t = text.strip();
			if (t.startsWith("https://") && (t.toLowerCase().contains(".gif") || t.contains("giphy.com/media"))) Transport.sendGif(peer, peerName, t);
			else Transport.sendText(peer, peerName, t);
		}
		os.clearField();
		scroll = 0;
	}

	private record Laid(Msg m, List<String> lines, double w, double h, boolean gap, String stamp) {}

	private void bubbles(Ctx x, Convo cv, double top, double bottom) {
		Canvas c = x.c;
		double maxW = 262;
		List<Laid> laid = new ArrayList<>();
		Msg lastMine = null;
		for (Msg m : cv.msgs) if (m.mine) lastMine = m;
		double total = 12;
		Msg prev = null;
		for (Msg m : cv.msgs) {
			List<String> lines = List.of();
			double w, h;
			if (m.deleted) {
				w = 0;
				h = 20;
			} else if (m.gif != null || m.photo != null) {
				BufferedImage img = image(m);
				w = 210;
				h = img == null ? 160 : AppUi.clamp(w * img.getHeight() / img.getWidth(), 80, 300);
			} else {
				lines = c.wrap(m.text, maxW - 26, 17, Canvas.REGULAR);
				double lw = 0;
				for (String l : lines) lw = Math.max(lw, c.width(l, 17, Canvas.REGULAR));
				w = lw + 26;
				h = lines.size() * 21.5 + 16;
			}
			boolean gap = prev == null || prev.mine != m.mine;
			String stamp = prev == null || m.time - prev.time > 15 * 60_000 ? AppUi.when(m.time).equals(AppUi.time(m.time))
				? "Today " + AppUi.time(m.time) : AppUi.when(m.time) + " " + AppUi.time(m.time) : null;
			laid.add(new Laid(m, lines, w, h, gap, stamp));
			total += h + (gap ? 10 : 3) + (stamp != null ? 34 : 0) + (m.edited && !m.deleted ? 16 : 0) + (m == lastMine ? 18 : 0);
			prev = m;
		}
		maxScroll = Math.max(0, total - (bottom - top));
		scroll = Math.min(scroll, maxScroll);

		c.clipRect(0, top, Ctx.W, bottom - top);
		double y = bottom - 6 + scroll;
		for (int i = laid.size() - 1; i >= 0; i--) {
			Laid l = laid.get(i);
			Msg m = l.m();
			if (m == lastMine) {
				String s = statusText(m);
				c.textR(s, Ctx.W - 16, y - 15, 12, Canvas.MEDIUM, AppUi.GRAY);
				y -= 18;
			}
			if (m.edited && !m.deleted) {
				if (m.mine) c.textR("Edited", Ctx.W - 18, y - 15, 12, Canvas.MEDIUM, AppUi.BLUE);
				else c.text("Edited", 20, y - 15, 12, Canvas.MEDIUM, AppUi.GRAY);
				y -= 16;
			}
			double by = y - l.h();
			if (y > top - 400 && by < bottom) drawBubble(x, l, by, top, bottom);
			y = by - (l.gap() ? 10 : 3);
			if (l.stamp() != null) {
				c.textC(l.stamp(), Ctx.W / 2, y - 22, 11.5f, Canvas.MEDIUM, AppUi.GRAY);
				y -= 34;
			}
		}
		c.unclip();
	}

	private String statusText(Msg m) {
		if (m.deleted) return "";
		if (m.photo != null && m.progress < 100) return "Sending… " + m.progress + "%";
		return switch (m.status) {
			case MessageStore.READ -> "Read " + AppUi.time(m.readAt);
			case MessageStore.DELIVERED -> "Delivered";
			case MessageStore.SENT -> "Sent";
			default -> Transport.waitingFor(peer) ? "Not Delivered · they're offline" : "Sending…";
		};
	}

	private void drawBubble(Ctx x, Laid l, double y, double top, double bottom) {
		Canvas c = x.c;
		Msg m = l.m();
		if (m.deleted) {
			c.textC(m.mine ? "You unsent a message." : peerName + " unsent a message.", Ctx.W / 2, y + 2, 12.5f, Canvas.REGULAR, AppUi.GRAY);
			return;
		}
		double bx = m.mine ? Ctx.W - 14 - l.w() : 14;
		if (m.gif != null || m.photo != null) {
			BufferedImage img = image(m);
			if (img != null) c.cover(img, bx, y, l.w(), l.h(), 18);
			else {
				c.rrect(bx, y, l.w(), l.h(), 18, 0xFFE9E9EB);
				boolean failed = m.gif != null && GifCache.failed(m.gif);
				c.textC(failed ? "GIF unavailable" : "Loading…", bx + l.w() / 2, y + l.h() / 2 - 8, 13, Canvas.MEDIUM, AppUi.GRAY);
			}
			if (m.photo != null && m.mine && m.progress < 100) {
				c.rrect(bx + 12, y + l.h() - 18, l.w() - 24, 5, 2.5, 0x88FFFFFF);
				c.rrect(bx + 12, y + l.h() - 18, (l.w() - 24) * m.progress / 100.0, 5, 2.5, 0xFFFFFFFF);
			}
		} else {
			int bg = m.mine ? 0xFF1F8BFF : 0xFFE9E9EB, fg = m.mine ? 0xFFFFFFFF : 0xFF000000;
			c.rrect(bx, y, l.w(), l.h(), 18, bg);
			double ty = y + 8;
			for (String line : l.lines()) {
				c.text(line, bx + 13, ty, 17, Canvas.REGULAR, fg);
				ty += 21.5;
			}
		}
		String id = m.id;
		Runnable open = m.photo != null ? () -> {
			viewing = m.photo;
			sheet = Sheet.VIEW;
		} : m.mine ? () -> {
			actionFor = id;
			sheet = Sheet.ACTIONS;
		} : null;
		Runnable right = m.mine ? () -> {
			actionFor = id;
			sheet = Sheet.ACTIONS;
		} : null;
		if (open != null || right != null) x.hitIn(bx, y, l.w(), l.h(), top, bottom, open, right);
	}

	private static BufferedImage image(Msg m) {
		if (m.gif != null) {
			GifCache.Anim a = GifCache.get(m.gif);
			return a == null ? null : a.frame();
		}
		if (m.photo != null) {
			return PHOTO_CACHE.computeIfAbsent(m.photo, p -> PhotoStore.load(Path.of(p), 600));
		}
		return null;
	}

	/* ---------- sheets ---------- */

	private void dim(Ctx x) {
		x.c.fill(0, 0, Ctx.W, Ctx.H, 0x66000000);
		x.hit(0, 0, Ctx.W, Ctx.H, () -> sheet = Sheet.NONE);
	}

	private void plusMenu(Ctx x, double composerY) {
		Canvas c = x.c;
		dim(x);
		double w = 220, h = 112, mx = 12, my = composerY - h - 10;
		c.rrect(mx, my, w, h, 16, 0xF7F7F7FA);
		String[][] rows = {{"g_gif", "GIFs"}, {"g_camera", "Photos"}};
		for (int i = 0; i < rows.length; i++) {
			double ry = my + 4 + i * 52;
			if (x.hover(mx, ry, w, 52)) c.rrect(mx + 4, ry, w - 8, 52, 12, 0x14000000);
			c.circle(mx + 32, ry + 26, 17, i == 0 ? 0xFFAF52DE : 0xFF34C759);
			c.iconC(rows[i][0], mx + 32, ry + 26, 18, 0xFFFFFFFF);
			c.text(rows[i][1], mx + 62, ry + 16, 17, Canvas.REGULAR, AppUi.TEXT);
			int idx = i;
			x.hit(mx, ry, w, 52, () -> {
				if (idx == 0) openGifs();
				else {
					sheet = Sheet.PHOTOS;
					scroll = 0;
				}
			});
		}
	}

	private void openGifs() {
		sheet = Sheet.GIFS;
		gifs = new ArrayList<>();
		scroll = 0;
		if (GifSearch.available()) search("");
	}

	private void search(String q) {
		gifStatus = "Searching…";
		GifSearch.search(q, r -> {
			gifs = r;
			gifStatus = r.isEmpty() ? "No GIFs found" : "";
		}, err -> gifStatus = err);
	}

	private void sheetFrame(Ctx x, String title, double height) {
		Canvas c = x.c;
		dim(x);
		double y = Ctx.H - height;
		c.rrect(0, y, Ctx.W, height + 40, 22, 0xFFF2F2F7);
		x.hit(0, y, Ctx.W, height, () -> {});
		c.rrect(Ctx.W / 2 - 18, y + 7, 36, 5, 2.5, 0xFFC7C7CC);
		c.text(title, 20, y + 22, 20, Canvas.BOLD, AppUi.TEXT);
		c.textR("Done", Ctx.W - 20, y + 25, 17, Canvas.SEMIBOLD, AppUi.BLUE);
		x.hit(Ctx.W - 90, y + 14, 90, 36, () -> sheet = Sheet.NONE);
	}

	private void gifSheet(Ctx x) {
		Canvas c = x.c;
		double h = 560, y0 = Ctx.H - h;
		sheetFrame(x, "GIFs", h);
		c.rrect(16, y0 + 60, Ctx.W - 32, 38, 11, 0xFFE3E3E8);
		c.iconC("g_search", 36, y0 + 79, 16, AppUi.GRAY);
		x.field("gif:" + peer, 50, y0 + 60, Ctx.W - 80, 38,
			GifSearch.available() ? "Search " + GifSearch.provider() + " or paste a link" : "Paste a GIF link (https://…)", 16, AppUi.TEXT, this::gifSubmit);
		double top = y0 + 108, bottom = Ctx.H - 10;
		if (!GifSearch.available()) {
			double ty = top + 20;
			for (String line : c.wrap("Paste any GIF link and press Enter. To search, add a free KLIPY key (or a GIPHY key) in Settings — Tenor's API shut down in June 2026.", Ctx.W - 60, 15, Canvas.REGULAR)) {
				c.textC(line, Ctx.W / 2, ty, 15, Canvas.REGULAR, AppUi.GRAY);
				ty += 21;
			}
			AppUi.pill(x, Ctx.W / 2, ty + 16, "Open Settings", AppUi.BLUE, 0xFFFFFFFF, () -> x.os.open("settings"));
			return;
		}
		if (!gifStatus.isEmpty()) c.textC(gifStatus, Ctx.W / 2, top + 10, 14, Canvas.MEDIUM, AppUi.GRAY);
		double gap = 4, cell = (Ctx.W - 24 - gap) / 2;
		int rows = (gifs.size() + 1) / 2;
		maxScroll = Math.max(0, rows * (cell * 0.8 + gap) - (bottom - top));
		c.clipRect(0, top, Ctx.W, bottom - top);
		for (int i = 0; i < gifs.size(); i++) {
			GifSearch.Result r = gifs.get(i);
			double gx = 12 + (i % 2) * (cell + gap), gy = top + (i / 2) * (cell * 0.8 + gap) - scroll;
			if (gy + cell * 0.8 < top || gy > bottom) continue;
			GifCache.Anim a = GifCache.get(r.preview());
			if (a != null) c.cover(a.frame(), gx, gy, cell, cell * 0.8, 10);
			else c.rrect(gx, gy, cell, cell * 0.8, 10, 0xFFE3E3E8);
			x.hitIn(gx, gy, cell, cell * 0.8, top, bottom, () -> {
				Transport.sendGif(peer, peerName, r.url());
				sheet = Sheet.NONE;
				scroll = 0;
			}, null);
		}
		c.unclip();
	}

	private void gifSubmit(String text) {
		String t = text == null ? "" : text.strip();
		if (t.isEmpty()) return;
		if (t.startsWith("https://")) {
			if (Transport.sendGif(peer, peerName, t) != null) {
				sheet = Sheet.NONE;
				os.clearField();
			} else Notifications.toast("Not a valid link");
		} else if (GifSearch.available()) {
			search(t);
		} else {
			Notifications.toast("Paste a GIF link, or add a key in Settings");
		}
	}

	private void photoSheet(Ctx x) {
		Canvas c = x.c;
		double h = 520, y0 = Ctx.H - h;
		sheetFrame(x, "Photos", h);
		List<PhotoStore.Photo> photos = PhotoStore.photos();
		double top = y0 + 60, bottom = Ctx.H - 10;
		if (photos.isEmpty()) {
			c.textC("No photos yet — take one with Camera", Ctx.W / 2, top + 30, 15, Canvas.REGULAR, AppUi.GRAY);
			return;
		}
		double gap = 2, cell = (Ctx.W - gap * 2) / 3;
		maxScroll = Math.max(0, ((photos.size() + 2) / 3) * (cell + gap) - (bottom - top));
		c.clipRect(0, top, Ctx.W, bottom - top);
		for (int i = 0; i < photos.size(); i++) {
			PhotoStore.Photo p = photos.get(i);
			double px = (i % 3) * (cell + gap), py = top + (i / 3) * (cell + gap) - scroll;
			if (py + cell < top || py > bottom) continue;
			BufferedImage t = PhotoStore.thumb(p);
			if (t != null) c.cover(t, px, py, cell, cell, 0);
			else c.fill(px, py, cell, cell, 0xFFE3E3E8);
			x.hitIn(px, py, cell, cell, top, bottom, () -> {
				BufferedImage full = PhotoStore.preview(p);
				if (full != null) {
					Transport.sendPhoto(peer, peerName, full);
					sheet = Sheet.NONE;
					scroll = 0;
				}
			}, null);
		}
		c.unclip();
	}

	private void actions(Ctx x, Convo cv) {
		Canvas c = x.c;
		Msg m = MessageStore.find(cv, actionFor);
		if (m == null || m.deleted) {
			sheet = Sheet.NONE;
			return;
		}
		dim(x);
		boolean canEdit = m.gif == null && m.photo == null;
		double w = 250, rowH = 48, h = rowH * (canEdit ? 3 : 2), mx = Ctx.W - w - 16, my = Ctx.H / 2 - h / 2;
		c.rrect(mx, my, w, h, 14, 0xF7F7F7FA);
		String[] labels = canEdit ? new String[]{"Edit", "Undo Send", "Copy"} : new String[]{"Undo Send", "Cancel"};
		for (int i = 0; i < labels.length; i++) {
			double ry = my + i * rowH;
			if (x.hover(mx, ry, w, rowH)) c.fill(mx, ry, w, rowH, 0x10000000);
			boolean danger = labels[i].equals("Undo Send");
			c.text(labels[i], mx + 18, ry + 14, 17, Canvas.REGULAR, danger ? AppUi.RED : AppUi.TEXT);
			if (i < labels.length - 1) c.fill(mx, ry + rowH - 0.6, w, 0.6, 0xFFD1D1D6);
			String label = labels[i];
			x.hit(mx, ry, w, rowH, () -> {
				switch (label) {
					case "Edit" -> {
						editing = m.id;
						x.os.setField("edit:" + m.id, m.text);
					}
					case "Undo Send" -> {
						Transport.delete(peer, peerName, m);
						Notifications.toast("Message unsent");
					}
					case "Copy" -> net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(m.text);
					default -> {
					}
				}
				sheet = Sheet.NONE;
			});
		}
	}

	private void photoView(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFF000000);
		BufferedImage img = viewing == null ? null : PHOTO_CACHE.get(viewing);
		if (img != null) c.fit(img, 0, 120, Ctx.W, Ctx.H - 240, 0);
		AppUi.backButton(x, null, 0xFFFFFFFF, () -> sheet = Sheet.NONE);
		x.hit(0, 100, Ctx.W, Ctx.H - 100, () -> sheet = Sheet.NONE);
	}
}
