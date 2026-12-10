package dev.smpphone.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.smpphone.network.Payloads;
import dev.smpphone.network.Payloads.VideoDown;
import dev.smpphone.network.Payloads.VideoUp;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * FaceTime "camera": a few times a second, grabs what your game is showing, shrinks it to a small
 * portrait picture and sends it to the person you're calling. Their phone shows it as the video.
 */
public final class VideoCam {
	private static final long FRAME_MS = 300;
	private static long lastCapture;
	private static volatile boolean capturing;

	private VideoCam() {}

	public static void tick(Minecraft mc) {
		PhoneState st = PhoneState.get();
		if (st.callState != Payloads.STATE_CONNECTED || !st.callVideo || !st.cameraOn) return;
		if (capturing || !ClientPlayNetworking.canSend(VideoUp.TYPE)) return;
		long now = System.currentTimeMillis();
		if (now - lastCapture < FRAME_MS) return;
		lastCapture = now;
		capturing = true;
		try {
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
				byte[] data = null;
				try {
					data = encode(image);
				} catch (Throwable ignored) {
				} finally {
					image.close();
					capturing = false;
				}
				if (data != null) {
					byte[] frame = data;
					mc.execute(() -> {
						if (ClientPlayNetworking.canSend(VideoUp.TYPE)) {
							ClientPlayNetworking.send(new VideoUp(Payloads.VIDEO_W, Payloads.VIDEO_H, frame));
						}
					});
				}
			});
		} catch (Throwable t) {
			capturing = false;
		}
	}

	/** Center crop (skipping the hotbar), shrunk to VIDEO_W x VIDEO_H, RGB565, deflated. */
	static byte[] encode(NativeImage img) {
		int w = Payloads.VIDEO_W, h = Payloads.VIDEO_H;
		int iw = img.getWidth(), ih = img.getHeight();
		int usableH = Math.max(1, (int) (ih * 0.86f));
		int cropW = Math.min(iw, usableH * w / h);
		int x0 = (iw - cropW) / 2;
		byte[] raw = new byte[w * h * 2];
		int i = 0;
		for (int y = 0; y < h; y++) {
			int py = Math.min(ih - 1, (y * usableH + usableH / 2) / h);
			for (int x = 0; x < w; x++) {
				int px = Math.min(iw - 1, x0 + (x * cropW + cropW / 2) / w);
				int c = img.getPixel(px, py);
				int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
				int v = ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3);
				raw[i++] = (byte) (v >> 8);
				raw[i++] = (byte) v;
			}
		}
		Deflater deflater = new Deflater(6);
		deflater.setInput(raw);
		deflater.finish();
		byte[] out = new byte[raw.length + 256];
		int n = deflater.deflate(out);
		boolean done = deflater.finished();
		deflater.end();
		if (!done) return null;
		return n > Payloads.MAX_VIDEO_BYTES ? null : Arrays.copyOf(out, n);
	}

	/** Unpacks a frame from the other person into the phone's video picture. */
	public static void receive(VideoDown p) {
		PhoneState st = PhoneState.get();
		if (!p.from().equals(st.callId) || p.w() <= 0 || p.h() <= 0 || p.w() * p.h() > 16384) return;
		byte[] raw = new byte[p.w() * p.h() * 2];
		Inflater inflater = new Inflater();
		try {
			inflater.setInput(p.data());
			int n = inflater.inflate(raw);
			if (n != raw.length) return;
		} catch (DataFormatException e) {
			return;
		} finally {
			inflater.end();
		}
		int[] px = new int[p.w() * p.h()];
		for (int i = 0; i < px.length; i++) {
			int v = ((raw[i * 2] & 0xFF) << 8) | (raw[i * 2 + 1] & 0xFF);
			int r = (v >> 11) & 0x1F, g = (v >> 5) & 0x3F, b = v & 0x1F;
			px[i] = 0xFF000000 | ((r << 3 | r >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (b << 3 | b >> 2);
		}
		st.video = px;
		st.videoW = p.w();
		st.videoH = p.h();
		st.videoAt = System.currentTimeMillis();
	}
}
