package dev.marsphone.core;

/**
 * Where the phone is right now.
 * CLOSED: put away. FOCUS: big, centered, cursor out (a Screen is open).
 * HELD: in your off hand, you walk and look around normally. CORNER: compact view in the top-left of the HUD.
 * In HELD and CORNER the 3D phone is in your hand too.
 */
public enum PhoneView {
	CLOSED, FOCUS, HELD, CORNER;

	public boolean inHand() {
		return this != CLOSED;
	}
}
