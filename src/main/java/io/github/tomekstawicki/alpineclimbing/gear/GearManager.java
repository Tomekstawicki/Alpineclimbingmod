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
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

/**
 * Worn equipment that has its own place instead of an armour slot. For now: crampons. The stack is
 * saved with the player and synced to everyone, so that others can see it. The attachment is absent
 * when nothing is worn, and a stored stack is never changed in place.
 */
public final class GearManager {
	public static final AttachmentType<ItemStack> CRAMPONS = AttachmentRegistry.create(
			AlpineClimbing.id("crampons"), builder -> builder
					.persistent(ItemStack.CODEC)
					.copyOnDeath()
					.syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all()));

	private GearManager() {
	}

	public static void register() {
		// Worn gear drops like the rest of the inventory. With keepInventory it stays and is copied over.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player
					&& !player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
				ItemStack worn = crampons(player).copy();
				setCrampons(player, ItemStack.EMPTY);

				if (!worn.isEmpty()
						&& !EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
					player.drop(worn, true, Prediction.SERVER_ONLY);
				}
			}
		});
	}

	/** The worn crampons or an empty stack. Do not modify the returned stack. */
	public static ItemStack crampons(Player player) {
		return player.getAttachedOrElse(CRAMPONS, ItemStack.EMPTY);
	}

	public static boolean hasCrampons(Player player) {
		return !crampons(player).isEmpty();
	}

	public static void setCrampons(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			player.removeAttached(CRAMPONS);
		} else {
			player.setAttached(CRAMPONS, stack.copy());
		}
	}

	/** Puts on the crampons held in the hand; a pair already worn goes into that hand. */
	public static void equipFromHand(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);

		if (!held.is(holder -> holder.value() == ModItems.crampons())) {
			return;
		}

		ItemStack previous = crampons(player).copy();
		setCrampons(player, held);
		player.setItemInHand(hand, previous);
		playEquipSound(player);

		if (player instanceof ServerPlayer serverPlayer) {
			serverPlayer.sendOverlayMessage(Component.translatable("message.alpineclimbing.crampons_on"));
		}
	}

	public static void takeOffCrampons(ServerPlayer player) {
		ItemStack worn = crampons(player).copy();

		if (worn.isEmpty() || !player.isAlive() || player.isSpectator()) {
			return;
		}

		if (ClimbingManager.isClimbing(player)) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.not_on_the_wall"));
			return;
		}

		setCrampons(player, ItemStack.EMPTY);
		player.getInventory().placeItemBackInInventory(worn, Prediction.SERVER_ONLY);
		playEquipSound(player);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.crampons_off"));
	}

	/** Wears down the worn crampons, with enchantments applied as for any other item. */
	public static void damageCrampons(ServerPlayer player, int amount) {
		ItemStack worn = crampons(player).copy();

		if (worn.isEmpty()) {
			return;
		}

		worn.hurtAndBreak(amount, player.level(), player, item -> {
			playSound(player, SoundEvents.ITEM_BREAK.value());
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.crampons_broke"));
		});
		setCrampons(player, worn);
	}

	private static void playEquipSound(Player player) {
		playSound(player, SoundEvents.ARMOR_EQUIP_IRON.value());
	}

	private static void playSound(Player player, net.minecraft.sounds.SoundEvent sound) {
		player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
	}
}
