package dev.marsphone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.marsphone.render.HeldPhone;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * First person: ItemInHandRenderer.tick() reads the player's off-hand item every tick and animates the
 * hand down/up when it changes. We swap in the phone there, so taking the phone out, putting it away,
 * and raising a shield over it all use vanilla's equip animation.
 *
 * Two targets because the call can be compiled against LocalPlayer or LivingEntity; whichever matches applies.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@ModifyExpressionValue(method = "tick", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack marsphone$phoneInOffhand(ItemStack real) {
		return HeldPhone.firstPersonOffhand(real);
	}

	@ModifyExpressionValue(method = "tick", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack marsphone$phoneInOffhandLiving(ItemStack real) {
		return HeldPhone.firstPersonOffhand(real);
	}
}
