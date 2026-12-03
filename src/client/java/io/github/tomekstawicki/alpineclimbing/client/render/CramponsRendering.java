package io.github.tomekstawicki.alpineclimbing.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/** Shows worn crampons on player models: a boot-shaped layer slightly larger than armour boots. */
public final class CramponsRendering {
	/** Set on the render state of every player: whether crampons are worn. */
	public static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "alpineclimbing crampons");

	private static final ArmorModelSet<ModelLayerLocation> LAYERS =
			new ArmorModelSet<>("head", "chest", "legs", "feet")
					.map(name -> new ModelLayerLocation(AlpineClimbing.id("crampons"), name));

	private CramponsRendering() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		ModelLayerRegistry.registerArmorModelLayers(LAYERS, () -> HumanoidModel
				.createArmorMeshSet(new CubeDeformation(0.5f), new CubeDeformation(1.15f))
				.map(mesh -> LayerDefinition.create(mesh, 64, 32)));

		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer avatar) {
				helper.register(new CramponsLayer(avatar, new HumanoidModel<>(context.bakeLayer(LAYERS.feet()))));
			}
		});
	}
}
