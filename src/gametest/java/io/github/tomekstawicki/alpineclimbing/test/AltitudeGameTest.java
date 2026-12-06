package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeRules;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

public class AltitudeGameTest {
	@GameTest
	public void thresholdsFollowTheWorld(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		require(helper, AltitudeRules.thresholds(config, 319).equals(AltitudeRules.VANILLA), "vanilla world");
		require(helper, AltitudeRules.thresholds(config, 1023).equals(AltitudeRules.MOUNTAINS), "tall world");
		AltitudeRules.Thresholds t = AltitudeRules.VANILLA;
		require(helper, AltitudeRules.severity(t, 100) == 0 && AltitudeRules.severity(t, 180) == 1
				&& AltitudeRules.severity(t, 240) == 2 && AltitudeRules.severity(t, 2000) == 3, "severity");
		require(helper, AltitudeRules.zone(t, 140) == 0 && AltitudeRules.zone(t, 160) == 1
				&& AltitudeRules.zone(t, 200) == 2 && AltitudeRules.zone(t, 250) == 3, "zones");
		helper.succeed();
	}

	@GameTest
	public void rushingUpMakesSickAndStagedCampsDoNot(GameTestHelper helper) {
		// Straight from the valley to the extreme altitude.
		float rushed = live(0, 0, 2.0f, 600);
		require(helper, AltitudeRules.level(rushed, 3) >= 2, "rushed: " + rushed);

		// Two days at a middle camp, two at a high one, then up.
		float level = 0;
		level = AltitudeRules.acclimatize(level, 0.7f, 2400, 1200);
		require(helper, level > 1.3f && level <= 1.4f, "a low camp only goes so far: " + level);
		level = AltitudeRules.acclimatize(level, 1.0f, 2400, 1200);
		require(helper, level == 2.0f, "high camp: " + level);
		level = AltitudeRules.acclimatize(level, 1.6f, 1200, 1200);
		require(helper, level == 3.0f, "highest camp: " + level);
		require(helper, AltitudeRules.acclimatize(3.0f, 0.5f, 3600, 1200) == 3.0f, "lost while still high up");
		require(helper, AltitudeRules.acclimatize(3.0f, 0.0f, 3600, 1200) == 2.0f, "kept for ever in the valley");

		float prepared = live(3.0f, 1.6f, 2.0f, 600);
		require(helper, prepared < 1.0f, "well prepared: " + prepared);
		require(helper, AltitudeRules.sicknessTarget(3.0f, 3.0f, 3.0f) >= 1.0f, "the summit is harmless");
		helper.succeed();
	}

	/** Sickness after staying at a severity for a number of seconds. */
	private static float live(float acclimatization, float reference, float severity, int seconds) {
		float sickness = 0;

		for (int i = 0; i < seconds; i++) {
			reference = AltitudeRules.follow(reference, severity, 1);
			sickness = AltitudeRules.approach(sickness,
					AltitudeRules.sicknessTarget(severity, reference, acclimatization), 1, 240, 120);
		}

		return sickness;
	}

	@GameTest
	public void oxygenHelpsAgainstHypoxiaOnly(GameTestHelper helper) {
		float bare = AltitudeRules.hypoxiaTarget(2.0f, 0, 0);
		float one = AltitudeRules.hypoxiaTarget(2.0f, 0, 1);
		float two = AltitudeRules.hypoxiaTarget(2.0f, 0, 2);
		require(helper, bare >= 2 && one < bare && one >= 1 && two < 1, "hypoxia " + bare + " " + one + " " + two);
		require(helper, AltitudeRules.hypoxiaTarget(2.0f, 3.0f, 0) < bare, "acclimatization does nothing");
		helper.succeed();
	}

	@GameTest
	public void eachConditionHasItsOwnPenalty(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		require(helper, AltitudeRules.staminaCap(config, 0) == 100 && AltitudeRules.staminaCap(config, 3) == 40, "cap");
		require(helper, AltitudeRules.drainFactor(config, 0, 0) == 1 && AltitudeRules.drainFactor(config, 3, 0) > 2, "drain");
		require(helper, AltitudeRules.regenFactor(config, 0) == 1 && AltitudeRules.regenFactor(config, 2) < 0.4f, "regen");
		require(helper, AltitudeRules.speedFactor(config, 3, 2, 3) == AltitudeRules.speedFactor(config, 3, 0, 0), "speed adds up");

		float tired = AltitudeRules.exhaustion(0, 2.0f, true, false, 300, 240);
		require(helper, tired >= 2, "effort high up: " + tired);
		require(helper, AltitudeRules.exhaustion(0, 0, true, false, 300, 240) == 0, "tired in the valley");
		require(helper, AltitudeRules.exhaustion(tired, 2.0f, false, true, 300, 240) < 0.2f, "rest does not help");
		helper.succeed();
	}

	@GameTest
	public void aTankHoldsAsMuchAsConfigured(GameTestHelper helper) {
		ItemStack tank = new ItemStack(ModItems.oxygenTank());
		require(helper, OxygenManager.left(tank) == ModConfig.get().oxygenTankSeconds, "capacity");
		tank.setDamageValue(tank.getMaxDamage() - 1);
		require(helper, OxygenManager.left(tank) == 0 && OxygenManager.share(tank) == 0, "empty");
		helper.succeed();
	}

	@GameTest
	public void sprintShortensWithHeight(GameTestHelper helper) {
		require(helper, Double.isInfinite(AltitudeRules.sprintSeconds(0, 0, 0, 0)), "winded in the valley");
		double medium = AltitudeRules.sprintSeconds(0.5f, 0, 0, 0);
		double high = AltitudeRules.sprintSeconds(1.0f, 0, 0, 0);
		double extreme = AltitudeRules.sprintSeconds(2.0f, 0, 0, 0);
		require(helper, medium > high && high > extreme && extreme >= 4, medium + " " + high + " " + extreme);
		require(helper, AltitudeRules.sprintSeconds(2.0f, 2, 1, 0) > extreme, "preparation does not help");
		require(helper, AltitudeRules.sprintSeconds(2.0f, 0, 0, 3) == 0, "sprinting while severely sick");
		ModConfig config = new ModConfig();
		require(helper, AltitudeRules.walkPenalty(config, 0, 0, 0, 0) == 0
				&& AltitudeRules.walkPenalty(config, 1, 0, 0, 0) > 0
				&& AltitudeRules.walkPenalty(config, 3, 2, 3, 3) <= 0.6
				&& AltitudeRules.walkPenalty(config, 0, 0, 0, 2) > 0, "walking");
		helper.succeed();
	}

	@GameTest
	public void theSuitKeepsTheColdOut(GameTestHelper helper) {
		require(helper, AltitudeRules.coldTarget(0, true, true, true, false) == 0, "cold in the valley");
		float day = AltitudeRules.coldTarget(1.0f, false, false, false, false);
		float night = AltitudeRules.coldTarget(1.0f, true, false, false, false);
		require(helper, day >= 1 && night > day, "day " + day + ", night " + night);
		require(helper, AltitudeRules.coldTarget(2.0f, false, false, false, true) < 1, "suit by day");
		require(helper, AltitudeRules.coldTarget(2.0f, true, true, false, true) >= 1, "suit is all it takes");
		helper.succeed();
	}

	@GameTest
	public void onlyLastingSufferingInjures(GameTestHelper helper) {
		ModConfig config = new ModConfig();
		int exposure = 0;

		for (int second = 0; second < 119; second++) {
			exposure = AltitudeRules.expose(exposure, 1);
		}

		require(helper, !AltitudeRules.injures(config, exposure, 1), "too early");
		exposure = AltitudeRules.expose(exposure, 1);
		require(helper, AltitudeRules.injures(config, exposure, 1), "never");
		require(helper, !AltitudeRules.injures(config, exposure, 0), "after relief");
		require(helper, AltitudeRules.expose(20, 3) == 23 && AltitudeRules.expose(20, 0) == 16, "counting");
		require(helper, AltitudeRules.damageInterval(3) < AltitudeRules.damageInterval(1), "worse is not faster");
		helper.succeed();
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
