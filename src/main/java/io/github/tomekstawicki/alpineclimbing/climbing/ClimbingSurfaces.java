package io.github.tomekstawicki.alpineclimbing.climbing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import io.github.tomekstawicki.alpineclimbing.registry.ModTags;

/**
 * Surface recognition. Block types come from block tags (data/alpineclimbing/tags/block), so data packs
 * and other mods can add their own blocks. Holds are derived from the block position and face only,
 * which gives the same answer on the client and the server and never changes over time.
 */
public final class ClimbingSurfaces {
	// Percent chances for each face: easy, then hard; the rest has no hold.
	private static final int ROCK_EASY = 70;
	private static final int ROCK_HARD = 22;
	private static final int HARD_ROCK_EASY = 30;
	private static final int HARD_ROCK_HARD = 55;

	public static final HoldProvider NATURAL_HOLDS = ClimbingSurfaces::naturalHold;

	private ClimbingSurfaces() {
	}

	public static SurfaceType classify(BlockGetter level, BlockPos pos, Direction face) {
		if (face.getAxis() == Direction.Axis.Y) {
			return SurfaceType.NONE;
		}

		BlockState state = level.getBlockState(pos);

		// Only full faces: stairs, slabs, fences and the like are never climbing walls.
		if (!state.isFaceSturdy(level, pos, face)) {
			return SurfaceType.NONE;
		}

		if (state.is(ModTags.SMOOTH)) {
			return SurfaceType.SMOOTH;
		}

		if (state.is(ModTags.CLIMBABLE_ICE)) {
			return SurfaceType.ICE;
		}

		if (state.is(ModTags.CLIMBABLE_HARD_ROCK)) {
			return SurfaceType.HARD_ROCK;
		}

		return state.is(ModTags.CLIMBABLE_ROCK) ? SurfaceType.ROCK : SurfaceType.NONE;
	}

	private static HoldQuality naturalHold(BlockPos pos, Direction face, SurfaceType type) {
		if (!type.isRock()) {
			return HoldQuality.NONE;
		}

		// SplitMix64 finalizer: neighbouring faces get unrelated values.
		long hash = pos.asLong() * 31L + face.get3DDataValue();
		hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
		hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
		hash ^= hash >>> 31;
		int roll = (int) Math.floorMod(hash, 100L);

		int easy = type == SurfaceType.ROCK ? ROCK_EASY : HARD_ROCK_EASY;
		int hard = type == SurfaceType.ROCK ? ROCK_HARD : HARD_ROCK_HARD;

		if (roll < easy) {
			return HoldQuality.EASY;
		}

		return roll < easy + hard ? HoldQuality.HARD : HoldQuality.NONE;
	}
}
