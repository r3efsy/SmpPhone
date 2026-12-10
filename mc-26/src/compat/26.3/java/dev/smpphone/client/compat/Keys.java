package dev.smpphone.client.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/** The only code that differs between versions: 26.3 uses InputConstants.Type.KEYBOARD for keyboard keys. */
public final class Keys {
	private Keys() {}

	public static KeyMapping phoneKey(String name, KeyMapping.Category category) {
		return new KeyMapping(name, InputConstants.Type.KEYBOARD, InputConstants.KEY_M, category);
	}
}
