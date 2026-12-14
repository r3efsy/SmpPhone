package dev.marsphone.render;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * Front (selfie) camera. Minecraft renders one view per frame, so the front camera turns the game camera
 * around (F5 front view: your own player, and what's behind you) while it's in use. The phone keeps being
 * drawn in your hand on top (the hand pass is forced on, the main-hand item is hidden), and the camera
 * feed on the phone shows that view. Your previous camera mode comes back as soon as the front camera
 * is off (flip, leave the app, end the call, put the phone away).
 */
public final class Selfie {
	/** How far the selfie camera is from your face (vanilla F5 is 4 blocks). */
	public static final float DISTANCE = 1.15f;

	private static boolean active;
	private static CameraType before;

	private Selfie() {}

	public static boolean active() {
		return active;
	}

	/** Whether the first-person hand pass should run in the F5 front view (to keep drawing the phone). */
	public static boolean forcingHands() {
		return active;
	}

	public static void set(boolean on) {
		var options = Minecraft.getInstance().options;
		if (on && !active) {
			before = options.getCameraType();
			options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			active = true;
		} else if (!on && active) {
			active = false;
			if (options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
				options.setCameraType(before == null ? CameraType.FIRST_PERSON : before);
			}
		}
	}

	/** Each tick: turn off if nobody wants it, or if the player changed the camera with F5 themselves. */
	public static void tick(boolean wanted) {
		if (active && Minecraft.getInstance().options.getCameraType() != CameraType.THIRD_PERSON_FRONT) {
			active = false;
			return;
		}
		set(wanted);
	}
}
