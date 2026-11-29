package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.mojang.blaze3d.platform.Window;

import de.loothub.client.Lootlauncher;

/**
 * Vom Lootlauncher gestartet: „· Lootlauncher“ im Fenstertitel – direkt beim Setzen des Titels, damit es unabhängig
 * davon klappt, wie Minecraft den Titel zusammenbaut. Fehlt die Stelle (andere Version), passiert nichts.
 */
@Mixin(Window.class)
public abstract class WindowSetTitleMixin {
	@ModifyVariable(method = "setTitle", at = @At("HEAD"), argsOnly = true, require = 0)
	private String loothub$lootlauncherTitle(String title) {
		return Lootlauncher.title(title);
	}
}
