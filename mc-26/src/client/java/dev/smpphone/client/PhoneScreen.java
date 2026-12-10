package dev.smpphone.client;

import dev.smpphone.network.Payloads;
import dev.smpphone.network.Payloads.FaceFeed;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import com.mojang.blaze3d.platform.InputConstants;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.smpphone.client.Ui.*;

/**
 * The phone, held in your left hand at the bottom-left of the screen with the world still visible.
 * Everything is drawn by hand so it looks like a real phone.
 */
public class PhoneScreen extends Screen {
	private enum App { LOCK, HOME, MESSAGES, CHAT, PHONE, FACETIME, CONTACTS, CONTACT }

	private static final int BEZEL = 0xFF111113;
	private static final int RIM = 0xFF2C2C30;
	private static final int ROW_H = 26;
	private static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("smpphone")
		.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");

	private App app;
	private UUID chatWith, contactId;
	private String chatName = "", contactName = "";
	private int phoneTab;
	private double scroll;
	private int maxScroll;

	// phone body and screen rectangles
	private int px, py, pw, ph, sx, sy, sw, sh;
	private EditBox input;

	// FaceTime head smoothing
	private float lookX, lookY, avgYaw = Float.NaN;
	private boolean wideView = true;

	private record Hit(int x1, int y1, int x2, int y2, Runnable action) {
		boolean contains(double x, double y) {
			return x >= x1 && x < x2 && y >= y1 && y < y2;
		}
	}

	private final List<Hit> hits = new ArrayList<>();

	/** @param skipLock open straight to the phone (used when a call comes in) */
	public PhoneScreen(boolean skipLock) {
		super(Component.literal("Phone"));
		app = skipLock ? App.HOME : App.LOCK;
	}

	@Override
	protected void init() {
		layout(width, height);
		addWidget(input);
	}

	/** Positions the phone for a screen of this size. Also used when it's drawn on the HUD. */
	private void layout(int w, int h) {
		this.width = w;
		this.height = h;
		ph = Mth.clamp(Math.round(height * 0.70f), 170, 300);
		pw = Math.round(ph * 0.49f);
		px = Math.max(10, Math.round(width * 0.10f));
		py = height - ph - 16;
		sx = px + 5;
		sy = py + 5;
		sw = pw - 10;
		sh = ph - 10;

		String old = input == null ? "" : input.getValue();
		input = new EditBox(font, sx + 13, sy + sh - 24, sw - 44, 10, Component.literal("Message"));
		input.setMaxLength(Payloads.MAX_MESSAGE);
		input.setBordered(false);
		input.setTextColor(L_TEXT);
		input.setHint(Component.literal("iMessage").withStyle(st -> st.withColor(0x8E8E93)));
		input.setValue(old);
		input.setVisible(false);
	}

	private int laidOutW = -1, laidOutH = -1;
	private boolean returningToHeld;

	/** Draws the phone on the HUD while it's held (you can walk and look around, no cursor). */
	public void drawHeld(GuiGraphicsExtractor g, int w, int h, float partialTick) {
		if (w != laidOutW || h != laidOutH || input == null) {
			layout(w, h);
			laidOutW = w;
			laidOutH = h;
		}
		drawPhone(g, -1000, -1000, partialTick, false);
	}

	/** Goes back to just holding the phone (cursor hidden, mouse looks around again). */
	public void backToHeld() {
		returningToHeld = true;
		onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** No blur or darkening: the world stays visible behind the phone. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
	}

	public boolean isChattingWith(UUID id) {
		return app == App.CHAT && !showingCall() && id.equals(chatWith);
	}

	private boolean showingCall() {
		PhoneState st = PhoneState.get();
		return st.callVisible() && !st.callMinimized;
	}

	/* =========================== rendering =========================== */

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		laidOutW = -1; // the screen did its own layout
		drawPhone(g, mouseX, mouseY, partialTick, true);
	}

	private void drawPhone(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, boolean interactive) {
		hits.clear();
		PhoneState st = PhoneState.get();
		boolean call = showingCall();
		boolean lightBar; // white status bar text on dark screens

		drawArm(g);
		drawBody(g);
		g.enableScissor(sx, sy, sx + sw, sy + sh);
		if (call) {
			if (st.callVideo && st.callState == Payloads.STATE_CONNECTED) drawFaceTime(g, st);
			else drawCall(g, st);
			lightBar = true;
		} else {
			lightBar = app == App.LOCK || app == App.HOME;
			switch (app) {
				case LOCK -> drawLock(g, st);
				case HOME -> drawHome(g, st);
				case MESSAGES -> drawMessages(g, st);
				case CHAT -> drawChat(g, st);
				case PHONE -> drawPhoneApp(g, st);
				case FACETIME -> drawFaceTimeApp(g);
				case CONTACTS -> drawContacts(g, st);
				case CONTACT -> drawContact(g, st);
			}
		}
		drawStatusBar(g, st, call, lightBar ? WHITE : L_TEXT);
		drawToast(g, st);

		int hw = sw / 3;
		rrect(g, sx + (sw - hw) / 2, sy + sh - 5, sx + (sw + hw) / 2, sy + sh - 3, 1, lightBar ? 0xDDFFFFFF : 0xDD000000);
		hit(sx + (sw - hw) / 2 - 8, sy + sh - 10, sx + (sw + hw) / 2 + 8, sy + sh, this::goHome);
		g.disableScissor();
		cornerMask(g, sx, sy, sx + sw, sy + sh, 14, BEZEL);

		boolean typing = interactive && !call && app == App.CHAT;
		input.setVisible(typing);
		if (typing && getFocused() != input) setFocused(input);
		if (typing) input.extractRenderState(g, mouseX, mouseY, partialTick);
		if (!interactive) {
			String key = SmpPhoneClient.openKey.getTranslatedKeyMessage().getString();
			String hint = "Press " + key + " to use";
			int hw2 = font.width(hint) + 10;
			rrect(g, px + (pw - hw2) / 2, py - 15, px + (pw + hw2) / 2, py - 3, 6, 0x99000000);
			center(g, hint, px + pw / 2, py - 13, 0xFFE5E5EA);
		}
	}

	/**
	 * Your own arm (from your skin, sleeve included) coming up from the bottom of the screen and
	 * holding the phone in your offhand, like the reference clips.
	 */
	private void drawArm(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		PlayerInfo me = info(mc.player.getUUID());
		if (me == null) return;
		net.minecraft.resources.Identifier skin = me.getSkin().body().texturePath();
		int w = Math.round(pw * 0.44f);
		float pivotX = px + pw * 0.12f, pivotY = height + 30;
		int len = Math.round(pivotY - (py + ph * 0.50f));
		if (len <= 12) return;
		g.pose().pushMatrix();
		g.pose().translate(pivotX, pivotY);
		g.pose().rotate((float) Math.toRadians(24));
		// the arm texture is 4x12; draw it row by row, flipped so the hand is at the top by the phone
		for (int i = 0; i < 12; i++) {
			int y0 = -len + i * len / 12, y1 = -len + (i + 1) * len / 12;
			int v = 63 - i;
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, skin, -w / 2, y0, 36, v, w, y1 - y0, 4, 1, 64, 64);
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, skin, -w / 2, y0, 52, v, w, y1 - y0, 4, 1, 64, 64);
		}
		g.pose().popMatrix();
	}

	private void drawBody(GuiGraphicsExtractor g) {
		g.fill(px - 2, py + 44, px, py + 54, RIM);
		g.fill(px - 2, py + 62, px, py + 80, RIM);
		g.fill(px - 2, py + 84, px, py + 102, RIM);
		g.fill(px + pw, py + 70, px + pw + 2, py + 98, RIM);
		rrect(g, px - 1, py - 1, px + pw + 1, py + ph + 1, 19, RIM);
		rrect(g, px, py, px + pw, py + ph, 18, BEZEL);
	}

	private void drawStatusBar(GuiGraphicsExtractor g, PhoneState st, boolean call, int color) {
		int y = sy + 5;
		bold(g, realClock(), sx + 11, y, color);

		int bx = sx + sw - 22;
		for (int i = 0; i < 4; i++) g.fill(bx - 13 + i * 3, y + 6 - (i + 1) * 2 + 1, bx - 11 + i * 3, y + 7, color);
		int dim = (color & 0x00FFFFFF) | 0x88000000;
		rrect(g, bx, y, bx + 14, y + 8, 2, dim);
		g.fill(bx + 1, y + 1, bx + 13, y + 7, color == WHITE ? 0xFF000000 : 0xFFFFFFFF);
		g.fill(bx + 2, y + 2, bx + 11, y + 6, color);
		g.fill(bx + 14, y + 2, bx + 15, y + 6, dim);

		// dynamic island, turns into a green call pill when a call is minimized
		boolean pill = st.inCall() && !call;
		int iw = pill ? 56 : 32;
		int ix = sx + (sw - iw) / 2;
		rrect(g, ix, sy + 3, ix + iw, sy + 13, 5, BLACK);
		if (pill) {
			circle(g, ix + 7, sy + 8, 2, GREEN);
			text(g, st.callState == Payloads.STATE_CONNECTED ? st.callTimer() : "…", ix + 12, sy + 4, GREEN);
			hit(ix, sy + 2, ix + iw, sy + 15, () -> st.callMinimized = false);
		}
	}

	private void drawToast(GuiGraphicsExtractor g, PhoneState st) {
		if (st.toast == null || System.currentTimeMillis() - st.toastAt > 2500) return;
		String s = trim(st.toast, sw - 24);
		int w = font.width(s) + 12;
		int x = sx + (sw - w) / 2;
		rrect(g, x, sy + 18, x + w, sy + 32, 7, 0xF0333336);
		text(g, s, x + 6, sy + 21, WHITE);
	}

	private static String realClock() {
		LocalTime t = LocalTime.now();
		return t.getHour() + ":" + String.format("%02d", t.getMinute());
	}

	/* ---------------- lock screen ---------------- */

	private void drawLock(GuiGraphicsExtractor g, PhoneState st) {
		int cx = sx + sw / 2;
		wallpaper(g, sx, sy, sx + sw, sy + sh);
		g.fill(sx, sy, sx + sw, sy + sh, 0x30000000);
		hit(sx, sy, sx + sw, sy + sh, this::goHome); // tap anywhere to unlock (notifications are checked first)

		// padlock
		g.fill(cx - 4, sy + 21, cx + 4, sy + 27, WHITE);
		g.fill(cx - 3, sy + 17, cx - 2, sy + 21, WHITE);
		g.fill(cx + 2, sy + 17, cx + 3, sy + 21, WHITE);
		g.fill(cx - 3, sy + 16, cx + 3, sy + 17, WHITE);

		LocalDate d = LocalDate.now();
		String date = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", "
			+ d.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + d.getDayOfMonth();
		bigCenter(g, date, cx, sy + 32, 0.75f, 0xEEFFFFFF, true);
		bigCenter(g, realClock(), cx, sy + 40, 3.2f, WHITE, true);

		// notifications
		record Note(UUID id, String title, String text, String when, String glyph, Runnable open) {}
		List<Note> notes = new ArrayList<>();
		for (PhoneState.Convo c : st.sortedConvos()) {
			if (c.unread <= 0 || notes.size() >= 3) continue;
			PhoneState.Msg last = c.msgs.get(c.msgs.size() - 1);
			UUID id = c.uuid();
			String name = c.name;
			notes.add(new Note(id, name, last.text, ago(last.time), "✉", () -> openChat(id, name)));
		}
		for (PhoneState.Recent r : st.recents()) {
			if (notes.size() >= 4) break;
			if (r.kind != PhoneState.RECENT_MISSED || System.currentTimeMillis() - r.time > 600_000) continue;
			UUID id = r.uuid();
			notes.add(new Note(id, r.name, r.video ? "Missed FaceTime" : "Missed call", ago(r.time), "☎", () -> open(App.PHONE)));
		}
		int y = sy + 76;
		for (Note n : notes) {
			rrect(g, sx + 6, y, sx + sw - 6, y + 28, 8, 0xEEF2F2F7);
			rrect(g, sx + 11, y + 6, sx + 23, y + 18, 3, L_GREEN);
			icon(g, n.glyph, sx + 17, y + 12, 1, WHITE);
			bold(g, trim(n.title, sw - 60), sx + 27, y + 5, L_TEXT);
			text(g, n.when, sx + sw - 10 - font.width(n.when), y + 5, L_SEC);
			text(g, trim(n.text, sw - 38), sx + 27, y + 16, 0xFF3C3C43);
			hit(sx + 6, y, sx + sw - 6, y + 28, n.open);
			y += 31;
		}

		bigCenter(g, "Tap to open", cx, sy + sh - 16, 0.75f, 0xCCFFFFFF, false);
		bigCenter(g, "SMP Phone " + VERSION, cx, sy + sh - 26, 0.6f, 0x99FFFFFF, false);
	}

	/* ---------------- home ---------------- */

	private void drawHome(GuiGraphicsExtractor g, PhoneState st) {
		int cx = sx + sw / 2;
		wallpaper(g, sx, sy, sx + sw, sy + sh);
		g.fill(sx, sy, sx + sw, sy + sh, 0x40000000);

		// widget: in-game clock and who's online
		Minecraft mc = Minecraft.getInstance();
		long day = mc.level == null ? 1 : mc.level.getDefaultClockTime() / 24000L + 1;
		List<PlayerInfo> people = people();
		rrect(g, sx + 8, sy + 20, sx + sw - 8, sy + 64, 12, 0x55FFFFFF);
		bold(g, "Day " + day, sx + 15, sy + 25, WHITE);
		bigCenter(g, worldClock(), sx + 15 + font.width(worldClock()), sy + 36, 2f, WHITE, true);
		text(g, people.size() + " online", sx + sw - 15 - font.width(people.size() + " online"), sy + 25, 0xEEFFFFFF);
		for (int i = 0; i < Math.min(4, people.size()); i++) {
			PlayerInfo p = people.get(i);
			face(g, p.getProfile().id(), p.getProfile().name(), sx + sw - 15 - (i + 1) * 12, sy + 40, 10);
		}

		int cell = (sw - 10) / 3;
		int size = Math.min(28, cell - 10);
		int y1 = sy + 76, y2 = y1 + size + 20;
		appIcon(g, sx + 5 + (cell - size) / 2, y1, size, L_GREEN, "✉", st.totalUnread(), "Messages", () -> open(App.MESSAGES));
		appIcon(g, sx + 5 + cell + (cell - size) / 2, y1, size, L_GREEN, "☎", st.missedCalls(), "Phone", () -> open(App.PHONE));
		appIcon(g, sx + 5 + cell * 2 + (cell - size) / 2, y1, size, 0xFF30B150, "▶", 0, "FaceTime", () -> open(App.FACETIME));
		appIcon(g, sx + 5 + (cell - size) / 2, y2, size, 0xFF8E8E93, "☺", 0, "Contacts", () -> open(App.CONTACTS));

		int dy = sy + sh - size - 22;
		rrect(g, sx + 6, dy, sx + sw - 6, dy + size + 10, 12, 0x55FFFFFF);
		int dcell = (sw - 12) / 3;
		appIcon(g, sx + 6 + (dcell - size) / 2, dy + 5, size, L_GREEN, "☎", st.missedCalls(), null, () -> open(App.PHONE));
		appIcon(g, sx + 6 + dcell + (dcell - size) / 2, dy + 5, size, L_GREEN, "✉", st.totalUnread(), null, () -> open(App.MESSAGES));
		appIcon(g, sx + 6 + dcell * 2 + (dcell - size) / 2, dy + 5, size, 0xFF8E8E93, "☺", 0, null, () -> open(App.CONTACTS));
	}

	private void appIcon(GuiGraphicsExtractor g, int x, int y, int size, int color, String glyph, int badge, String label, Runnable action) {
		rrect(g, x, y, x + size, y + size, 7, color);
		g.fillGradient(x + 3, y + 1, x + size - 3, y + size / 2, 0x22FFFFFF, 0x00FFFFFF);
		icon(g, glyph, x + size / 2, y + size / 2, Math.max(1, size / 12), WHITE);
		if (badge > 0) {
			String b = badge > 99 ? "99+" : String.valueOf(badge);
			int bw = Math.max(11, font.width(b) + 5);
			rrect(g, x + size - bw + 4, y - 4, x + size + 4, y + 7, 5, L_RED);
			center(g, b, x + size + 4 - bw / 2, y - 2, WHITE);
		}
		if (label != null) bigCenter(g, label, x + size / 2, y + size + 3, 0.75f, WHITE, false);
		hit(x, y, x + size, y + size + (label != null ? 10 : 0), action);
	}

	/* ---------------- shared list pieces (light theme) ---------------- */

	private int header(GuiGraphicsExtractor g, String title, String backLabel, Runnable back) {
		g.fill(sx, sy, sx + sw, sy + sh, L_CARD);
		int y = sy + 17;
		if (back != null) {
			text(g, "‹ " + backLabel, sx + 9, y, L_BLUE);
			hit(sx + 4, y - 3, sx + 12 + font.width("‹ " + backLabel), y + 11, back);
		}
		g.pose().pushMatrix();
		g.pose().translate(sx + 10, sy + 29);
		g.pose().scale(1.4f, 1.4f);
		bold(g, title, 0, 0, L_TEXT);
		g.pose().popMatrix();
		return sy + 45;
	}

	private void row(GuiGraphicsExtractor g, int y, UUID id, String name, int nameColor, String sub, int subColor,
					 String right, boolean dot, boolean online, int trailing) {
		if (dot) circle(g, sx + 4, y + 13, 2, L_BLUE);
		roundFace(g, id, name, sx + 8, y + 4, 18, L_CARD, online);
		int nameW = sw - 40 - trailing - (right != null ? font.width(right) + 6 : 0);
		bold(g, trim(name, nameW), sx + 32, y + 4, nameColor);
		if (right != null) text(g, right, sx + sw - 7 - trailing - font.width(right), y + 4, L_SEC);
		text(g, trim(sub, sw - 40 - trailing), sx + 32, y + 15, subColor);
		g.fill(sx + 32, y + ROW_H - 1, sx + sw, y + ROW_H, L_SEP);
	}

	private void roundButton(GuiGraphicsExtractor g, int cx, int cy, int r, int color, String glyph, int top, int bottom, Runnable action) {
		circle(g, cx, cy, r, color);
		icon(g, glyph, cx, cy, 1, WHITE);
		if (cy - r >= top && cy + r <= bottom) hit(cx - r, cy - r, cx + r, cy + r, action);
	}

	private void hitIn(int x1, int y1, int x2, int y2, int top, int bottom, Runnable action) {
		int a = Math.max(y1, top), b = Math.min(y2, bottom);
		if (b > a) hit(x1, a, x2, b, action);
	}

	private int clampScroll(int contentH, int areaH) {
		maxScroll = Math.max(0, contentH - areaH);
		scroll = Mth.clamp(scroll, 0, maxScroll);
		return (int) scroll;
	}

	private void emptyText(GuiGraphicsExtractor g, String s, int top) {
		center(g, s, sx + sw / 2, top + 30, L_SEC);
	}

	/* ---------------- messages ---------------- */

	private void drawMessages(GuiGraphicsExtractor g, PhoneState st) {
		int top = header(g, "Messages", "Back", this::goHome);
		int bottom = sy + sh - 10;

		record Entry(UUID id, String name, String sub, int subColor, String right, boolean unread) {}
		List<Entry> entries = new ArrayList<>();
		Set<UUID> seen = new HashSet<>();
		for (PhoneState.Convo c : st.sortedConvos()) {
			UUID id = c.uuid();
			seen.add(id);
			PhoneState.Msg last = c.msgs.get(c.msgs.size() - 1);
			entries.add(new Entry(id, c.name, (last.mine ? "You: " : "") + last.text,
				c.unread > 0 ? L_TEXT : L_SEC, ago(last.time), c.unread > 0));
		}
		for (PlayerInfo p : people()) {
			if (seen.add(p.getProfile().id())) entries.add(new Entry(p.getProfile().id(), p.getProfile().name(), "Tap to text", L_SEC, null, false));
		}

		int off = clampScroll(entries.size() * ROW_H, bottom - top);
		g.enableScissor(sx, top, sx + sw, bottom);
		if (entries.isEmpty()) emptyText(g, "No one to text yet", top);
		for (int i = 0; i < entries.size(); i++) {
			Entry e = entries.get(i);
			int y = top + i * ROW_H - off;
			if (y + ROW_H < top || y > bottom) continue;
			row(g, y, e.id, e.name, L_TEXT, e.sub, e.subColor, e.right, e.unread, info(e.id) != null, 0);
			hitIn(sx, y, sx + sw, y + ROW_H, top, bottom, () -> openChat(e.id, e.name));
		}
		g.disableScissor();
	}

	private void drawChat(GuiGraphicsExtractor g, PhoneState st) {
		g.fill(sx, sy, sx + sw, sy + sh, L_CARD);
		PhoneState.Convo convo = st.convo(chatWith, chatName);
		st.markRead(convo);
		int cx = sx + sw / 2;

		// header
		g.fill(sx, sy, sx + sw, sy + 46, 0xFFF7F7F9);
		g.fill(sx, sy + 46, sx + sw, sy + 47, L_SEP);
		bigCenter(g, "‹", sx + 12, sy + 20, 2f, L_BLUE, false);
		hit(sx + 2, sy + 16, sx + 26, sy + 42, () -> open(App.MESSAGES));
		roundFace(g, chatWith, chatName, cx - 8, sy + 15, 16, 0xFFF7F7F9, info(chatWith) != null);
		bigCenter(g, trim(chatName, sw - 70), cx, sy + 34, 0.8f, L_TEXT, false);
		icon(g, "☎", sx + sw - 30, sy + 26, 1, L_BLUE);
		icon(g, "▶", sx + sw - 12, sy + 26, 1, L_BLUE);
		hit(sx + sw - 38, sy + 17, sx + sw - 22, sy + 36, () -> SmpPhoneClient.startCall(chatWith, chatName, false));
		hit(sx + sw - 20, sy + 17, sx + sw - 4, sy + 36, () -> SmpPhoneClient.startCall(chatWith, chatName, true));

		// bubbles
		int top = sy + 48, bottom = sy + sh - 32;
		int maxW = (int) (sw * 0.74f);
		record Bubble(boolean mine, List<FormattedCharSequence> lines, int w, int h, String stamp) {}
		List<Bubble> bubbles = new ArrayList<>();
		int total = 0;
		long prev = 0;
		for (PhoneState.Msg m : convo.msgs) {
			List<FormattedCharSequence> lines = font.split(FormattedText.of(m.text), maxW - 10);
			int w = 0;
			for (FormattedCharSequence l : lines) w = Math.max(w, font.width(l));
			String stamp = m.time - prev > 300_000 ? stampOf(m.time) : null;
			prev = m.time;
			Bubble b = new Bubble(m.mine, lines, w + 10, lines.size() * 9 + 5, stamp);
			bubbles.add(b);
			total += b.h + 3 + (stamp != null ? 13 : 0);
		}
		int areaH = bottom - top - 8;
		maxScroll = Math.max(0, total - areaH);
		scroll = Mth.clamp(scroll, 0, maxScroll);
		int y = total <= areaH ? top + 6 : bottom - 4 - total + (int) scroll;

		g.enableScissor(sx, top, sx + sw, bottom);
		if (bubbles.isEmpty()) {
			roundFace(g, chatWith, chatName, cx - 16, top + 28, 32, L_CARD, false);
			center(g, "Say hi to " + trim(chatName, sw - 60) + "!", cx, top + 68, L_SEC);
		}
		for (int i = 0; i < bubbles.size(); i++) {
			Bubble b = bubbles.get(i);
			if (b.stamp != null) {
				bigCenter(g, b.stamp, cx, y + 2, 0.75f, L_SEC, false);
				y += 13;
			}
			int x1 = b.mine ? sx + sw - 7 - b.w : sx + 7;
			rrect(g, x1, y, x1 + b.w, y + b.h, 6, b.mine ? L_BLUE : L_BUBBLE);
			for (int l = 0; l < b.lines.size(); l++) {
				g.text(font, b.lines.get(l), x1 + 5, y + 3 + l * 9, b.mine ? WHITE : L_TEXT, false);
			}
			y += b.h + 3;
			if (i == bubbles.size() - 1 && b.mine) {
				g.pose().pushMatrix();
				g.pose().translate(sx + sw - 7, y);
				g.pose().scale(0.7f, 0.7f);
				text(g, "Delivered", -font.width("Delivered"), 0, L_SEC);
				g.pose().popMatrix();
			}
		}
		g.disableScissor();

		// input bar
		rrect(g, sx + 7, sy + sh - 29, sx + sw - 25, sy + sh - 12, 8, L_SEP);
		rrect(g, sx + 8, sy + sh - 28, sx + sw - 26, sy + sh - 13, 7, L_CARD);
		boolean canSend = !input.getValue().isBlank();
		circle(g, sx + sw - 15, sy + sh - 20, 7, canSend ? L_BLUE : 0xFFC7C7CC);
		icon(g, "↑", sx + sw - 15, sy + sh - 20, 1, WHITE);
		hit(sx + sw - 23, sy + sh - 28, sx + sw - 7, sy + sh - 12, this::send);
	}

	private static String stampOf(long millis) {
		var t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
		boolean today = t.toLocalDate().equals(LocalDate.now());
		String time = t.getHour() + ":" + String.format("%02d", t.getMinute());
		return today ? "Today " + time : t.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)) + " " + time;
	}

	private void send() {
		String text = input.getValue().strip();
		if (text.isEmpty() || chatWith == null) return;
		SmpPhoneClient.sendMessage(chatWith, chatName, text);
		input.setValue("");
		scroll = 0;
	}

	/* ---------------- phone app ---------------- */

	private void drawPhoneApp(GuiGraphicsExtractor g, PhoneState st) {
		int top = header(g, "Phone", "Back", this::goHome);
		int segY = top;
		rrect(g, sx + 9, segY, sx + sw - 9, segY + 15, 5, 0xFFE3E3E8);
		int half = (sw - 18) / 2;
		int selX = sx + 10 + phoneTab * half;
		rrect(g, selX, segY + 1, selX + half - 2, segY + 14, 4, L_CARD);
		center(g, "Contacts", sx + 9 + half / 2, segY + 4, L_TEXT);
		center(g, "Recents", sx + 9 + half + half / 2, segY + 4, L_TEXT);
		hit(sx + 9, segY, sx + 9 + half, segY + 15, () -> { phoneTab = 0; scroll = 0; });
		hit(sx + 9 + half, segY, sx + sw - 9, segY + 15, () -> { phoneTab = 1; scroll = 0; });

		int listTop = segY + 19, bottom = sy + sh - 10;
		g.enableScissor(sx, listTop, sx + sw, bottom);
		if (phoneTab == 0) {
			List<PlayerInfo> people = people();
			int off = clampScroll(people.size() * ROW_H, bottom - listTop);
			if (people.isEmpty()) emptyText(g, "Nobody else is online", listTop);
			for (int i = 0; i < people.size(); i++) {
				PlayerInfo p = people.get(i);
				UUID id = p.getProfile().id();
				String name = p.getProfile().name();
				int y = listTop + i * ROW_H - off;
				if (y + ROW_H < listTop || y > bottom) continue;
				row(g, y, id, name, L_TEXT, "online", L_GREEN, null, false, true, 40);
				roundButton(g, sx + sw - 32, y + 13, 8, L_GREEN, "☎", listTop, bottom, () -> SmpPhoneClient.startCall(id, name, false));
				roundButton(g, sx + sw - 13, y + 13, 8, L_GREEN, "▶", listTop, bottom, () -> SmpPhoneClient.startCall(id, name, true));
			}
		} else {
			List<PhoneState.Recent> recents = st.recents();
			int off = clampScroll(recents.size() * ROW_H, bottom - listTop);
			if (recents.isEmpty()) emptyText(g, "No recent calls", listTop);
			for (int i = 0; i < recents.size(); i++) {
				PhoneState.Recent r = recents.get(i);
				int y = listTop + i * ROW_H - off;
				if (y + ROW_H < listTop || y > bottom) continue;
				String kind = switch (r.kind) {
					case PhoneState.RECENT_OUT -> "↗ Outgoing";
					case PhoneState.RECENT_IN -> "↙ Incoming";
					default -> "Missed";
				};
				boolean missed = r.kind == PhoneState.RECENT_MISSED;
				UUID id = r.uuid();
				row(g, y, id, r.name, missed ? L_RED : L_TEXT, (r.video ? "FaceTime · " : "") + kind, L_SEC,
					ago(r.time), false, info(id) != null, 0);
				hitIn(sx, y, sx + sw, y + ROW_H, listTop, bottom, () -> SmpPhoneClient.startCall(id, r.name, r.video));
			}
		}
		g.disableScissor();
	}

	private void drawFaceTimeApp(GuiGraphicsExtractor g) {
		int top = header(g, "FaceTime", "Back", this::goHome);
		text(g, "Video call anyone online", sx + 10, top, L_SEC);
		int listTop = top + 13, bottom = sy + sh - 10;
		List<PlayerInfo> people = people();
		int off = clampScroll(people.size() * ROW_H, bottom - listTop);
		g.enableScissor(sx, listTop, sx + sw, bottom);
		if (people.isEmpty()) emptyText(g, "Nobody else is online", listTop);
		for (int i = 0; i < people.size(); i++) {
			PlayerInfo p = people.get(i);
			UUID id = p.getProfile().id();
			String name = p.getProfile().name();
			int y = listTop + i * ROW_H - off;
			if (y + ROW_H < listTop || y > bottom) continue;
			row(g, y, id, name, L_TEXT, "FaceTime", L_SEC, null, false, true, 34);
			int bx = sx + sw - 36;
			rrect(g, bx, y + 6, bx + 29, y + 20, 7, L_GREEN);
			icon(g, "▶", bx + 15, y + 13, 1, WHITE);
			hitIn(bx, y + 6, bx + 29, y + 20, listTop, bottom, () -> SmpPhoneClient.startCall(id, name, true));
		}
		g.disableScissor();
	}

	/* ---------------- contacts ---------------- */

	private void drawContacts(GuiGraphicsExtractor g, PhoneState st) {
		int top = header(g, "Contacts", "Back", this::goHome);
		int bottom = sy + sh - 10;

		// favorites first, then online, then everyone you've met
		record Entry(UUID id, String name, boolean online, boolean fav) {}
		List<Entry> entries = new ArrayList<>();
		Set<UUID> seen = new HashSet<>();
		for (PlayerInfo p : people()) {
			UUID id = p.getProfile().id();
			seen.add(id);
			entries.add(new Entry(id, p.getProfile().name(), true, st.contact(id, p.getProfile().name()).favorite));
		}
		for (Map.Entry<String, PhoneState.Contact> e : st.contacts().entrySet()) {
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (seen.add(id)) entries.add(new Entry(id, e.getValue().name, false, e.getValue().favorite));
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) entries.removeIf(e -> e.id.equals(mc.player.getUUID()));
		entries.sort(Comparator.comparing((Entry e) -> !e.fav).thenComparing(e -> !e.online)
			.thenComparing(e -> e.name == null ? "" : e.name.toLowerCase()));

		int off = clampScroll(entries.size() * ROW_H, bottom - top);
		g.enableScissor(sx, top, sx + sw, bottom);
		if (entries.isEmpty()) emptyText(g, "No contacts yet", top);
		for (int i = 0; i < entries.size(); i++) {
			Entry e = entries.get(i);
			int y = top + i * ROW_H - off;
			if (y + ROW_H < top || y > bottom) continue;
			String sub = e.online ? "online" : "offline";
			row(g, y, e.id, e.name, L_TEXT, (e.fav ? "★ " : "") + sub, e.online ? L_GREEN : L_SEC, "›", false, e.online, 0);
			hitIn(sx, y, sx + sw, y + ROW_H, top, bottom, () -> {
				contactId = e.id;
				contactName = e.name;
				open(App.CONTACT);
			});
		}
		g.disableScissor();
	}

	private void drawContact(GuiGraphicsExtractor g, PhoneState st) {
		g.fill(sx, sy, sx + sw, sy + sh, L_BG);
		int cx = sx + sw / 2;
		text(g, "‹ Contacts", sx + 9, sy + 17, L_BLUE);
		hit(sx + 4, sy + 14, sx + 66, sy + 28, () -> open(App.CONTACTS));

		boolean online = info(contactId) != null;
		PhoneState.Contact c = st.contact(contactId, contactName);
		roundFace(g, contactId, contactName, cx - 22, sy + 30, 44, L_BG, online);
		bigCenter(g, trim(contactName, (int) ((sw - 20) / 1.2f)), cx, sy + 79, 1.2f, L_TEXT, true);
		bigCenter(g, online ? "online" : "offline", cx, sy + 92, 0.75f, online ? L_GREEN : L_SEC, false);

		// action buttons
		int by = sy + 101;
		int gap = (sw - 14) / 4;
		String[] glyphs = {"✉", "☎", "▶", "⌖"};
		String[] labels = {"message", "call", "video", "location"};
		Runnable[] actions = {
			() -> openChat(contactId, contactName),
			() -> SmpPhoneClient.startCall(contactId, contactName, false),
			() -> SmpPhoneClient.startCall(contactId, contactName, true),
			() -> SmpPhoneClient.shareLocation(contactId, contactName)
		};
		for (int i = 0; i < 4; i++) {
			int x = sx + 7 + i * gap;
			rrect(g, x + 1, by, x + gap - 1, by + 26, 6, L_CARD);
			icon(g, glyphs[i], x + gap / 2, by + 10, 1, L_BLUE);
			bigCenter(g, labels[i], x + gap / 2, by + 17, 0.6f, L_BLUE, false);
			hit(x + 1, by, x + gap - 1, by + 26, actions[i]);
		}

		// info card
		int iy = by + 32;
		rrect(g, sx + 7, iy, sx + sw - 7, iy + 63, 7, L_CARD);
		String since = Instant.ofEpochMilli(c.since).atZone(ZoneId.systemDefault())
			.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH));
		SmpPhoneClient.Ringtone tone = SmpPhoneClient.RINGTONES.get(Math.floorMod(c.ringtone, SmpPhoneClient.RINGTONES.size()));
		infoRow(g, iy, "Username", contactName, L_SEC, true);
		infoRow(g, iy + 21, "Contact since", since, L_SEC, true);
		infoRow(g, iy + 42, "Ringtone", tone.name() + " ›", L_SEC, false);
		hit(sx + 7, iy + 42, sx + sw - 7, iy + 63, () -> {
			c.ringtone = Math.floorMod(c.ringtone + 1, SmpPhoneClient.RINGTONES.size());
			st.markDirty();
			SmpPhoneClient.Ringtone next = SmpPhoneClient.RINGTONES.get(c.ringtone);
			SmpPhoneClient.play(Minecraft.getInstance(), next.sound(), 1.26f);
		});

		// favorites
		int fy = iy + 69;
		rrect(g, sx + 7, fy, sx + sw - 7, fy + 20, 7, L_CARD);
		rrect(g, sx + 13, fy + 5, sx + 23, fy + 15, 2, YELLOW);
		icon(g, "★", sx + 18, fy + 10, 1, WHITE);
		text(g, c.favorite ? "Remove from Favorites" : "Add to Favorites", sx + 28, fy + 6, c.favorite ? L_RED : L_BLUE);
		hit(sx + 7, fy, sx + sw - 7, fy + 20, () -> {
			c.favorite = !c.favorite;
			st.markDirty();
		});
	}

	private void infoRow(GuiGraphicsExtractor g, int y, String label, String value, int valueColor, boolean separator) {
		bigCenter(g, label, sx + 13 + (int) (font.width(label) * 0.8f / 2), y + 4, 0.8f, L_TEXT, false);
		String v = trim(value, (int) ((sw - 30 - font.width(label) * 0.8f) / 0.8f));
		bigCenter(g, v, sx + sw - 13 - (int) (font.width(v) * 0.8f / 2), y + 12, 0.8f, valueColor, false);
		if (separator) g.fill(sx + 13, y + 20, sx + sw - 7, y + 21, L_SEP);
	}

	/* ---------------- calls ---------------- */

	private void drawCall(GuiGraphicsExtractor g, PhoneState st) {
		int cx = sx + sw / 2;
		boolean incoming = st.callState == Payloads.STATE_INCOMING;
		boolean ended = st.callState == Payloads.STATE_ENDED;
		boolean connected = st.callState == Payloads.STATE_CONNECTED;
		wallpaper(g, sx, sy, sx + sw, sy + sh);
		g.fill(sx, sy, sx + sw, sy + sh, 0xC8141418);

		String status;
		if (ended) status = st.callInfo.isEmpty() ? "Call ended" : st.callInfo;
		else if (connected) status = st.callTimer();
		else if (incoming) status = st.callVideo ? "FaceTime Video…" : "incoming call…";
		else status = (st.callVideo ? "FaceTime" : "calling") + ".".repeat((int) (System.currentTimeMillis() / 400 % 4));

		bigCenter(g, trim(st.callName, (int) ((sw - 16) / 1.5f)), cx, sy + 30, 1.5f, WHITE, false);
		center(g, status, cx, sy + 46, ended ? L_RED : 0xFFD1D1D6);
		int fs = Math.min(64, sw / 2);
		roundFace(g, st.callId, st.callName, cx - fs / 2, sy + 64, fs, 0, false);
		if (connected) {
			String voice = st.callVoice ? "Voice: Simple Voice Chat" : "No voice chat on this server";
			bigCenter(g, voice, cx, sy + 70 + fs, 0.7f, st.callVoice ? GREEN : GRAY, false);
		}
		if (ended) return;

		int by = sy + sh - 38;
		if (incoming) {
			bigButton(g, cx - 28, by, L_RED, "✕", "Decline", () -> SmpPhoneClient.callAction(Payloads.ACTION_DECLINE));
			bigButton(g, cx + 28, by, L_GREEN, st.callVideo ? "▶" : "☎", "Accept", () -> SmpPhoneClient.callAction(Payloads.ACTION_ACCEPT));
		} else {
			bigButton(g, cx - 32, by - 42, 0x55FFFFFF, "✉", "Message", () -> {
				st.callMinimized = true;
				openChat(st.callId, st.callName);
			});
			bigButton(g, cx + 32, by - 42, 0x55FFFFFF, "⌂", "Home", () -> {
				st.callMinimized = true;
				open(App.HOME);
			});
			bigButton(g, cx, by, L_RED, "✕", "End", () -> SmpPhoneClient.callAction(Payloads.ACTION_HANGUP));
		}
	}

	private void bigButton(GuiGraphicsExtractor g, int cx, int cy, int color, String glyph, String label, Runnable action) {
		circle(g, cx, cy, 12, color);
		icon(g, glyph, cx, cy, 2, WHITE);
		bigCenter(g, label, cx, cy + 15, 0.7f, WHITE, false);
		hit(cx - 12, cy - 12, cx + 12, cy + 12, action);
	}

	/**
	 * FaceTime: the other player's live 3D model, as if their front camera was on them, in front of
	 * a background matching where they are. Your own model sits picture-in-picture.
	 */
	private void drawFaceTime(GuiGraphicsExtractor g, PhoneState st) {
		FaceFeed f = st.feed;
		int cx = sx + sw / 2;

		if (st.hasLiveVideo() && (f == null || f.cameraOn())) {
			drawVideo(g, st.video, st.videoW, st.videoH);
		} else if (f == null || !f.cameraOn()) {
			g.fill(sx, sy, sx + sw, sy + sh, 0xFF1C1C1E);
			int fs = Math.min(56, sw / 2);
			roundFace(g, st.callId, st.callName, cx - fs / 2, sy + 80, fs, 0xFF1C1C1E, false);
			center(g, f == null ? "Connecting video…" : "Camera off", cx, sy + 86 + fs, GRAY);
		} else {
			drawScene(g, f);

			// head follows theirs: turning swings it, looking up/down tilts it
			float yaw = f.yaw();
			if (Float.isNaN(avgYaw)) avgYaw = yaw;
			avgYaw += Mth.wrapDegrees(yaw - avgYaw) * 0.03f;
			float tx = -Mth.clamp(Mth.wrapDegrees(yaw - avgYaw) * 1.2f, -60f, 60f);
			float ty = Mth.clamp(f.pitch() * 0.8f, -50f, 50f);
			lookX += (tx - lookX) * 0.2f;
			lookY += (ty - lookY) * 0.2f;

			LivingEntity them = modelOf(st.callId);
			if (isStandIn(them)) {
				RemotePlayer stand = (RemotePlayer) them;
				stand.setItemSlot(EquipmentSlot.MAINHAND, itemFromId(f.heldItem()));
				stand.setShiftKeyDown(f.sneaking());
				stand.setPose(f.sneaking() ? Pose.CROUCHING : Pose.STANDING);
			}
			// wide: their whole body like an F5 view; close-up: head and shoulders. Tap the video to switch.
			int y1, y2, scale;
			float yOffset;
			if (wideView) {
				y1 = sy + 52;
				y2 = sy + sh - 50;
				scale = Math.round((y2 - y1) * 0.44f);
				yOffset = 0.0625f;
			} else {
				y1 = sy + 14;
				y2 = sy + sh;
				int half = (y2 - y1) / 2;
				scale = Math.round(sw * 0.95f);
				yOffset = 0.9f - (half - 56) / (float) scale;
			}
			if (!model(g, them, sx, y1, sx + sw, y2, scale, yOffset, lookX, lookY)) {
				int fs = (int) (sw * 0.5f);
				face(g, st.callId, st.callName, cx - fs / 2 + Math.round(-lookX * 0.3f), sy + 60 + Math.round(lookY * 0.2f), fs);
			}
			hit(sx, sy + 56, sx + sw, sy + sh - 48, () -> wideView = !wideView);
		}

		// top info shade
		g.fillGradient(sx, sy, sx + sw, sy + 46, 0xAA000000, 0x00000000);
		bold(g, trim(st.callName, sw - 56), sx + 9, sy + 17, WHITE);
		String sub = st.callTimer() + (f != null ? " · " + prettyBiome(f.biome()) : "");
		bigCenter(g, trim(sub, (int) ((sw - 56) / 0.8f)), sx + 9 + (int) (font.width(trim(sub, (int) ((sw - 56) / 0.8f))) * 0.4f), sy + 28, 0.8f, 0xFFE5E5EA, false);

		// your own camera, picture in picture
		Minecraft mc = Minecraft.getInstance();
		int pw2 = 30, ph2 = 44, px2 = sx + sw - 7 - pw2, py2 = sy + 16;
		rrect(g, px2 - 1, py2 - 1, px2 + pw2 + 1, py2 + ph2 + 1, 6, 0x99FFFFFF);
		rrect(g, px2, py2, px2 + pw2, py2 + ph2, 5, 0xFF3A3A40);
		if (st.cameraOn && mc.player != null) {
			g.enableScissor(px2, py2, px2 + pw2, py2 + ph2);
			int s = 34;
			if (!model(g, mc.player, px2, py2, px2 + pw2, py2 + ph2, s, 0.9f - (ph2 / 2f - 5) / s, 0, 0)) {
				face(g, mc.player.getUUID(), mc.player.getName().getString(), px2 + 4, py2 + 9, 22);
			}
			g.disableScissor();
		} else {
			bigCenter(g, "off", px2 + pw2 / 2, py2 + ph2 / 2 - 3, 0.8f, GRAY, false);
		}

		// health, small, under the name
		if (f != null && f.cameraOn()) {
			String hp = Math.round(f.health()) + "/" + Math.round(f.maxHealth());
			int w = font.width(hp) + 16;
			rrect(g, sx + 8, sy + 40, sx + 8 + w, sy + 52, 6, 0x88000000);
			text(g, "\u2764", sx + 12, sy + 42, 0xFFFF5A5F);
			text(g, hp, sx + 21, sy + 42, WHITE);
		}

		// controls: a dark bar with camera, message, home and the red end button, like iOS
		g.fillGradient(sx, sy + sh - 70, sx + sw, sy + sh, 0x00000000, 0xAA000000);
		int barY = sy + sh - 44;
		rrect(g, sx + 8, barY, sx + sw - 8, barY + 32, 16, 0xCC1C1C1E);
		int cyb = barY + 16;
		int step = (sw - 16) / 5;
		int bx0 = sx + 8 + step / 2;
		boolean camOn = st.cameraOn;
		controlButton(g, bx0, cyb, camOn ? 0x55FFFFFF : 0xFFFFFFFF, camOn ? "◉" : "⊘", camOn ? WHITE : 0xFF1C1C1E,
			SmpPhoneClient::toggleCamera);
		boolean selfie = SmpPhoneClient.selfieOn();
		controlButton(g, bx0 + step, cyb, selfie ? 0xFFFFFFFF : 0x55FFFFFF, "☺", selfie ? 0xFF1C1C1E : WHITE,
			SmpPhoneClient::toggleSelfie);
		controlButton(g, bx0 + step * 2, cyb, 0x55FFFFFF, "✉", WHITE, () -> {
			st.callMinimized = true;
			openChat(st.callId, st.callName);
		});
		controlButton(g, bx0 + step * 3, cyb, 0x55FFFFFF, "⌂", WHITE, () -> {
			st.callMinimized = true;
			open(App.HOME);
		});
		controlButton(g, bx0 + step * 4, cyb, L_RED, "✕", WHITE, () -> SmpPhoneClient.callAction(Payloads.ACTION_HANGUP));
	}

	private void controlButton(GuiGraphicsExtractor g, int cx, int cy, int bg, String glyph, int fg, Runnable action) {
		circle(g, cx, cy, 10, bg);
		icon(g, glyph, cx, cy, 1, fg);
		hit(cx - 10, cy - 10, cx + 10, cy + 10, action);
	}

	/** The other person's live camera picture, scaled to fill the screen (same-color runs drawn together). */
	private void drawVideo(GuiGraphicsExtractor g, int[] px, int w, int h) {
		for (int y = 0; y < h; y++) {
			int y0 = sy + y * sh / h, y1 = sy + (y + 1) * sh / h;
			if (y1 <= y0) continue;
			int row = y * w;
			int x = 0;
			while (x < w) {
				int c = px[row + x];
				int e = x + 1;
				while (e < w && px[row + e] == c) e++;
				g.fill(sx + x * sw / w, y0, sx + e * sw / w, y1, c);
				x = e;
			}
		}
	}

	/** Background behind them: the overworld panorama tinted for time and weather, or the Nether/End. */
	private void drawScene(GuiGraphicsExtractor g, FaceFeed f) {
		if (f.dimension() == Payloads.DIM_NETHER) {
			g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF2A0606, 0xFF7A2210);
			return;
		}
		if (f.dimension() == Payloads.DIM_END) {
			g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF0E0A18, 0xFF33284A);
			return;
		}
		wallpaper(g, sx, sy, sx + sw, sy + sh);
		long t = Math.floorMod(f.dayTime(), 24000L);
		boolean night = t > 13000 && t < 23000;
		boolean dusk = (t > 11500 && t <= 13000) || t >= 23000;
		if (night) g.fill(sx, sy, sx + sw, sy + sh, 0xB0060A1C);
		else if (dusk) g.fill(sx, sy, sx + sw, sy + sh, 0x50F08A4B);
		if (f.raining()) {
			g.fill(sx, sy, sx + sw, sy + sh, 0x70303640);
			long now = System.currentTimeMillis();
			for (int i = 0; i < 26; i++) {
				int rx = sx + (int) ((i * 37 + now / 12) % sw);
				int ry = sy + (int) ((i * 53 + now / 4) % sh);
				g.fill(rx, ry, rx + 1, ry + 5, 0x88C8D8F0);
			}
		}
	}

	/* =========================== navigation & input =========================== */

	private void open(App next) {
		app = next;
		scroll = 0;
		if (next != App.CHAT) setFocused(null);
	}

	private void openChat(UUID id, String name) {
		chatWith = id;
		chatName = name;
		PhoneState.get().markRead(PhoneState.get().convo(id, name));
		input.setValue("");
		open(App.CHAT);
	}

	private void goHome() {
		PhoneState st = PhoneState.get();
		if (showingCall()) st.callMinimized = true;
		open(App.HOME);
	}

	private void hit(int x1, int y1, int x2, int y2, Runnable action) {
		hits.add(new Hit(x1, y1, x2, y2, action));
	}

	/** Everyone else online. Also remembers them as contacts. */
	private List<PlayerInfo> people() {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener conn = mc.getConnection();
		List<PlayerInfo> list = new ArrayList<>();
		if (conn == null || mc.player == null) return list;
		UUID self = mc.player.getUUID();
		PhoneState st = PhoneState.get();
		for (PlayerInfo p : conn.getOnlinePlayers()) {
			if (p.getProfile().id().equals(self)) continue;
			list.add(p);
			st.contact(p.getProfile().id(), p.getProfile().name());
		}
		list.sort(Comparator.comparing(p -> p.getProfile().name().toLowerCase()));
		return list;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() != 0) return false;
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.contains(event.x(), event.y())) {
				SmpPhoneClient.play(Minecraft.getInstance(), SoundEvents.UI_BUTTON_CLICK, 1.6f);
				h.action().run();
				return true;
			}
		}
		// clicking outside the phone goes back to just holding it
		if (event.x() < px || event.x() > px + pw || event.y() < py || event.y() > py + ph) {
			backToHeld();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (app == App.CHAT) scroll += scrollY * 14; // up = older messages
		else scroll -= scrollY * 14;
		scroll = Mth.clamp(scroll, 0, maxScroll);
		return true;
	}

	/** Movement keys still work while the phone is open, so you can walk around with it (not while typing). */
	private static net.minecraft.client.KeyMapping[] movementKeys() {
		var o = Minecraft.getInstance().options;
		return new net.minecraft.client.KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint};
	}

	private static boolean passMovement(int key, boolean down) {
		boolean found = false;
		for (var m : movementKeys()) {
			if (KeyMappingHelper.getBoundKeyOf(m).getValue() == key) {
				m.setDown(down);
				found = true;
			}
		}
		return found;
	}

	private static void releaseMovement() {
		for (var m : movementKeys()) m.setDown(false);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		passMovement(event.key(), false);
		return super.keyReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = input.isVisible() && input.isFocused();
		if (typing) releaseMovement();
		else if (passMovement(event.key(), true)) return true;
		if (typing && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			send();
			return true;
		}
		if (!typing && event.key() == KeyMappingHelper.getBoundKeyOf(SmpPhoneClient.openKey).getValue()) {
			backToHeld(); // press M again: cursor off, look around again
			return true;
		}
		if (!typing && event.key() == InputConstants.KEY_BACKSPACE) {
			goHome();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		releaseMovement();
		PhoneState.get().save();
		SmpPhoneClient.mode = returningToHeld ? SmpPhoneClient.Mode.HELD : SmpPhoneClient.Mode.AWAY;
		returningToHeld = false;
		super.removed();
	}
}
