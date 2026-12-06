package io.github.tomekstawicki.alpineclimbing.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/**
 * Settings stored in config/alpineclimbing.json. Only settings that the mod actually uses are listed;
 * new ones are added together with the system that reads them.
 */
public class ModConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MIN_DURABILITY = 1;
	private static final int MAX_DURABILITY = 10_000;

	private static ModConfig current = new ModConfig();

	public int iceAxeDurability = 350;
	public int cramponsDurability = 300;
	/** Ticks (20 per second) for one block on an easy hold. Used by the server. */
	public int easyMoveTicks = 28;
	/** Ticks for one block on a hard hold. */
	public int hardMoveTicks = 36;
	/** Short stop between two moves. */
	public int movePauseTicks = 4;
	/** Stamina (out of 100) used by one block on an easy hold. */
	public double staminaEasyMoveCost = 2.5;
	/** Stamina used by one block on a hard hold. */
	public double staminaHardMoveCost = 6.0;
	/** Stamina used every second just by hanging on the wall. */
	public double staminaHangDrainPerSecond = 0.4;
	/** Stamina regained every second when standing still on the ground or a ledge. */
	public double staminaRegenPerSecond = 6.0;
	/** Chance (percent) of slipping on a hard hold with no stamina left. 0 turns slipping off. */
	public int slipChanceMaxPercent = 35;
	/** Moves on ice cost this many times more stamina than on rock. */
	public double staminaIceCostFactor = 1.2;
	/** Extra chance (percent) of slipping on a hard hold with gear about to break. */
	public int wornGearSlipPercent = 10;
	/** Length of one rope in blocks. */
	public int ropeLength = 20;
	public int ropeDurability = 32;
	/** Stamina needed to hammer in a piton while on the wall. */
	public double pitonStaminaCost = 4.0;
	/** Damage of a caught fall as a percentage of one point for every block past three. */
	public int ropeFallDamagePercent = 25;
	/** Hanging on the rope, stamina slowly recovers up to this much. */
	public double ropeRestLimit = 30.0;

	/** Altitude effects and acclimatization. */
	public boolean altitudeEnabled = true;
	/** "auto" (by the world's height), "vanilla" (140/180/240), "mountains" (300/500/700) or "custom". */
	public String altitudeProfile = "auto";
	/** Used by the "custom" profile. */
	public int mediumAltitude = 140;
	public int highAltitude = 180;
	public int extremeAltitude = 240;
	/** 20 minutes is one Minecraft day. */
	public double acclimatizationMinutesPerLevel = 20.0;
	public double sicknessMinutesPerLevel = 2.0;
	/** Speeds up everything the altitude does to the body; for trying it out. */
	public double altitudeTimeFactor = 1.0;
	/** Strength of the penalties; 0 leaves only the icons. */
	public int altitudePenaltyPercent = 100;
	/** Seconds of oxygen in a tank at flow I; flow II uses it twice as fast. */
	public int oxygenTankSeconds = 600;
	/** The altitude panel: "auto" (high up or with oxygen), "always" or "off". */
	public String altitudeHud = "auto";

	/** Altitude also slows walking and shortens sprinting. */
	public boolean altitudeOnFoot = true;
	/** Getting cold high up. */
	public boolean coldEnabled = true;
	/** Darkened, pulsing screen edges at the worst altitude sickness. */
	public boolean altitudeScreenEffects = true;

	/** Lasting hypoxia or cold takes health. */
	public boolean altitudeDamage = true;
	/** Whether level III can kill; otherwise three hearts are always left. */
	public boolean altitudeDamageCanKill = true;
	/** Seconds at level I before the damage starts; half that at II, a third at III. */
	public int altitudeDamageGraceSeconds = 120;

	public static ModConfig get() {
		return current;
	}

	/**
	 * Reads the config, creating it with default values when missing. A broken file is left untouched
	 * (so the player can fix it) and defaults are used instead.
	 */
	public static ModConfig load(Path file) {
		ModConfig config = new ModConfig();

		try {
			if (Files.exists(file)) {
				ModConfig read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ModConfig.class);

				if (read != null) {
					config = read;
				}

				config.validate();
				// Rewrite so that settings added by newer versions show up in the file.
				Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
			} else {
				Files.createDirectories(file.getParent());
				Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
			}
		} catch (IOException | JsonParseException e) {
			AlpineClimbing.LOGGER.warn("Could not read or write {}, using default settings", file, e);
		}

		current = config;
		return config;
	}

	void validate() {
		iceAxeDurability = Math.clamp(iceAxeDurability, MIN_DURABILITY, MAX_DURABILITY);
		cramponsDurability = Math.clamp(cramponsDurability, MIN_DURABILITY, MAX_DURABILITY);
		easyMoveTicks = Math.clamp(easyMoveTicks, 10, 200);
		hardMoveTicks = Math.clamp(hardMoveTicks, 10, 200);
		movePauseTicks = Math.clamp(movePauseTicks, 0, 40);
		ModConfig defaults = new ModConfig();
		staminaEasyMoveCost = valid(staminaEasyMoveCost, 0, 100, defaults.staminaEasyMoveCost);
		staminaHardMoveCost = valid(staminaHardMoveCost, 0, 100, defaults.staminaHardMoveCost);
		staminaHangDrainPerSecond = valid(staminaHangDrainPerSecond, 0, 20, defaults.staminaHangDrainPerSecond);
		staminaRegenPerSecond = valid(staminaRegenPerSecond, 0.1, 100, defaults.staminaRegenPerSecond);
		slipChanceMaxPercent = Math.clamp(slipChanceMaxPercent, 0, 100);
		staminaIceCostFactor = valid(staminaIceCostFactor, 0.5, 5, defaults.staminaIceCostFactor);
		wornGearSlipPercent = Math.clamp(wornGearSlipPercent, 0, 100);
		ropeLength = Math.clamp(ropeLength, 4, 48);
		ropeDurability = Math.clamp(ropeDurability, 1, 10_000);
		pitonStaminaCost = valid(pitonStaminaCost, 0, 100, defaults.pitonStaminaCost);
		ropeFallDamagePercent = Math.clamp(ropeFallDamagePercent, 0, 100);
		ropeRestLimit = valid(ropeRestLimit, 0, 100, defaults.ropeRestLimit);
		altitudeProfile = altitudeProfile == null ? defaults.altitudeProfile : altitudeProfile;
		altitudeHud = altitudeHud == null ? defaults.altitudeHud : altitudeHud;
		mediumAltitude = Math.clamp(mediumAltitude, -64, 4000);
		highAltitude = Math.clamp(highAltitude, mediumAltitude + 1, 4001);
		extremeAltitude = Math.clamp(extremeAltitude, highAltitude + 1, 4002);
		acclimatizationMinutesPerLevel = valid(acclimatizationMinutesPerLevel, 0.1, 1000, defaults.acclimatizationMinutesPerLevel);
		sicknessMinutesPerLevel = valid(sicknessMinutesPerLevel, 0.1, 1000, defaults.sicknessMinutesPerLevel);
		altitudeTimeFactor = valid(altitudeTimeFactor, 0.1, 100, defaults.altitudeTimeFactor);
		altitudePenaltyPercent = Math.clamp(altitudePenaltyPercent, 0, 200);
		oxygenTankSeconds = Math.clamp(oxygenTankSeconds, 30, 30_000);
		altitudeDamageGraceSeconds = Math.clamp(altitudeDamageGraceSeconds, 3, 240);
	}

	private static double valid(double value, double min, double max, double fallback) {
		return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
	}
}
