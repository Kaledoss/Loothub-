package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Abbau-Partikel ausblenden (wie das Ressourcenpaket „No Block Break Particles“, aber ohne Konflikte mit anderen
 * Paketen): keine Splitter beim Zerbrechen und beim Draufschlagen. Die Risse im Block bleiben.
 */
@Mixin(ClientLevel.class)
public class BreakParticlesMixin {
	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void loothub$noDestroy(BlockPos pos, BlockState state, CallbackInfo ci) {
		if (WidgetConfig.get().noBreakParticles) {
			ci.cancel();
		}
	}

	@Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
	private void loothub$noHit(BlockPos pos, Direction side, CallbackInfo ci) {
		if (WidgetConfig.get().noBreakParticles) {
			ci.cancel();
		}
	}
}
