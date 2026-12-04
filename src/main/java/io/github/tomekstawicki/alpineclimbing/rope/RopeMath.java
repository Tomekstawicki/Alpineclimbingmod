package io.github.tomekstawicki.alpineclimbing.rope;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbRules;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;

/** Rope geometry and what a fall does to it. No state. */
public final class RopeMath {
	/** The rope is tied to the harness, this high above the feet. */
	public static final double HARNESS = 1.0;
	/** Slack and stretch: even a climber hanging right under the piton drops this far. */
	private static final double STRETCH = 1.0;

	/**
	 * @param caught   false when something is hit before the rope comes tight
	 * @param distance height lost
	 * @param endY     height of the feet when caught
	 */
	public record Catch(boolean caught, double distance, double endY) {
	}

	private RopeMath() {
	}

	/** Where the rope runs through a piton. */
	public static Vec3 point(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		Vec3 centre = Vec3.atCenterOf(pos);

		if (!(state.getBlock() instanceof PitonBlock)) {
			return centre;
		}

		Direction facing = state.getValue(PitonBlock.FACING);
		return centre.add(facing.getStepX() * -0.2, facing.getStepY() * -0.2, facing.getStepZ() * -0.2);
	}

	/** Rope in use: from the first piton through all others to the harness. */
	public static double used(Level level, List<BlockPos> points, Vec3 feet) {
		double length = 0;

		for (int i = 1; i < points.size(); i++) {
			length += point(level, points.get(i - 1)).distanceTo(point(level, points.get(i)));
		}

		return length + point(level, points.getLast()).distanceTo(feet.add(0, HARNESS, 0));
	}

	/**
	 * A fall straight down the column of {@code from}, protected by a piton: twice the height climbed
	 * above it plus the stretch of the rope. Ends on a whole block height, as hanging positions do.
	 */
	public static Catch planCatch(Level level, Player player, Vec3 from, BlockPos protection) {
		double above = Math.max(0.0, from.y + HARNESS - point(level, protection).y);
		double target = Math.floor(from.y - (2.0 * above + STRETCH) + 0.5);
		double y = from.y;

		for (double next = Math.ceil(from.y) - 1; next >= target; next--) {
			if (!ClimbRules.isPathFree(level, player, List.of(new Vec3(from.x, y, from.z), new Vec3(from.x, next, from.z)))) {
				return new Catch(false, from.y - y, y);
			}

			y = next;
		}

		return new Catch(true, from.y - y, y);
	}

	/**
	 * Where the rope holds a player who stepped or jumped off at height {@code top}: as far down as a
	 * fall from there, or sooner when the whole length is out. NaN when the ground comes first.
	 */
	public static double footCatchHeight(Level level, Player player, List<BlockPos> points, Vec3 from, double top,
			double ropeLength) {
		double above = Math.max(0.0, top + HARNESS - point(level, points.getLast()).y);
		double target = Math.floor(Math.min(top - (2.0 * above + STRETCH) + 0.5, from.y - 0.5));
		double y = from.y;

		for (double next = Math.ceil(from.y) - 1; next >= target; next--) {
			double length = used(level, points, new Vec3(from.x, next, from.z));

			// Out of rope and still going away from the piton.
			if (y < from.y && length > ropeLength && length > used(level, points, new Vec3(from.x, y, from.z))) {
				break;
			}

			if (!ClimbRules.isPathFree(level, player, List.of(new Vec3(from.x, y, from.z), new Vec3(from.x, next, from.z)))) {
				return Double.NaN;
			}

			y = next;
		}

		return y;
	}

	/** Wear the catching piton takes. */
	public static int pitonWear(double distance) {
		return distance > 8 ? 2 : 1;
	}

	public static int ropeWear(double distance) {
		return 1 + (int) (distance / 4);
	}

	/** Damage from the jerk of the rope: a share of what falling freely past three blocks would do. */
	public static float damage(ModConfig config, double distance) {
		return (float) (Math.max(0.0, distance - 3.0) * config.ropeFallDamagePercent / 100.0);
	}
}
