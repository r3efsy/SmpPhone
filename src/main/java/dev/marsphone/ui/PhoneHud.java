package dev.marsphone.ui;

import dev.marsphone.MarsPhoneClient;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.render.HeldPhone;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * HUD layer (drawn under chat):
 *  - CORNER: a live miniature of the phone in the top-left corner, sliding in from the left.
 *  - HELD / CORNER / CLOSED: incoming message banners at the top center.
 * The corner phone ducks away while a shield is raised (shield priority) and returns when it's lowered.
 */
public final class PhoneHud {
	/** The corner phone is the normal phone layout drawn at this logical size, then scaled. */
	private static final int LOGICAL_W = 170, LOGICAL_H = 362;
	private static final float CORNER_SCALE = 0.5f;

	private static float shieldDuck; // 0 = visible, 1 = hidden behind the shield

	private PhoneHud() {}

	public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.hud.isHidden()) return;
		PhoneView view = PhoneController.view();

		boolean blocking = HeldPhone.yielding(mc.player);
		shieldDuck += ((blocking ? 1f : 0f) - shieldDuck) * 0.25f;

		if (view == PhoneView.CORNER && shieldDuck < 0.98f) drawCorner(g);
		if (view != PhoneView.FOCUS) drawHudBanner(g, view);
	}

	private static void drawCorner(GuiGraphicsExtractor g) {
		float t = PhoneOS.ease(PhoneController.sinceChange() / 220f);
		int w = Math.round(LOGICAL_W * CORNER_SCALE);
		float slide = (1 - t) * -(w + 12) + shieldDuck * -(w + 12);
		g.pose().pushMatrix();
		g.pose().translate(6 + slide, 6);
		g.pose().scale(CORNER_SCALE, CORNER_SCALE);
		PhoneController.OS.render(g, g.guiWidth(), g.guiHeight(), 0, 0, LOGICAL_W, LOGICAL_H, -9999, -9999, false);
		g.pose().popMatrix();
		String key = MarsPhoneClient.toggleKey.getTranslatedKeyMessage().getString();
		int textY = 6 + Math.round(LOGICAL_H * CORNER_SCALE) + 3;
		Gfx.text(g, "[" + key + "] open", Math.round(6 + slide), textY, 0xCCFFFFFF);
	}

	private static void drawHudBanner(GuiGraphicsExtractor g, PhoneView view) {
		Notifications.Banner b = Notifications.banner();
		if (b == null) return;
		long age = System.currentTimeMillis() - b.at();
		float t = Math.min(1f, age / 180f);
		if (age > Notifications.BANNER_MS - 250) t = (Notifications.BANNER_MS - age) / 250f;
		int sw = g.guiWidth();
		int w = Math.min(210, sw - 20);
		int x = (sw - w) / 2;
		int y = Math.round(-36 + 42 * PhoneOS.ease(t));
		Gfx.rrect(g, x, y, x + w, y + 30, 9, 0xF2F2F2F7);
		if (b.from() != null) Gfx.roundFace(g, b.from(), b.title(), x + 7, y + 7, 16, 0xF2F2F2F7);
		else {
			Gfx.rrect(g, x + 7, y + 7, x + 23, y + 23, 4, Gfx.GREEN);
			Gfx.icon(g, "messages", x + 15, y + 15, 1, Gfx.WHITE);
		}
		Gfx.bold(g, Gfx.trim(b.title(), w - 70), x + 29, y + 6, Gfx.TEXT);
		String key = MarsPhoneClient.toggleKey.getTranslatedKeyMessage().getString();
		String hint = view == PhoneView.CLOSED ? "[" + key + "]" : "now";
		Gfx.text(g, hint, x + w - 7 - Gfx.width(hint), y + 6, Gfx.SEC);
		Gfx.text(g, Gfx.trim(b.text(), w - 36), x + 29, y + 17, 0xFF3C3C43);
	}
}
