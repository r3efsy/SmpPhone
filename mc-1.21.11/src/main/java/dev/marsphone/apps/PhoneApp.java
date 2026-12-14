package dev.marsphone.apps;

import dev.marsphone.ui.Ctx;
import dev.marsphone.ui.PhoneOS;

/**
 * An app on the phone. To add one: implement this and register it in AppRegistry.registerDefaults()
 * (then place its id on the home screen in PhoneOS.home). Apps draw the whole 390x844-point screen
 * each frame with Ctx.c (Java2D canvas: smooth text, HD icons, images, skin heads), register taps with
 * Ctx.hit, and use Ctx.field for text input.
 */
public interface PhoneApp {
	String id();

	String name();

	/** Icon file in assets/marsphone/textures/ui (without .png). */
	String icon();

	void render(Ctx x);

	default void onOpen(PhoneOS os) {}

	default void onClose(PhoneOS os) {}

	/** Back inside the app; false = go to the home screen. */
	default boolean back(PhoneOS os) {
		return false;
	}

	default void scroll(double amount) {}

	default boolean keyPressed(int key) {
		return false;
	}

	/** Black status bar text (light app background). */
	default boolean darkStatusText() {
		return true;
	}

	default int badge() {
		return 0;
	}

	/** True while the app wants the front (selfie) camera. */
	default boolean wantsSelfie() {
		return false;
	}
}
