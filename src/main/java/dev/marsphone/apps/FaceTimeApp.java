package dev.marsphone.apps;

import dev.marsphone.msg.CallManager;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Call;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.render.WorldFeed;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.PhoneOS;
import dev.marsphone.ui.Skins;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * FaceTime: Recents (incoming/outgoing/missed/declined with durations), new call, ringing, incoming
 * call (Accept / Decline) and the in-call screen: name + timer, picture-in-picture self view (your real
 * camera: front = selfie, back = what you see), and mute / speaker / camera / flip / message + end.
 */
public final class FaceTimeApp implements PhoneApp {
	private boolean picking;
	private double scroll, maxScroll;

	@Override public String id() { return "facetime"; }
	@Override public String name() { return "FaceTime"; }
	@Override public String icon() { return "app_facetime"; }

	@Override
	public int badge() {
		return MessageStore.missedCalls();
	}

	@Override
	public void onOpen(PhoneOS os) {
		MessageStore.lastCallsSeen = System.currentTimeMillis();
	}

	@Override
	public boolean darkStatusText() {
		return !CallManager.inCall() && CallManager.endedText() == null;
	}

	/** FaceTime never switches your game to F5: the front camera self-view is drawn from your skin. */
	@Override
	public boolean wantsSelfie() {
		return false;
	}

	@Override
	public boolean back(PhoneOS os) {
		if (picking) {
			picking = false;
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
		if (CallManager.inCall()) {
			if (CallManager.state() == CallManager.State.INCOMING) incoming(x);
			else call(x);
		} else if (CallManager.endedText() != null) {
			ended(x);
		} else if (picking) {
			pick(x);
		} else {
			recents(x);
		}
	}

	/* =========================== recents =========================== */

	private void recents(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		AppUi.largeTitle(x, "FaceTime", 92);
		boolean service = CallManager.available();
		c.text(service ? "Your selfie camera comes on as soon as you call." : "No Service · FaceTime is unavailable right now.", 20, 138, 13,
			Canvas.REGULAR, service ? AppUi.GRAY : AppUi.RED);
		boolean hover = service && x.hover(20, 164, Ctx.W - 40, 42);
		c.rrect(20, 164, Ctx.W - 40, 42, 12, !service ? 0xFFB8B8BD : hover ? 0xFF2DB24F : AppUi.GREEN);
		c.iconC("g_video", 140, 185, 20, 0xFFFFFFFF);
		c.text("New FaceTime", 158, 175, 17, Canvas.SEMIBOLD, 0xFFFFFFFF);
		if (service) x.hit(20, 164, Ctx.W - 40, 42, () -> picking = true);
		c.text("RECENT", 34, 224, 12.5f, Canvas.REGULAR, AppUi.GRAY);

		List<Call> calls = MessageStore.calls();
		double top = 246, bottom = Ctx.H - Ctx.BOTTOM, rowH = 66;
		if (calls.isEmpty()) {
			c.textC("No recent calls", Ctx.W / 2, top + 40, 15, Canvas.REGULAR, AppUi.GRAY);
			maxScroll = 0;
			return;
		}
		maxScroll = Math.max(0, calls.size() * rowH - (bottom - top));
		c.clipRect(0, top, Ctx.W, bottom - top);
		double y = top - scroll;
		for (Call call : calls) {
			if (y + rowH > top && y < bottom) {
				boolean missed = call.incoming && ("missed".equals(call.result));
				c.head(call.peer, call.name, 18, y + 10, 46);
				if (Gfx.online(call.peer)) c.onlineDot(58, y + 50, 5.5, 0xFFFFFFFF);
				c.text(c.trim(call.name, 150, 17, Canvas.SEMIBOLD), 76, y + 13, 17, Canvas.SEMIBOLD, missed || "declined".equals(call.result) && call.incoming ? AppUi.RED : AppUi.TEXT);
				c.text(detail(call), 76, y + 36, 13, Canvas.REGULAR, AppUi.GRAY);
				c.textR(AppUi.when(call.time), Ctx.W - 108, y + 24, 14, Canvas.REGULAR, AppUi.GRAY);
				UUID id = call.peer;
				String name = call.name;
				AppUi.iconButton(x, "g_info", Ctx.W - 84, y + rowH / 2, 22, AppUi.BLUE, () -> MessagesApp.openThread(x.os, id, name));
				boolean vh = x.hover(Ctx.W - 58, y + 14, 38, 38);
				c.circle(Ctx.W - 39, y + rowH / 2, 19, vh ? 0xFF2DB24F : AppUi.GREEN);
				c.iconC("g_video", Ctx.W - 39, y + rowH / 2, 18, 0xFFFFFFFF);
				x.hitIn(Ctx.W - 58, y + 14, 38, 38, top, bottom, () -> CallManager.start(id, name), null);
				c.fill(76, y + rowH - 0.6, Ctx.W - 76, 0.6, AppUi.SEP);
			}
			y += rowH;
		}
		c.unclip();
	}

	private static String detail(Call call) {
		return switch (call.result) {
			case "missed" -> "Missed FaceTime";
			case "declined" -> "Declined";
			case "cancelled" -> "Cancelled";
			case "no answer" -> "No Answer";
			default -> (call.incoming ? "Incoming, " : "Outgoing, ") + duration(call.seconds);
		};
	}

	private static String duration(int s) {
		if (s < 60) return s + " sec";
		if (s < 3600) return (s / 60) + " min";
		return (s / 3600) + " hr " + (s % 3600 / 60) + " min";
	}

	private void pick(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		c.textC("New FaceTime", Ctx.W / 2, 62, 17, Canvas.SEMIBOLD, AppUi.TEXT);
		c.textR("Cancel", Ctx.W - 18, 62, 17, Canvas.REGULAR, AppUi.BLUE);
		x.hit(Ctx.W - 90, 52, 90, 40, () -> picking = false);
		List<Contact> list = new ArrayList<>();
		for (Contact ct : MessageStore.contacts()) if (ct.hasMod) list.add(ct);
		if (list.isEmpty()) {
			c.textC("No contacts with Mars Phone yet", Ctx.W / 2, 200, 16, Canvas.MEDIUM, AppUi.GRAY);
			AppUi.pill(x, Ctx.W / 2, 230, "Open Contacts", AppUi.BLUE, 0xFFFFFFFF, () -> x.os.open("contacts"));
			return;
		}
		double y = 110;
		for (Contact ct : list) {
			if (y > Ctx.H - 90) break;
			if (x.hover(0, y, Ctx.W, 60)) c.fill(0, y, Ctx.W, 60, 0xFFF2F2F7);
			c.head(ct.id, ct.name, 18, y + 9, 42);
			c.text(ct.name, 74, y + 12, 17, Canvas.SEMIBOLD, AppUi.TEXT);
			c.text(Gfx.online(ct.id) ? "Online" : "Offline", 74, y + 34, 13, Canvas.REGULAR, Gfx.online(ct.id) ? AppUi.GREEN : AppUi.GRAY);
			c.circle(Ctx.W - 39, y + 30, 19, AppUi.GREEN);
			c.iconC("g_video", Ctx.W - 39, y + 30, 18, 0xFFFFFFFF);
			UUID id = ct.id;
			String name = ct.name;
			x.hit(0, y, Ctx.W, 60, () -> {
				picking = false;
				CallManager.start(id, name);
			});
			c.fill(74, y + 59.4, Ctx.W - 74, 0.6, AppUi.SEP);
			y += 60;
		}
	}

	/* =========================== calls =========================== */

	/** The other person's "video": their skin, framed like a selfie, gently moving. */
	private static void remoteVideo(Canvas c, UUID peer, String name, boolean cameraOn) {
		if (!cameraOn) {
			c.gradient(0, 0, Ctx.W, Ctx.H, 0xFF2C2C2E, 0xFF0B0B0C);
			c.head(peer, name, Ctx.W / 2 - 70, 300, 140);
			c.iconC("g_video", Ctx.W / 2, 480, 28, 0x99FFFFFF);
			c.textC("Camera Off", Ctx.W / 2, 500, 15, Canvas.MEDIUM, 0x99FFFFFF);
			return;
		}
		c.gradient(0, 0, Ctx.W, Ctx.H * 0.62, 0xFF7FB0F5, 0xFFB9D3F5);
		c.gradient(0, Ctx.H * 0.62, Ctx.W, Ctx.H * 0.38, 0xFF6E9A4A, 0xFF4E7533);
		BufferedImage body = front(peer);
		double t = System.currentTimeMillis() / 1000.0;
		double s = 17.5; // screen points per skin pixel
		double bx = Ctx.W / 2 - 8 * s + Math.sin(t * 0.9) * 5, by = 250 + Math.sin(t * 1.7) * 4;
		c.g.rotate(Math.sin(t * 0.7) * 0.025, Ctx.W / 2, 420);
		if (body != null) c.pixels(body, bx, by, 16 * s, 32 * s);
		c.g.rotate(-Math.sin(t * 0.7) * 0.025, Ctx.W / 2, 420);
	}

	/** Front view of a player from their skin: head, body, arms and legs with overlay layers (16x32 px). */
	private static BufferedImage front(UUID id) {
		BufferedImage skin = Skins.skin(id);
		if (skin == null) return null;
		BufferedImage out = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB);
		part(skin, out, 8, 8, 40, 8, 4, 0, 8, 8);     // head + hat
		part(skin, out, 20, 20, 20, 36, 4, 8, 8, 12); // body + jacket
		part(skin, out, 44, 20, 44, 36, 0, 8, 4, 12); // right arm (viewer's left)
		part(skin, out, 36, 52, 52, 52, 12, 8, 4, 12); // left arm
		part(skin, out, 4, 20, 4, 36, 4, 20, 4, 12);  // right leg
		part(skin, out, 20, 52, 4, 52, 8, 20, 4, 12); // left leg
		return out;
	}

	private static void part(BufferedImage skin, BufferedImage out, int bx, int by, int ox, int oy, int dx, int dy, int w, int h) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = skin.getRGB(bx + x, by + y);
				if ((c >>> 24) < 16) continue;
				int o = skin.getRGB(ox + x, oy + y);
				out.setRGB(dx + x, dy + y, (o >>> 24) > 128 ? o | 0xFF000000 : c | 0xFF000000);
			}
		}
	}

	private void call(Ctx x) {
		Canvas c = x.c;
		boolean active = CallManager.state() == CallManager.State.ACTIVE;
		remoteVideo(c, CallManager.peer(), CallManager.peerName(), !active || CallManager.remoteCamera);
		if (!active) c.fill(0, 0, Ctx.W, Ctx.H, 0x66000000);
		c.gradient(0, 0, Ctx.W, 200, 0x88000000, 0x00000000);
		c.gradient(0, Ctx.H - 330, Ctx.W, 330, 0x00000000, 0x99000000);

		c.textC(c.trim(CallManager.peerName(), 240, 28, Canvas.BOLD), Ctx.W / 2 - 40, 92, 28, Canvas.BOLD, 0xFFFFFFFF);
		c.textC(active ? CallManager.timer() : "FaceTime…", Ctx.W / 2 - 40, 128, 15, Canvas.MEDIUM, 0xD9FFFFFF);
		if (active && CallManager.remoteMuted) c.iconC("g_mic_off", Ctx.W / 2 - 40, 172, 18, 0xD9FFFFFF);
		if (active && dev.marsphone.msg.CallAudio.remoteTalking()) c.ring(Ctx.W / 2 - 40 + c.width(CallManager.peerName(), 28, Canvas.BOLD) / 2 + 14, 107, 5, 3, AppUi.GREEN);
		if (active && !CallManager.voiceStatus().isEmpty()) c.textC(CallManager.voiceStatus(), Ctx.W / 2 - 40, 150, 12, Canvas.MEDIUM, 0xB3FFFFFF);

		// picture in picture: your own camera
		double pw = 104, ph = 150, px = Ctx.W - pw - 16, py = 62;
		c.rrect(px - 1, py - 1, pw + 2, ph + 2, 15, 0x55FFFFFF);
		if (CallManager.cameraOn && CallManager.front) {
			// front camera: you, from your skin (your game view stays first person)
			var mc = net.minecraft.client.Minecraft.getInstance();
			c.clipRound(px, py, pw, ph, 14);
			c.gradient(px, py, pw, ph * 0.62, 0xFF7FB0F5, 0xFFB9D3F5);
			c.gradient(px, py + ph * 0.62, pw, ph * 0.38, 0xFF6E9A4A, 0xFF4E7533);
			BufferedImage me = mc.player == null ? null : front(mc.player.getUUID());
			if (me != null) {
				double s = pw / 16 * 1.1;
				c.pixels(me, px + pw / 2 - 8 * s, py + ph * 0.22, 16 * s, 32 * s);
			}
			c.unclip();
		} else if (CallManager.cameraOn) {
			// back camera: what you're looking at, live
			BufferedImage feed = WorldFeed.request((float) (pw / ph), 1f, (int) Math.round(pw * Canvas.SCALE));
			if (feed != null) c.cover(feed, px, py, pw, ph, 14);
			else c.rrect(px, py, pw, ph, 14, 0xFF1C1C1E);
		} else {
			c.rrect(px, py, pw, ph, 14, 0xFF1C1C1E);
			c.iconC("g_video", px + pw / 2, py + ph / 2, 26, 0x88FFFFFF);
		}

		// controls
		String[][] btn = {
			{CallManager.muted ? "g_mic_off" : "g_mic", "mute"},
			{"g_speaker", "speaker"},
			{"g_camera", "camera"},
			{"g_flip", "flip"},
			{"g_message", "message"}};
		boolean[] on = {CallManager.muted, CallManager.speaker, !CallManager.cameraOn, !CallManager.front, false};
		double by = Ctx.H - 236, gap = (Ctx.W - 40) / 5.0;
		for (int i = 0; i < btn.length; i++) {
			double cx = 20 + gap * i + gap / 2;
			boolean hover = x.hover(cx - 28, by - 28, 56, 56);
			c.circle(cx, by, 27, on[i] ? 0xFFFFFFFF : hover ? 0x66FFFFFF : 0x40FFFFFF);
			c.iconC(btn[i][0], cx, by, 24, on[i] ? 0xFF000000 : 0xFFFFFFFF);
			c.textC(btn[i][1], cx, by + 34, 11.5f, Canvas.MEDIUM, 0xE6FFFFFF);
			int idx = i;
			x.hit(cx - 30, by - 30, 60, 76, () -> {
				switch (idx) {
					case 0 -> CallManager.toggleMute();
					case 1 -> CallManager.toggleSpeaker();
					case 2 -> CallManager.toggleCamera();
					case 3 -> CallManager.flip();
					default -> MessagesApp.openThread(x.os, CallManager.peer(), CallManager.peerName());
				}
			});
		}
		double ey = Ctx.H - 126;
		boolean eh = x.hover(Ctx.W / 2 - 36, ey - 36, 72, 72);
		c.circle(Ctx.W / 2, ey, 35, eh ? 0xFFE0352B : 0xFFFF3B30);
		c.iconC("g_end", Ctx.W / 2, ey, 34, 0xFFFFFFFF);
		c.textC("end", Ctx.W / 2, ey + 42, 12, Canvas.MEDIUM, 0xE6FFFFFF);
		x.hit(Ctx.W / 2 - 40, ey - 40, 80, 96, CallManager::end);
		c.circle(Ctx.W / 2 + 68, ey, 16, 0x40FFFFFF);
		c.iconC("g_speaker", Ctx.W / 2 + 68, ey, 15, 0xFFFFFFFF);
	}

	private void incoming(Ctx x) {
		Canvas c = x.c;
		remoteVideo(c, CallManager.peer(), CallManager.peerName(), true);
		c.fill(0, 0, Ctx.W, Ctx.H, 0x8C000000);
		c.head(CallManager.peer(), CallManager.peerName(), Ctx.W / 2 - 46, 110, 92);
		c.textC(c.trim(CallManager.peerName(), 300, 30, Canvas.BOLD), Ctx.W / 2, 220, 30, Canvas.BOLD, 0xFFFFFFFF);
		c.textC("FaceTime Video", Ctx.W / 2, 262, 17, Canvas.MEDIUM, 0xCCFFFFFF);
		double y = Ctx.H - 160;
		bigButton(x, 92, y, 0xFFFF3B30, "g_end", "Decline", CallManager::decline);
		bigButton(x, Ctx.W - 92, y, 0xFF34C759, "g_accept", "Accept", CallManager::accept);
	}

	private static void bigButton(Ctx x, double cx, double cy, int color, String glyph, String label, Runnable action) {
		Canvas c = x.c;
		boolean hover = x.hover(cx - 38, cy - 38, 76, 76);
		c.circle(cx, cy, 37, hover ? Canvas.mix(color, 0xFF000000, 0.15f) : color);
		c.iconC(glyph, cx, cy, 36, 0xFFFFFFFF);
		c.textC(label, cx, cy + 46, 14, Canvas.MEDIUM, 0xFFFFFFFF);
		x.hit(cx - 40, cy - 40, 80, 100, action);
	}

	private void ended(Ctx x) {
		Canvas c = x.c;
		c.gradient(0, 0, Ctx.W, Ctx.H, 0xFF2C2C2E, 0xFF0B0B0C);
		c.textC(CallManager.endedText(), Ctx.W / 2, Ctx.H / 2 - 20, 26, Canvas.BOLD, 0xFFFFFFFF);
	}
}
