package io.github.tomekstawicki.alpineclimbing.altitude;

import io.github.tomekstawicki.alpineclimbing.config.ModConfig;

/**
 * The altitude arithmetic, without any state. Height is turned into a "severity": 0 below the medium
 * altitude, 1 at the high one, 2 at the extreme one, at most 3. Each condition has one job:
 * sickness lowers the stamina limit, hypoxia makes effort cost more, exhaustion slows recovery.
 */
public final class AltitudeRules {
	/** Altitudes (block Y) where the zones begin. */
	public record Thresholds(int medium, int high, int extreme) {
	}

	public static final Thresholds VANILLA = new Thresholds(140, 180, 240);
	public static final Thresholds MOUNTAINS = new Thresholds(300, 500, 700);
	public static final float MAX_ACCLIMATIZATION = 3.0f;

	private AltitudeRules() {
	}

	/** Which thresholds apply in a world that can be built up to {@code maxY}. */
	public static Thresholds thresholds(ModConfig config, int maxY) {
		return switch (config.altitudeProfile) {
			case "vanilla" -> VANILLA;
			case "mountains" -> MOUNTAINS;
			case "custom" -> new Thresholds(config.mediumAltitude, config.highAltitude, config.extremeAltitude);
			default -> maxY >= 600 ? MOUNTAINS : VANILLA;
		};
	}

	public static float severity(Thresholds t, double y) {
		if (y <= t.medium()) {
			return 0.0f;
		}

		if (y <= t.high()) {
			return (float) ((y - t.medium()) / (t.high() - t.medium()));
		}

		if (y <= t.extreme()) {
			return (float) (1.0 + (y - t.high()) / (t.extreme() - t.high()));
		}

		return (float) Math.min(3.0, 2.0 + (y - t.extreme()) / (t.extreme() - t.high()));
	}

	/** 0 low, 1 medium, 2 high, 3 extreme. */
	public static int zone(Thresholds t, double y) {
		if (y <= t.medium()) {
			return 0;
		}

		return y < t.high() ? 1 : y < t.extreme() ? 2 : 3;
	}

	/**
	 * The body adapts only up to a level that fits the altitude, so higher levels need higher camps.
	 * Going all the way down slowly loses it, three times slower than it was gained.
	 */
	public static float acclimatize(float level, float severity, double seconds, double secondsPerLevel) {
		float limit = Math.min(MAX_ACCLIMATIZATION, severity * 2.0f);

		if (level < limit) {
			return (float) Math.min(limit, level + seconds / secondsPerLevel);
		}

		if (severity <= 0.0f) {
			return (float) Math.max(0.0, level - seconds / (secondsPerLevel * 3.0));
		}

		return level;
	}

	/** The severity the body has caught up with: climbing faster than this is a rapid ascent. */
	public static float follow(float reference, float severity, double seconds) {
		if (severity > reference) {
			return (float) Math.min(severity, reference + seconds / 600.0);
		}

		return (float) Math.max(severity, reference - seconds / 1200.0);
	}

	public static float sicknessTarget(float severity, float reference, float acclimatization) {
		if (severity <= 0.0f) {
			return 0.0f;
		}

		double strain = Math.max(0.0, severity - (0.3 + 0.6 * acclimatization));
		double rapid = Math.max(0.0, severity - Math.max(reference, 0.3f)) * (1.0 - acclimatization / 4.0);
		return (float) Math.min(3.0, strain * 2.4 + rapid * 0.8);
	}

	/** @param oxygen flow of the apparatus: 0, 1 or 2 */
	public static float hypoxiaTarget(float severity, float acclimatization, int oxygen) {
		double lack = severity - 0.2 - 0.3 * acclimatization - 0.8 * oxygen;
		return (float) Math.clamp(lack * 1.8, 0.0, 3.0);
	}

	public static float approach(float value, float target, double seconds, double secondsUp, double secondsDown) {
		if (value < target) {
			return (float) Math.min(target, value + seconds / secondsUp);
		}

		return (float) Math.max(target, value - seconds / secondsDown);
	}

	/** Effort high up tires in a way that only rest repairs. */
	public static float exhaustion(float value, float severity, boolean effort, boolean resting, double seconds,
			double secondsPerLevel) {
		if (effort && severity > 0.3f) {
			return (float) Math.min(2.5, value + seconds * (severity - 0.3) / secondsPerLevel);
		}

		double recovery = resting ? 120.0 : 600.0;
		return (float) Math.max(0.0, value - seconds / recovery);
	}

	/**
	 * How long a sprint can last, in seconds; infinite in the lowlands. It shortens with height, while
	 * acclimatization and oxygen give some of it back. Severe sickness stops sprinting altogether.
	 */
	public static double sprintSeconds(float severity, float acclimatization, int therapy, int sickness) {
		if (sickness >= 3) {
			return 0.0;
		}

		double load = severity - 0.25 * acclimatization - 0.4 * therapy;
		return load <= 0.0 ? Double.POSITIVE_INFINITY : Math.max(4.0, 40.0 * Math.pow(0.42, load));
	}

	/** Share of walking speed lost; the causes do not add up, the worst one counts. */
	public static double walkPenalty(ModConfig config, int sickness, int exhaustion, int hypoxia, int cold) {
		double lost = Math.max(
				Math.max(new double[] {0, 0.08, 0.18, 0.3}[sickness], new double[] {0, 0.05, 0.12}[exhaustion]),
				Math.max(new double[] {0, 0, 0.1, 0.18}[hypoxia], new double[] {0, 0, 0.08, 0.15}[cold]));
		return Math.min(0.6, lost * config.altitudePenaltyPercent / 100.0);
	}

	/**
	 * How cold a body gets. Height sets the base; night, a snowstorm and water make it worse, a warm
	 * suit takes most of it away.
	 */
	public static float coldTarget(float severity, boolean night, boolean storm, boolean wet, boolean suit) {
		if (severity <= 0.0f) {
			return 0.0f;
		}

		double cold = (severity + (night ? 0.5 : 0) + (storm ? 0.6 : 0) + (wet ? 1.0 : 0) - 0.15) * 1.8;
		// The suit takes away more than three levels, so only the worst weather gets through it.
		return (float) Math.clamp(suit ? Math.min(cold, 4.5) - 3.5 : cold, 0.0, 3.0);
	}

	/** Extra chance of a hand slipping because the fingers are numb; at the worst even off an easy hold. */
	public static float coldSlipChance(ModConfig config, int cold, boolean hardHold) {
		float chance = hardHold ? new float[] {0, 0.04f, 0.12f, 0.25f}[cold] : cold >= 3 ? 0.08f : 0.0f;
		return chance * config.altitudePenaltyPercent / 100.0f;
	}

	/** The longest an exposure is remembered, in the units of {@link #expose}. */
	private static final int MAX_EXPOSURE = 240;

	/**
	 * How long a body has been suffering, after one more second: the worse the level, the faster it
	 * counts. Relief wears it off four units a second.
	 */
	public static int expose(int exposure, int level) {
		return level > 0 ? Math.min(MAX_EXPOSURE, exposure + level) : Math.max(0, exposure - 4);
	}

	/** Whether an exposure has lasted long enough to injure. At level I that takes the whole grace time. */
	public static boolean injures(ModConfig config, int exposure, int level) {
		return config.altitudeDamage && level > 0 && exposure >= config.altitudeDamageGraceSeconds;
	}

	/** Seconds between two half hearts of damage. */
	public static int damageInterval(int level) {
		return new int[] {0, 8, 5, 3}[level];
	}

	public static int level(float value, int max) {
		return Math.clamp((int) value, 0, max);
	}

	public static float staminaCap(ModConfig config, int sickness) {
		float lost = new float[] {0, 25, 45, 60}[sickness] * config.altitudePenaltyPercent / 100.0f;
		return Math.clamp(100.0f - lost, 25.0f, 100.0f);
	}

	/** How many times more stamina effort costs. */
	public static float drainFactor(ModConfig config, int hypoxia, int therapy) {
		double extra = new double[] {0, 0.4, 0.9, 1.5}[hypoxia] * config.altitudePenaltyPercent / 100.0;
		return (float) ((1.0 + extra) * (therapy >= 2 ? 0.9 : 1.0));
	}

	public static float regenFactor(ModConfig config, int exhaustion) {
		double lost = new double[] {0, 0.6, 0.8}[exhaustion] * config.altitudePenaltyPercent / 100.0;
		return (float) Math.max(0.1, 1.0 - lost);
	}

	/** How many times longer a move takes. The causes do not add up: the worst one counts. */
	public static double speedFactor(ModConfig config, int sickness, int exhaustion, int cold) {
		double extra = Math.max(new double[] {0, 0, 0.25, 0.5}[cold],
				Math.max(new double[] {0, 0.15, 0.4, 0.8}[sickness], new double[] {0, 0.2, 0.45}[exhaustion]));
		return 1.0 + extra * config.altitudePenaltyPercent / 100.0;
	}
}
