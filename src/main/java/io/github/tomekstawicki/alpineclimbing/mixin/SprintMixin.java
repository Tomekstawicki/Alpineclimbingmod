package io.github.tomekstawicki.alpineclimbing.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;

/** A player out of breath cannot start to sprint, on either side of the connection. */
@Mixin(LivingEntity.class)
public class SprintMixin {
	@ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
	private boolean alpineclimbing$outOfBreath(boolean sprinting) {
		return sprinting && !((Object) this instanceof Player player && AltitudeManager.isWinded(player));
	}
}
