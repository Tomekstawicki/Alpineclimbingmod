package io.github.tomekstawicki.alpineclimbing.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.player.Player;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;

/**
 * Food regeneration asks whether the player is hurt. Without this it would heal faster than cold and
 * lack of air injure, and nobody would notice them. Potions and golden apples still work.
 */
@Mixin(Player.class)
public class NaturalHealingMixin {
	@Inject(method = "isHurt", at = @At("HEAD"), cancellable = true)
	private void alpineclimbing$noHealing(CallbackInfoReturnable<Boolean> cir) {
		if (AltitudeManager.stopsHealing((Player) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
