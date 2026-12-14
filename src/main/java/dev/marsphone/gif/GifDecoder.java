package dev.marsphone.gif;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Decodes an animated GIF with the JDK's built-in reader (javax.imageio, no extra library).
 * Handles frame offsets and the GIF disposal methods so partial frames are composited correctly,
 * and scales every frame so its longest side is at most maxSide.
 */
public final class GifDecoder {
	public static final class Result {
		public final List<int[]> frames = new ArrayList<>(); // ARGB pixels, row-major
		public final List<Integer> delaysMs = new ArrayList<>();
		public int width, height;
	}

	private GifDecoder() {}

	public static Result decode(byte[] bytes, int maxSide, int maxFrames) throws IOException {
		System.setProperty("java.awt.headless", "true");
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
			if (!readers.hasNext()) throw new IOException("No GIF reader available");
			ImageReader reader = readers.next();
			try {
				reader.setInput(in, false);
				int count;
				try {
					count = reader.getNumImages(true);
				} catch (Exception e) {
					count = 1;
				}
				count = Math.max(1, Math.min(count, maxFrames));

				int canvasW = -1, canvasH = -1;
				BufferedImage canvas = null;
				Result out = new Result();
				for (int i = 0; i < count; i++) {
					BufferedImage frame;
					try {
						frame = reader.read(i);
					} catch (Exception e) {
						break; // truncated GIF: keep what we have
					}
					IIOMetadata meta = reader.getImageMetadata(i);
					Node root = meta.getAsTree("javax_imageio_gif_image_1.0");
					int x = 0, y = 0, delay = 100;
					String disposal = "none";
					for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
						NamedNodeMap a = n.getAttributes();
						if ("ImageDescriptor".equals(n.getNodeName())) {
							x = intAttr(a, "imageLeftPosition", 0);
							y = intAttr(a, "imageTopPosition", 0);
						} else if ("GraphicControlExtension".equals(n.getNodeName())) {
							delay = intAttr(a, "delayTime", 10) * 10;
							Node d = a.getNamedItem("disposalMethod");
							if (d != null) disposal = d.getNodeValue();
						}
					}
					if (canvas == null) {
						canvasW = Math.max(1, Math.max(reader.getWidth(0), x + frame.getWidth()));
						canvasH = Math.max(1, Math.max(reader.getHeight(0), y + frame.getHeight()));
						canvas = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB);
					}
					BufferedImage before = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;
					Graphics2D g = canvas.createGraphics();
					g.drawImage(frame, x, y, null);
					g.dispose();

					out.frames.add(scaled(canvas, maxSide, out));
					// browsers treat 0-10 ms delays as 100 ms; do the same so GIFs play at the intended speed
					out.delaysMs.add(delay <= 10 ? 100 : delay);

					if ("restoreToBackgroundColor".equals(disposal)) {
						Graphics2D c = canvas.createGraphics();
						c.setComposite(java.awt.AlphaComposite.Clear);
						c.fillRect(x, y, frame.getWidth(), frame.getHeight());
						c.dispose();
					} else if (before != null) {
						canvas = before;
					}
				}
				if (out.frames.isEmpty()) throw new IOException("GIF has no frames");
				return out;
			} finally {
				reader.dispose();
			}
		}
	}

	private static int intAttr(NamedNodeMap a, String name, int def) {
		Node n = a == null ? null : a.getNamedItem(name);
		if (n == null) return def;
		try {
			return Integer.parseInt(n.getNodeValue());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static BufferedImage copy(BufferedImage src) {
		BufferedImage c = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = c.createGraphics();
		g.drawImage(src, 0, 0, null);
		g.dispose();
		return c;
	}

	/** Area-averaged downscale of the composited canvas to ARGB pixels. */
	private static int[] scaled(BufferedImage canvas, int maxSide, Result out) {
		int w = canvas.getWidth(), h = canvas.getHeight();
		float s = Math.min(1f, (float) maxSide / Math.max(w, h));
		int nw = Math.max(1, Math.round(w * s)), nh = Math.max(1, Math.round(h * s));
		out.width = nw;
		out.height = nh;
		int[] px = new int[nw * nh];
		for (int y = 0; y < nh; y++) {
			int sy0 = y * h / nh, sy1 = Math.max(sy0 + 1, (y + 1) * h / nh);
			for (int x = 0; x < nw; x++) {
				int sx0 = x * w / nw, sx1 = Math.max(sx0 + 1, (x + 1) * w / nw);
				long a = 0, r = 0, g = 0, b = 0;
				int n = 0;
				int stepY = Math.max(1, (sy1 - sy0) / 3), stepX = Math.max(1, (sx1 - sx0) / 3);
				for (int yy = sy0; yy < sy1; yy += stepY) {
					for (int xx = sx0; xx < sx1; xx += stepX) {
						int c = canvas.getRGB(xx, yy);
						a += (c >>> 24) & 0xFF;
						r += (c >> 16) & 0xFF;
						g += (c >> 8) & 0xFF;
						b += c & 0xFF;
						n++;
					}
				}
				px[y * nw + x] = (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
			}
		}
		return px;
	}
}
