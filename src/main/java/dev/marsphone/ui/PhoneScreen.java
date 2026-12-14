package dev.marsphone.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.core.PhoneController;
import dev.marsphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * FOCUS mode input. This screen draws NOTHING: the phone you see is the real 3D phone in your hand,
 * moved to the middle of the view. The screen only frees the cursor and routes input:
 *  - mouse position -> ray onto the 3D phone's screen -> tap / hover / scroll on the phone OS
 *  - typing goes to the phone's text field; K (when not typing) -> back to holding it; Esc -> put away
 *  - WASD etc. still move you; right-drag in the camera aims your view
 */
public class PhoneScreen extends Screen {
	private double lookX = Double.NaN, lookY;

	public PhoneScreen() {
		super(Component.literal("Mars Phone"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		double[] p = pick(mouseX, mouseY);
		PhoneController.OS.hover(p == null ? -1 : p[0], p == null ? -1 : p[1]);
		// right-drag to aim (camera), like moving the phone around
		Minecraft mc = Minecraft.getInstance();
		if (mc.mouseHandler.isRightPressed() && mc.player != null) {
			if (!Double.isNaN(lookX)) {
				double sens = 0.6 + mc.options.sensitivity().get() * 2.4;
				mc.player.turn((mouseX - lookX) * sens * 6, (mouseY - lookY) * sens * 6);
			}
			lookX = mouseX;
			lookY = mouseY;
		} else {
			lookX = Double.NaN;
		}
	}

	private double[] pick(double guiX, double guiY) {
		if (width <= 0 || height <= 0) return null;
		return PhoneRenderer.pick(guiX / width * 2 - 1, 1 - guiY / height * 2);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double[] p = pick(event.x(), event.y());
		if (p != null) {
			PhoneController.OS.click(p[0], p[1], event.button());
		} else {
			PhoneController.OS.unfocus();
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		PhoneController.OS.scroll(scrollY);
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		PhoneOS os = PhoneController.OS;
		if (os.typing() && event.isAllowedChatCharacter()) {
			os.type(event.codepointAsString());
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		PhoneOS os = PhoneController.OS;
		if (key == InputConstants.KEY_ESCAPE) {
			PhoneController.putAway();
			return true;
		}
		if (os.typing()) {
			releaseMovement();
			boolean ctrl = (event.modifiers() & 2) != 0 || (event.modifiers() & 8) != 0;
			if (key == InputConstants.KEY_BACKSPACE) os.backspace(ctrl);
			else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) os.submit();
			else if (ctrl && key == InputConstants.KEY_V) os.type(Minecraft.getInstance().keyboardHandler.getClipboard().replace('\n', ' '));
			return true;
		}
		if (key == KeyMappingHelper.getBoundKeyOf(MarsPhoneClient.toggleKey).getValue()) {
			PhoneController.toHeld();
			return true;
		}
		if (os.keyPressed(key)) return true;
		if (key == InputConstants.KEY_BACKSPACE) {
			os.back();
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
		PhoneController.OS.hover(-1, -1);
		PhoneController.OS.unfocus();
		PhoneController.onFocusScreenRemoved();
		super.removed();
	}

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
