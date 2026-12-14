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

/**
 * The phone in your hand is a client-only ItemStack (paper with Mars Phone's item_model): the server
 * never sees it and your inventory is untouched. In first person PhoneRenderer draws it (3D slab +
 * live screen); in third person (F5, inventory preview) the item model in assets/marsphone/items is used.
 *
 * Shield priority: while you block with a shield (either hand) or use your off-hand item, the real
 * item is shown instead, so it comes up with vanilla's animation, and the phone returns when you stop.
 */
public final class HeldPhone {
	public static final ItemStack STACK = create();

	private HeldPhone() {}

	private static ItemStack create() {
		ItemStack s = new ItemStack(Items.PAPER);
		s.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("marsphone", "phone"));
		return s;
	}

	public static boolean yielding(LivingEntity e) {
		if (!e.isUsingItem()) return false;
		ItemStack use = e.getUseItem();
		if (use.is(Items.SHIELD) || use.has(DataComponents.BLOCKS_ATTACKS)) return true;
		return e.getUsedItemHand() == InteractionHand.OFF_HAND;
	}

	public static boolean showing() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && PhoneController.view().inHand() && !yielding(mc.player);
	}

	public static ItemStack firstPersonOffhand(ItemStack real) {
		return showing() ? STACK : real;
	}

	public static ItemStack thirdPersonArm(LivingEntity entity, HumanoidArm arm) {
		Minecraft mc = Minecraft.getInstance();
		if (entity != mc.player || !showing()) return null;
		return arm == entity.getMainArm().getOpposite() ? STACK : null;
	}
}
