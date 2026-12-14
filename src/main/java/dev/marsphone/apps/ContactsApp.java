package dev.marsphone.apps;

import dev.marsphone.msg.CallManager;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.Transport;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Contacts: My Card, your Mars Phone contacts (with skin heads and online dots), players online now
 * (tap Add: a hidden request; they become a contact when their phone answers), a contact card with
 * message / FaceTime buttons, and add-by-username.
 */
public final class ContactsApp implements PhoneApp {
	private static final long HELLO_TIMEOUT = 15_000;

	private boolean adding;
	private UUID card;
	private double scroll, maxScroll;

	@Override public String id() { return "contacts"; }
	@Override public String name() { return "Contacts"; }
	@Override public String icon() { return "app_contacts"; }

	@Override
	public boolean back(PhoneOS os) {
		if (adding || card != null) {
			adding = false;
			card = null;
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
		if (adding) add(x);
		else if (card != null) card(x);
		else list(x);
	}

	private void list(Ctx x) {
		Canvas c = x.c;
		Minecraft mc = Minecraft.getInstance();
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFFFFFFF);
		AppUi.iconButton(x, "g_plus", Ctx.W - 30, 72, 22, AppUi.BLUE, () -> adding = true);
		AppUi.largeTitle(x, "Contacts", 92);

		List<Contact> contacts = MessageStore.contacts();
		List<PlayerInfo> others = new ArrayList<>();
		ClientPacketListener conn = mc.getConnection();
		if (conn != null && mc.player != null) {
			for (PlayerInfo p : conn.getOnlinePlayers()) {
				UUID id = p.getProfile().id();
				if (!id.equals(mc.player.getUUID()) && MessageStore.contact(id) == null) others.add(p);
			}
			others.sort(Comparator.comparing(p -> p.getProfile().name().toLowerCase()));
		}
		double top = 140, bottom = Ctx.H - Ctx.BOTTOM, rowH = 58;
		double content = 86 + 30 + Math.max(1, contacts.size()) * rowH + (others.isEmpty() ? 0 : 30 + others.size() * rowH);
		maxScroll = Math.max(0, content - (bottom - top));
		c.clipRect(0, top, Ctx.W, bottom - top);
		double y = top - scroll;

		// my card
		if (mc.player != null) {
			c.head(mc.player.getUUID(), mc.player.getName().getString(), 18, y + 10, 62);
			c.text(mc.player.getName().getString(), 94, y + 20, 20, Canvas.SEMIBOLD, AppUi.TEXT);
			c.text("My Card", 94, y + 46, 14, Canvas.REGULAR, AppUi.GRAY);
		}
		y += 86;
		y = section(c, "MARS PHONE", y);
		if (contacts.isEmpty()) {
			c.text("No contacts yet — add someone online below.", 20, y + 18, 14, Canvas.REGULAR, AppUi.GRAY);
			y += rowH;
		}
		long now = System.currentTimeMillis();
		for (Contact ct : contacts) {
			if (y + rowH > top && y < bottom) {
				if (x.hover(0, Math.max(y, top), Ctx.W, rowH)) c.fill(0, y, Ctx.W, rowH, 0xFFF2F2F7);
				c.head(ct.id, ct.name, 18, y + 9, 40);
				if (Gfx.online(ct.id)) c.onlineDot(52, y + 43, 5, 0xFFFFFFFF);
				c.text(ct.name, 72, y + 10, 17, Canvas.REGULAR, AppUi.TEXT);
				String status;
				int col;
				if (ct.hasMod) {
					status = Gfx.online(ct.id) ? "Online" : "Offline";
					col = Gfx.online(ct.id) ? AppUi.GREEN : AppUi.GRAY;
				} else if (ct.helloSentAt > 0 && now - ct.helloSentAt < HELLO_TIMEOUT) {
					status = "Request sent…";
					col = 0xFFFF9500;
				} else {
					status = "No Mars Phone yet · tap to retry";
					col = AppUi.GRAY;
				}
				c.text(status, 72, y + 33, 13, Canvas.REGULAR, col);
				c.fill(72, y + rowH - 0.6, Ctx.W - 72, 0.6, AppUi.SEP);
				UUID id = ct.id;
				String name = ct.name;
				boolean confirmed = ct.hasMod;
				x.hitIn(0, y, Ctx.W, rowH, top, bottom, () -> {
					if (confirmed) card = id;
					else if (Gfx.online(id)) {
						Transport.hello(id, name);
						Notifications.toast("Request sent again");
					} else Notifications.toast(name + " is offline");
				}, () -> {
					MessageStore.removeContact(id);
					Notifications.toast("Removed " + name);
				});
			}
			y += rowH;
		}
		if (!others.isEmpty()) {
			y = section(c, "ONLINE NOW", y);
			for (PlayerInfo p : others) {
				if (y + rowH > top && y < bottom) {
					UUID id = p.getProfile().id();
					String name = p.getProfile().name();
					c.head(id, name, 18, y + 9, 40);
					c.text(name, 72, y + 19, 17, Canvas.REGULAR, AppUi.TEXT);
					boolean h = x.hover(Ctx.W - 86, y + 13, 70, 32);
					c.rrect(Ctx.W - 86, y + 13, 70, 32, 16, h ? 0xFFD6E8FF : 0xFFE8F1FF);
					c.textC("Add", Ctx.W - 51, y + 20, 15, Canvas.SEMIBOLD, AppUi.BLUE);
					x.hitIn(Ctx.W - 86, y + 13, 70, 32, top, bottom, () -> {
						Transport.hello(id, name);
						Notifications.toast("Request sent to " + name);
					}, null);
					c.fill(72, y + rowH - 0.6, Ctx.W - 72, 0.6, AppUi.SEP);
				}
				y += rowH;
			}
		}
		c.unclip();
	}

	private static double section(Canvas c, String title, double y) {
		c.fill(0, y, Ctx.W, 30, 0xFFF2F2F7);
		c.text(title, 20, y + 9, 12.5f, Canvas.SEMIBOLD, AppUi.GRAY);
		return y + 30;
	}

	private void card(Ctx x) {
		Canvas c = x.c;
		Contact ct = MessageStore.contact(card);
		if (ct == null) {
			card = null;
			return;
		}
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFF2F2F7);
		AppUi.backButton(x, "Contacts", AppUi.BLUE, () -> card = null);
		c.head(ct.id, ct.name, Ctx.W / 2 - 60, 100, 120);
		c.textC(ct.name, Ctx.W / 2, 236, 28, Canvas.SEMIBOLD, AppUi.TEXT);
		c.textC(Gfx.online(ct.id) ? "Online now" : "Offline", Ctx.W / 2, 274, 15, Canvas.REGULAR, Gfx.online(ct.id) ? AppUi.GREEN : AppUi.GRAY);
		String[][] actions = {{"g_message", "message"}, {"g_video", "video"}, {"g_phone", "call"}};
		double bw = 104, gap = 10, bx = (Ctx.W - (bw * 3 + gap * 2)) / 2;
		for (int i = 0; i < 3; i++) {
			double ax = bx + i * (bw + gap);
			boolean h = x.hover(ax, 312, bw, 64);
			c.rrect(ax, 312, bw, 64, 14, h ? 0xFFE8E8ED : 0xFFFFFFFF);
			c.iconC(actions[i][0], ax + bw / 2, 334, 24, AppUi.BLUE);
			c.textC(actions[i][1], ax + bw / 2, 352, 12, Canvas.MEDIUM, AppUi.BLUE);
			int idx = i;
			x.hit(ax, 312, bw, 64, () -> {
				if (idx == 0) MessagesApp.openThread(x.os, ct.id, ct.name);
				else CallManager.start(ct.id, ct.name);
			});
		}
		c.rrect(16, 400, Ctx.W - 32, 54, 12, 0xFFFFFFFF);
		c.text("Remove Contact", 32, 418, 17, Canvas.REGULAR, AppUi.RED);
		x.hit(16, 400, Ctx.W - 32, 54, () -> {
			MessageStore.removeContact(ct.id);
			card = null;
		});
	}

	private void add(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFFF2F2F7);
		c.textC("New Contact", Ctx.W / 2, 62, 17, Canvas.SEMIBOLD, AppUi.TEXT);
		c.text("Cancel", 18, 62, 17, Canvas.REGULAR, AppUi.BLUE);
		x.hit(0, 52, 100, 40, () -> adding = false);
		c.rrect(16, 120, Ctx.W - 32, 50, 12, 0xFFFFFFFF);
		x.field("add-contact", 32, 120, Ctx.W - 64, 50, "Minecraft username", 17, AppUi.TEXT, this::addByName);
		double y = 186;
		for (String line : c.wrap("They need Mars Phone and to be on this server. Their phone answers automatically and they show up in your contacts.", Ctx.W - 64, 14, Canvas.REGULAR)) {
			c.text(line, 32, y, 14, Canvas.REGULAR, AppUi.GRAY);
			y += 19;
		}
		AppUi.pill(x, Ctx.W / 2, y + 16, "Send Request", AppUi.BLUE, 0xFFFFFFFF, () -> addByName(x.os.fieldText()));
	}

	private void addByName(String name) {
		if (name == null || name.isBlank()) return;
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		PlayerInfo found = null;
		if (conn != null) for (PlayerInfo p : conn.getOnlinePlayers()) if (p.getProfile().name().equalsIgnoreCase(name.strip())) found = p;
		if (found == null) {
			// not in your tab list (offline, or hidden by a server plugin): look up their UUID and send anyway
			String n = name.strip();
			if (!n.matches("[A-Za-z0-9_]{2,16}")) {
				Notifications.toast("That isn't a valid username");
				return;
			}
			adding = false;
			Notifications.toast("Sending request to " + n + "…");
			dev.marsphone.gif.Http.POOL.execute(() -> {
				UUID id;
				String real = n;
				try {
					byte[] body = dev.marsphone.gif.Http.get("https://api.mojang.com/users/profiles/minecraft/" + n, 16 * 1024);
					var o = com.google.gson.JsonParser.parseString(new String(body, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
					String hex = o.get("id").getAsString();
					id = UUID.fromString(hex.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
					real = o.get("name").getAsString();
				} catch (Exception e) {
					// cracked/offline-mode servers use this UUID
					id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + n).getBytes(java.nio.charset.StandardCharsets.UTF_8));
				}
				UUID fid = id;
				String fname = real;
				Minecraft.getInstance().execute(() -> {
					Transport.hello(fid, fname);
					Notifications.toast("Request sent to " + fname);
				});
			});
			return;
		}
		if (Minecraft.getInstance().player != null && found.getProfile().id().equals(Minecraft.getInstance().player.getUUID())) {
			Notifications.toast("That's you!");
			return;
		}
		Transport.hello(found.getProfile().id(), found.getProfile().name());
		Notifications.toast("Request sent to " + found.getProfile().name());
		adding = false;
	}
}
