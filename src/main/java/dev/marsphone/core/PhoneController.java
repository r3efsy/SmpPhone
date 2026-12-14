package dev.marsphone.core;

import dev.marsphone.ui.PhoneOS;
import dev.marsphone.ui.PhoneScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;

/**
 * The K / Escape state machine.
 *
 *   CLOSED --K--> FOCUS --K--> HELD --K--> FOCUS
 *   FOCUS --Esc--> CLOSED
 *   HELD  --Esc--> CLOSED (the pause menu still opens as normal)
 *   any   --"Put Phone Away" key / power button--> CLOSED
 *
 * Only FOCUS has a Screen open. Every other state is drawn on the HUD and in the hand, so the
 * player keeps full control. tick() repairs the state if anything else closes or replaces the
 * phone screen, so it can never get stuck.
 */
public final class PhoneController {
	private static PhoneView view = PhoneView.CLOSED;
	/** Where to go when the focus screen is removed. Null = it was closed by something else. */
	private static PhoneView afterFocus;
	private static long changedAt = System.currentTimeMillis();
	private static PhoneView previous = PhoneView.CLOSED;
	private static boolean pauseSeen;

	public static final PhoneOS OS = new PhoneOS();

	private PhoneController() {}

	public static PhoneView view() {
		return view;
	}

	public static PhoneView previous() {
		return previous;
	}

	/** Milliseconds since the last state change, for transition animations. */
	public static long sinceChange() {
		return System.currentTimeMillis() - changedAt;
	}

	private static void set(PhoneView next) {
		if (next == view) return;
		previous = view;
		view = next;
		changedAt = System.currentTimeMillis();
		if (next == PhoneView.CLOSED) OS.onPutAway();
	}

	/** K pressed while no screen is open. */
	public static void onToggleKey() {
		switch (view) {
			case CLOSED, HELD, CORNER -> openFocus();
			case FOCUS -> toHeld();
		}
	}

	public static void openFocus() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		set(PhoneView.FOCUS);
		mc.gui.setScreen(new PhoneScreen());
	}

	public static void toHeld() {
		leaveFocus(PhoneView.HELD);
	}

	public static void toCorner() {
		leaveFocus(PhoneView.CORNER);
	}

	public static void putAway() {
		leaveFocus(PhoneView.CLOSED);
	}

	private static void leaveFocus(PhoneView next) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof PhoneScreen) {
			afterFocus = next;
			mc.gui.setScreen(null); // PhoneScreen.removed() calls onFocusScreenRemoved()
		} else {
			set(next);
		}
	}

	/** Called by PhoneScreen.removed(). Anything else closing it (a death screen, chat...) minimizes to the corner. */
	public static void onFocusScreenRemoved() {
		PhoneView next = afterFocus != null ? afterFocus : PhoneView.CORNER;
		afterFocus = null;
		set(next);
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			afterFocus = null;
			set(PhoneView.CLOSED);
			return;
		}
		// Safety net: FOCUS without its screen means something closed it without telling us.
		if (view == PhoneView.FOCUS && !(mc.gui.screen() instanceof PhoneScreen)) {
			afterFocus = null;
			set(PhoneView.CORNER);
		}
		// Esc while just holding the phone: vanilla opens the pause menu (we don't block that),
		// and the phone is put away at the same time.
		boolean paused = mc.gui.screen() instanceof PauseScreen;
		if (paused && !pauseSeen && (view == PhoneView.HELD || view == PhoneView.CORNER)) set(PhoneView.CLOSED);
		pauseSeen = paused;
	}

	public static void reset() {
		afterFocus = null;
		set(PhoneView.CLOSED);
	}
}
