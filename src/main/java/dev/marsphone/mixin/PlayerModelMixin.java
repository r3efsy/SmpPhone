package dev.marsphone.mixin;

import dev.marsphone.render.HeldPhone;
import dev.marsphone.render.Selfie;
import dev.marsphone.render.SelfieCam;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Selfies (Camera app front camera, FaceTime front camera): your own player model holds the phone up
 * toward the camera, arm stretched out a little to the side, like a real selfie.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void marsphone$selfieArm(AvatarRenderState state, CallbackInfo ci) {
		if (!SelfieCam.capturing() && !Selfie.active()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || state.id != mc.player.getId() || !HeldPhone.showing()) return;
		HumanoidArm arm = mc.player.getMainArm().getOpposite();
		PlayerModel model = (PlayerModel) (Object) this;
		ModelPart a = model.getArm(arm);
		float outward = arm == HumanoidArm.LEFT ? -0.32f : 0.32f; // a bit out to the side, so your face stays in the shot
		a.xRot = -1.62f + model.head.xRot * 0.6f;                  // raised forward, up toward the lens
		a.yRot = outward + model.head.yRot;                        // follows where you're facing
		a.zRot = 0;
	}
}
