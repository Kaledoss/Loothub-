package de.loothub.client.mixin;

import net.minecraft.client.MouseHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import de.loothub.client.quick.Zoom;

/** Beim Zoomen ändert das Mausrad die Zoomstärke statt den Hotbar-Platz. */
@Mixin(MouseHandler.class)
public abstract class ZoomScrollMixin {
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void loothub$zoomScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (Zoom.scroll(yOffset)) {
			ci.cancel();
		}
	}
}
