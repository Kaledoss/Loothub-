package de.loothub.client.mixin;

import java.util.List;
import java.util.Map;

import net.minecraft.client.model.geom.ModelPart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Würfel und Unterteile eines Modellteils lesen (für Mützen auf Haustier-Köpfen). */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> loothub$cubes();

	@Accessor("children")
	Map<String, ModelPart> loothub$children();
}
