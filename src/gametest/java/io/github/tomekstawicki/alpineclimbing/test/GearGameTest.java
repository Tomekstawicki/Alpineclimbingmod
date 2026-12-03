package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.gear.GearCondition;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

public class GearGameTest {
	@GameTest
	public void puttingOnSwapsPairs(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		ItemStack used = new ItemStack(ModItems.crampons());
		used.setDamageValue(7);
		player.setItemInHand(InteractionHand.MAIN_HAND, used);

		ModItems.crampons().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		require(helper, GearManager.crampons(player).getDamageValue() == 7, "not worn");
		require(helper, player.getMainHandItem().isEmpty(), "still in the hand");

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.crampons()));
		ModItems.crampons().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		require(helper, GearManager.crampons(player).getDamageValue() == 0, "new pair not worn");
		require(helper, player.getMainHandItem().getDamageValue() == 7, "old pair lost");
		helper.succeed();
	}

	@GameTest
	public void onlyWornOutGearAddsRisk(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		require(helper, GearCondition.slipChance(config, 1.0f, HoldQuality.HARD) == 0, "new gear slips");
		require(helper, GearCondition.slipChance(config, 0.02f, HoldQuality.EASY) == 0, "slips on easy holds");
		float chance = GearCondition.slipChance(config, 0.02f, HoldQuality.HARD);
		require(helper, chance > 0 && chance <= 0.1f, "worn gear: " + chance);
		helper.succeed();
	}

	@GameTest
	public void iceKindsHaveHoldsEverywhere(GameTestHelper helper) {
		BlockPos relative = new BlockPos(3, 3, 3);
		helper.setBlock(relative, Blocks.BLUE_ICE);
		require(helper, ClimbingSurfaces.classify(helper.getLevel(), helper.absolutePos(relative), Direction.SOUTH)
				== SurfaceType.HARD_ICE, "blue ice");
		helper.setBlock(relative, Blocks.PACKED_ICE);
		require(helper, ClimbingSurfaces.classify(helper.getLevel(), helper.absolutePos(relative), Direction.SOUTH)
				== SurfaceType.ICE, "packed ice");

		for (int i = 0; i < 1000; i++) {
			BlockPos pos = new BlockPos(i, 70, 3 * i);
			require(helper, ClimbingSurfaces.NATURAL_HOLDS.holdAt(pos, Direction.SOUTH, SurfaceType.ICE)
					!= HoldQuality.NONE, "ice without a hold");
		}

		helper.succeed();
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
