package dev.marsphone.msg;

import dev.marsphone.render.SelfieRenderer;
import dev.marsphone.render.WorldFeed;
import dev.marsphone.ui.Skins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;

import javax.imageio.ImageIO;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Live FaceTime video, while you keep playing in first person (no F5).
 *
 * Front camera: a selfie of you built every frame: the world you're in as the background (mirrored,
 * like a front camera) with your player drawn in 3D from your skin (SelfieRenderer), your head turning
 * and nodding as you look around. Back camera: what you're looking at. ~7 frames a second as small JPEGs
 * through the relay; the other phone shows them as the call's main video. Your picture-in-picture shows
 * exactly the frame they get.
 */
public final class CallVideo {
	public static final int W = 192, H = 256;
	private static final long FRAME_MS = 140;

	private static final ExecutorService ENCODER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Mars Phone video");
		t.setDaemon(true);
		return t;
	});

	private static volatile boolean running, encoding;
	private static volatile UUID peer;
	private static volatile String callId;
	private static volatile BufferedImage local, remote;
	private static volatile long remoteAt, lastFrame;

	private CallVideo() {}

	public static void start(UUID to, String id) {
		peer = to;
		callId = id;
		local = remote = null;
		running = true;
	}

	public static void stop() {
		running = false;
		local = remote = null;
	}

	/** The frame you're sending (your picture-in-picture). */
	public static BufferedImage local() {
		return CallManager.state() != CallManager.State.IDLE ? local : null;
	}

	/** Their latest frame, or null if none arrived recently. */
	public static BufferedImage remote() {
		return running && System.currentTimeMillis() - remoteAt < 3000 ? remote : null;
	}

	/** Each client tick: build and send a frame when due. */
	public static void tick(Minecraft mc) {
		// the preview runs from the moment a call starts ringing; frames are only sent once it's answered
		if (CallManager.state() == CallManager.State.IDLE || mc.player == null) {
			local = null;
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastFrame < FRAME_MS) {
			if (CallManager.cameraOn) { // keep the feeds warm
				if (CallManager.front) dev.marsphone.render.SelfieCam.request(W, H);
				WorldFeed.request(0.75f, CallManager.front ? 1.25f : 1f, W);
			}
			return;
		}
		lastFrame = now;
		if (!CallManager.cameraOn) {
			local = null;
			return;
		}
		BufferedImage frame = compose(mc.player, now);
		local = frame;
		if (!running || !Relay.connected() || encoding) return;
		encoding = true;
		UUID to = peer;
		String id = callId;
		ENCODER.execute(() -> {
			try {
				byte[] jpg = Transport.jpeg(frame, 0.55f);
				Relay.sendLive(to, "F " + id + " 1/1 " + Base64.getEncoder().encodeToString(jpg));
			} catch (Exception ignored) {
			} finally {
				encoding = false;
			}
		});
	}

	private static BufferedImage compose(LocalPlayer player, long now) {
		boolean front = CallManager.front;
		BufferedImage f = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = f.createGraphics();
		BufferedImage feed = WorldFeed.request(0.75f, front ? 1.25f : 1f, W);
		if (feed != null) {
			if (front) g.drawImage(feed, W, 0, -W, H, null); // front cameras mirror
			else g.drawImage(feed, 0, 0, W, H, null);
		} else {
			g.setPaint(new GradientPaint(0, 0, new java.awt.Color(0x7FB0F5), 0, H, new java.awt.Color(0x4E7533)));
			g.fillRect(0, 0, W, H);
		}
		BufferedImage cam = front ? dev.marsphone.render.SelfieCam.request(W, H) : null;
		if (cam != null) {
			g.drawImage(cam, 0, 0, null); // the real second camera: you and what's actually behind you
		} else if (front) {
			// fallback (no camera frame yet, F5, or the extra pass is off): you, in 3D: head turn relative to your body, and where you're looking up/down
			float yaw = -Mth.wrapDegrees(player.getYHeadRot() - player.yBodyRot);
			float pitch = player.getXRot();
			boolean slim = player.getSkin().model() == PlayerModelType.SLIM;
			SelfieRenderer.draw(g, W, H, Skins.skin(player.getUUID()), slim, yaw, Mth.clamp(pitch, -60, 60), (now % 4000) / 4000.0);
		}
		g.dispose();
		return f;
	}

	/** A frame from the other phone. */
	static void receive(UUID from, String id, String data) {
		if (!running || !from.equals(peer) || !id.equals(callId)) return;
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(data)));
			if (img != null && img.getWidth() <= 640 && img.getHeight() <= 640) {
				remote = img;
				remoteAt = System.currentTimeMillis();
			}
		} catch (Exception ignored) {
		}
	}
}
