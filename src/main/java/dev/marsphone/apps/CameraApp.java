package dev.marsphone.apps;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.camera.PhotoStore;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Camera. In focus mode it becomes a full-window viewfinder: what you see through it is exactly what
 * gets saved, at the game's real resolution. Right-drag to aim, WASD to move, click the shutter or
 * press Enter. Crop modes (full / portrait 3:4 / square) dim the parts that will be cut off.
 * In the corner view it shows a compact camera screen with your latest shot.
 */
public final class CameraApp implements PhoneApp {
	@Override public String id() { return "camera"; }
	@Override public String name() { return "Camera"; }
	@Override public int color() { return 0xFF3A3A3C; }
	@Override public String icon() { return "camera"; }
	@Override public boolean lightBackground() { return false; }
	@Override public int background() { return Gfx.BLACK; }
	@Override public boolean fullscreen() { return true; }
	@Override public boolean dragToLook() { return true; }

	@Override
	public boolean keyPressed(int key) {
		if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			PhotoCapture.request();
			return true;
		}
		return false;
	}

	/** Compact camera screen (corner view). */
	@Override
	public void render(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int vfBottom = c.bottom() - 44;
		PhotoStore.Photo last = PhotoStore.latest();
		Identifier tex = last == null ? null : PhotoStore.thumb(last);
		if (tex != null) Gfx.imageCover(g, tex, last.thumbW, last.thumbH, c.x, c.y + 14, c.right(), vfBottom, c.y, vfBottom);
		else g.fillGradient(c.x, c.y + 14, c.right(), vfBottom, 0xFF2C3E50, 0xFF1B2631);
		Gfx.center(g, "PHOTO", c.cx(), c.y + 3, 0xFFFFCC00);
		Gfx.ring(g, c.cx(), vfBottom + 22, 15, 3, Gfx.WHITE, Gfx.BLACK);
		Gfx.circle(g, c.cx(), vfBottom + 22, 11, Gfx.WHITE);
	}

	/** Full-window viewfinder (focus mode). */
	@Override
	public void renderFullscreen(AppContext c) {
		GuiGraphicsExtractor g = c.g;
		int w = c.w, h = c.h;
		String crop = MarsConfig.get().photoCrop;

		// crop area in GUI units, matching how PhotoCapture crops the real framebuffer
		int cw = w, ch = h;
		if ("portrait".equals(crop)) cw = Math.min(w, h * 3 / 4);
		else if ("square".equals(crop)) cw = ch = Math.min(w, h);
		int cx1 = (w - cw) / 2, cy1 = (h - ch) / 2, cx2 = cx1 + cw, cy2 = cy1 + ch;
		int shade = 0x99000000;
		g.fill(0, 0, w, cy1, shade);
		g.fill(0, cy2, w, h, shade);
		g.fill(0, cy1, cx1, cy2, shade);
		g.fill(cx2, cy1, w, cy2, shade);
		// rule of thirds
		int grid = 0x40FFFFFF;
		for (int i = 1; i < 3; i++) {
			g.fill(cx1 + cw * i / 3, cy1, cx1 + cw * i / 3 + 1, cy2, grid);
			g.fill(cx1, cy1 + ch * i / 3, cx2, cy1 + ch * i / 3 + 1, grid);
		}
		// focus brackets in the middle
		int mx = w / 2, my = h / 2, b = 14;
		int y0 = my - b, y1 = my + b, x0 = mx - b, x1 = mx + b;
		int yel = 0xFFFFCC00;
		g.fill(x0, y0, x0 + 5, y0 + 1, yel); g.fill(x0, y0, x0 + 1, y0 + 5, yel);
		g.fill(x1 - 5, y0, x1, y0 + 1, yel); g.fill(x1 - 1, y0, x1, y0 + 5, yel);
		g.fill(x0, y1 - 1, x0 + 5, y1, yel); g.fill(x0, y1 - 5, x0 + 1, y1, yel);
		g.fill(x1 - 5, y1 - 1, x1, y1, yel); g.fill(x1 - 1, y1 - 5, x1, y1, yel);

		// top bar: mode, crop chip, resolution
		g.fill(0, 0, w, 20, 0xAA000000);
		var window = Minecraft.getInstance().getWindow();
		int fw = window.getWidth(), fh = window.getHeight();
		int pw = fw, ph = fh;
		if ("portrait".equals(crop)) pw = Math.min(fw, fh * 3 / 4);
		else if ("square".equals(crop)) pw = ph = Math.min(fw, fh);
		Gfx.text(g, pw + " × " + ph, 8, 6, 0xFFDDDDDD);
		String label = "full".equals(crop) ? "FULL" : "portrait".equals(crop) ? "3:4" : "1:1";
		int chipW = Gfx.width(label) + 14;
		int chipX = w / 2 - chipW / 2;
		boolean chipHover = c.hover(chipX, 3, chipX + chipW, 17);
		Gfx.rrect(g, chipX, 3, chipX + chipW, 17, 7, chipHover ? 0xFF555555 : 0xFF333333);
		Gfx.center(g, label, w / 2, 6, yel);
		c.hit(chipX, 3, chipX + chipW, 17, CameraApp::cycleCrop);
		String hint = "Right-drag: aim · WASD: move · Enter: shoot";
		Gfx.text(g, hint, w - 8 - Gfx.width(hint), 6, 0xFFAAAAAA);

		// bottom bar: last photo, shutter, done
		int barTop = h - 50;
		g.fill(0, barTop, w, h, 0xAA000000);
		int sx = w / 2, sy = barTop + 25;
		boolean shutterHover = c.hover(sx - 18, sy - 18, sx + 18, sy + 18);
		Gfx.ring(g, sx, sy, 18, 3, Gfx.WHITE, 0x00000000);
		Gfx.circle(g, sx, sy, 18, Gfx.WHITE);
		Gfx.circle(g, sx, sy, 15, 0xFF000000);
		Gfx.circle(g, sx, sy, 13, shutterHover ? 0xFFDDDDDD : Gfx.WHITE);
		c.hit(sx - 18, sy - 18, sx + 18, sy + 18, PhotoCapture::request);

		PhotoStore.Photo last = PhotoStore.latest();
		int tx = 24, ty = sy - 15;
		if (last != null) {
			Identifier tex = PhotoStore.thumb(last);
			if (tex != null) Gfx.imageCover(g, tex, last.thumbW, last.thumbH, tx, ty, tx + 30, ty + 30, 0, h);
			else g.fill(tx, ty, tx + 30, ty + 30, 0xFF333333);
			c.hit(tx, ty, tx + 30, ty + 30, () -> PhotosApp.openLatest(c.os));
		} else {
			g.fill(tx, ty, tx + 30, ty + 30, 0xFF222222);
		}
		String done = "Done";
		int dx = w - 24 - Gfx.width(done);
		boolean doneHover = c.hover(dx - 6, sy - 10, w - 18, sy + 10);
		Gfx.bold(g, done, dx, sy - 4, doneHover ? 0xFFFFE066 : yel);
		c.hit(dx - 6, sy - 10, w - 18, sy + 10, c.os::home);
	}

	static void cycleCrop() {
		MarsConfig cfg = MarsConfig.get();
		cfg.photoCrop = switch (cfg.photoCrop) {
			case "full" -> "portrait";
			case "portrait" -> "square";
			default -> "full";
		};
		MarsConfig.save();
	}

	@Override
	public boolean back(PhoneOS os) {
		return false;
	}
}
