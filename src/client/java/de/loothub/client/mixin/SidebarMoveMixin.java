package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.scores.Objective;

import de.loothub.client.quick.SidebarPos;

/** Seitenleiste (Scoreboard) an die unter „HUD-Positionen“ gewählte Stelle versetzen. */
@Mixin(Gui.class)
public abstract class SidebarMoveMixin {
	@Unique
	private boolean loothub$sidebarMoved;

	@Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), require = 0)
	private void loothub$sidebarStart(GuiGraphics g, Objective objective, CallbackInfo ci) {
		int[] d = SidebarPos.offset(g.guiWidth(), g.guiHeight());
		loothub$sidebarMoved = d[0] != 0 || d[1] != 0;
		if (loothub$sidebarMoved) {
			g.pose().pushMatrix();
			g.pose().translate(d[0], d[1]);
		}
	}

	@Inject(method = "displayScoreboardSidebar", at = @At("RETURN"), require = 0)
	private void loothub$sidebarEnd(GuiGraphics g, Objective objective, CallbackInfo ci) {
		if (loothub$sidebarMoved) {
			g.pose().popMatrix();
			loothub$sidebarMoved = false;
		}
	}
}
