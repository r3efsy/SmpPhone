package dev.marsphone.apps;

import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import net.minecraft.client.Minecraft;

import java.time.LocalTime;

/** Clock: an analog face with your real time, plus the Minecraft world time and day. */
public final class ClockApp implements PhoneApp {
	@Override public String id() { return "clock"; }
	@Override public String name() { return "Clock"; }
	@Override public String icon() { return "app_clock"; }
	@Override public boolean darkStatusText() { return false; }

	@Override
	public void render(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFF000000);
		c.text("World Clock", 20, 92, 33, Canvas.BOLD, 0xFFFFFFFF);
		LocalTime now = LocalTime.now();
		double cx = Ctx.W / 2, cy = 330, r = 130;
		c.circle(cx, cy, r, 0xFF1C1C1E);
		for (int i = 0; i < 12; i++) {
			double a = Math.PI * 2 * i / 12;
			c.line(cx + Math.sin(a) * (r - 18), cy - Math.cos(a) * (r - 18), cx + Math.sin(a) * (r - 6), cy - Math.cos(a) * (r - 6), i % 3 == 0 ? 4 : 2, 0xFFFFFFFF);
		}
		double sec = now.getSecond() + now.getNano() / 1e9, min = now.getMinute() + sec / 60, hr = now.getHour() % 12 + min / 60;
		hand(c, cx, cy, hr / 12, r * 0.5, 7, 0xFFFFFFFF);
		hand(c, cx, cy, min / 60, r * 0.78, 5, 0xFFFFFFFF);
		hand(c, cx, cy, sec / 60, r * 0.86, 2, 0xFFFF9500);
		c.circle(cx, cy, 6, 0xFFFF9500);

		Minecraft mc = Minecraft.getInstance();
		double y = 500;
		row(c, y, "Local", String.format("%d:%02d", now.getHour(), now.getMinute()));
		if (mc.level != null) {
			long t = mc.level.getDefaultClockTime();
			long day = t / 24000 + 1, tod = Math.floorMod(t, 24000L);
			int h = (int) ((tod / 1000 + 6) % 24), m = (int) (tod % 1000 * 60 / 1000);
			row(c, y + 76, "In-game", String.format("%d:%02d", h, m));
			row(c, y + 152, "Day", String.valueOf(day));
		}
	}

	private static void hand(Canvas c, double cx, double cy, double frac, double len, double w, int color) {
		double a = Math.PI * 2 * frac;
		c.line(cx, cy, cx + Math.sin(a) * len, cy - Math.cos(a) * len, w, color);
	}

	private static void row(Canvas c, double y, String label, String value) {
		c.fill(20, y + 70, Ctx.W - 40, 0.6, 0xFF38383A);
		c.text(label, 20, y + 20, 17, Canvas.REGULAR, 0xFF8E8E93);
		c.textR(value, Ctx.W - 20, y + 4, 44, Canvas.REGULAR, 0xFFFFFFFF);
	}
}
