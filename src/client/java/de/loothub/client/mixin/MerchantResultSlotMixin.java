package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/** Jeder Handel mit einem Dorfbewohner (von Hand oder per Knopf) landet in der Handels-Statistik. */
@Mixin(MerchantResultSlot.class)
public abstract class MerchantResultSlotMixin {
	@Shadow
	@Final
	private MerchantContainer slots;

	@Inject(method = "onTake", at = @At("HEAD"))
	private void loothub$trade(Player player, ItemStack stack, CallbackInfo ci) {
		if (player == null || !player.level().isClientSide()) {
			return;
		}
		MerchantOffer offer = slots.getActiveOffer();
		if (offer != null && !stack.isEmpty()) {
			de.loothub.client.quick.VillagerTrade.recordTrade(offer, stack);
		}
	}
}
