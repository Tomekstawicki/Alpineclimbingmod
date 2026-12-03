package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaRules;

public class StaminaGameTest {
	@GameTest
	public void harderAndHigherCostsMore(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		float easy = StaminaRules.moveCost(config, HoldQuality.EASY, ClimbDirection.UP);
		require(helper, StaminaRules.moveCost(config, HoldQuality.HARD, ClimbDirection.UP) > easy, "hard is not harder");
		require(helper, StaminaRules.moveCost(config, HoldQuality.EASY, ClimbDirection.DOWN) < easy, "down is not easier");
		helper.succeed();
	}

	@GameTest
	public void slipsOnlyWhenTiredOnHardHolds(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		require(helper, StaminaRules.slipChance(config, 100, HoldQuality.HARD) == 0, "slips when rested");
		require(helper, StaminaRules.slipChance(config, StaminaRules.TIRED, HoldQuality.HARD) == 0, "slips at the limit");
		require(helper, StaminaRules.slipChance(config, 5, HoldQuality.EASY) == 0, "slips on an easy hold");
		float some = StaminaRules.slipChance(config, 20, HoldQuality.HARD);
		float more = StaminaRules.slipChance(config, 5, HoldQuality.HARD);
		require(helper, some > 0 && more > some && more <= 0.35f, "chances: " + some + ", " + more);
		require(helper, StaminaRules.slowdown(100) == 1.0 && StaminaRules.slowdown(20) > 1.0
				&& StaminaRules.slowdown(5) > StaminaRules.slowdown(20), "slowdown");
		helper.succeed();
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
