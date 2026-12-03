package io.github.tomekstawicki.alpineclimbing.climbing;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where a climber is. The "anchor" is the wall block held with the hands; the feet are one block below it.
 */
public final class ClimbGeometry {
	public static final double HALF_WIDTH = 0.3;
	public static final double HEIGHT = 1.8;
	/**
	 * Distance between the hitbox and the wall. It must stay below 0.0625: the server only treats a player
	 * as floating (and kicks for flying) when no block is within that distance.
	 */
	public static final double WALL_GAP = 0.01;

	private ClimbGeometry() {
	}

	public static Vec3 hangingPosition(BlockPos anchor, Direction face) {
		double offset = 0.5 + HALF_WIDTH + WALL_GAP;
		return new Vec3(
				anchor.getX() + 0.5 + face.getStepX() * offset,
				anchor.getY() - 1.0,
				anchor.getZ() + 0.5 + face.getStepZ() * offset);
	}

	public static AABB box(Vec3 feet) {
		return new AABB(feet.x - HALF_WIDTH, feet.y, feet.z - HALF_WIDTH,
				feet.x + HALF_WIDTH, feet.y + HEIGHT, feet.z + HALF_WIDTH);
	}

	/** Point at the given fraction (0..1) of the length of a path made of straight segments. */
	public static Vec3 along(List<Vec3> path, double fraction) {
		if (fraction >= 1.0 || path.size() == 1) {
			return path.getLast();
		}

		double total = 0;

		for (int i = 1; i < path.size(); i++) {
			total += path.get(i).distanceTo(path.get(i - 1));
		}

		double remaining = Math.max(0.0, fraction) * total;

		for (int i = 1; i < path.size(); i++) {
			double length = path.get(i).distanceTo(path.get(i - 1));

			if (remaining <= length && length > 0) {
				return path.get(i - 1).lerp(path.get(i), remaining / length);
			}

			remaining -= length;
		}

		return path.getLast();
	}

	/** Yaw of a player looking at the wall. */
	public static float wallYaw(Direction face) {
		return face.getOpposite().toYRot();
	}
}
