package io.github.tomekstawicki.alpineclimbing.gear;

import net.minecraft.world.item.ItemStack;

import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

/** The places for worn equipment that is not armour. */
public enum GearSlot {
	CRAMPONS,
	MASK,
	TANK,
	SUIT;

	public boolean fits(ItemStack stack) {
		return stack.is(holder -> holder.value() == switch (this) {
			case CRAMPONS -> ModItems.crampons();
			case MASK -> ModItems.oxygenMask();
			case TANK -> ModItems.oxygenTank();
			case SUIT -> ModItems.alpineSuit();
		});
	}

	/** The name used in translation keys. */
	public String id() {
		return switch (this) {
			case CRAMPONS -> "crampons";
			case MASK -> "mask";
			case TANK -> "tank";
			case SUIT -> "suit";
		};
	}

	public static GearSlot byId(int id) {
		return id >= 0 && id < values().length ? values()[id] : null;
	}
}
