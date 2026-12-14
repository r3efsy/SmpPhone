package dev.marsphone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.marsphone.render.PhoneRenderer;
import dev.marsphone.render.Selfie;
import dev.marsphone.render.SelfieCam;
import net.minecraft.client.DeltaTracker;
import dev.marsphone.render.WorldFeed;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GameRenderer.renderItemInHand runs after the world is drawn and before the hand and HUD:
 *  - remember the hand camera (FOV, model-view) so clicks can be mapped onto the 3D phone screen
 *  - read the world-only frame back for the camera feed and full-resolution photos
 *  - keep the hand pass on in the selfie (F5 front) view so the phone stays in your hand
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	/** FaceTime front camera: draw the world once more from in front of your face first (see SelfieCam). */
	@Inject(method = "extract", at = @At("HEAD"))
	private void marsphone$selfiePass(DeltaTracker delta, boolean flag, CallbackInfo ci) {
		SelfieCam.beforeExtract((GameRenderer) (Object) this, delta, flag);
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"))
	private void marsphone$beforeHands(CameraRenderState camera, float partialTick, Matrix4fc modelView, CallbackInfo ci) {
		if (SelfieCam.capturing()) {
			SelfieCam.onHandPass(net.minecraft.client.Minecraft.getInstance());
			return;
		}
		PhoneRenderer.onHandPass(camera, modelView);
		WorldFeed.onHandPass();
	}

	@ModifyExpressionValue(method = "renderItemInHand",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
	private boolean marsphone$handsInSelfie(boolean firstPerson) {
		if (SelfieCam.capturing()) return false;
		return firstPerson || Selfie.forcingHands();
	}
}
