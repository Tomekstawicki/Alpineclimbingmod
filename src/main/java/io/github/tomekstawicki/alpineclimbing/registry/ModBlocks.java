package io.github.tomekstawicki.alpineclimbing.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.rope.PitonBlock;

public final class ModBlocks {
	private static Block piton;

	private ModBlocks() {
	}

	public static Block piton() {
		return piton;
	}

	public static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, AlpineClimbing.id("piton"));
		piton = Registry.register(BuiltInRegistries.BLOCK, key, new PitonBlock(BlockBehaviour.Properties.of()
				.noCollision()
				.strength(0.8f)
				.sound(SoundType.METAL)
				.setId(key)));
	}
}
