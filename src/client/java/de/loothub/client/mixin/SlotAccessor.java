package de.loothub.client.mixin;

import net.minecraft.world.inventory.Slot;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Position eines Slots verschieben (Markt-Overlay: größere Felder mit Beschriftung). */
@Mixin(Slot.class)
public interface SlotAccessor {
	@Mutable
	@Accessor("x")
	void loothub$setX(int x);

	@Mutable
	@Accessor("y")
	void loothub$setY(int y);
}
