package io.github.tomekstawicki.alpineclimbing.climbing;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaRules;

/**
 * The rules of climbing, without any state. The server uses them to decide; the client uses the same
 * code only to draw hints.
 */
public final class ClimbRules {
	/** How far the player may be from the hanging position when grabbing a wall. */
	private static final double MAX_START_HORIZONTAL = 1.6;
	private static final double MAX_START_VERTICAL = 1.25;
	/**
	 * Grabbing a wall resets the fall distance, so it is only possible before a real fall begins
	 * (a jump is about 1.25 blocks). Otherwise the axes would cancel vanilla fall damage.
	 */
	private static final double MAX_START_FALL = 1.5;

	/** Highest a player can be above a ledge (a jump) and still lower themselves over it. */
	private static final double MAX_ABOVE_LEDGE = 1.25;

	/** Thickest snow cap (in full blocks) that can be pulled over. Thicker snow is a wall, not a cap. */
	private static final int MAX_SNOW_CAP = 2;

	public enum MoveType {
		/** One block to the next hold. */
		STEP,
		/** Pull up onto the ledge on top of the wall; climbing ends. */
		TOP_OUT,
		/** Step down onto the ground; climbing ends. */
		DISMOUNT,
		BLOCKED
	}

	/**
	 * @param refusal why the move is impossible, or null
	 * @param anchor  anchor after the move
	 * @param path    positions of the feet, starting with the current one
	 * @param hold    quality of the target hold
	 */
	public record Move(MoveType type, Refusal refusal, BlockPos anchor, List<Vec3> path, HoldQuality hold) {
		static Move blocked(Refusal refusal) {
			return new Move(MoveType.BLOCKED, refusal, null, List.of(), HoldQuality.NONE);
		}
	}

	private ClimbRules() {
	}

	public static boolean hasTwoAxes(Player player) {
		return player.getItemInHand(InteractionHand.MAIN_HAND).is(holder -> holder.value() == ModItems.iceAxe())
				&& player.getItemInHand(InteractionHand.OFF_HAND).is(holder -> holder.value() == ModItems.iceAxe());
	}

	public static boolean canBeClimbing(Player player) {
		return player.isAlive() && !player.isSpectator() && !player.getAbilities().flying
				&& !player.isPassenger() && !player.isInWater() && !player.isFallFlying() && !player.isSleeping();
	}

	/** Returns why the wall face cannot be held, or null when it can. */
	public static Refusal surfaceRefusal(Level level, BlockPos pos, Direction face, HoldProvider holds,
			boolean crampons) {
		SurfaceType type = ClimbingSurfaces.classify(level, pos, face);

		return switch (type) {
			case NONE -> Refusal.NOT_CLIMBABLE;
			case SMOOTH -> Refusal.SMOOTH;
			case ICE, HARD_ICE -> !crampons ? Refusal.NEEDS_CRAMPONS
					: holds.holdAt(pos, face, type) == HoldQuality.NONE ? Refusal.NO_HOLD : null;
			case ROCK, HARD_ROCK -> holds.holdAt(pos, face, type) == HoldQuality.NONE ? Refusal.NO_HOLD : null;
		};
	}

	/** True when the player is higher than the top of the block, so can only reach its side over the edge. */
	public static boolean isAbove(Player player, BlockPos ledge) {
		return player.getY() >= ledge.getY() + 1 - 0.01;
	}

	/** The block to hold when the given top face is used: snow lies on top of the real ledge. */
	public static BlockPos ledgeAt(Level level, BlockPos clicked) {
		BlockPos pos = clicked;

		// A thin layer may lie on top of the thickest cap.
		for (int i = 0; i <= MAX_SNOW_CAP; i++) {
			BlockState state = level.getBlockState(pos);

			if (!state.is(Blocks.SNOW) && !state.is(Blocks.SNOW_BLOCK)) {
				break;
			}

			pos = pos.below();
		}

		return pos;
	}

	/** The highest full snow block of the cap resting on a ledge, or the ledge itself. */
	private static BlockPos capTop(Level level, BlockPos ledge) {
		BlockPos top = ledge;

		for (int i = 0; i < MAX_SNOW_CAP && isSolidSnow(level.getBlockState(top.above())); i++) {
			top = top.above();
		}

		return top;
	}

	private static boolean isSolidSnow(BlockState state) {
		return state.is(Blocks.SNOW_BLOCK)
				|| state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == SnowLayerBlock.MAX_HEIGHT;
	}

	/**
	 * The side of a ledge with a drop (two blocks of open space) nearest to the clicked point, or null
	 * when there is no such side to climb down.
	 */
	public static Direction findEdge(Level level, BlockPos ledge, Vec3 clicked) {
		Direction best = null;
		double bestScore = Double.NEGATIVE_INFINITY;

		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos outside = ledge.relative(side);

			if (!isOpen(level, outside) || !isOpen(level, outside.below())
					|| ClimbingSurfaces.classify(level, ledge, side) == SurfaceType.NONE) {
				continue;
			}

			double score = (clicked.x - ledge.getX() - 0.5) * side.getStepX()
					+ (clicked.z - ledge.getZ() - 0.5) * side.getStepZ();

			if (score > bestScore) {
				best = side;
				bestScore = score;
			}
		}

		return best;
	}

	private static boolean isOpen(Level level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Checks grabbing a wall. On success the returned move leads from the player to the hold. */
	public static Move planStart(Level level, Player player, BlockPos anchor, Direction face, HoldProvider holds) {
		if (!canBeClimbing(player)) {
			return Move.blocked(Refusal.BAD_STATE);
		}

		if (player.fallDistance > MAX_START_FALL) {
			return Move.blocked(Refusal.FALLING);
		}

		if (!hasTwoAxes(player)) {
			return Move.blocked(Refusal.NEEDS_TWO_AXES);
		}

		if (face.getAxis() == Direction.Axis.Y) {
			return Move.blocked(Refusal.NOT_CLIMBABLE);
		}

		if (!player.isCreative() && StaminaManager.get(player) < StaminaRules.MIN_TO_GRAB) {
			return Move.blocked(Refusal.TOO_TIRED);
		}

		Refusal refusal = surfaceRefusal(level, anchor, face, holds, GearManager.hasCrampons(player));

		if (refusal != null) {
			return Move.blocked(refusal);
		}

		Vec3 from = player.position();
		Vec3 to = ClimbGeometry.hangingPosition(anchor, face);
		SurfaceType type = ClimbingSurfaces.classify(level, anchor, face);

		if (isAbove(player, anchor)) {
			return planOverEdge(level, player, anchor, from, to, holds.holdAt(anchor, face, type));
		}

		double horizontal = Math.hypot(to.x - from.x, to.z - from.z);

		if (horizontal > MAX_START_HORIZONTAL || Math.abs(to.y - from.y) > MAX_START_VERTICAL) {
			return Move.blocked(Refusal.TOO_FAR);
		}

		// Go up or down first, then towards the wall, so that corners are not cut.
		Vec3 corner = new Vec3(from.x, to.y, from.z);

		if (!isPathFree(level, player, List.of(from, corner, to))) {
			// Aiming too low would put the feet into the ground: say how to do it right.
			return Move.blocked(to.y < from.y ? Refusal.TOO_FAR : Refusal.NO_SPACE);
		}

		return new Move(MoveType.STEP, null, anchor, List.of(from, corner, to), holds.holdAt(anchor, face, type));
	}

	/** Lowering oneself from the top of a wall to hang below its edge: pulling over the top, backwards. */
	private static Move planOverEdge(Level level, Player player, BlockPos anchor, Vec3 from, Vec3 to,
			HoldQuality hold) {
		double centreX = anchor.getX() + 0.5;
		double centreZ = anchor.getZ() + 0.5;
		double top = capTop(level, anchor).getY() + 1;

		if (from.y - top > MAX_ABOVE_LEDGE || Math.hypot(centreX - from.x, centreZ - from.z) > MAX_START_HORIZONTAL) {
			return Move.blocked(Refusal.EDGE_TOO_FAR);
		}

		// Snow or a slab may cover the ledge, so look up to one block higher for room.
		for (int sixteenth = 0; sixteenth <= 16; sixteenth++) {
			double y = Math.max(from.y, top) + sixteenth / 16.0;
			List<Vec3> path = List.of(from, new Vec3(from.x, y, from.z), new Vec3(centreX, y, centreZ),
					new Vec3(to.x, y, to.z), to);

			if (isPathFree(level, player, path)) {
				return new Move(MoveType.STEP, null, anchor, path, hold);
			}
		}

		return Move.blocked(Refusal.NO_SPACE);
	}

	public static Move planMove(Level level, Player player, BlockPos anchor, Direction face,
			ClimbDirection direction, HoldProvider holds) {
		Vec3 from = ClimbGeometry.hangingPosition(anchor, face);
		Direction right = face.getOpposite().getClockWise();

		BlockPos next = switch (direction) {
			case UP -> anchor.above();
			case DOWN -> anchor.below();
			case RIGHT -> anchor.relative(right);
			case LEFT -> anchor.relative(right.getOpposite());
			case NONE -> anchor;
		};

		if (direction == ClimbDirection.NONE) {
			return Move.blocked(null);
		}

		if (direction == ClimbDirection.DOWN) {
			Vec3 ground = groundWithin(level, player, from, 1.0);

			if (ground != null) {
				return new Move(MoveType.DISMOUNT, null, anchor, List.of(from, ground), HoldQuality.EASY);
			}
		}

		Refusal refusal = surfaceRefusal(level, next, face, holds, GearManager.hasCrampons(player));
		Vec3 to = ClimbGeometry.hangingPosition(next, face);

		if (refusal == null) {
			if (!isPathFree(level, player, List.of(from, to))) {
				return Move.blocked(Refusal.NO_SPACE);
			}

			SurfaceType type = ClimbingSurfaces.classify(level, next, face);
			return new Move(MoveType.STEP, null, next, List.of(from, to), holds.holdAt(next, face, type));
		}

		// Over the top: either nothing solid above the hands, or a snow cap with open space above it.
		BlockPos cap = capTop(level, anchor);
		boolean snowCap = !cap.equals(anchor)
				&& !level.getBlockState(cap.above()).isFaceSturdy(level, cap.above(), face);

		if (direction == ClimbDirection.UP
				&& (snowCap || !level.getBlockState(next).isFaceSturdy(level, next, face))) {
			Move topOut = planTopOut(level, player, anchor, snowCap ? cap : anchor, from);

			if (topOut != null) {
				return topOut;
			}

			return Move.blocked(Refusal.NO_SPACE);
		}

		return Move.blocked(refusal);
	}

	/** Climbing over the edge onto the top of the ledge block, or null when there is no room. */
	private static Move planTopOut(Level level, Player player, BlockPos anchor, BlockPos ledgeBlock, Vec3 from) {
		if (!level.getBlockState(ledgeBlock).isFaceSturdy(level, ledgeBlock, Direction.UP)) {
			return null;
		}

		double centreX = anchor.getX() + 0.5;
		double centreZ = anchor.getZ() + 0.5;

		// Eight snow layers are a little lower than a full block.
		VoxelShape shape = level.getBlockState(ledgeBlock).getCollisionShape(level, ledgeBlock);
		double surface = ledgeBlock.getY() + (shape.isEmpty() ? 1.0 : shape.max(Direction.Axis.Y));

		// The ledge may be covered by snow layers or a slab, so look up to one block higher for room.
		for (int sixteenth = 0; sixteenth <= 16; sixteenth++) {
			double y = surface + sixteenth / 16.0;
			Vec3 edge = new Vec3(from.x, y, from.z);
			Vec3 ledge = new Vec3(centreX, y, centreZ);
			List<Vec3> path = List.of(from, edge, ledge);

			if (isPathFree(level, player, path)) {
				return new Move(MoveType.TOP_OUT, null, anchor, path, HoldQuality.EASY);
			}
		}

		return null;
	}

	/** Position standing on the ground at most {@code depth} below the feet, or null. */
	private static Vec3 groundWithin(Level level, Player player, Vec3 feet, double depth) {
		for (int sixteenth = 1; sixteenth <= (int) (depth * 16); sixteenth++) {
			if (!level.noCollision(player, ClimbGeometry.box(feet.add(0, -sixteenth / 16.0, 0)))) {
				return feet.add(0, -(sixteenth - 1) / 16.0, 0);
			}
		}

		return null;
	}

	/** True when the hitbox can follow the path without touching anything. Segments are axis-aligned or short. */
	public static boolean isPathFree(Level level, Player player, List<Vec3> path) {
		for (int i = 1; i < path.size(); i++) {
			AABB swept = ClimbGeometry.box(path.get(i - 1)).minmax(ClimbGeometry.box(path.get(i)));

			if (!level.noCollision(player, swept.deflate(1.0e-5))) {
				return false;
			}
		}

		return true;
	}
}
