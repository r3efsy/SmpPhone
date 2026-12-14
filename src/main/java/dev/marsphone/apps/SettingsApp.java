package dev.marsphone.apps;

import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.msg.MessageStore;
import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.InputSpec;
import dev.marsphone.ui.Notifications;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** Settings: photo framing, banners, GIF search keys, GIF safety, message pacing, clearing chats. */
public final class SettingsApp implements PhoneApp {
	private String editingKey; // "klipy" or "giphy" while typing a key
	private long clearArmedAt;
	private double scroll;
	private int maxScroll;

	@Override public String id() { return "settings"; }
	@Override public String name() { return "Settings"; }
	@Override public int color() { return 0xFF8E8E93; }
	@Override public String icon() { return "settings"; }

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
		scroll = Mth.clamp(scroll - amount * 16, 0, maxScroll);
	}

	@Override
	public void render(AppContext c) {
		if (editingKey != null) {
			renderKeyEditor(c);
			return;
		}
		GuiGraphicsExtractor g = c.g;
		MarsConfig cfg = MarsConfig.get();
		int top = AppUi.bigTitle(c, "Settings", null, null);
		int bottom = c.bottom();
		int y = top + 4 - (int) scroll;
		int start = y;

		y = group(c, "CAMERA", y, top, bottom);
		String crop = switch (cfg.photoCrop) {
			case "portrait" -> "Portrait 3:4";
			case "square" -> "Square";
			default -> "Full window";
		};
		y = row(c, "Photo framing", crop, Gfx.ORANGE, y, top, bottom, CameraApp::cycleCrop);

		y = group(c, "MESSAGES", y, top, bottom);
		y = row(c, "Banners", cfg.banners ? "On" : "Off", Gfx.RED, y, top, bottom, () -> {
			cfg.banners = !cfg.banners;
			MarsConfig.save();
		});
		y = row(c, "Send pacing", String.format("%.1fs", cfg.sendIntervalMs / 1000f), Gfx.BLUE, y, top, bottom, () -> {
			int[] steps = {800, 1100, 1500, 2000};
			int next = steps[0];
			for (int i = 0; i < steps.length; i++) if (steps[i] == cfg.sendIntervalMs) next = steps[(i + 1) % steps.length];
			cfg.sendIntervalMs = next;
			MarsConfig.save();
		});
		boolean armed = System.currentTimeMillis() - clearArmedAt < 3000;
		y = row(c, armed ? "Tap again to clear" : "Clear all chats", "", Gfx.RED, y, top, bottom, () -> {
			if (System.currentTimeMillis() - clearArmedAt < 3000) {
				MessageStore.clearAll();
				clearArmedAt = 0;
				Notifications.toast("Chats cleared");
			} else {
				clearArmedAt = System.currentTimeMillis();
			}
		});

		y = group(c, "GIFS", y, top, bottom);
		y = row(c, "KLIPY key", cfg.klipyKey.isBlank() ? "Not set" : "Set", Gfx.PURPLE, y, top, bottom, () -> editKey(c, "klipy"));
		y = row(c, "GIPHY key", cfg.giphyKey.isBlank() ? "Not set" : "Set", 0xFF5856D6, y, top, bottom, () -> editKey(c, "giphy"));
		y = row(c, "GIFs from any site", cfg.anyGifHost ? "On" : "Off", Gfx.GREEN, y, top, bottom, () -> {
			cfg.anyGifHost = !cfg.anyGifHost;
			MarsConfig.save();
		});

		y = group(c, "ABOUT", y, top, bottom);
		y = note(c, "Mars Phone 1.0 · client-side only", y, top, bottom);
		y = note(c, "Photos: screenshots/" + PhotoCapture.folder().getFileName(), y, top, bottom);
		y = note(c, "Keys: K focus/hand, Esc corner", y, top, bottom);
		maxScroll = Math.max(0, (y + (int) scroll) - start - (bottom - top) + 6);
	}

	private void editKey(AppContext c, String which) {
		editingKey = which;
		MarsConfig cfg = MarsConfig.get();
		c.os.setInputText("klipy".equals(which) ? cfg.klipyKey : cfg.giphyKey);
	}

	private void renderKeyEditor(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		boolean klipy = "klipy".equals(editingKey);
		int top = AppUi.header(c, klipy ? "KLIPY key" : "GIPHY key", () -> editingKey = null, null, null);
		int fy = top + 10;
		Gfx.rrect(g, c.x + 8, fy, c.right() - 8, fy + 18, 7, Gfx.CARD);
		c.input(new InputSpec("key:" + editingKey, c.x + 14, fy + 5, c.w - 28, "Paste API key", 200, Gfx.TEXT, this::saveKey));
		int y = fy + 26;
		String help = klipy ? "Free key: klipy.com/developers. Paste it here and press Enter. Leave empty to turn off."
			: "Key from developers.giphy.com. Paste it here and press Enter. Leave empty to turn off.";
		for (String line : Gfx.wrap(help, c.w - 20)) {
			Gfx.center(g, line, c.cx(), y, Gfx.SEC);
			y += 10;
		}
		AppUi.button(c, c.x + 24, y + 8, c.right() - 24, y + 24, "Save", Gfx.BLUE, Gfx.WHITE, () -> saveKey(c.os.inputText()));
	}

	private void saveKey(String value) {
		MarsConfig cfg = MarsConfig.get();
		String v = value == null ? "" : value.strip();
		if ("klipy".equals(editingKey)) cfg.klipyKey = v;
		else cfg.giphyKey = v;
		MarsConfig.save();
		Notifications.toast(v.isEmpty() ? "Key removed" : "Key saved");
		editingKey = null;
	}

	private static int group(AppContext c, String title, int y, int top, int bottom) {
		AppUi.textClip(c.g, title, c.x + 12, y + 6, top, bottom, Gfx.SEC);
		return y + 17;
	}

	private static int row(AppContext c, String label, String value, int iconColor, int y, int top, int bottom, Runnable action) {
		GuiGraphicsExtractor g = c.g;
		int y2 = y + 20;
		if (y >= top && y2 <= bottom) {
			boolean hover = c.hover(c.x + 6, y, c.right() - 6, y2);
			g.fill(c.x + 6, y, c.right() - 6, y2, hover ? 0xFFEDEDF0 : Gfx.CARD);
			Gfx.rrect(g, c.x + 10, y + 4, c.x + 22, y + 16, 3, iconColor);
			Gfx.text(g, Gfx.trim(label, c.w - 80), c.x + 27, y + 6, Gfx.TEXT);
			if (!value.isEmpty()) Gfx.text(g, value, c.right() - 12 - Gfx.width(value), y + 6, Gfx.SEC);
			g.fill(c.x + 27, y2 - 1, c.right() - 6, y2, Gfx.SEP);
			c.hit(c.x + 6, y, c.right() - 6, y2, action);
		}
		return y2;
	}

	private static int note(AppContext c, String text, int y, int top, int bottom) {
		AppUi.textClip(c.g, Gfx.trim(text, c.w - 24), c.x + 12, y + 2, top, bottom, Gfx.SEC);
		return y + 12;
	}
}
