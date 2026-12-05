package io.github.tomekstawicki.alpineclimbing.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;

import io.github.tomekstawicki.alpineclimbing.client.render.CramponsRendering;
import io.github.tomekstawicki.alpineclimbing.client.render.OxygenRendering;
import io.github.tomekstawicki.alpineclimbing.client.render.SuitRendering;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;

/** Render states carry no entity, so what is worn has to be copied into them. */
@Mixin(AvatarRenderer.class)
public class AvatarRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("TAIL"))
	private void alpineclimbing$extractGear(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
		state.setData(CramponsRendering.WORN, avatar instanceof Player player && GearManager.hasCrampons(player));
		state.setData(SuitRendering.WORN,
				avatar instanceof Player player && !GearManager.worn(player, GearSlot.SUIT).isEmpty());
		state.setData(OxygenRendering.MASK,
				avatar instanceof Player player && !GearManager.worn(player, GearSlot.MASK).isEmpty());
		state.setData(OxygenRendering.TANK,
				avatar instanceof Player player && !GearManager.worn(player, GearSlot.TANK).isEmpty());
	}
}
