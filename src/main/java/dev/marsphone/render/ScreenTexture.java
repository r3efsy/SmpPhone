package dev.marsphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.ui.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;

/**
 * The phone's screen as a GPU texture. Each update, the phone OS is drawn with Java2D (antialiased,
 * Inter font, HD icons) into a 546x1182 image, copied into the texture's pixels and uploaded.
 * Uses LINEAR filtering (not Minecraft's nearest-neighbour) so it stays smooth at any size.
 */
public final class ScreenTexture extends DynamicTexture {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("marsphone", "dynamic/phone_screen");

	private static ScreenTexture instance;
	private static final BufferedImage IMAGE = new BufferedImage(Canvas.PX_W, Canvas.PX_H, BufferedImage.TYPE_INT_ARGB);
	private static final Canvas CANVAS = new Canvas();
	private static long lastDraw;

	private ScreenTexture() {
		super(() -> "Mars Phone screen", Canvas.PX_W, Canvas.PX_H, true);
		this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
	}

	private static ScreenTexture get() {
		if (instance == null) {
			instance = new ScreenTexture();
			Minecraft.getInstance().getTextureManager().register(ID, instance);
		}
		return instance;
	}

	/** Redraws the screen if due: 30 fps in focus, 20 fps otherwise. Render thread only. */
	public static void update() {
		ScreenTexture tex = get();
		long now = System.nanoTime();
		long interval = PhoneController.view() == PhoneView.FOCUS ? 32_000_000L : 49_000_000L;
		if (now - lastDraw < interval) return;
		lastDraw = now;

		CANVAS.begin(IMAGE);
		try {
			PhoneController.OS.render(CANVAS);
		} catch (Throwable t) {
			dev.marsphone.MarsPhoneClient.LOG.error("Phone screen draw failed", t);
		} finally {
			CANVAS.end();
		}
		NativeImage pixels = tex.getPixels();
		if (pixels == null) return;
		int[] src = ((DataBufferInt) IMAGE.getRaster().getDataBuffer()).getData();
		int n = Math.min(src.length, pixels.getWidth() * pixels.getHeight());
		IntBuffer dst = MemoryUtil.memIntBuffer(pixels.getPointer(), n);
		for (int i = 0; i < n; i++) {
			int c = src[i]; // ARGB -> ABGR (NativeImage memory layout)
			dst.put(i, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
		}
		tex.upload();
	}
}
