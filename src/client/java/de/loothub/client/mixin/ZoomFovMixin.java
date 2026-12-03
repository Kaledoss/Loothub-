package de.loothub.client.mixin;

import net.minecraft.client.renderer.GameRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import de.loothub.client.quick.Zoom;

/** Zoom-Taste: Sichtfeld verengen. */
@Mixin(GameRenderer.class)
public abstract class ZoomFovMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void loothub$zoom(CallbackInfoReturnable<Float> cir) {
		float fov = cir.getReturnValueF();
		float z = Zoom.fov(fov);
		if (z != fov) {
			cir.setReturnValue(z);
		}
	}
}
