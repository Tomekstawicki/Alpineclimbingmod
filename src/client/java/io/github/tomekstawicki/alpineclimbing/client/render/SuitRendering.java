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

/** Shows the warm suit on body, arms and legs, thin enough for armour to cover it. */
public final class SuitRendering {
	public static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "alpineclimbing suit");

	private static final ArmorModelSet<ModelLayerLocation> LAYERS =
			new ArmorModelSet<>("head", "chest", "legs", "feet")
					.map(name -> new ModelLayerLocation(AlpineClimbing.id("suit"), name));

	private SuitRendering() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		ModelLayerRegistry.registerArmorModelLayers(LAYERS, () -> HumanoidModel
				.createArmorMeshSet(new CubeDeformation(0.3f), new CubeDeformation(0.35f))
				.map(mesh -> LayerDefinition.create(mesh, 64, 32)));

		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer avatar) {
				helper.register(new WornLayer(avatar, new HumanoidModel<>(context.bakeLayer(LAYERS.chest())), WORN,
						AlpineClimbing.id("textures/entity/suit.png")));
				helper.register(new WornLayer(avatar, new HumanoidModel<>(context.bakeLayer(LAYERS.feet())), WORN,
						AlpineClimbing.id("textures/entity/suit.png")));
			}
		});
	}
}
