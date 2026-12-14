package dev.marsphone.apps;

import dev.marsphone.gif.GifCache;
import dev.marsphone.gif.GifSearch;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.MessageStore.Convo;
import dev.marsphone.msg.MessageStore.Msg;
import dev.marsphone.msg.Transport;
import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.InputSpec;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Messages: conversation list, threads with bubbles, editing and deleting your own messages
 * (click or right-click your bubble), and a GIF picker (search with KLIPY/GIPHY or paste a GIF link).
 */
public final class MessagesApp implements PhoneApp {
	private enum Mode { LIST, NEW, THREAD, GIFS }

	private static MessagesApp instance;

	private Mode mode = Mode.LIST;
	private UUID peer;
	private String peerName;
	private double scroll;
	private int maxScroll;
	private String menuFor;   // id of my message whose action sheet is open
	private String editing;   // id of my message being edited
	private List<GifSearch.Result> gifs = new ArrayList<>();
	private String gifStatus = "";
	private PhoneOS lastOs;

	public MessagesApp() {
		instance = this;
	}

	@Override public String id() { return "messages"; }
	@Override public String name() { return "Messages"; }
	@Override public int color() { return Gfx.GREEN; }
	@Override public String icon() { return "messages"; }
	@Override public int badge() { return MessageStore.totalUnread(); }
	@Override public int background() { return mode == Mode.LIST || mode == Mode.NEW ? Gfx.CARD : Gfx.CARD; }

	@Override
	public String modelState() {
		return mode == Mode.THREAD || mode == Mode.GIFS ? "chat" : "messages";
	}

	/** The peer whose thread is open (banners for them are skipped). */
	public UUID openPeer() {
		return mode == Mode.THREAD || mode == Mode.GIFS ? peer : null;
	}

	public static boolean isReading(UUID from) {
		return instance != null && instance.lastOs != null && instance.lastOs.app() == instance
			&& from.equals(instance.openPeer());
	}

	/** Opens a conversation (used by banners and Contacts). */
	public static void openThread(PhoneOS os, UUID id, String name) {
		os.open(instance);
		instance.enterThread(id, name);
	}

	private void enterThread(UUID id, String name) {
		mode = Mode.THREAD;
		peer = id;
		peerName = name;
		scroll = 0;
		menuFor = null;
		editing = null;
		Convo c = MessageStore.existingConvo(id);
		if (c != null && c.unread > 0) {
			c.unread = 0;
			MessageStore.markDirty();
		}
	}

	@Override
	public void onOpen(PhoneOS os) {
		lastOs = os;
	}

	@Override
	public boolean back(PhoneOS os) {
		if (menuFor != null) {
			menuFor = null;
			return true;
		}
		switch (mode) {
			case GIFS -> mode = Mode.THREAD;
			case THREAD, NEW -> {
				mode = Mode.LIST;
				editing = null;
			}
			default -> {
				return false;
			}
		}
		scroll = 0;
		return true;
	}

	@Override
	public void scroll(double amount) {
		if (mode == Mode.THREAD) scroll = Mth.clamp(scroll + amount * 16, 0, maxScroll); // up = older
		else scroll = Mth.clamp(scroll - amount * 16, 0, maxScroll);
	}

	@Override
	public void render(AppContext c) {
		lastOs = c.os;
		switch (mode) {
			case LIST -> renderList(c);
			case NEW -> renderNew(c);
			case THREAD -> renderThread(c);
			case GIFS -> renderGifs(c);
		}
	}

	/* =========================== conversation list =========================== */

	private void renderList(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = AppUi.bigTitle(c, "Messages", "plus", () -> {
			mode = Mode.NEW;
			scroll = 0;
		});
		int bottom = c.bottom();
		List<Convo> convos = MessageStore.convos();
		if (convos.isEmpty()) {
			Gfx.center(g, "No messages yet", c.cx(), top + 40, Gfx.SEC);
			Gfx.center(g, "Tap + to start one", c.cx(), top + 52, Gfx.SEC);
			maxScroll = 0;
			return;
		}
		int rowH = 34;
		maxScroll = Math.max(0, convos.size() * rowH - (bottom - top));
		int y = top - (int) scroll;
		for (Convo cv : convos) {
			int y2 = y + rowH;
			if (y2 > top && y < bottom) {
				boolean hover = c.hover(c.x, Math.max(y, top), c.right(), Math.min(y2, bottom));
				if (hover) AppUi.fillClip(g, c.x, y, c.right(), y2, top, bottom, 0xFFF2F2F7);
				if (y >= top && y2 <= bottom) {
					if (cv.unread > 0) Gfx.circle(g, c.x + 5, y + 16, 3, Gfx.BLUE);
					Gfx.roundFace(g, cv.peer, cv.name, c.x + 10, y + 6, 22, hover ? 0xFFF2F2F7 : Gfx.CARD);
					String time = Gfx.ago(cv.last);
					Gfx.bold(g, Gfx.trim(cv.name, c.w - 60 - Gfx.width(time)), c.x + 38, y + 7, Gfx.TEXT);
					Gfx.text(g, time, c.right() - 6 - Gfx.width(time), y + 7, Gfx.SEC);
					Gfx.text(g, Gfx.trim(preview(cv), c.w - 46), c.x + 38, y + 19, Gfx.SEC);
					g.fill(c.x + 38, y2 - 1, c.right(), y2, Gfx.SEP);
				}
				UUID id = cv.peer;
				String name = cv.name;
				c.hitClipped(c.x, y, c.right(), y2, top, bottom, () -> enterThread(id, name), null);
			}
			y = y2;
		}
	}

	private static String preview(Convo cv) {
		if (cv.msgs.isEmpty()) return "";
		Msg m = cv.msgs.get(cv.msgs.size() - 1);
		String who = m.mine ? "You: " : "";
		if (m.deleted) return who + "Message deleted";
		if (m.gif != null) return who + "GIF";
		return who + m.text;
	}

	/* =========================== new message: pick a contact =========================== */

	private void renderNew(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = AppUi.header(c, "New Message", () -> mode = Mode.LIST, null, null);
		int bottom = c.bottom();
		List<Contact> list = new ArrayList<>();
		for (Contact ct : MessageStore.contacts()) if (ct.hasMod) list.add(ct);
		if (list.isEmpty()) {
			Gfx.center(g, "No Mars Phone contacts yet", c.cx(), top + 30, Gfx.SEC);
			AppUi.button(c, c.x + 20, top + 46, c.right() - 20, top + 62, "Open Contacts", Gfx.BLUE, Gfx.WHITE,
				() -> c.os.open("contacts"));
			return;
		}
		int rowH = 28;
		maxScroll = Math.max(0, list.size() * rowH - (bottom - top));
		int y = top - (int) scroll;
		for (Contact ct : list) {
			int y2 = y + rowH;
			if (y >= top && y2 <= bottom) {
				boolean hover = c.hover(c.x, y, c.right(), y2);
				if (hover) g.fill(c.x, y, c.right(), y2, 0xFFF2F2F7);
				Gfx.roundFace(g, ct.id, ct.name, c.x + 10, y + 5, 18, hover ? 0xFFF2F2F7 : Gfx.CARD);
				Gfx.text(g, ct.name, c.x + 34, y + 10, Gfx.TEXT);
				if (Gfx.online(ct.id)) Gfx.circle(g, c.right() - 12, y + 14, 3, Gfx.GREEN);
				g.fill(c.x + 34, y2 - 1, c.right(), y2, Gfx.SEP);
				UUID id = ct.id;
				String name = ct.name;
				c.hit(c.x, y, c.right(), y2, () -> enterThread(id, name));
			}
			y = y2;
		}
	}

	/* =========================== thread =========================== */

	private static final int BAR_H = 24;

	private void renderThread(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		Convo cv = MessageStore.convo(peer, peerName);
		Contact contact = MessageStore.contact(peer);
		boolean canSend = contact != null && contact.hasMod;

		// header: back, face + name, online state
		int top = c.y + 30;
		g.fill(c.x, c.y, c.right(), top, 0xFFF7F7F9);
		g.fill(c.x, top - 1, c.right(), top, Gfx.SEP);
		Gfx.icon(g, "back", c.x + 10, c.y + 14, 1, Gfx.BLUE);
		c.hit(c.x, c.y, c.x + 26, top, () -> back(c.os));
		Gfx.roundFace(g, peer, peerName, c.cx() - 8, c.y + 2, 16, 0xFFF7F7F9);
		boolean online = Gfx.online(peer);
		String sub = !canSend ? "No Mars Phone yet" : online ? peerName : peerName + " · offline";
		Gfx.center(g, Gfx.trim(sub, c.w - 50), c.cx(), c.y + 20, online && canSend ? Gfx.TEXT : Gfx.SEC);

		int bottom = c.bottom() - BAR_H - (editing != null ? 12 : 0);
		drawBubbles(c, cv, top, bottom);

		// compose bar
		int barY = c.bottom() - BAR_H;
		g.fill(c.x, barY - (editing != null ? 12 : 0), c.right(), c.bottom(), Gfx.CARD);
		if (editing != null) {
			Gfx.text(g, "Editing message", c.x + 8, barY - 10, Gfx.BLUE);
			String cancel = "Cancel";
			int cx2 = c.right() - 8 - Gfx.width(cancel);
			Gfx.text(g, cancel, cx2, barY - 10, Gfx.RED);
			c.hit(cx2 - 3, barY - 12, c.right(), barY, () -> {
				editing = null;
				c.os.setInputText("");
			});
		}
		if (!canSend) {
			Gfx.center(g, "Add them in Contacts first", c.cx(), barY + 8, Gfx.SEC);
			return;
		}
		// GIF button
		int gx = c.x + 5, gy = barY + 4;
		boolean gifHover = c.hover(gx, gy, gx + 22, gy + 16);
		Gfx.rrect(g, gx, gy, gx + 22, gy + 16, 6, gifHover ? 0xFFD1D1D6 : 0xFFE5E5EA);
		Gfx.icon(g, "gif", gx + 11, gy + 8, 1, 0xFF3C3C43);
		if (editing == null) c.hit(gx, gy, gx + 22, gy + 16, this::openGifs);
		// text field
		int fx1 = gx + 26, fx2 = c.right() - 24;
		Gfx.rrect(g, fx1, gy, fx2, gy + 16, 8, 0xFFFFFFFF);
		Gfx.rrect(g, fx1 + 1, gy + 1, fx2 - 1, gy + 15, 7, 0xFFFFFFFF);
		g.fill(fx1 + 6, gy, fx2 - 6, gy + 1, 0xFFD1D1D6);
		g.fill(fx1 + 6, gy + 15, fx2 - 6, gy + 16, 0xFFD1D1D6);
		g.fill(fx1, gy + 6, fx1 + 1, gy + 10, 0xFFD1D1D6);
		g.fill(fx2 - 1, gy + 6, fx2, gy + 10, 0xFFD1D1D6);
		String key = editing != null ? "edit:" + editing : "chat:" + peer;
		c.input(new InputSpec(key, fx1 + 7, gy + 4, fx2 - fx1 - 12, editing != null ? "Edit message" : "iMessage",
			Transport.MAX_TEXT, Gfx.TEXT, this::submit));
		// send button
		boolean ready = !c.os.inputText().isBlank();
		int sx = c.right() - 20, sy = gy;
		Gfx.circle(g, sx + 8, sy + 8, 8, ready ? Gfx.BLUE : 0xFFC7C7CC);
		Gfx.icon(g, editing != null ? "check" : "send", sx + 8, sy + 8, 1, Gfx.WHITE);
		c.hit(sx, sy, sx + 16, sy + 16, () -> submit(c.os.inputText()));

		if (menuFor != null) drawMenu(c, cv);
	}

	private void submit(String text) {
		if (text == null || text.isBlank() || lastOs == null) return;
		if (editing != null) {
			Msg m = MessageStore.find(MessageStore.existingConvo(peer), editing);
			Transport.edit(peer, peerName, m, text);
			editing = null;
		} else {
			String t = text.strip();
			if (looksLikeGif(t)) Transport.sendGif(peer, peerName, t);
			else Transport.sendText(peer, peerName, t);
		}
		lastOs.setInputText("");
		scroll = 0;
	}

	private static boolean looksLikeGif(String s) {
		if (!GifCache.isSendableUrl(s)) return false;
		String l = s.toLowerCase();
		return l.contains(".gif") || l.contains("giphy.com/media") || l.contains("klipy.co");
	}

	/** Measured bubble for layout. */
	private record Laid(Msg m, List<String> lines, int bw, int bh, int extra) {}

	private void drawBubbles(AppContext c, Convo cv, int top, int bottom) {
		GuiGraphicsExtractor g = c.g;
		int maxW = Math.max(40, c.w * 7 / 10);
		List<Laid> laid = new ArrayList<>();
		int total = 6;
		Msg lastMine = null;
		for (Msg m : cv.msgs) if (m.mine) lastMine = m;
		for (Msg m : cv.msgs) {
			List<String> lines;
			int bw, bh;
			if (m.deleted) {
				lines = List.of(m.mine ? "You deleted a message" : "Message deleted");
				bw = Gfx.width(lines.get(0)) + 14;
				bh = 16;
			} else if (m.gif != null) {
				lines = List.of();
				GifCache.Anim a = GifCache.get(m.gif);
				int gw = Math.min(maxW, 96);
				int gh = a == null ? 64 : Math.max(24, Math.min(120, Math.round(gw * (float) a.height / a.width)));
				bw = gw;
				bh = gh;
			} else {
				lines = Gfx.wrap(m.text, maxW - 14);
				int w = 0;
				for (String l : lines) w = Math.max(w, Gfx.width(l));
				bw = w + 14;
				bh = lines.size() * 10 + 6;
			}
			int extra = (m.edited && !m.deleted ? 9 : 0) + (m == lastMine ? 9 : 0);
			laid.add(new Laid(m, lines, bw, bh, extra));
			total += bh + extra + 4;
		}
		maxScroll = Math.max(0, total - (bottom - top));
		scroll = Math.min(scroll, maxScroll);

		int y = bottom - 4 + (int) scroll;
		for (int i = laid.size() - 1; i >= 0; i--) {
			Laid l = laid.get(i);
			Msg m = l.m();
			y -= l.extra();
			int by2 = y, by1 = y - l.bh();
			int bx1 = m.mine ? c.right() - 8 - l.bw() : c.x + 8;
			int bx2 = bx1 + l.bw();
			if (by2 > top && by1 < bottom) {
				drawBubble(c, l, bx1, by1, bx2, by2, top, bottom);
				// little labels under the bubble
				int ly = by2 + 1;
				if (m.edited && !m.deleted) {
					String e = "Edited";
					AppUi.textClip(g, e, m.mine ? bx2 - Gfx.width(e) : bx1, ly, top, bottom, Gfx.SEC);
					ly += 9;
				}
				if (m.mine && m == lastMine) {
					String s = Transport.waitingFor(peer) && m.status == MessageStore.QUEUED ? "Waiting for them to come online"
						: m.status == MessageStore.DELIVERED ? "Delivered" : m.status == MessageStore.SENT ? "Sent" : "Sending…";
					AppUi.textClip(g, s, c.right() - 8 - Gfx.width(s), ly, top, bottom, Gfx.SEC);
				}
			}
			y = by1 - 4;
		}
	}

	private void drawBubble(AppContext c, Laid l, int x1, int y1, int x2, int y2, int top, int bottom) {
		GuiGraphicsExtractor g = c.g;
		Msg m = l.m();
		if (m.deleted) {
			AppUi.rrectClip(g, x1, y1, x2, y2, 8, top, bottom, 0xFFF2F2F7);
			AppUi.textClip(g, l.lines().get(0), x1 + 7, y1 + 4, top, bottom, Gfx.SEC);
		} else if (m.gif != null) {
			GifCache.Anim a = GifCache.get(m.gif);
			if (a != null) {
				Gfx.imageCover(g, a.frame(), a.width, a.height, x1, y1, x2, y2, top, bottom);
				if (y1 >= top && y2 <= bottom) Gfx.cornerMask(g, x1, y1, x2, y2, 8, Gfx.CARD);
			} else if (GifCache.failed(m.gif)) {
				AppUi.rrectClip(g, x1, y1, x2, y2, 8, top, bottom, 0xFFE5E5EA);
				AppUi.textClip(g, "GIF unavailable", x1 + 6, (y1 + y2) / 2 - 4, top, bottom, Gfx.SEC);
			} else {
				AppUi.loading(g, x1, y1, x2, y2, top, bottom);
			}
		} else {
			int bg = m.mine ? Gfx.BLUE : Gfx.BUBBLE;
			int fg = m.mine ? Gfx.WHITE : Gfx.TEXT;
			AppUi.rrectClip(g, x1, y1, x2, y2, 8, top, bottom, bg);
			int ty = y1 + 4;
			for (String line : l.lines()) {
				AppUi.textClip(g, line, x1 + 7, ty, top, bottom, fg);
				ty += 10;
			}
		}
		if (m.mine && !m.deleted) {
			String id = m.id;
			c.hitClipped(x1, y1, x2, y2, top, bottom, () -> menuFor = id, () -> menuFor = id);
		}
	}

	/** Action sheet for one of my messages: Edit / Delete / Cancel. */
	private void drawMenu(AppContext c, Convo cv) {
		GuiGraphicsExtractor g = c.g;
		Msg m = MessageStore.find(cv, menuFor);
		if (m == null || m.deleted) {
			menuFor = null;
			return;
		}
		g.fill(c.x, c.y, c.right(), c.bottom(), 0x66000000);
		c.hit(c.x, c.y, c.right(), c.bottom(), () -> menuFor = null); // tap outside closes
		boolean canEdit = m.gif == null;
		int rows = canEdit ? 2 : 1;
		int bx1 = c.x + 8, bx2 = c.right() - 8;
		int cancelY = c.bottom() - 26;
		int sheetY = cancelY - 6 - rows * 22;
		Gfx.rrect(g, bx1, sheetY, bx2, sheetY + rows * 22, 9, 0xFFF9F9F9);
		int y = sheetY;
		if (canEdit) {
			menuRow(c, bx1, y, bx2, "Edit", Gfx.BLUE, () -> {
				editing = m.id;
				menuFor = null;
				c.os.setInputText(m.text);
			});
			g.fill(bx1, y + 21, bx2, y + 22, Gfx.SEP);
			y += 22;
		}
		menuRow(c, bx1, y, bx2, "Delete for everyone", Gfx.RED, () -> {
			Transport.delete(peer, peerName, m);
			if (m.id.equals(editing)) editing = null;
			menuFor = null;
			Notifications.toast("Message deleted");
		});
		Gfx.rrect(g, bx1, cancelY, bx2, cancelY + 22, 9, 0xFFFFFFFF);
		menuRow(c, bx1, cancelY, bx2, "Cancel", Gfx.BLUE, () -> menuFor = null);
	}

	private void menuRow(AppContext c, int x1, int y, int x2, String label, int color, Runnable action) {
		boolean hover = c.hover(x1, y, x2, y + 22);
		if (hover) c.g.fill(x1 + 4, y + 2, x2 - 4, y + 20, 0x14000000);
		Gfx.boldCenter(c.g, label, (x1 + x2) / 2, y + 7, color);
		c.hit(x1, y, x2, y + 22, action);
	}

	/* =========================== GIF picker =========================== */

	private void openGifs() {
		mode = Mode.GIFS;
		scroll = 0;
		gifs = new ArrayList<>();
		if (GifSearch.available()) runSearch("");
		else gifStatus = "";
	}

	private void runSearch(String q) {
		gifStatus = "Searching…";
		GifSearch.search(q, results -> {
			gifs = results;
			gifStatus = results.isEmpty() ? "No GIFs found" : "";
			scroll = 0;
		}, err -> gifStatus = err);
	}

	private void gifSubmit(String text) {
		String t = text == null ? "" : text.strip();
		if (t.isEmpty()) return;
		if (t.startsWith("https://")) {
			if (Transport.sendGif(peer, peerName, t) != null) {
				mode = Mode.THREAD;
				scroll = 0;
				if (lastOs != null) lastOs.setInputText("");
			} else {
				Notifications.toast("Not a valid https link");
			}
			return;
		}
		if (!GifSearch.available()) {
			Notifications.toast("Paste a GIF link, or add a key in Settings");
			return;
		}
		runSearch(t);
	}

	private void renderGifs(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = AppUi.header(c, "GIFs", () -> mode = Mode.THREAD, null, null);
		// search field
		int fy = top + 4;
		Gfx.rrect(g, c.x + 6, fy, c.right() - 6, fy + 16, 7, 0xFFE5E5EA);
		Gfx.icon(g, "search", c.x + 14, fy + 8, 1, Gfx.SEC);
		c.input(new InputSpec("gif:" + peer, c.x + 22, fy + 4, c.w - 34,
			GifSearch.available() ? "Search " + GifSearch.provider() + " or paste link" : "Paste a GIF link (https://…)",
			400, Gfx.TEXT, this::gifSubmit));
		top = fy + 20;
		int bottom = c.bottom();

		if (!GifSearch.available()) {
			int y = top + 14;
			for (String line : Gfx.wrap("Paste any GIF link and press Enter. For GIF search, add a free KLIPY key "
				+ "(or a GIPHY key) in Settings. Tenor's API shut down in June 2026.", c.w - 20)) {
				Gfx.center(g, line, c.cx(), y, Gfx.SEC);
				y += 10;
			}
			AppUi.button(c, c.x + 20, y + 8, c.right() - 20, y + 24, "Open Settings", Gfx.BLUE, Gfx.WHITE,
				() -> c.os.open("settings"));
			return;
		}
		if (!gifStatus.isEmpty()) Gfx.center(g, gifStatus, c.cx(), top + 6, Gfx.SEC);
		int gap = 3, cols = 2;
		int cell = (c.w - 8 - gap) / cols;
		int rows = (gifs.size() + cols - 1) / cols;
		int listTop = top + (gifStatus.isEmpty() ? 2 : 18);
		maxScroll = Math.max(0, rows * (cell + gap) - (bottom - listTop));
		for (int i = 0; i < gifs.size(); i++) {
			GifSearch.Result r = gifs.get(i);
			int x1 = c.x + 4 + (i % cols) * (cell + gap);
			int y1 = listTop + (i / cols) * (cell + gap) - (int) scroll;
			int y2 = y1 + cell;
			if (y2 <= listTop || y1 >= bottom) continue;
			GifCache.Anim a = GifCache.get(r.preview());
			if (a != null) Gfx.imageCover(g, a.frame(), a.width, a.height, x1, y1, x1 + cell, y2, listTop, bottom);
			else AppUi.loading(g, x1, y1, x1 + cell, y2, listTop, bottom);
			if (c.hover(x1, Math.max(y1, listTop), x1 + cell, Math.min(y2, bottom))) {
				AppUi.fillClip(g, x1, y1, x1 + cell, y2, listTop, bottom, 0x33FFFFFF);
			}
			c.hitClipped(x1, y1, x1 + cell, y2, listTop, bottom, () -> {
				Transport.sendGif(peer, peerName, r.url());
				mode = Mode.THREAD;
				scroll = 0;
			}, null);
		}
	}
}
