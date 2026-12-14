package dev.marsphone.apps;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.camera.PhotoStore;
import dev.marsphone.render.WorldFeed;
import dev.marsphone.ui.Canvas;
import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.PhoneOS;

import java.awt.image.BufferedImage;

/**
 * Camera, inside the phone like a real one: live viewfinder (what the camera sees, ~20 fps),
 * PHOTO / SELFIE modes (selfie = front camera), digital zoom 1x-5x, 3:4 / 16:9 / 1:1, grid,
 * self-timer, flip button, last-photo thumbnail. Photos are saved at the game's real resolution,
 * cropped exactly like the viewfinder. Shutter: click it or press Enter. Right-drag aims while focused.
 */
public final class CameraApp implements PhoneApp {
	private static final float[] ZOOMS = {1f, 2f, 3f, 5f};
	private static final String[] ASPECTS = {"3:4", "16:9", "1:1"};
	private static final int[] TIMERS = {0, 3, 10};

	private boolean selfie, grid, flash;
	private int zoom, aspect, timer;
	private long countdownStart;

	@Override public String id() { return "camera"; }
	@Override public String name() { return "Camera"; }
	@Override public String icon() { return "app_camera"; }
	@Override public boolean darkStatusText() { return false; }
	@Override public boolean wantsSelfie() { return selfie; }

	@Override
	public void onClose(PhoneOS os) {
		countdownStart = 0;
	}

	@Override
	public boolean keyPressed(int key) {
		if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			shutter();
			return true;
		}
		return false;
	}

	private float aspectValue() {
		return switch (aspect) {
			case 1 -> 16f / 9f;
			case 2 -> 1f;
			default -> 3f / 4f;
		};
	}

	private void shutter() {
		if (TIMERS[timer] > 0) {
			if (countdownStart == 0) countdownStart = System.currentTimeMillis();
			return;
		}
		PhotoCapture.request(aspectValue(), ZOOMS[zoom]);
	}

	@Override
	public void render(Ctx x) {
		Canvas c = x.c;
		c.fill(0, 0, Ctx.W, Ctx.H, 0xFF000000);

		// self-timer
		if (countdownStart != 0) {
			long left = TIMERS[timer] * 1000L - (System.currentTimeMillis() - countdownStart);
			if (left <= 0) {
				countdownStart = 0;
				PhotoCapture.request(aspectValue(), ZOOMS[zoom]);
			}
		}

		// top bar
		topIcon(x, "g_flash_off", 34, flash ? 0xFFFFD60A : 0xFFFFFFFF, () -> flash = !flash);
		topIcon(x, "g_timer", Ctx.W - 118, timer > 0 ? 0xFFFFD60A : 0xFFFFFFFF, () -> timer = (timer + 1) % TIMERS.length);
		if (timer > 0) c.text(TIMERS[timer] + "s", Ctx.W - 104, 86, 11, Canvas.SEMIBOLD, 0xFFFFD60A);
		topIcon(x, "g_aspect", Ctx.W - 76, 0xFFFFFFFF, () -> aspect = (aspect + 1) % ASPECTS.length);
		c.text(ASPECTS[aspect], Ctx.W - 64, 86, 10, Canvas.SEMIBOLD, 0xFFFFFFFF);
		topIcon(x, "g_grid", Ctx.W - 34, grid ? 0xFFFFD60A : 0xFFFFFFFF, () -> grid = !grid);

		// viewfinder
		double areaTop = 112, areaH = 520;
		float a = aspectValue();
		double vw = Ctx.W, vh = Math.min(areaH, vw / a);
		double vy = areaTop + (areaH - vh) / 2;
		BufferedImage feed = WorldFeed.request(a, ZOOMS[zoom], Math.round(Canvas.W * Canvas.SCALE)); // exact screen pixels
		if (feed != null) c.image(feed, 0, vy, vw, vh);
		else {
			c.fill(0, vy, vw, vh, 0xFF141414);
			c.textC("Camera works in first person", Ctx.W / 2, vy + vh / 2 - 8, 14, Canvas.MEDIUM, 0x99FFFFFF);
		}
		if (grid) {
			for (int i = 1; i < 3; i++) {
				c.fill(vw * i / 3, vy, 0.8, vh, 0x66FFFFFF);
				c.fill(0, vy + vh * i / 3, vw, 0.8, 0x66FFFFFF);
			}
		}
		if (countdownStart != 0) {
			long left = TIMERS[timer] * 1000L - (System.currentTimeMillis() - countdownStart);
			c.textC(String.valueOf(Math.max(1, (left + 999) / 1000)), Ctx.W / 2, vy + vh / 2 - 60, 110, Canvas.BOLD, 0xE6FFFFFF);
		}

		// zoom: big label + presets
		double zy = vy + vh - 50;
		c.rrect(Ctx.W / 2 - 92, zy, 184, 38, 19, 0x66000000);
		for (int i = 0; i < ZOOMS.length; i++) {
			double cx = Ctx.W / 2 - 69 + i * 46;
			boolean sel = i == zoom;
			c.circle(cx, zy + 19, sel ? 17 : 14, sel ? 0xB3000000 : 0x40000000);
			String label = sel ? (int) ZOOMS[i] + "x" : String.valueOf((int) ZOOMS[i]);
			c.textC(label, cx, zy + 12, sel ? 13 : 11.5f, Canvas.SEMIBOLD, sel ? 0xFFFFD60A : 0xFFFFFFFF);
			int idx = i;
			x.hit(cx - 22, zy, 44, 38, () -> zoom = idx);
		}

		// modes
		double my = 650;
		String[] modes = {"PHOTO", "SELFIE"};
		double[] mx = {Ctx.W / 2 - 40, Ctx.W / 2 + 40};
		if (selfie) {
			mx[0] -= 80;
			mx[1] -= 80;
		}
		for (int i = 0; i < modes.length; i++) {
			boolean sel = (i == 1) == selfie;
			c.textC(modes[i], mx[i] + (selfie ? 40 : 0), my, 14, Canvas.SEMIBOLD, sel ? 0xFFFFD60A : 0xFFFFFFFF);
			boolean toSelfie = i == 1;
			x.hit(mx[i] + (selfie ? 40 : 0) - 40, my - 8, 80, 34, () -> selfie = toSelfie);
		}

		// shutter row
		double sy = 744;
		boolean sh = x.hover(Ctx.W / 2 - 40, sy - 40, 80, 80);
		c.ring(Ctx.W / 2, sy, 36, 5, 0xFFFFFFFF);
		c.circle(Ctx.W / 2, sy, 30, sh ? 0xFFDDDDDD : 0xFFFFFFFF);
		x.hit(Ctx.W / 2 - 42, sy - 42, 84, 84, this::shutter);

		PhotoStore.Photo last = PhotoStore.latest();
		BufferedImage thumb = last == null ? null : PhotoStore.thumb(last);
		if (thumb != null) c.cover(thumb, 40, sy - 26, 52, 52, 8);
		else c.rrect(40, sy - 26, 52, 52, 8, 0xFF1C1C1E);
		c.rrectStroke(40, sy - 26, 52, 52, 8, 1.5, 0x66FFFFFF);
		if (last != null) x.hit(40, sy - 26, 52, 52, () -> PhotosApp.openPhoto(x.os, last));

		boolean fh = x.hover(Ctx.W - 90, sy - 26, 52, 52);
		c.circle(Ctx.W - 64, sy, 26, fh ? 0x55FFFFFF : 0x33FFFFFF);
		c.iconC("g_flip", Ctx.W - 64, sy, 28, 0xFFFFFFFF);
		x.hit(Ctx.W - 92, sy - 28, 56, 56, () -> selfie = !selfie);

		float f = PhotoCapture.flash();
		if (f > 0) c.fill(0, 0, Ctx.W, Ctx.H, Canvas.withAlpha(0xFFFFFF, f * (flash ? 1f : 0.7f)));
	}

	private static void topIcon(Ctx x, String glyph, double cx, int color, Runnable action) {
		x.c.iconC(glyph, cx, 80, 24, color);
		x.hit(cx - 22, 58, 44, 44, action);
	}
}
