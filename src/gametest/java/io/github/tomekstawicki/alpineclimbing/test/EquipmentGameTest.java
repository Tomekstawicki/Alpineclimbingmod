package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

public class EquipmentGameTest {
	@GameTest
	public void itemsAreRegisteredWithConfiguredDurability(GameTestHelper helper) {
		require(helper, BuiltInRegistries.ITEM.containsKey(ModItems.ICE_AXE_KEY), "ice axe is not registered");
		require(helper, BuiltInRegistries.ITEM.containsKey(ModItems.CRAMPONS_KEY), "crampons are not registered");
		require(helper, new ItemStack(ModItems.iceAxe()).getMaxDamage() == ModConfig.get().iceAxeDurability,
				"wrong ice axe durability");
		require(helper, new ItemStack(ModItems.crampons()).getMaxDamage() == ModConfig.get().cramponsDurability,
				"wrong crampons durability");
		helper.succeed();
	}

	@GameTest
	public void recipesAreLoaded(GameTestHelper helper) {
		for (String name : new String[] {"ice_axe", "crampons"}) {
			require(helper, helper.getLevel().recipeAccess()
					.byKey(ResourceKey.create(Registries.RECIPE, AlpineClimbing.id(name)))
					.isPresent(), "missing recipe: " + name);
		}

		helper.succeed();
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
