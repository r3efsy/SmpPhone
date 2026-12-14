package dev.marsphone.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.camera.PhotoCapture;
import dev.marsphone.core.PhoneController;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * FOCUS mode: the phone big and centered with the cursor out. Doesn't pause and draws no background,
 * so the world keeps running behind it, and movement keys still work (you can walk while texting).
 *
 * K: back to holding it (HELD). Esc: minimize to the top-left corner (CORNER).
 * Backspace (when not typing): back inside the app. Enter: submit the text box.
 */
public class PhoneScreen extends Screen implements PhoneOS.InputHost {
	private EditBox input;
	private String inputKey;
	private final long openedAt = System.currentTimeMillis();

	// right-drag to look around (camera viewfinder)
	private boolean looking;
	private int lastX, lastY;

	public PhoneScreen() {
		super(Component.literal("Mars Phone"));
	}

	@Override
	protected void init() {
		String old = input == null ? "" : input.getValue();
		input = new EditBox(font, 0, 0, 100, 10, Component.literal("Message"));
		input.setMaxLength(600);
		input.setBordered(false);
		input.setValue(old);
		input.setVisible(false);
		addWidget(input);
		PhoneController.OS.setInputHost(this);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** No blur, no darkening: the world stays visible. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		if (PhotoCapture.hidingUi()) {
			PhotoCapture.onFrame(); // the phone isn't drawn, so this frame is clean for the photo
			return;
		}
		PhoneOS os = PhoneController.OS;
		if (looking) {
			if (!os.dragToLook()) looking = false;
			else lookBy(mouseX - lastX, mouseY - lastY);
			lastX = mouseX;
			lastY = mouseY;
		}

		// open animation: slides up from the bottom
		float t = PhoneOS.ease((System.currentTimeMillis() - openedAt) / 220f);
		int ph = Mth.clamp(Math.round(height * 0.9f), 200, 460);
		int pw = Math.round(ph * 0.47f);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2 + Math.round((1 - t) * height * 0.6f);
		os.render(g, width, height, px, py, pw, ph, mouseX, mouseY, true);

		placeInput(os);
		if (input.isVisible()) input.extractRenderState(g, mouseX, mouseY, partialTick);

		float flash = PhotoCapture.flash();
		if (flash > 0) g.fill(0, 0, width, height, Gfx.alpha(Gfx.WHITE, flash * 0.85f));
	}

	/** Shows the text box where the open app asked for it this frame, or hides it. */
	private void placeInput(PhoneOS os) {
		InputSpec spec = os.input();
		if (spec == null) {
			inputKey = null;
			if (input.isVisible()) {
				input.setVisible(false);
				if (getFocused() == input) setFocused(null);
			}
			return;
		}
		boolean newField = !spec.key().equals(inputKey);
		if (newField) {
			inputKey = spec.key();
			input.setValue("");
		}
		String pending = os.takePendingInput();
		if (pending != null) input.setValue(pending);
		input.setX(spec.x());
		input.setY(spec.y());
		input.setWidth(spec.w());
		input.setMaxLength(spec.maxLength());
		input.setTextColor(spec.textColor());
		input.setHint(Component.literal(spec.hint()).withStyle(s -> s.withColor(0x8E8E93)));
		input.setVisible(true);
		// focus when a new field appears or an app asks; clicking outside unfocuses (then K / Backspace work again)
		if (os.takeWantFocus() || newField) {
			setFocused(input);
			input.setFocused(true);
		}
	}

	private void lookBy(int dx, int dy) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || (dx == 0 && dy == 0)) return;
		double sens = 3.0 * (0.4 + mc.options.sensitivity().get());
		mc.player.turn(dx * sens * 4, dy * sens * 4);
	}

	/* ---------- PhoneOS.InputHost ---------- */

	@Override
	public String value() {
		return input == null ? "" : input.getValue();
	}

	@Override
	public void setValue(String value) {
		if (input != null) input.setValue(value);
	}

	@Override
	public void focus() {
		if (input != null) setFocused(input);
	}

	/* ---------- input ---------- */

	private boolean typing() {
		return input != null && input.isVisible() && input.isFocused();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		PhoneOS os = PhoneController.OS;
		if (event.button() == 1 && os.dragToLook()) {
			looking = true;
			lastX = (int) event.x();
			lastY = (int) event.y();
			return true;
		}
		if (os.click(event.x(), event.y(), event.button())) return true;
		if (super.mouseClicked(event, doubleClick)) return true;
		if (getFocused() == input) setFocused(null);
		// clicking outside the phone (not in fullscreen apps): unfocus the text box
		if (!os.fullscreenActive() && !os.insidePhone(event.x(), event.y())) {
			setFocused(null);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == 1) looking = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		PhoneController.OS.scroll(scrollY);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE) {
			// Esc: minimize to the corner (never leaves anything stuck: removed() always updates the state)
			PhoneController.toCorner();
			return true;
		}
		boolean typing = typing();
		if (typing) {
			releaseMovement();
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				InputSpec spec = PhoneController.OS.input();
				if (spec != null && spec.onSubmit() != null) spec.onSubmit().accept(input.getValue());
				return true;
			}
			return super.keyPressed(event);
		}
		if (key == KeyMappingHelper.getBoundKeyOf(MarsPhoneClient.toggleKey).getValue()) {
			PhoneController.toHeld(); // K again: phone stays in your hand
			return true;
		}
		if (key == KeyMappingHelper.getBoundKeyOf(MarsPhoneClient.awayKey).getValue() && key != InputConstants.KEY_BACKSPACE) {
			PhoneController.putAway();
			return true;
		}
		if (PhoneController.OS.app() != null && PhoneController.OS.app().keyPressed(key)) return true;
		if (key == InputConstants.KEY_BACKSPACE) {
			PhoneController.OS.back();
			return true;
		}
		if (passMovement(key, true)) return true;
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		passMovement(event.key(), false);
		return super.keyReleased(event);
	}

	@Override
	public void removed() {
		releaseMovement();
		looking = false;
		PhoneController.OS.setInputHost(null);
		PhoneController.onFocusScreenRemoved();
		super.removed();
	}

	/** Movement keys keep working while the phone is open, so you can walk with it. */
	private static KeyMapping[] movementKeys() {
		var o = Minecraft.getInstance().options;
		return new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint};
	}

	private static boolean passMovement(int key, boolean down) {
		boolean found = false;
		for (KeyMapping m : movementKeys()) {
			if (KeyMappingHelper.getBoundKeyOf(m).getValue() == key) {
				m.setDown(down);
				found = true;
			}
		}
		return found;
	}

	private static void releaseMovement() {
		for (KeyMapping m : movementKeys()) m.setDown(false);
	}
}
