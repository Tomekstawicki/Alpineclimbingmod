package io.github.tomekstawicki.alpineclimbing.gear;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;

/**
 * Worn equipment that has its own place instead of an armour slot: crampons, oxygen mask and tank, warm suit. A
 * stack is saved with the player and synced to everyone, so that others can see it. The attachment is
 * absent when nothing is worn, and a stored stack is never changed in place.
 */
public final class GearManager {
	public static final AttachmentType<ItemStack> CRAMPONS = attachment("crampons");
	public static final AttachmentType<ItemStack> MASK = attachment("oxygen_mask");
	public static final AttachmentType<ItemStack> TANK = attachment("oxygen_tank");
	public static final AttachmentType<ItemStack> SUIT = attachment("alpine_suit");

	private GearManager() {
	}

	private static AttachmentType<ItemStack> attachment(String name) {
		return AttachmentRegistry.create(AlpineClimbing.id(name), builder -> builder
				.persistent(ItemStack.CODEC)
				.copyOnDeath()
				.syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all()));
	}

	private static AttachmentType<ItemStack> type(GearSlot slot) {
		return switch (slot) {
			case CRAMPONS -> CRAMPONS;
			case MASK -> MASK;
			case TANK -> TANK;
			case SUIT -> SUIT;
		};
	}

	public static void register() {
		// Worn gear drops like the rest of the inventory. With keepInventory it stays and is copied over.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player
					&& !player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
				for (GearSlot slot : GearSlot.values()) {
					ItemStack worn = worn(player, slot).copy();
					setWorn(player, slot, ItemStack.EMPTY);

					if (!worn.isEmpty()
							&& !EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
						player.drop(worn, true, Prediction.SERVER_ONLY);
					}
				}
			}
		});
	}

	/** The worn item or an empty stack. Do not modify the returned stack. */
	public static ItemStack worn(Player player, GearSlot slot) {
		return player.getAttachedOrElse(type(slot), ItemStack.EMPTY);
	}

	public static void setWorn(Player player, GearSlot slot, ItemStack stack) {
		if (stack.isEmpty()) {
			player.removeAttached(type(slot));
		} else {
			player.setAttached(type(slot), stack.copy());
		}
	}

	public static ItemStack crampons(Player player) {
		return worn(player, GearSlot.CRAMPONS);
	}

	public static boolean hasCrampons(Player player) {
		return !crampons(player).isEmpty();
	}

	public static void setCrampons(Player player, ItemStack stack) {
		setWorn(player, GearSlot.CRAMPONS, stack);
	}

	/** Puts on the gear held in the hand; a piece already worn goes into that hand. */
	public static void equipFromHand(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);

		for (GearSlot slot : GearSlot.values()) {
			if (slot.fits(held)) {
				ItemStack previous = worn(player, slot).copy();
				setWorn(player, slot, held);
				player.setItemInHand(hand, previous);
				playEquipSound(player);

				if (player instanceof ServerPlayer serverPlayer) {
					serverPlayer.sendOverlayMessage(
							Component.translatable("message.alpineclimbing." + slot.id() + "_on"));
				}

				return;
			}
		}
	}

	/** The inventory slot holding the least used piece for a gear slot, or -1. */
	public static int bestInInventory(Player player, GearSlot slot) {
		int best = -1;

		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);

			if (slot.fits(stack)
					&& (best < 0 || stack.getDamageValue() < player.getInventory().getItem(best).getDamageValue())) {
				best = i;
			}
		}

		return best;
	}

	/** From the gear screen: wear the best carried piece, swapping with the one worn. */
	public static void equipFromInventory(ServerPlayer player, GearSlot slot) {
		int index = bestInInventory(player, slot);

		if (index < 0 || !player.isAlive() || player.isSpectator()) {
			return;
		}

		ItemStack previous = worn(player, slot).copy();
		setWorn(player, slot, player.getInventory().getItem(index));
		player.getInventory().setItem(index, previous);
		playEquipSound(player);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing." + slot.id() + "_on"));
	}

	public static void takeOff(ServerPlayer player, GearSlot slot) {
		ItemStack worn = worn(player, slot).copy();

		if (worn.isEmpty() || !player.isAlive() || player.isSpectator()) {
			return;
		}

		if (slot == GearSlot.CRAMPONS && ClimbingManager.isClimbing(player)) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.not_on_the_wall"));
			return;
		}

		setWorn(player, slot, ItemStack.EMPTY);
		player.getInventory().placeItemBackInInventory(worn, Prediction.SERVER_ONLY);
		playEquipSound(player);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing." + slot.id() + "_off"));
	}

	public static void damageCrampons(ServerPlayer player, int amount) {
		damageWorn(player, GearSlot.CRAMPONS, amount);
	}

	/** Wears down a worn piece, with enchantments applied as for any other item. */
	public static void damageWorn(ServerPlayer player, GearSlot slot, int amount) {
		ItemStack worn = worn(player, slot).copy();

		if (worn.isEmpty()) {
			return;
		}

		worn.hurtAndBreak(amount, player.level(), player, item -> {
			playSound(player, SoundEvents.ITEM_BREAK.value());
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing." + slot.id() + "_broke"));
		});
		setWorn(player, slot, worn);
	}

	private static void playEquipSound(Player player) {
		playSound(player, SoundEvents.ARMOR_EQUIP_IRON.value());
	}

	private static void playSound(Player player, net.minecraft.sounds.SoundEvent sound) {
		player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
	}
}
