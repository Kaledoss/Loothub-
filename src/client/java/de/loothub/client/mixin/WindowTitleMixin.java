package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;

import de.loothub.client.Lootlauncher;

/** Vom Lootlauncher gestartet: „· Lootlauncher“ im Fenstertitel. Fehlt die Stelle (andere Version), passiert nichts. */
@Mixin(Minecraft.class)
public abstract class WindowTitleMixin {
	@Inject(method = "createTitle", at = @At("RETURN"), cancellable = true, require = 0)
	private void loothub$lootlauncherTitle(CallbackInfoReturnable<String> cir) {
		if (Lootlauncher.ACTIVE && cir.getReturnValue() != null) {
			cir.setReturnValue(cir.getReturnValue() + " · Lootlauncher");
		}
	}
}
