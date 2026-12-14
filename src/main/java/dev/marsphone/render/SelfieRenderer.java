package dev.marsphone.render;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * A tiny software 3D renderer for the FaceTime selfie: draws your Minecraft player (head + hat, body +
 * jacket, arms + sleeves) from your real skin, seen from a front camera held in front of your face, with
 * your head turning and nodding as you look around. Every skin pixel becomes a projected quad; faces are
 * back-face culled and painted far-to-near. Pure Java2D, no game rendering, so your own view is untouched.
 */
public final class SelfieRenderer {
	private SelfieRenderer() {}

	private record Face(double depth, double[][] pts, int[] texel, BufferedImage skin, int u0, int v0, int uw, int vh,
						 boolean flipU, boolean flipV, double shade) {}

	/**
	 * @param yaw   head turn relative to the camera, degrees (positive = turning to their left)
	 * @param pitch head pitch, degrees (positive = looking down)
	 * @param bob   0..1 small idle movement
	 */
	public static void draw(Graphics2D g, int w, int h, BufferedImage skin, boolean slim, float yaw, float pitch, double bob) {
		if (skin == null) return;
		List<Face> faces = new ArrayList<>();
		double yawR = Math.toRadians(yaw), pitchR = Math.toRadians(pitch);
		double aw = slim ? 3 : 4;
		double by = Math.sin(bob * Math.PI * 2) * 0.25;

		// head (pivot at the neck), hat layer inflated by 0.5 px
		Pose head = new Pose(0, -4 + by, 0, yawR, pitchR);
		box(faces, skin, head, -4, -4, -4, 8, 8, 8, 0, 0, 0, 4);
		box(faces, skin, head, -4, -4, -4, 8, 8, 8, 32, 0, 0.5, 4);
		// body and arms (turn a little with the head)
		Pose body = new Pose(0, by, 0, yawR * 0.25, 0);
		box(faces, skin, body, -4, -16, -2, 8, 12, 4, 16, 16, 0, 0);
		box(faces, skin, body, -4, -16, -2, 8, 12, 4, 16, 32, 0.25, 0);
		box(faces, skin, body, -4 - aw, -16, -2, aw, 12, 4, 40, 16, 0, 0);    // right arm (their right = your left in the shot)
		box(faces, skin, body, -4 - aw, -16, -2, aw, 12, 4, 40, 32, 0.25, 0);
		box(faces, skin, body, 4, -16, -2, aw, 12, 4, 32, 48, 0, 0);          // left arm
		box(faces, skin, body, 4, -16, -2, aw, 12, 4, 48, 48, 0.25, 0);

		faces.sort((a, b) -> Double.compare(a.depth(), b.depth()));
		Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		Projector p = new Projector(w, h);
		for (Face f : faces) paint(g, p, f);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa);
	}

	/** Rotation (yaw then pitch) around a pivot, then placed at the pivot. */
	private record Pose(double px, double py, double pz, double yaw, double pitch) {
		double[] apply(double x, double y, double z) {
			// pitch around X
			double cy = Math.cos(pitch), sy = Math.sin(pitch);
			double y1 = y * cy - z * sy, z1 = y * sy + z * cy;
			// yaw around Y
			double cyw = Math.cos(yaw), syw = Math.sin(yaw);
			double x2 = x * cyw + z1 * syw, z2 = -x * syw + z1 * cyw;
			return new double[]{x2 + px, y1 + py, z2 + pz};
		}
	}

	/** Camera in front of the face looking back at it. Units: skin pixels. */
	private static final class Projector {
		final double cx, cy, f, dist = 30;

		Projector(int w, int h) {
			cx = w / 2.0;
			cy = h * 0.40;
			f = w * 1.55;
		}

		double[] project(double[] v) {
			double d = dist - v[2];
			return new double[]{cx + f * v[0] / d, cy - f * (v[1] - 1.5) / d};
		}
	}

	/**
	 * Adds the six faces of a skin box. Box spans (x,y,z)..(x+bw,y+bh,z+bd) in pivot space, the player
	 * facing +Z (toward the camera). (u,v) is the box's corner in the 64x64 skin; inflate grows overlay layers.
	 * yOff shifts the box so the head pivots at the neck.
	 */
	private static void box(List<Face> out, BufferedImage skin, Pose pose, double x, double y, double z, double bw, double bh, double bd,
							int u, int v, double inflate, double yOff) {
		double x0 = x - inflate, x1 = x + bw + inflate, y0 = y - inflate + yOff, y1 = y + bh + inflate + yOff, z0 = z - inflate, z1 = z + bd + inflate;
		int w = (int) bw, h = (int) bh, d = (int) bd;
		// front (+Z): u left->right = -X..+X (their right side is on the image's left)
		face(out, skin, pose, new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}}, u + d, v + d, w, h, 0, 0, 1, 1.0);
		// back (-Z)
		face(out, skin, pose, new double[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}}, u + 2 * d + w, v + d, w, h, 0, 0, -1, 0.7);
		// their right side (-X): u from back to front
		face(out, skin, pose, new double[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}}, u, v + d, d, h, -1, 0, 0, 0.8);
		// their left side (+X): u from front to back
		face(out, skin, pose, new double[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}}, u + d + w, v + d, d, h, 1, 0, 0, 0.8);
		// top: u = X, v from back to front
		face(out, skin, pose, new double[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, u + d, v, w, d, 0, 1, 0, 1.08);
		// bottom
		face(out, skin, pose, new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, u + d + w, v, w, d, 0, -1, 0, 0.6);
	}

	/** corners: TL, TR, BR, BL as seen on the texture. */
	private static void face(List<Face> out, BufferedImage skin, Pose pose, double[][] corners, int u0, int v0, int uw, int vh,
							 double nx, double ny, double nz, double shade) {
		double[][] t = new double[4][];
		for (int i = 0; i < 4; i++) t[i] = pose.apply(corners[i][0], corners[i][1], corners[i][2]);
		double[] n = pose.apply(nx, ny, nz);
		double[] o = pose.apply(0, 0, 0);
		double nzv = n[2] - o[2];
		// visible if it faces the camera (camera at +Z)
		double cxm = (t[0][0] + t[2][0]) / 2, cym = (t[0][1] + t[2][1]) / 2, czm = (t[0][2] + t[2][2]) / 2;
		double vx = -cxm, vy = 1.5 - cym, vz = 30 - czm;
		double dot = (n[0] - o[0]) * vx + (n[1] - o[1]) * vy + nzv * vz;
		if (dot <= 0) return;
		out.add(new Face(czm, t, null, skin, u0, v0, uw, vh, false, false, shade));
	}

	private static void paint(Graphics2D g, Projector p, Face f) {
		double[] a = f.pts()[0], b = f.pts()[1], c = f.pts()[2], d = f.pts()[3];
		int uw = f.uw(), vh = f.vh();
		for (int j = 0; j < vh; j++) {
			for (int i = 0; i < uw; i++) {
				int u = f.u0() + i, v = f.v0() + j;
				if (u >= f.skin().getWidth() || v >= f.skin().getHeight()) continue;
				int argb = f.skin().getRGB(u, v);
				if ((argb >>> 24) < 128) continue;
				double s0 = (double) i / uw, s1 = (double) (i + 1) / uw, t0 = (double) j / vh, t1 = (double) (j + 1) / vh;
				double[] q0 = p.project(bilerp(a, b, c, d, s0, t0)), q1 = p.project(bilerp(a, b, c, d, s1, t0));
				double[] q2 = p.project(bilerp(a, b, c, d, s1, t1)), q3 = p.project(bilerp(a, b, c, d, s0, t1));
				Path2D.Double path = new Path2D.Double();
				path.moveTo(q0[0], q0[1]);
				path.lineTo(q1[0], q1[1]);
				path.lineTo(q2[0], q2[1]);
				path.lineTo(q3[0], q3[1]);
				path.closePath();
				g.setColor(shade(argb, f.shade()));
				g.fill(path);
				g.draw(path); // cover hairline gaps between texels
			}
		}
	}

	private static double[] bilerp(double[] a, double[] b, double[] c, double[] d, double s, double t) {
		double[] top = {a[0] + (b[0] - a[0]) * s, a[1] + (b[1] - a[1]) * s, a[2] + (b[2] - a[2]) * s};
		double[] bot = {d[0] + (c[0] - d[0]) * s, d[1] + (c[1] - d[1]) * s, d[2] + (c[2] - d[2]) * s};
		return new double[]{top[0] + (bot[0] - top[0]) * t, top[1] + (bot[1] - top[1]) * t, top[2] + (bot[2] - top[2]) * t};
	}

	private static Color shade(int argb, double s) {
		int r = (int) Math.min(255, ((argb >> 16) & 255) * s), gr = (int) Math.min(255, ((argb >> 8) & 255) * s), b = (int) Math.min(255, (argb & 255) * s);
		return new Color(r, gr, b);
	}
}
