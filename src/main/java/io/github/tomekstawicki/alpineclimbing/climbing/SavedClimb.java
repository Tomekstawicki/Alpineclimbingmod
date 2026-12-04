package io.github.tomekstawicki.alpineclimbing.climbing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Saved with the player so that logging out on a wall or a rope does not end in a fall. */
public record SavedClimb(BlockPos anchor, Direction face, boolean onRope) {
	public static final Codec<SavedClimb> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.fieldOf("anchor").forGetter(SavedClimb::anchor),
			Direction.CODEC.fieldOf("face").forGetter(SavedClimb::face),
			Codec.BOOL.optionalFieldOf("on_rope", false).forGetter(SavedClimb::onRope)
	).apply(instance, SavedClimb::new));
}
