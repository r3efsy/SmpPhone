package dev.marsphone.mixin;

import dev.marsphone.render.Selfie;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Front (selfie) camera: the F5 front view comes in close, so your face fills the shot like a real selfie. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Inject(method = "getMaxZoom", at = @At("RETURN"), cancellable = true)
	private void marsphone$selfieDistance(float max, CallbackInfoReturnable<Float> cir) {
		if (dev.marsphone.render.SelfieCam.capturing()) cir.setReturnValue(Math.min(cir.getReturnValue(), dev.marsphone.render.SelfieCam.DISTANCE));
		else if (Selfie.active()) cir.setReturnValue(Math.min(cir.getReturnValue(), Selfie.DISTANCE));
	}
}
