package dev.marsphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.ui.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * Draws the real 3D phone in the first-person hand pass, with the live phone OS on its screen.
 *
 * The phone is a slab (body texture) plus a full-bright screen quad textured with ScreenTexture.
 * Its pose is smoothly animated between three placements in view space:
 *   HELD   - in the off hand, angled toward you (like holding it while walking)
 *   FOCUS  - centered and large, facing you flat, for using it with the mouse
 *   CORNER - small, docked in the top-left of the view
 *
 * For clicking, the screen's corners are recorded in view space each frame; PhoneScreen turns the mouse
 * position into a ray and pick() intersects it with the screen plane to get the tapped point.
 */
public final class PhoneRenderer {
	private static final Identifier BODY = Identifier.fromNamespaceAndPath("marsphone", "textures/item/body.png");

	// model in "phone heights": the screen keeps the 390x844 ratio of the OS
	private static final float SH = 0.94f;
	private static final float SW = SH * Canvas.W / Canvas.H;
	private static final float W = SW + 0.056f, H = 1.0f, D = 0.05f;
	private static final float SCREEN_Y = 0.0f;

	// animated pose (view space)
	private static float px = 0.3f, py = -0.5f, pz = -0.62f, yaw, pitch, roll, scale = 0.45f;
	private static long lastFrame;
	private static boolean placed;

	// for picking
	private static final Matrix4f modelView = new Matrix4f();
	private static final Matrix4f lastPhone = new Matrix4f();
	private static float hudFov = 70f;
	private static boolean drawnThisFrame, drawnLastFrame;

	private PhoneRenderer() {}

	/** GameRenderer.renderItemInHand HEAD: remember the hand pass camera. */
	public static void onHandPass(CameraRenderState cam, Matrix4fc mv) {
		if (cam != null && cam.hudFov > 1) hudFov = cam.hudFov;
		modelView.set(mv);
		drawnLastFrame = drawnThisFrame;
		drawnThisFrame = false;
	}

	public static boolean visible() {
		return drawnThisFrame || drawnLastFrame;
	}

	private static float aspect() {
		var w = Minecraft.getInstance().getWindow();
		return w.getHeight() == 0 ? 1.78f : (float) w.getWidth() / w.getHeight();
	}

	/** Called from ItemInHandRenderer.submitArmWithItem for the phone stack instead of the vanilla item. */
	public static void submit(Player player, float equipped, PoseStack pose, SubmitNodeCollector collector, int light) {
		PhoneView view = PhoneController.view();
		HumanoidArm arm = player.getMainArm().getOpposite();
		float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
		float tan = (float) Math.tan(Math.toRadians(hudFov) / 2);
		float aspect = aspect();

		// target pose
		float tx, ty, tz, tyaw, tpitch, troll, ts;
		switch (view) {
			case FOCUS -> {
				tz = -0.6f;
				ts = 0.88f * 2 * -tz * tan;
				tx = 0;
				ty = -0.01f;
				tyaw = tpitch = troll = 0;
			}
			case CORNER -> {
				tz = -0.75f;
				float halfH = -tz * tan, halfW = halfH * aspect;
				ts = 0.42f * 2 * halfH;
				float margin = 0.05f * halfH;
				tx = -halfW + ts * W / 2 + margin;
				ty = halfH - ts * H / 2 - margin;
				tyaw = 6;
				tpitch = 0;
				troll = 0;
			}
			default -> { // HELD, angled toward the middle of the view
				tz = -0.62f;
				ts = 0.56f * 2 * -tz * tan;
				tx = side * (0.46f * -tz * tan * aspect);
				ty = -0.20f * -tz * tan * 2;
				tyaw = -side * 16;
				tpitch = -6;
				troll = side * 2;
			}
		}
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 1f : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		float k = placed ? 1 - (float) Math.exp(-dt * 14) : 1;
		placed = true;
		px += (tx - px) * k;
		py += (ty - py) * k;
		pz += (tz - pz) * k;
		yaw += (tyaw - yaw) * k;
		pitch += (tpitch - pitch) * k;
		roll += (troll - roll) * k;
		scale += (ts - scale) * k;

		ScreenTexture.update();

		pose.pushPose();
		if (view == PhoneView.FOCUS) {
			// focus mode: hold the phone dead still in front of you, ignoring hand sway and view bobbing
			// the hand pass starts from the inverse of the view matrix, then adds bobbing and sway: keep only the base
			modelView.invert(pose.last().pose());
			pose.last().normal().set(new org.joml.Matrix3f(pose.last().pose()));
		}
		pose.translate(px, py - (view == PhoneView.FOCUS ? 0 : equipped * 0.6f * scale), pz);
		pose.mulPose(Axis.YP.rotationDegrees(yaw));
		pose.mulPose(Axis.XP.rotationDegrees(pitch));
		pose.mulPose(Axis.ZP.rotationDegrees(roll));
		pose.scale(scale, scale, scale);

		lastPhone.set(modelView).mul(pose.last().pose());
		drawnThisFrame = true;

		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(BODY), (p, vc) -> body(p, vc, light));
		if (view != PhoneView.CORNER && player instanceof AbstractClientPlayer acp) hand(acp, side, pose, collector, light);
		collector.submitCustomGeometry(pose, RenderTypes.text(ScreenTexture.ID), PhoneRenderer::screen);
		pose.popPose();
	}

	/**
	 * A small skinned hand holding the phone from below (your own arm texture and sleeve), so the phone
	 * is visibly held in first person and in the selfie view where your real arm isn't drawn.
	 */
	private static void hand(AbstractClientPlayer player, float side, PoseStack pose, SubmitNodeCollector collector, int light) {
		var skin = player.getSkin();
		Identifier tex = skin.body().texturePath();
		boolean slim = skin.model() == PlayerModelType.SLIM;
		boolean right = side > 0;
		// skin box origins (64x64): right arm (40,16) + sleeve (40,32); left arm (32,48) + sleeve (48,48)
		int bu = right ? 40 : 32, bv = right ? 16 : 48, ou = right ? 40 : 48, ov = right ? 32 : 48;
		int aw = slim ? 3 : 4;
		float px = 0.042f; // one skin pixel, in phone heights: a small hand
		pose.pushPose();
		// grip point: lower outer edge of the phone, just behind it
		pose.translate(side * (W / 2 - 0.05f), -0.22f, -D / 2 - 2.2f * px);
		pose.mulPose(Axis.ZP.rotationDegrees(side * 28));
		pose.mulPose(Axis.XP.rotationDegrees(-18));
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(tex), (p, vc) -> {
			armBox(vc, p, light, bu, bv, aw, px, 0f);
			armBox(vc, p, light, ou, ov, aw, px, 0.25f * px); // sleeve layer, slightly bigger
		});
		pose.popPose();
	}

	/** One Minecraft arm box (aw x 12 x 4 skin pixels) hanging down from y=0 (the hand end). */
	private static void armBox(VertexConsumer vc, PoseStack.Pose p, int light, int u, int v, int aw, float px, float grow) {
		float hw = aw * px / 2 + grow, hd = 2 * px + grow, len = 12 * px + grow;
		float x0 = -hw, x1 = hw, y0 = -len, y1 = grow, z0 = -hd, z1 = hd;
		float d = 4, w = aw, h = 12;
		// UV regions of a skin box (in skin pixels): front, back, outer/inner sides, hand end (bottom of the arm)
		skinQuad(vc, p, light, 0, 0, 1, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1, u + d, v + d + h, u + d + w, v + d);         // front (hand at y1)
		skinQuad(vc, p, light, 0, 0, -1, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0, u + 2 * d + w, v + d + h, u + 2 * d + 2 * w, v + d); // back
		skinQuad(vc, p, light, 1, 0, 0, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, u + d + w, v + d + h, u + 2 * d + w, v + d);         // side
		skinQuad(vc, p, light, -1, 0, 0, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, u, v + d + h, u + d, v + d);                     // side
		skinQuad(vc, p, light, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u + d + w, v, u + d + 2 * w, v + d);              // hand end
	}

	/** Quad a-b-c-d with the skin region (u0,v0)-(u1,v1) in skin pixels: a=(u0,v0) b=(u1,v0) c=(u1,v1) d=(u0,v1). */
	private static void skinQuad(VertexConsumer vc, PoseStack.Pose p, int light, float nx, float ny, float nz,
								 float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
								 float dx, float dy, float dz, float u0, float v0, float u1, float v1) {
		float s = 1 / 64f;
		vc.addVertex(p, ax, ay, az).setColor(-1).setUv(u0 * s, v0 * s).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
		vc.addVertex(p, dx, dy, dz).setColor(-1).setUv(u0 * s, v1 * s).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
		vc.addVertex(p, cx, cy, cz).setColor(-1).setUv(u1 * s, v1 * s).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
		vc.addVertex(p, bx, by, bz).setColor(-1).setUv(u1 * s, v0 * s).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
	}

	/** Phone body: front bezel uses the glossy left half of body.png, sides the metal right half. */
	private static void body(PoseStack.Pose p, VertexConsumer vc, int light) {
		float x0 = -W / 2, x1 = W / 2, y0 = -H / 2, y1 = H / 2, z0 = -D / 2, z1 = D / 2;
		// front (+Z, toward you) and back
		quad(vc, p, light, 0, 0, 1, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1, 0f, 0.5f);
		quad(vc, p, light, 0, 0, -1, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0, 0f, 0.5f);
		// sides
		quad(vc, p, light, 1, 0, 0, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 0.5f, 1f);
		quad(vc, p, light, -1, 0, 0, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, 0.5f, 1f);
		quad(vc, p, light, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0.5f, 1f);
		quad(vc, p, light, 0, -1, 0, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0.5f, 1f);
		// side buttons
		float bz0 = -D * 0.2f, bz1 = D * 0.2f;
		box(vc, p, light, x1, 0.18f, bz0, x1 + 0.012f, 0.30f, bz1);
		box(vc, p, light, x0 - 0.012f, 0.22f, bz0, x0, 0.30f, bz1);
		box(vc, p, light, x0 - 0.012f, 0.10f, bz0, x0, 0.18f, bz1);
		// camera bump on the back
		box(vc, p, light, x1 - 0.20f, y1 - 0.20f, z0 - 0.012f, x1 - 0.03f, y1 - 0.03f, z0);
	}

	private static void box(VertexConsumer vc, PoseStack.Pose p, int light, float x0, float y0, float z0, float x1, float y1, float z1) {
		quad(vc, p, light, 0, 0, 1, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1, 0.5f, 1f);
		quad(vc, p, light, 0, 0, -1, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0, 0f, 0.5f);
		quad(vc, p, light, 1, 0, 0, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 0.5f, 1f);
		quad(vc, p, light, -1, 0, 0, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, 0.5f, 1f);
		quad(vc, p, light, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0.5f, 1f);
		quad(vc, p, light, 0, -1, 0, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0.5f, 1f);
	}

	private static void quad(VertexConsumer vc, PoseStack.Pose p, int light, float nx, float ny, float nz,
							 float ax, float ay, float az, float bx, float by, float bz,
							 float cx, float cy, float cz, float dx, float dy, float dz, float u0, float u1) {
		// counter-clockwise seen from outside (front faces survive back-face culling)
		vert(vc, p, light, ax, ay, az, u0, 0, nx, ny, nz);
		vert(vc, p, light, dx, dy, dz, u0, 1, nx, ny, nz);
		vert(vc, p, light, cx, cy, cz, u1, 1, nx, ny, nz);
		vert(vc, p, light, bx, by, bz, u1, 0, nx, ny, nz);
	}

	private static void vert(VertexConsumer vc, PoseStack.Pose p, int light, float x, float y, float z, float u, float v,
							 float nx, float ny, float nz) {
		vc.addVertex(p, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
	}

	/** The glowing screen quad, slightly in front of the bezel. Full bright: screens emit light. */
	private static void screen(PoseStack.Pose p, VertexConsumer vc) {
		float x0 = -SW / 2, x1 = SW / 2, y0 = SCREEN_Y - SH / 2, y1 = SCREEN_Y + SH / 2, z = D / 2 + 0.003f;
		int full = 0xF000F0;
		vc.addVertex(p, x0, y1, z).setColor(-1).setUv(0, 0).setLight(full);
		vc.addVertex(p, x0, y0, z).setColor(-1).setUv(0, 1).setLight(full);
		vc.addVertex(p, x1, y0, z).setColor(-1).setUv(1, 1).setLight(full);
		vc.addVertex(p, x1, y1, z).setColor(-1).setUv(1, 0).setLight(full);
	}

	/**
	 * Maps a mouse position (normalized device coords, -1..1, y up) to a point on the phone screen in
	 * OS points (0..390, 0..844). Returns null if the ray misses the screen.
	 */
	public static double[] pick(double ndcX, double ndcY) {
		if (!visible()) return null;
		float tan = (float) Math.tan(Math.toRadians(hudFov) / 2);
		Vector3f dir = new Vector3f((float) ndcX * tan * aspect(), (float) ndcY * tan, -1f);
		float z = D / 2 + 0.003f;
		Vector3f tl = lastPhone.transformPosition(new Vector3f(-SW / 2, SCREEN_Y + SH / 2, z));
		Vector3f tr = lastPhone.transformPosition(new Vector3f(SW / 2, SCREEN_Y + SH / 2, z));
		Vector3f bl = lastPhone.transformPosition(new Vector3f(-SW / 2, SCREEN_Y - SH / 2, z));
		Vector3f e1 = new Vector3f(tr).sub(tl), e2 = new Vector3f(bl).sub(tl);
		Vector3f n = new Vector3f(e1).cross(e2);
		float denom = dir.dot(n);
		if (Math.abs(denom) < 1e-7) return null;
		float t = tl.dot(n) / denom;
		if (t <= 0) return null;
		Vector3f hit = new Vector3f(dir).mul(t).sub(tl);
		double u = hit.dot(e1) / e1.lengthSquared(), v = hit.dot(e2) / e2.lengthSquared();
		if (u < -0.02 || u > 1.02 || v < -0.02 || v > 1.02) return null;
		return new double[]{u * Canvas.W, v * Canvas.H};
	}
}
