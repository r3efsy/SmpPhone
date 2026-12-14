package dev.marsphone.apps;

import dev.marsphone.msg.MessageStore;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.Transport;
import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.InputSpec;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Contacts. Adding someone sends them a hidden "hello"; if they run Mars Phone their phone answers and
 * they become a confirmed contact you can message. Online players are listed below for quick adding.
 * Tap a confirmed contact to message them; right-click (or the trash icon) removes a contact.
 */
public final class ContactsApp implements PhoneApp {
	private static final long HELLO_TIMEOUT = 15_000;

	private boolean adding;
	private double scroll;
	private int maxScroll;

	@Override public String id() { return "contacts"; }
	@Override public String name() { return "Contacts"; }
	@Override public int color() { return 0xFF8E8E93; }
	@Override public String icon() { return "contacts"; }

	@Override
	public boolean back(PhoneOS os) {
		if (adding) {
			adding = false;
			return true;
		}
		return false;
	}

	@Override
	public void scroll(double amount) {
		scroll = Mth.clamp(scroll - amount * 16, 0, maxScroll);
	}

	@Override
	public void render(AppContext c) {
		if (adding) renderAdd(c);
		else renderList(c);
	}

	private void renderAdd(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = AppUi.header(c, "Add Contact", () -> adding = false, null, null);
		int fy = top + 10;
		Gfx.rrect(g, c.x + 8, fy, c.right() - 8, fy + 18, 7, Gfx.CARD);
		c.input(new InputSpec("add-contact", c.x + 14, fy + 5, c.w - 28, "Minecraft username", 16, Gfx.TEXT, this::addByName));
		int y = fy + 26;
		for (String line : Gfx.wrap("They need to be online and have Mars Phone. Press Enter to send a contact request.", c.w - 20)) {
			Gfx.center(g, line, c.cx(), y, Gfx.SEC);
			y += 10;
		}
		AppUi.button(c, c.x + 24, y + 8, c.right() - 24, y + 24, "Send request", Gfx.BLUE, Gfx.WHITE,
			() -> addByName(c.os.inputText()));
	}

	private void addByName(String name) {
		if (name == null || name.isBlank()) return;
		PlayerInfo info = find(name.strip());
		if (info == null) {
			Notifications.toast(name.strip() + " isn't online");
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && info.getProfile().id().equals(mc.player.getUUID())) {
			Notifications.toast("That's you!");
			return;
		}
		Transport.hello(info.getProfile().id(), info.getProfile().name());
		Notifications.toast("Request sent to " + info.getProfile().name());
		adding = false;
	}

	private static PlayerInfo find(String name) {
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn == null) return null;
		for (PlayerInfo p : conn.getOnlinePlayers()) if (p.getProfile().name().equalsIgnoreCase(name)) return p;
		return null;
	}

	private void renderList(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int top = AppUi.bigTitle(c, "Contacts", "plus", () -> adding = true);
		int bottom = c.bottom();
		List<Contact> contacts = MessageStore.contacts();

		// online players who aren't contacts yet
		List<PlayerInfo> others = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener conn = mc.getConnection();
		if (conn != null && mc.player != null) {
			for (PlayerInfo p : conn.getOnlinePlayers()) {
				UUID id = p.getProfile().id();
				if (id.equals(mc.player.getUUID()) || MessageStore.contact(id) != null) continue;
				others.add(p);
			}
			others.sort(Comparator.comparing(p -> p.getProfile().name().toLowerCase()));
		}

		int rowH = 28, sectionH = 16;
		int content = sectionH + Math.max(1, contacts.size()) * rowH + (others.isEmpty() ? 0 : sectionH + others.size() * rowH);
		maxScroll = Math.max(0, content - (bottom - top));
		int y = top - (int) scroll;

		y = section(g, c, "MARS PHONE CONTACTS", y, top, bottom);
		if (contacts.isEmpty()) {
			AppUi.textClip(g, "None yet: add someone below or tap +", c.x + 10, y + 9, top, bottom, Gfx.SEC);
			y += rowH;
		}
		long now = System.currentTimeMillis();
		for (Contact ct : contacts) {
			int y2 = y + rowH;
			if (y >= top && y2 <= bottom) {
				boolean hover = c.hover(c.x, y, c.right() - 24, y2);
				g.fill(c.x, y, c.right(), y2, hover ? 0xFFF7F7F9 : Gfx.CARD);
				Gfx.roundFace(g, ct.id, ct.name, c.x + 8, y + 5, 18, hover ? 0xFFF7F7F9 : Gfx.CARD);
				if (Gfx.online(ct.id)) Gfx.circle(g, c.x + 24, y + 21, 3, Gfx.GREEN);
				Gfx.text(g, Gfx.trim(ct.name, c.w - 70), c.x + 32, y + 5, Gfx.TEXT);
				String status;
				int color;
				if (ct.hasMod) {
					status = "Mars Phone";
					color = Gfx.GREEN;
				} else if (ct.helloSentAt > 0 && now - ct.helloSentAt < HELLO_TIMEOUT) {
					status = "Waiting for reply…";
					color = Gfx.ORANGE;
				} else {
					status = "No reply · tap to retry";
					color = Gfx.SEC;
				}
				Gfx.text(g, status, c.x + 32, y + 16, color);
				g.fill(c.x + 32, y2 - 1, c.right(), y2, Gfx.SEP);
				// trash
				int tx = c.right() - 12;
				boolean th = c.hover(tx - 9, y, tx + 9, y2);
				Gfx.icon(g, "trash", tx, y + 14, 1, th ? Gfx.RED : 0xFFC7C7CC);
				UUID id = ct.id;
				String name = ct.name;
				boolean confirmed = ct.hasMod;
				Runnable remove = () -> {
					MessageStore.removeContact(id);
					Notifications.toast("Removed " + name);
				};
				c.hit(c.x, y, c.right() - 24, y2, () -> {
					if (confirmed) MessagesApp.openThread(c.os, id, name);
					else if (Gfx.online(id)) {
						Transport.hello(id, name);
						Notifications.toast("Request sent again");
					} else Notifications.toast(name + " is offline");
				}, remove);
				c.hit(tx - 9, y, tx + 9, y2, remove);
			}
			y = y2;
		}

		if (!others.isEmpty()) {
			y = section(g, c, "ONLINE NOW", y, top, bottom);
			for (PlayerInfo p : others) {
				int y2 = y + rowH;
				if (y >= top && y2 <= bottom) {
					g.fill(c.x, y, c.right(), y2, Gfx.CARD);
					UUID id = p.getProfile().id();
					String name = p.getProfile().name();
					Gfx.roundFace(g, id, name, c.x + 8, y + 5, 18, Gfx.CARD);
					Gfx.text(g, Gfx.trim(name, c.w - 80), c.x + 32, y + 10, Gfx.TEXT);
					AppUi.button(c, c.right() - 40, y + 6, c.right() - 6, y + 22, "Add", 0xFFE5F0FF, Gfx.BLUE, () -> {
						Transport.hello(id, name);
						Notifications.toast("Request sent to " + name);
					});
					g.fill(c.x + 32, y2 - 1, c.right(), y2, Gfx.SEP);
				}
				y = y2;
			}
		}
	}

	private static int section(GuiGraphicsExtractor g, AppContext c, String title, int y, int top, int bottom) {
		AppUi.fillClip(g, c.x, y, c.right(), y + 16, top, bottom, Gfx.BG);
		AppUi.textClip(g, title, c.x + 10, y + 5, top, bottom, Gfx.SEC);
		return y + 16;
	}
}
