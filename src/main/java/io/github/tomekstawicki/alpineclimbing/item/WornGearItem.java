package io.github.tomekstawicki.alpineclimbing.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import io.github.tomekstawicki.alpineclimbing.gear.GearManager;

/** Using the item puts it on. */
public class WornGearItem extends Item {
	public WornGearItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide()) {
			GearManager.equipFromHand(player, hand);
		}

		return InteractionResult.SUCCESS;
	}
}
