package io.github.tomekstawicki.alpineclimbing.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

public final class ModTags {
	public static final TagKey<Block> CLIMBABLE_ROCK = block("climbable_rock");
	public static final TagKey<Block> CLIMBABLE_HARD_ROCK = block("climbable_hard_rock");
	public static final TagKey<Block> CLIMBABLE_ICE = block("climbable_ice");
	public static final TagKey<Block> CLIMBABLE_HARD_ICE = block("climbable_hard_ice");
	public static final TagKey<Block> SMOOTH = block("smooth");

	private ModTags() {
	}

	private static TagKey<Block> block(String name) {
		return TagKey.create(Registries.BLOCK, AlpineClimbing.id(name));
	}
}
