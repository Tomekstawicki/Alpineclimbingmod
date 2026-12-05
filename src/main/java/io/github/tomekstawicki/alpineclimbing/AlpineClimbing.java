package io.github.tomekstawicki.alpineclimbing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.resources.Identifier;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.network.ModNetworking;
import io.github.tomekstawicki.alpineclimbing.registry.ModBlocks;
import io.github.tomekstawicki.alpineclimbing.registry.ModEffects;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;

public class AlpineClimbing implements ModInitializer {
	public static final String MOD_ID = "alpineclimbing";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModConfig config = ModConfig.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json"));
		ModBlocks.register();
		ModItems.register(config);
		ModEffects.register();
		ModNetworking.register();
		ClimbingManager.register();
		StaminaManager.register();
		GearManager.register();
		BelayManager.register();
		AltitudeManager.register();
		LOGGER.info("Alpine Climbing initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
