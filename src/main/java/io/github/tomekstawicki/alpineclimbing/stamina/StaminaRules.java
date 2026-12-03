package io.github.tomekstawicki.alpineclimbing.stamina;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;

/** Stamina arithmetic without any state. Stamina runs from 0 to {@link #MAX}. */
public final class StaminaRules {
	public static final float MAX = 100.0f;
	/** Below this the climber slows down and can slip off hard holds. */
	public static final float TIRED = 30.0f;
	public static final float CRITICAL = 15.0f;
	/** Needed to grab a wall at all. */
	public static final float MIN_TO_GRAB = 10.0f;

	private StaminaRules() {
	}

	/** Total cost of one move, paid gradually while it lasts. Going down and sideways is less work. */
	public static float moveCost(ModConfig config, HoldQuality hold, ClimbDirection direction) {
		double base = hold == HoldQuality.HARD ? config.staminaHardMoveCost : config.staminaEasyMoveCost;
		double factor = switch (direction) {
			case UP, NONE -> 1.0;
			case LEFT, RIGHT -> 0.8;
			case DOWN -> 0.6;
		};
		return (float) (base * factor);
	}

	public static double slowdown(float stamina) {
		if (stamina < CRITICAL) {
			return 1.6;
		}

		return stamina < TIRED ? 1.35 : 1.0;
	}

	/**
	 * Chance of slipping during a move: only onto a hard hold and only when tired, growing from zero at
	 * {@link #TIRED} to the configured maximum at no stamina.
	 */
	public static float slipChance(ModConfig config, float stamina, HoldQuality hold) {
		if (hold != HoldQuality.HARD || stamina >= TIRED) {
			return 0.0f;
		}

		return (float) (config.slipChanceMaxPercent / 100.0 * (1.0 - Math.max(0.0f, stamina) / TIRED));
	}

	/** Recovery in one tick of rest on the ground. */
	public static float restPerTick(ModConfig config, boolean walking) {
		double perSecond = config.staminaRegenPerSecond * (walking ? 1.0 / 3.0 : 1.0);
		return (float) (perSecond / 20.0);
	}
}
