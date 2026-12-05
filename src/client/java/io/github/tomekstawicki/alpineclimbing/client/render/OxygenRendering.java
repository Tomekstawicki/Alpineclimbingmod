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

/** Shows the mask on the face and the tank on the back, over any armour. */
public final class OxygenRendering {
	public static final RenderStateDataKey<Boolean> MASK = RenderStateDataKey.create(() -> "alpineclimbing mask");
	public static final RenderStateDataKey<Boolean> TANK = RenderStateDataKey.create(() -> "alpineclimbing tank");

	private static final ArmorModelSet<ModelLayerLocation> LAYERS =
			new ArmorModelSet<>("head", "chest", "legs", "feet")
					.map(name -> new ModelLayerLocation(AlpineClimbing.id("oxygen"), name));

	private OxygenRendering() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		ModelLayerRegistry.registerArmorModelLayers(LAYERS, () -> HumanoidModel
				.createArmorMeshSet(new CubeDeformation(0.6f), new CubeDeformation(1.3f))
				.map(mesh -> LayerDefinition.create(mesh, 64, 32)));

		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer avatar) {
				helper.register(new WornLayer(avatar, new HumanoidModel<>(context.bakeLayer(LAYERS.head())), MASK,
						AlpineClimbing.id("textures/entity/oxygen.png")));
				helper.register(new WornLayer(avatar, new HumanoidModel<>(context.bakeLayer(LAYERS.chest())), TANK,
						AlpineClimbing.id("textures/entity/oxygen.png")));
			}
		});
	}
}
