package dev.marsphone.mixin;

import dev.marsphone.render.HeldPhone;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Third person: the player renderer asks getItemHeldByArm() which item to draw in each arm.
 * For the local player only, the off arm reports the phone (unless a shield is up). Only applied on the client.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "getItemHeldByArm", at = @At("HEAD"), cancellable = true, require = 0)
	private void marsphone$phoneInArm(HumanoidArm arm, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack phone = HeldPhone.thirdPersonArm((LivingEntity) (Object) this, arm);
		if (phone != null) cir.setReturnValue(phone);
	}
}
