package dev.marsphone.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Smooth, antialiased 2D drawing for the phone screen (Java2D), in iPhone "points".
 * The screen is 390 x 844 points, rendered at SCALE pixels per point into the screen texture,
 * so text and icons are crisp at any distance instead of Minecraft pixel art.
 * Text uses the bundled Inter font. Colors are 0xAARRGGBB.
 */
public final class Canvas {
	public static final int W = 390, H = 844;
	public static final float SCALE = 1.4f;
	public static final int PX_W = Math.round(W * SCALE), PX_H = Math.round(H * SCALE);

	public static final int REGULAR = 400, MEDIUM = 500, SEMIBOLD = 600, BOLD = 700;

	public Graphics2D g;
	private final List<Shape> clips = new ArrayList<>(); // may hold null (= no clip)

	public void begin(BufferedImage target) {
		if (g != null) g.dispose();
		g = target.createGraphics();
		g.setComposite(AlphaComposite.Src);
		g.setColor(new Color(0, 0, 0, 0));
		g.fillRect(0, 0, target.getWidth(), target.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.scale(SCALE, SCALE);
		clips.clear();
	}

	public void end() {
		if (g != null) g.dispose();
		g = null;
	}

	public static Color color(int argb) {
		return new Color(argb, true);
	}

	/* ---------- shapes ---------- */

	public void fill(double x, double y, double w, double h, int c) {
		if (w <= 0 || h <= 0) return;
		g.setColor(color(c));
		g.fill(new Rectangle2D.Double(x, y, w, h));
	}

	public void rrect(double x, double y, double w, double h, double r, int c) {
		if (w <= 0 || h <= 0) return;
		g.setColor(color(c));
		r = Math.min(r, Math.min(w, h) / 2);
		g.fill(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
	}

	public void rrectStroke(double x, double y, double w, double h, double r, double width, int c) {
		g.setColor(color(c));
		g.setStroke(new BasicStroke((float) width));
		g.draw(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
	}

	public void circle(double cx, double cy, double r, int c) {
		g.setColor(color(c));
		g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
	}

	public void ring(double cx, double cy, double r, double width, int c) {
		g.setColor(color(c));
		g.setStroke(new BasicStroke((float) width));
		g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
	}

	public void line(double x1, double y1, double x2, double y2, double width, int c) {
		g.setColor(color(c));
		g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Line2D.Double(x1, y1, x2, y2));
	}

	public void gradient(double x, double y, double w, double h, int top, int bottom) {
		if (w <= 0 || h <= 0) return;
		g.setPaint(new GradientPaint((float) x, (float) y, color(top), (float) x, (float) (y + h), color(bottom)));
		g.fill(new Rectangle2D.Double(x, y, w, h));
	}

	/* ---------- clipping ---------- */

	public void clipRound(double x, double y, double w, double h, double r) {
		clips.add(g.getClip());
		g.clip(new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2));
	}

	public void clipRect(double x, double y, double w, double h) {
		clips.add(g.getClip());
		g.clip(new Rectangle2D.Double(x, y, w, h));
	}

	public void unclip() {
		if (!clips.isEmpty()) g.setClip(clips.remove(clips.size() - 1));
	}

	public void alpha(float a) {
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, a))));
	}

	public void opaque() {
		g.setComposite(AlphaComposite.SrcOver);
	}

	/* ---------- text ---------- */

	public static Font font(float size, int weight) {
		return Fonts.get(weight, size);
	}

	public double width(String s, float size, int weight) {
		if (s == null || s.isEmpty()) return 0;
		if (PixelFont.active()) return PixelFont.width(this, s, size, weight);
		return smoothWidth(s, size, weight);
	}

	/** Width in the smooth (Inter) font. */
	public double smoothWidth(String s, float size, int weight) {
		Font f = font(size, weight);
		if (f.canDisplayUpTo(s) == -1) return f.getStringBounds(s, g.getFontRenderContext()).getWidth();
		return layout(s, f).getAdvance();
	}

	/** Draws text with its top at y. Characters Inter lacks (emoji, symbols) fall back to the system font. Returns the width. */
	public double text(String s, double x, double y, float size, int weight, int c) {
		if (s == null || s.isEmpty()) return 0;
		if (PixelFont.active()) return PixelFont.draw(this, s, x, y, size, weight, c);
		return smoothText(s, x, y, size, weight, c);
	}

	/** Text in the smooth (Inter) font. */
	public double smoothText(String s, double x, double y, float size, int weight, int c) {
		Font f = font(size, weight);
		g.setFont(f);
		g.setColor(color(c));
		FontMetrics m = g.getFontMetrics(f);
		float baseline = (float) (y + m.getAscent() * 0.86);
		if (f.canDisplayUpTo(s) == -1) {
			g.drawString(s, (float) x, baseline);
			return f.getStringBounds(s, g.getFontRenderContext()).getWidth();
		}
		java.awt.font.TextLayout tl = layout(s, f);
		tl.draw(g, (float) x, baseline);
		return tl.getAdvance();
	}

	/** Mixed-font layout: Inter where it has the glyph, Dialog (system fallback) elsewhere. */
	private java.awt.font.TextLayout layout(String s, Font f) {
		java.text.AttributedString as = new java.text.AttributedString(s);
		Font fallback = new Font(Font.DIALOG, f.getStyle(), Math.round(f.getSize2D())).deriveFont(f.getSize2D());
		as.addAttribute(java.awt.font.TextAttribute.FONT, f);
		int i = 0;
		while (i < s.length()) {
			int cp = s.codePointAt(i);
			int n = Character.charCount(cp);
			if (!f.canDisplay(cp)) as.addAttribute(java.awt.font.TextAttribute.FONT, fallback, i, i + n);
			i += n;
		}
		return new java.awt.font.TextLayout(as.getIterator(), g.getFontRenderContext());
	}

	public void textC(String s, double cx, double y, float size, int weight, int c) {
		text(s, cx - width(s, size, weight) / 2, y, size, weight, c);
	}

	public void textR(String s, double right, double y, float size, int weight, int c) {
		text(s, right - width(s, size, weight), y, size, weight, c);
	}

	public String trim(String s, double max, float size, int weight) {
		if (s == null) return "";
		if (width(s, size, weight) <= max) return s;
		String t = s;
		while (!t.isEmpty() && width(t + "…", size, weight) > max) t = t.substring(0, t.length() - 1);
		return t + "…";
	}

	public List<String> wrap(String s, double max, float size, int weight) {
		List<String> lines = new ArrayList<>();
		if (s == null || s.isEmpty()) {
			lines.add("");
			return lines;
		}
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String cand = line.isEmpty() ? word : line + " " + word;
			if (width(cand, size, weight) <= max) {
				line.setLength(0);
				line.append(cand);
				continue;
			}
			if (!line.isEmpty()) lines.add(line.toString());
			line.setLength(0);
			String w = word;
			while (width(w, size, weight) > max && w.length() > 1) {
				int n = w.length();
				while (n > 1 && width(w.substring(0, n), size, weight) > max) n--;
				lines.add(w.substring(0, n));
				w = w.substring(n);
			}
			line.append(w);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}

	/* ---------- images ---------- */

	public void image(BufferedImage img, double x, double y, double w, double h) {
		if (img == null || w <= 0 || h <= 0) return;
		img = sized(img, w, h);
		// fast path: image already has the exact pixel size -> straight copy, no resampling
		java.awt.geom.AffineTransform cur = g.getTransform();
		if (cur.getShearX() == 0 && cur.getShearY() == 0 && Math.abs(cur.getScaleX() - SCALE) < 1e-4 && Math.abs(cur.getScaleY() - SCALE) < 1e-4
			&& Math.abs(img.getWidth() - w * SCALE) < 1.5 && Math.abs(img.getHeight() - h * SCALE) < 1.5) {
			java.awt.geom.Point2D p = cur.transform(new java.awt.geom.Point2D.Double(x, y), null);
			g.setTransform(new java.awt.geom.AffineTransform());
			g.drawImage(img, (int) Math.round(p.getX()), (int) Math.round(p.getY()), null);
			g.setTransform(cur);
			return;
		}
		java.awt.geom.AffineTransform t = new java.awt.geom.AffineTransform();
		t.translate(x, y);
		t.scale(w / img.getWidth(), h / img.getHeight());
		g.drawImage(img, t, null);
	}

	/** Copies a full-screen image 1:1 in device pixels (no resampling: fast). */
	public void backdrop(BufferedImage img) {
		java.awt.geom.AffineTransform t = g.getTransform();
		g.setTransform(new java.awt.geom.AffineTransform());
		g.drawImage(img, 0, 0, null);
		g.setTransform(t);
	}

	/** Nearest-neighbour (for Minecraft skin pixels). */
	public void pixels(BufferedImage img, double x, double y, double w, double h) {
		Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		image(img, x, y, w, h);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : old);
	}

	private static final java.util.Map<BufferedImage, java.util.Map<Long, BufferedImage>> SCALED = new java.util.WeakHashMap<>();

	/** A pre-shrunk copy when the image is much bigger than it will be drawn (keeps frames fast). */
	private static BufferedImage sized(BufferedImage img, double drawW, double drawH) {
		double pxW = drawW * SCALE, pxH = drawH * SCALE;
		if (img.getWidth() < pxW * 1.6 && img.getHeight() < pxH * 1.6) return img;
		double s = Math.max(pxW / img.getWidth(), pxH / img.getHeight());
		int w = Math.max(1, (int) Math.ceil(img.getWidth() * s)), h = Math.max(1, (int) Math.ceil(img.getHeight() * s));
		java.util.Map<Long, BufferedImage> sizes = SCALED.computeIfAbsent(img, k -> new java.util.HashMap<>());
		long key = ((long) w << 32) | h;
		BufferedImage cached = sizes.get(key);
		if (cached != null) return cached;
		if (sizes.size() > 6) sizes.clear();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = out.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g2.drawImage(img, 0, 0, w, h, null);
		g2.dispose();
		sizes.put(key, out);
		return out;
	}

	private static final java.util.Map<BufferedImage, java.util.Map<String, BufferedImage>> ROUNDED = new java.util.WeakHashMap<>();

	/** Fills the box with the image (center crop), with rounded corners. */
	public void cover(BufferedImage img, double x, double y, double w, double h, double r) {
		if (img == null || w <= 0 || h <= 0) return;
		if (r > 0) {
			// rounded corners: build (and cache) a pre-cropped, pre-rounded copy at the exact pixel size
			String key = Math.round(w * SCALE) + "x" + Math.round(h * SCALE) + "r" + r;
			java.util.Map<String, BufferedImage> m = ROUNDED.computeIfAbsent(img, k -> new java.util.HashMap<>());
			BufferedImage ready = m.get(key);
			if (ready == null) {
				if (m.size() > 4) m.clear();
				int pw = (int) Math.round(w * SCALE), ph = (int) Math.round(h * SCALE);
				ready = new BufferedImage(Math.max(1, pw), Math.max(1, ph), BufferedImage.TYPE_INT_ARGB);
				Canvas k = new Canvas();
				k.begin(ready);
				k.g.setClip(new RoundRectangle2D.Double(0, 0, w, h, r * 2, r * 2));
				k.coverRect(img, 0, 0, w, h);
				k.end();
				m.put(key, ready);
			}
			image(ready, x, y, w, h);
			return;
		}
		coverRect(img, x, y, w, h);
	}

	private void coverRect(BufferedImage img, double x, double y, double w, double h) {
		double ia0 = (double) img.getWidth() / img.getHeight(), ba0 = w / h;
		img = sized(img, ia0 > ba0 ? h * ia0 : w, ia0 > ba0 ? h : w / ia0);
		double ia = (double) img.getWidth() / img.getHeight(), ba = w / h;
		double dw = w, dh = h;
		if (ia > ba) dw = h * ia;
		else dh = w / ia;
		clipRect(x, y, w, h);
		image(img, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh);
		unclip();
	}

	/** Fits the whole image inside the box. Returns {x, y, w, h} of where it went. */
	public double[] fit(BufferedImage img, double x, double y, double w, double h, double r) {
		if (img == null) return new double[]{x, y, 0, 0};
		double s0 = Math.min(w / img.getWidth(), h / img.getHeight());
		img = sized(img, img.getWidth() * s0, img.getHeight() * s0);
		double s = Math.min(w / img.getWidth(), h / img.getHeight());
		double dw = img.getWidth() * s, dh = img.getHeight() * s;
		double dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
		clipRound(dx, dy, dw, dh, r);
		image(img, dx, dy, dw, dh);
		unclip();
		return new double[]{dx, dy, dw, dh};
	}

	/** HD icon from assets/marsphone/textures/ui, tinted for g_* glyphs. tint 0 = original colors. */
	public void icon(String name, double x, double y, double size, int tint) {
		BufferedImage img = Icons.get(name, tint);
		if (img != null) image(img, x, y, size, size);
	}

	public void iconC(String name, double cx, double cy, double size, int tint) {
		icon(name, cx - size / 2, cy - size / 2, size, tint);
	}

	/** Player skin head (face + hat layer) in a circle. */
	public void head(UUID id, String name, double x, double y, double size) {
		BufferedImage face = Skins.head(id, name);
		clipRound(x, y, size, size, size / 2);
		fill(x, y, size, size, 0xFF8E8E93);
		if (face != null) pixels(face, x, y, size, size);
		unclip();
	}

	public void onlineDot(double cx, double cy, double r, int ring) {
		circle(cx, cy, r + 2, ring);
		circle(cx, cy, r, 0xFF34C759);
	}

	public static int mix(int a, int b, float t) {
		int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (int) (aa + (ba - aa) * t) << 24 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
	}

	public static int withAlpha(int c, float a) {
		return ((int) (255 * Math.max(0, Math.min(1, a))) << 24) | (c & 0xFFFFFF);
	}
}
