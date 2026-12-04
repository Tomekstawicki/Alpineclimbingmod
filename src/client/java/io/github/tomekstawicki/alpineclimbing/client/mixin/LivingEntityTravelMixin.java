package io.github.tomekstawicki.alpineclimbing.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import io.github.tomekstawicki.alpineclimbing.client.ClientClimb;
import io.github.tomekstawicki.alpineclimbing.client.RopeTether;

/**
 * Needed because the client owns player movement: while climbing, gravity and walking must not run, and
 * the position has to be set before the movement packet is sent in the same tick.
 */
@Mixin(LivingEntity.class)
public class LivingEntityTravelMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void alpineclimbing$climb(Vec3 input, CallbackInfo ci) {
		if ((Object) this instanceof LocalPlayer player && ClientClimb.isActive()) {
			ClientClimb.move(player);
			ci.cancel();
		}
	}

	/** Walking to the end of the rope: it holds the player back, like a lead holds an animal. */
	@Inject(method = "travel", at = @At("RETURN"))
	private void alpineclimbing$holdOnRope(Vec3 input, CallbackInfo ci) {
		if ((Object) this instanceof LocalPlayer player && !ClientClimb.isActive()) {
			RopeTether.pull(player);
		}
	}
}
