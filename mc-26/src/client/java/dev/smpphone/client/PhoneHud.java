package dev.smpphone.client;

import dev.smpphone.network.Payloads;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Notification banner and call pill drawn on the HUD while the phone is put away. */
public final class PhoneHud {
	private static final long BANNER_MS = 4500;

	private PhoneHud() {}

	public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() instanceof PhoneScreen) return;
		if (SmpPhoneClient.mode == SmpPhoneClient.Mode.HELD && SmpPhoneClient.phone != null) {
			SmpPhoneClient.phone.drawHeld(g, g.guiWidth(), g.guiHeight(), 0f);
		}
		PhoneState st = PhoneState.get();
		int sw = g.guiWidth();
		long now = System.currentTimeMillis();

		// Incoming call banner stays up while it rings
		if (st.callState == Payloads.STATE_INCOMING) {
			String key = SmpPhoneClient.openKey.getTranslatedKeyMessage().getString();
			drawBanner(g, sw, 6, st.callId, st.callName,
				(st.callVideo ? "FaceTime Video" : "Incoming call") + "  -  press " + key, false);
			return;
		}

		// Call pill while in a call with the phone closed
		if (SmpPhoneClient.mode == SmpPhoneClient.Mode.AWAY && (st.callState == Payloads.STATE_CONNECTED || st.callState == Payloads.STATE_OUTGOING)) {
			String label = st.callState == Payloads.STATE_CONNECTED ? st.callTimer() : "Calling…";
			String s = (st.callVideo ? "FaceTime " : "") + label + "  " + st.callName;
			int w = Ui.font().width(s) + 18;
			Ui.rrect(g, 6, 6, 6 + w, 20, 7, 0xEE1C1C1E);
			Ui.circle(g, 13, 13, 3, Ui.GREEN);
			Ui.text(g, s, 19, 9, Ui.WHITE);
		}

		if (st.bannerTitle == null) return;
		long age = now - st.bannerAt;
		if (age > BANNER_MS) return;
		// slide in from the top, then out
		float t = Math.min(1f, age / 180f);
		if (age > BANNER_MS - 250) t = (BANNER_MS - age) / 250f;
		int y = (int) (-34 + 40 * easeOut(t));
		drawBanner(g, sw, y, st.bannerId, st.bannerTitle, st.bannerText, true);
	}

	private static float easeOut(float t) {
		return 1 - (1 - t) * (1 - t);
	}

	/** iOS style notification: light card for messages, dark card for an incoming call. */
	private static void drawBanner(GuiGraphicsExtractor g, int screenW, int y, java.util.UUID id, String title, String text, boolean light) {
		int w = Math.min(200, screenW - 20);
		int x = (screenW - w) / 2;
		int bg = light ? 0xF2F2F2F7 : 0xEE1C1C1E;
		Ui.rrect(g, x, y, x + w, y + 30, 8, bg);
		if (id != null) {
			Ui.roundFace(g, id, title, x + 7, y + 7, 16, bg, false);
		} else {
			Ui.rrect(g, x + 7, y + 7, x + 23, y + 23, 4, Ui.L_GREEN);
			Ui.icon(g, "✉", x + 15, y + 15, 1, Ui.WHITE);
		}
		Ui.bold(g, Ui.trim(title, w - 60), x + 29, y + 6, light ? Ui.L_TEXT : Ui.WHITE);
		Ui.text(g, "now", x + w - 7 - Ui.font().width("now"), y + 6, Ui.GRAY);
		Ui.text(g, Ui.trim(text, w - 36), x + 29, y + 17, light ? 0xFF3C3C43 : 0xFFD1D1D6);
	}
}
