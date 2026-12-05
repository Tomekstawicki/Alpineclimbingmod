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
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

class WornLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private final Identifier texture;
	private final HumanoidModel<AvatarRenderState> model;
	private final RenderStateDataKey<Boolean> worn;

	WornLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, HumanoidModel<AvatarRenderState> model,
			RenderStateDataKey<Boolean> worn, Identifier texture) {
		super(parent);
		this.model = model;
		this.worn = worn;
		this.texture = texture;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float yRot, float xRot) {
		if (!Boolean.TRUE.equals(state.getData(worn)) || state.isInvisible) {
			return;
		}

		ArmorRenderer.submitTransformCopyingModel(getParentModel(), state, model, state, false, collector.order(1),
				poseStack, RenderTypes.armorCutoutNoCull(texture), light, OverlayTexture.NO_OVERLAY, state.outlineColor);
	}
}
