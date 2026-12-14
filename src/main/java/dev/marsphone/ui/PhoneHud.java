package dev.marsphone.ui;

import dev.marsphone.MarsPhoneClient;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.msg.CallManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The in-game notification (top-left, dark box with the sender's skin head, name and message, in the
 * Minecraft font), shown while the phone isn't in focus. An incoming FaceTime call stays up until answered.
 */
public final class PhoneHud {
	private PhoneHud() {}

	public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.hud.isHidden()) return;
		if (PhoneController.view() == PhoneView.FOCUS) return;

		if (CallManager.state() == CallManager.State.INCOMING) {
			String key = MarsPhoneClient.toggleKey.getTranslatedKeyMessage().getString();
			card(g, CallManager.peer(), CallManager.peerName(), "FaceTime Video · press " + key, 1f);
			return;
		}
		Notifications.Banner b = Notifications.banner();
		if (b == null) return;
		long age = System.currentTimeMillis() - b.at();
		float a = age < 160 ? age / 160f : age > Notifications.BANNER_MS - 300 ? (Notifications.BANNER_MS - age) / 300f : 1f;
		card(g, b.from(), b.title(), b.text(), a);
	}

	private static void card(GuiGraphicsExtractor g, java.util.UUID from, String title, String text, float a) {
		if (a <= 0.02f) return;
		int textW = Math.min(170, Math.max(Gfx.width(title), Gfx.width(text)));
		int w = 30 + textW + 8, h = 26;
		int x = 4, y = 4;
		g.fill(x, y, x + w, y + h, Gfx.alpha(0xD0101010, a));
		if (from != null) Gfx.face(g, from, title, x + 5, y + 5, 16);
		Gfx.text(g, Gfx.trim(title, textW), x + 26, y + 4, Gfx.alpha(0xFFFFFFFF, a));
		Gfx.text(g, Gfx.trim(text, textW), x + 26, y + 14, Gfx.alpha(0xFFBFBFBF, a));
	}
}
