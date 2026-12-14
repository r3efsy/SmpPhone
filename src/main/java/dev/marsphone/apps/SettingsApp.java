package dev.marsphone.apps;

import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.Minecraft;

/** Settings: your profile (skin head), notifications, messaging, GIF search keys and safety, about. */
public final class SettingsApp implements PhoneApp {
	private String editingKey;
	private long clearArmed;
	private double scroll, maxScroll;

	@Override public String id() { return "settings"; }
	@Override public String name() { return "Settings"; }
	@Override public String icon() { return "app_settings"; }

	@Override
	public boolean back(PhoneOS os) {
		if (editingKey != null) {
			editingKey = null;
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
		if (editingKey != null) {
			keyEditor(x);
			return;
		}
		Canvas c = x.c;
		MarsConfig cfg = MarsConfig.get();
		Minecraft mc = Minecraft.getInstance();
		c.fill(0, 0, Ctx.W, Ctx.H, AppUi.BG);
		double top = 54, bottom = Ctx.H;
		c.clipRect(0, top, Ctx.W, bottom - top);
		double y = 92 - scroll, start = y;
		c.text("Settings", 20, y, 33, Canvas.BOLD, AppUi.TEXT);
		y += 58;

		// profile card
		c.rrect(16, y, Ctx.W - 32, 82, 12, AppUi.CARD);
		if (mc.player != null) {
			c.head(mc.player.getUUID(), mc.player.getName().getString(), 30, y + 13, 56);
			c.text(mc.player.getName().getString(), 100, y + 20, 20, Canvas.SEMIBOLD, AppUi.TEXT);
			c.text("Mars Phone ID, Camera & Messages", 100, y + 46, 13, Canvas.REGULAR, AppUi.GRAY);
		}
		y += 104;

		y = group(c, "MARS PHONE NETWORK", y);
		var rs = dev.marsphone.msg.Relay.status();
		String rsText = switch (rs) {
			case ONLINE -> "Connected";
			case CONNECTING -> "Connecting…";
			case NO_SERVICE -> "No Service";
			case NOT_VERIFIED -> "Account not verified";
			default -> "Off (same server only)";
		};
		y = row(x, y, null, "Status", rsText, false, false, null);
		y = row(x, y, null, "Relay server", cfg.relayAddress.isBlank() ? "Not Set" : cfg.relayAddress, false, false, () -> edit(x, "relay"));
		int waiting = dev.marsphone.msg.Relay.queued();
		if (waiting > 0) y = row(x, y, null, "Waiting to send", String.valueOf(waiting), false, false, null);
		if (rs == dev.marsphone.msg.Relay.Status.NOT_VERIFIED || rs == dev.marsphone.msg.Relay.Status.NO_SERVICE) {
			String detail = dev.marsphone.msg.Relay.statusDetail();
			if (!detail.isEmpty()) {
				for (String line : c.wrap(detail, Ctx.W - 64, 12, Canvas.REGULAR)) {
					c.text(line, 32, y + 4, 12, Canvas.REGULAR, AppUi.GRAY);
					y += 16;
				}
				y += 6;
			}
		}
		y += 22;
		y = group(c, "DISPLAY", y);
		y = row(x, y, null, "Minecraft font", null, cfg.minecraftFont, true, () -> {
			cfg.minecraftFont = !cfg.minecraftFont;
			MarsConfig.save();
		});
		y += 22;
		y = group(c, "NOTIFICATIONS", y);
		y = row(x, y, "app_messages", "Banners", null, cfg.banners, true, () -> {
			cfg.banners = !cfg.banners;
			MarsConfig.save();
		});
		y += 22;
		y = group(c, "MESSAGES", y);
		y = row(x, y, "app_facetime", "Send pacing", String.format("%.1f s", cfg.sendIntervalMs / 1000f), false, false, () -> {
			int[] steps = {800, 1100, 1500, 2000};
			int next = steps[0];
			for (int i = 0; i < steps.length; i++) if (steps[i] == cfg.sendIntervalMs) next = steps[(i + 1) % steps.length];
			cfg.sendIntervalMs = next;
			MarsConfig.save();
		});
		boolean armed = System.currentTimeMillis() - clearArmed < 3000;
		y = row(x, y, null, armed ? "Tap again to clear all chats" : "Clear All Chats", null, false, false, () -> {
			if (System.currentTimeMillis() - clearArmed < 3000) {
				MessageStore.clearAll();
				clearArmed = 0;
				Notifications.toast("Chats cleared");
			} else clearArmed = System.currentTimeMillis();
		});
		y += 22;
		y = group(c, "GIFS", y);
		y = row(x, y, null, "KLIPY key", cfg.klipyKey.isBlank() ? "Not Set" : "Set", false, false, () -> edit(x, "klipy"));
		y = row(x, y, null, "GIPHY key", cfg.giphyKey.isBlank() ? "Not Set" : "Set", false, false, () -> edit(x, "giphy"));
		y = row(x, y, null, "GIFs from any site", null, cfg.anyGifHost, true, () -> {
			cfg.anyGifHost = !cfg.anyGifHost;
			MarsConfig.save();
		});
		y += 22;
		y = group(c, "ABOUT", y);
		y = row(x, y, null, "Version", "Mars Phone 1.1", false, false, null);
		y = row(x, y, null, "Photos", "screenshots/" + PhotoCapture.folder().getFileName(), false, false, null);
		y = row(x, y, null, "Controls", "K focus · Esc corner", false, false, null);
		c.unclip();
		maxScroll = Math.max(0, (y + scroll) - start - (bottom - top) + 80);
	}

	private void edit(Ctx x, String which) {
		editingKey = which;
		MarsConfig cfg = MarsConfig.get();
		x.os.setField("key:" + which, "klipy".equals(which) ? cfg.klipyKey : "relay".equals(which) ? cfg.relayAddress : cfg.giphyKey);
	}

	private static double group(Canvas c, String title, double y) {
		c.text(title, 32, y, 12.5f, Canvas.REGULAR, AppUi.GRAY);
		return y + 22;
	}

	private static double row(Ctx x, double y, String icon, String label, String value, boolean on, boolean toggle, Runnable action) {
		Canvas c = x.c;
		double h = 48;
		boolean hover = action != null && x.hover(16, y, Ctx.W - 32, h);
		c.rrect(16, y, Ctx.W - 32, h, 12, hover ? 0xFFE9E9EE : AppUi.CARD);
		double tx = 32;
		if (icon != null) {
			c.icon(icon, 30, y + 10, 28, 0);
			tx = 70;
		}
		c.text(label, tx, y + 14, 16.5f, Canvas.REGULAR, label.startsWith("Tap again") || label.startsWith("Clear") ? AppUi.RED : AppUi.TEXT);
		if (toggle) AppUi.toggle(c, Ctx.W - 84, y + 8.5, on);
		else if (value != null) c.textR(value, Ctx.W - (action != null ? 46 : 32), y + 15, 15.5f, Canvas.REGULAR, AppUi.GRAY);
		if (action != null && !toggle) c.iconC("g_chevron", Ctx.W - 34, y + h / 2, 12, 0xFFC4C4C6);
		if (action != null) x.hit(16, y, Ctx.W - 32, h, action);
		return y + h + 1;
	}

	private void keyEditor(Ctx x) {
		Canvas c = x.c;
		boolean klipy = "klipy".equals(editingKey), relay = "relay".equals(editingKey);
		c.fill(0, 0, Ctx.W, Ctx.H, AppUi.BG);
		AppUi.backButton(x, "Settings", AppUi.BLUE, () -> editingKey = null);
		c.text(relay ? "Relay server" : klipy ? "KLIPY key" : "GIPHY key", 20, 100, 28, Canvas.BOLD, AppUi.TEXT);
		c.rrect(16, 150, Ctx.W - 32, 50, 12, AppUi.CARD);
		x.field("key:" + editingKey, 32, 150, Ctx.W - 64, 50, relay ? "address:port" : "Paste API key", 16, AppUi.TEXT, this::save);
		double y = 216;
		String help = relay ? "The Mars Phone relay (address:port) for messages and calls across servers. Everyone you talk to must use the same one. Leave empty to only reach players on your server."
			: klipy ? "Free key from klipy.com/developers. Paste it (Ctrl+V) and press Enter. Leave empty to turn it off."
			: "Key from developers.giphy.com. Paste it (Ctrl+V) and press Enter. Leave empty to turn it off.";
		for (String line : c.wrap(help, Ctx.W - 64, 14, Canvas.REGULAR)) {
			c.text(line, 32, y, 14, Canvas.REGULAR, AppUi.GRAY);
			y += 19;
		}
		AppUi.pill(x, Ctx.W / 2, y + 16, "Save", AppUi.BLUE, 0xFFFFFFFF, () -> save(x.os.fieldText()));
	}

	private void save(String value) {
		MarsConfig cfg = MarsConfig.get();
		String v = value == null ? "" : value.strip();
		if ("klipy".equals(editingKey)) cfg.klipyKey = v;
		else if ("relay".equals(editingKey)) {
			cfg.relayAddress = v;
			MarsConfig.save();
			dev.marsphone.msg.Relay.restart();
			Notifications.toast(v.isEmpty() ? "Relay off" : "Connecting to relay…");
			editingKey = null;
			return;
		} else cfg.giphyKey = v;
		MarsConfig.save();
		Notifications.toast(v.isEmpty() ? "Key removed" : "Key saved");
		editingKey = null;
	}
}
