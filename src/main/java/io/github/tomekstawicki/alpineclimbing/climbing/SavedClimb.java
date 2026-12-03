package io.github.tomekstawicki.alpineclimbing.climbing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Saved with the player so that logging out on a wall does not end in a fall. */
public record SavedClimb(BlockPos anchor, Direction face) {
	public static final Codec<SavedClimb> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.fieldOf("anchor").forGetter(SavedClimb::anchor),
			Direction.CODEC.fieldOf("face").forGetter(SavedClimb::face)
	).apply(instance, SavedClimb::new));
}
