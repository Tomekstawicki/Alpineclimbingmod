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
	}

	private static double valid(double value, double min, double max, double fallback) {
		return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
	}
}
