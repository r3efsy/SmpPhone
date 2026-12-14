package dev.marsphone.render;

import dev.marsphone.core.PhoneController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;

import java.util.List;

/**
 * The phone you see in your hand. It's a purely visual, client-side ItemStack: a paper item whose
 * item_model component points at Mars Phone's own 3D model (assets/marsphone/items/phone.json).
 * The server never sees it, so it works on vanilla and Paper servers and never touches your inventory.
 *
 * The screen of the 3D model follows the open app: the model picks a screen texture from the
 * custom_model_data string, which we update here.
 *
 * It goes in the arm opposite your main arm (left if you're right-handed), which is exactly where the
 * game draws off-hand items, so the game's own equip animation raises and lowers it smoothly.
 * Shield priority: while you block with a shield (either hand) or use your off-hand item, the phone
 * yields and the real item is shown, so the shield goes up exactly like vanilla.
 */
public final class HeldPhone {
	public static final Identifier MODEL = Identifier.fromNamespaceAndPath("marsphone", "phone");

	/** One stable instance, mutated in place, so the hand renderer doesn't replay the equip animation on every app change. */
	private static final ItemStack STACK = create();
	private static String shownState = "";

	private HeldPhone() {}

	private static ItemStack create() {
		ItemStack s = new ItemStack(Items.PAPER);
		s.set(DataComponents.ITEM_MODEL, MODEL);
		return s;
	}

	/** True while a shield is raised or the off-hand item is being used (eating, bow in off hand...). */
	public static boolean yielding(LivingEntity e) {
		if (!e.isUsingItem()) return false;
		ItemStack use = e.getUseItem();
		if (use.is(Items.SHIELD) || use.has(DataComponents.BLOCKS_ATTACKS)) return true;
		return e.getUsedItemHand() == InteractionHand.OFF_HAND;
	}

	/** Whether the local player shows the phone in hand this frame. */
	public static boolean showing() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && PhoneController.view().inHand() && !yielding(mc.player);
	}

	/** The stack with its screen texture matching the current app. */
	public static ItemStack stack() {
		String state = PhoneController.OS.modelState();
		if (!state.equals(shownState)) {
			shownState = state;
			STACK.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(state), List.of()));
		}
		return STACK;
	}

	/** First person: what the hand renderer should treat as the off-hand item. */
	public static ItemStack firstPersonOffhand(ItemStack real) {
		return showing() ? stack() : real;
	}

	/** Third person (F5 and the inventory preview): the item in a given arm, or null to leave it alone. */
	public static ItemStack thirdPersonArm(LivingEntity entity, HumanoidArm arm) {
		Minecraft mc = Minecraft.getInstance();
		if (entity != mc.player || !showing()) return null;
		return arm == entity.getMainArm().getOpposite() ? stack() : null;
	}
}
