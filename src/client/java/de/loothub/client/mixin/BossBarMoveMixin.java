package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;

import de.loothub.client.quick.BossBarPos;

/** Bossleiste an die unter „HUD-Positionen“ gewählte Stelle versetzen. */
@Mixin(BossHealthOverlay.class)
public abstract class BossBarMoveMixin {
	@Unique
	private boolean loothub$moved;

	@Inject(method = "render", at = @At("HEAD"), require = 0)
	private void loothub$moveStart(GuiGraphics g, CallbackInfo ci) {
		int[] d = BossBarPos.offset(g.guiWidth(), g.guiHeight());
		loothub$moved = d[0] != 0 || d[1] != 0;
		if (loothub$moved) {
			g.pose().pushMatrix();
			g.pose().translate(d[0], d[1]);
		}
	}

	@Inject(method = "render", at = @At("RETURN"), require = 0)
	private void loothub$moveEnd(GuiGraphics g, CallbackInfo ci) {
		if (loothub$moved) {
			g.pose().popMatrix();
			loothub$moved = false;
		}
	}
}
