package io.github.tomekstawicki.alpineclimbing.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

class CramponsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Identifier TEXTURE = AlpineClimbing.id("textures/entity/crampons.png");

	private final HumanoidModel<AvatarRenderState> model;

	CramponsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, HumanoidModel<AvatarRenderState> model) {
		super(parent);
		this.model = model;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float yRot, float xRot) {
		if (!Boolean.TRUE.equals(state.getData(CramponsRendering.WORN)) || state.isInvisible) {
			return;
		}

		ArmorRenderer.submitTransformCopyingModel(getParentModel(), state, model, state, false, collector.order(1),
				poseStack, RenderTypes.armorCutoutNoCull(TEXTURE), light, OverlayTexture.NO_OVERLAY, state.outlineColor);
	}
}
