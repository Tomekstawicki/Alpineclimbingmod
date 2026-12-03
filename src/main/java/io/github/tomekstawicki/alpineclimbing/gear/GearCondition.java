package io.github.tomekstawicki.alpineclimbing.gear;

import net.minecraft.world.item.ItemStack;

import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;

/** How worn equipment affects safety. */
public final class GearCondition {
	/** Below this share of durability left, gear counts as worn out. */
	public static final float WORN = 0.15f;

	private GearCondition() {
	}

	/** Share of durability left, from 0 to 1. An empty stack or an unbreakable item counts as new. */
	public static float left(ItemStack stack) {
		if (stack.isEmpty() || !stack.isDamageableItem()) {
			return 1.0f;
		}

		return 1.0f - (float) stack.getDamageValue() / stack.getMaxDamage();
	}

	/** Extra chance of slipping caused by gear with the given share of durability left. Hard holds only. */
	public static float slipChance(ModConfig config, float left, HoldQuality hold) {
		if (hold != HoldQuality.HARD || left >= WORN) {
			return 0.0f;
		}

		return (float) (config.wornGearSlipPercent / 100.0 * (1.0 - Math.max(0.0f, left) / WORN));
	}
}
