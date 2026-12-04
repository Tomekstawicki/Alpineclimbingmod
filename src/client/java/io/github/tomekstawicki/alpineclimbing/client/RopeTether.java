package io.github.tomekstawicki.alpineclimbing.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.rope.Belay;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.rope.RopeMath;

/** The end of the rope for a player on foot. The client owns player movement, so it happens here. */
public final class RopeTether {
	private static final double PULL = 0.05;
	/** The further past the end of the rope, the harder it pulls, so that walking cannot creep on. */
	private static final double PULL_PER_BLOCK = 0.3;
	private static final double MAX_PULL = 0.5;

	private RopeTether() {
	}

	public static void pull(LocalPlayer player) {
		Belay belay = BelayManager.get(player);

		if (belay == null || player.getAbilities().flying || player.isSpectator() || player.isPassenger()) {
			return;
		}

		double excess = RopeMath.used(player.level(), belay.points(), player.position()) - ModConfig.get().ropeLength;

		if (excess <= 0) {
			return;
		}

		Vec3 towards = RopeMath.point(player.level(), belay.protection()).subtract(player.position());
		Vec3 flat = new Vec3(towards.x, 0, towards.z);

		if (flat.length() < 0.5) {
			return;
		}

		Vec3 direction = flat.normalize();
		Vec3 speed = player.getDeltaMovement();
		// Take away the speed leading further off and add a gentle pull back.
		double away = Math.max(0.0, -(speed.x * direction.x + speed.z * direction.z));
		player.setDeltaMovement(speed.add(direction.scale(away + Math.min(MAX_PULL, PULL + excess * PULL_PER_BLOCK))));
	}
}
