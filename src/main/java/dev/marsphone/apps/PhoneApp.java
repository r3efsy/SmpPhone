package dev.marsphone.apps;

import dev.marsphone.ui.AppContext;
import dev.marsphone.ui.Gfx;
import dev.marsphone.ui.PhoneOS;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * An app on the phone. To add a new app: implement this, then register it in AppRegistry.registerDefaults()
 * (or call AppRegistry.register from another mod's client initializer). That's all: it appears on the
 * home screen, gets its own icon and receives clicks, scrolling, text input and back navigation.
 *
 * Drawing happens in render(): use the AppContext for the content rectangle, the mouse position,
 * clickable areas (c.hit) and the text box (c.input). Everything is redrawn every frame (immediate mode).
 */
public interface PhoneApp {
	/** Unique id, e.g. "camera". */
	String id();

	/** Name under the icon. */
	String name();

	/** Icon background color (0xAARRGGBB). */
	int color();

	/** Pixel icon key from Gfx.icon, or a short text label. */
	String icon();

	void render(AppContext c);

	default void onOpen(PhoneOS os) {}

	default void onClose(PhoneOS os) {}

	/** Back inside the app (e.g. thread -> list). Return false to go to the home screen. */
	default boolean back(PhoneOS os) {
		return false;
	}

	default void scroll(double amount) {}

	/** Key press while the phone is focused and no text box is active. Return true if handled. */
	default boolean keyPressed(int key) {
		return false;
	}

	/** Dark status bar text (for light app backgrounds). */
	default boolean lightBackground() {
		return true;
	}

	/** Background color of the screen behind the content. */
	default int background() {
		return Gfx.BG;
	}

	/** Red badge number on the home screen icon. */
	default int badge() {
		return 0;
	}

	/** Which screen texture the 3D phone in your hand shows (see assets/marsphone/items/phone.json). */
	default String modelState() {
		return id();
	}

	/** Apps can take over the whole game window while in focus mode (camera viewfinder, photo viewer). */
	default boolean fullscreen() {
		return false;
	}

	default void renderFullscreen(AppContext c) {}

	/** Fullscreen apps can let the player look around by dragging with the right mouse button. */
	default boolean dragToLook() {
		return false;
	}

	/** Draws the home screen icon. Override for a custom icon. */
	default void drawIcon(GuiGraphicsExtractor g, int x, int y, int size) {
		Gfx.rrect(g, x, y, x + size, y + size, Math.max(3, size / 4), color());
		g.fillGradient(x + 2, y + 1, x + size - 2, y + size / 2, 0x26FFFFFF, 0x00FFFFFF);
		int scale = Math.max(1, size / 14);
		Gfx.icon(g, icon(), x + size / 2, y + size / 2, scale, Gfx.WHITE);
	}
}
