package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.registry.ModBlocks;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.rope.PitonBlock;
import io.github.tomekstawicki.alpineclimbing.rope.RopeMath;

public class RopeGameTest {
	@GameTest
	public void pitonsNeedRockThatIsNotPolished(GameTestHelper helper) {
		BlockPos support = new BlockPos(3, 3, 3);
		BlockPos beside = support.south();
		BlockState piton = ModBlocks.piton().defaultBlockState().setValue(PitonBlock.FACING, Direction.SOUTH);

		for (Block block : new Block[] {Blocks.STONE, Blocks.DEEPSLATE, Blocks.PACKED_ICE}) {
			helper.setBlock(support, block);
			require(helper, piton.canSurvive(helper.getLevel(), helper.absolutePos(beside)), "refused: " + block);
		}

		for (Block block : new Block[] {Blocks.DIRT, Blocks.SMOOTH_STONE, Blocks.OAK_PLANKS, Blocks.AIR}) {
			helper.setBlock(support, block);
			require(helper, !piton.canSurvive(helper.getLevel(), helper.absolutePos(beside)), "accepted: " + block);
		}

		helper.setBlock(support, Blocks.STONE);
		helper.setBlock(support.above(), piton.setValue(PitonBlock.FACING, Direction.UP));
		require(helper, helper.getLevel().getBlockState(helper.absolutePos(support.above())).is(ModBlocks.piton()),
				"on top of a ledge");

		// Taking the rock away takes the piton with it.
		helper.setBlock(support, Blocks.AIR);
		require(helper, helper.getLevel().getBlockState(helper.absolutePos(support.above())).isAir(), "left floating");
		helper.succeed();
	}

	@GameTest
	public void soundPitonsComeBackAndStrainedOnesAreScrap(GameTestHelper helper) {
		BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
		BlockState piton = ModBlocks.piton().defaultBlockState();

		require(helper, Block.getDrops(piton, helper.getLevel(), pos, null).getFirst()
				.is(holder -> holder.value() == ModItems.piton()), "sound piton lost");
		require(helper, Block.getDrops(piton.setValue(PitonBlock.WEAR, 1), helper.getLevel(), pos, null).getFirst()
				.is(holder -> holder.value() == Items.IRON_NUGGET), "strained piton repaired by breaking");
		helper.succeed();
	}

	@GameTest
	public void fallLengthDependsOnHeightAboveTheProtection(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos piton = helper.absolutePos(new BlockPos(3, 5, 3));
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.STONE);

		// Hanging below the piton: only the stretch of the rope.
		Vec3 below = Vec3.atBottomCenterOf(piton).add(0, -2, 0);
		RopeMath.Catch result = RopeMath.planCatch(helper.getLevel(), player, below, piton);
		require(helper, result.caught() && Math.abs(result.distance() - 1) < 1.0e-6, "below: " + result);

		// One block above it (harness 1.5 above the piton): about four blocks.
		Vec3 above = Vec3.atBottomCenterOf(piton).add(0, 1, 0);
		result = RopeMath.planCatch(helper.getLevel(), player, above, piton);
		require(helper, result.caught() && Math.abs(result.distance() - 4) < 1.0e-6, "above: " + result);

		// The floor is in the way before the rope comes tight.
		helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
		result = RopeMath.planCatch(helper.getLevel(), player, above, piton);
		require(helper, !result.caught(), "fell through the floor: " + result);

		ModConfig config = new ModConfig();
		require(helper, RopeMath.damage(config, 3) == 0 && RopeMath.damage(config, 7) == 1.0f, "damage");
		require(helper, RopeMath.pitonWear(4) == 1 && RopeMath.pitonWear(12) == 2, "piton wear");
		helper.succeed();
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
