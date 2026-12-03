package io.github.tomekstawicki.alpineclimbing.climbing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Decides how good the hold on a rock face is. Replaceable so that tests can use fixed holds. */
@FunctionalInterface
public interface HoldProvider {
	HoldQuality holdAt(BlockPos pos, Direction face, SurfaceType type);
}
