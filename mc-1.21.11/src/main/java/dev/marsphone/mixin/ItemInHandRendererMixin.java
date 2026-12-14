package dev.marsphone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.marsphone.render.HeldPhone;
import dev.marsphone.render.PhoneRenderer;
import dev.marsphone.render.Selfie;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First person.
 *  - tick(): the off-hand item becomes the phone (vanilla's equip animation raises/lowers it; when you
 *    raise a shield the real item comes back, so the shield goes up exactly like vanilla).
 *  - submitArmWithItem(): for the phone, our PhoneRenderer draws the 3D phone with its live screen
 *    instead of the vanilla item. While the selfie camera forces the hand pass in F5 view, the main hand is skipped.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@ModifyExpressionValue(method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack marsphone$phoneInOffhand(ItemStack real) {
		return HeldPhone.firstPersonOffhand(real);
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void marsphone$drawPhone(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand,
									 float swing, ItemStack stack, float equipped, PoseStack pose, SubmitNodeCollector collector,
									 int light, CallbackInfo ci) {
		if (stack == HeldPhone.STACK) {
			PhoneRenderer.submit(player, equipped, pose, collector, light);
			ci.cancel();
		} else if (Selfie.forcingHands()) {
			ci.cancel();
		}
	}
}
