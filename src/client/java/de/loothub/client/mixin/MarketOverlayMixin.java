package de.loothub.client.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import de.loothub.client.quick.MarketOverlay;

/** Markt-Overlay: statt Kisten-Textur und Überschriften das Loothub-Fenster mit Beschriftungen zeichnen. */
@Mixin(AbstractContainerScreen.class)
public abstract class MarketOverlayMixin {
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void loothub$searchDrop(net.minecraft.world.inventory.Slot slot, int slotId, int button,
			net.minecraft.world.inventory.ClickType type, CallbackInfo ci) {
		if (MarketOverlay.redirect((AbstractContainerScreen<?>) (Object) this, slot, slotId, button, type)) {
			ci.cancel();
		}
	}

	@Inject(method = "renderLabels", at = @At("HEAD"), cancellable = true)
	private void loothub$labels(GuiGraphics g, int mouseX, int mouseY, CallbackInfo ci) {
		if (MarketOverlay.drawLabels((AbstractContainerScreen<?>) (Object) this, g, mouseX, mouseY)) {
			ci.cancel();
		}
	}
}
