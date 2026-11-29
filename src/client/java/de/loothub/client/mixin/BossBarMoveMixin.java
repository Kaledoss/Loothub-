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

	/** Titel über der Leiste ausrichten: 0 = mittig (Standard), 1 = linksbündig, 2 = rechtsbündig. */
	@org.spongepowered.asm.mixin.injection.ModifyArgs(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"),
			require = 0)
	private void loothub$align(org.spongepowered.asm.mixin.injection.invoke.arg.Args args, GuiGraphics g) {
		int a = de.loothub.client.jobs.WidgetConfig.get().bossBarAlign;
		if (a != 1 && a != 2) {
			return;
		}
		net.minecraft.client.gui.Font f = args.get(0);
		net.minecraft.network.chat.Component c = args.get(1);
		int left = g.guiWidth() / 2 - 91;
		args.set(2, a == 1 ? left : left + 182 - f.width(c));
	}

	@Inject(method = "render", at = @At("RETURN"), require = 0)
	private void loothub$moveEnd(GuiGraphics g, CallbackInfo ci) {
		if (loothub$moved) {
			g.pose().popMatrix();
			loothub$moved = false;
		}
	}
}
