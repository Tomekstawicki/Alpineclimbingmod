package io.github.tomekstawicki.alpineclimbing.oxygen;

import com.mojang.serialization.Codec;

import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;

/**
 * Mask and tank. The regulator works on demand: oxygen flows, and is used up, only above the medium
 * altitude. What is left is shown by the tank's durability bar.
 */
public final class OxygenManager {
	public static final int MAX_FLOW = 2;

	/** The chosen flow: 0 off, 1 or 2. */
	public static final AttachmentType<Integer> FLOW = AttachmentRegistry.create(
			AlpineClimbing.id("oxygen_flow"), builder -> builder
					.persistent(Codec.INT)
					.copyOnDeath()
					.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private OxygenManager() {
	}

	public static int flow(Player player) {
		return Math.clamp(player.getAttachedOrElse(FLOW, 1), 0, MAX_FLOW);
	}

	/** Off, I, II and off again. */
	public static void cycleFlow(ServerPlayer player) {
		int next = (flow(player) + 1) % (MAX_FLOW + 1);
		player.setAttached(FLOW, next);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.flow_" + next));
	}

	/** Seconds of oxygen at the lowest flow left in a tank. */
	public static int left(ItemStack tank) {
		return tank.isEmpty() ? 0 : Math.max(0, tank.getMaxDamage() - 1 - tank.getDamageValue());
	}

	public static float share(ItemStack tank) {
		return tank.isEmpty() ? 0.0f : (float) left(tank) / (tank.getMaxDamage() - 1);
	}

	/** One second of breathing; returns the flow actually received. */
	public static int breathe(ServerPlayer player, float severity) {
		int flow = flow(player);

		if (flow == 0 || severity <= 0.0f || GearManager.worn(player, GearSlot.MASK).isEmpty()) {
			return 0;
		}

		ItemStack tank = GearManager.worn(player, GearSlot.TANK).copy();
		int left = left(tank);

		if (left <= 0) {
			return 0;
		}

		int used = Math.min(left, flow);
		float before = share(tank);
		tank.setDamageValue(tank.getDamageValue() + used);
		GearManager.setWorn(player, GearSlot.TANK, tank);

		if (left(tank) == 0) {
			player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
					SoundSource.PLAYERS, 0.5f, 1.4f);
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.tank_empty"));
		} else if (before >= 0.2f && share(tank) < 0.2f) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.tank_low"));
		}

		return flow;
	}
}
