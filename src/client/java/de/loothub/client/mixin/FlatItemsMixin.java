package de.loothub.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Gedroppte Items liegen ruhig auf dem Boden statt zu schweben und sich zu drehen: flache Items (Werkzeuge, Erze,
 * Barren …) liegen flach, Blöcke stehen auf dem Boden – jedes mit eigener, fester Drehung.
 */
@Mixin(ItemEntityRenderer.class)
public class FlatItemsMixin {
	@Unique
	private ItemEntityRenderState loothub$state;

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
			at = @At("HEAD"), cancellable = true)
	private void loothub$remember(ItemEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		loothub$state = state;
		// frische Drops (z. B. aus abgebauten Blöcken) die ersten 2 Sekunden nicht zeichnen
		if (WidgetConfig.get().hideFreshDrops && state.ageInTicks < 40.0F) {
			ci.cancel();
		}
	}

	/** Ersetzt das Schweben (Höhe) und hebt die gleich folgende Drehung wieder auf. */
	@Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
	private void loothub$lie(PoseStack poseStack, float x, float y, float z) {
		ItemEntityRenderState st = loothub$state;
		if (st == null || !WidgetConfig.get().flatItems) {
			poseStack.translate(x, y, z);
			return;
		}
		AABB box = st.item.getModelBoundingBox();
		float depth = (float) box.getZsize();
		float spin = ItemEntity.getSpin(st.ageInTicks, st.bobOffset); // dreht Minecraft gleich danach
		if (depth > 0.0625F) {
			// Block: steht auf dem Boden
			poseStack.translate(0.0F, (float) -box.minY, 0.0F);
			poseStack.mulPose(Axis.YP.rotation(st.bobOffset));
		} else {
			// flaches Item: liegt auf dem Boden (bei mehreren übereinander gestapelt)
			float step = depth * 1.5F;
			float lift = (float) box.maxZ + step * Math.max(0, st.count - 1) / 2.0F + 0.01F;
			poseStack.translate(0.0F, lift, 0.0F);
			poseStack.mulPose(Axis.YP.rotation(st.bobOffset));
			poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
		}
		poseStack.mulPose(Axis.YP.rotation(-spin)); // hebt Minecrafts Drehung auf
	}
}
