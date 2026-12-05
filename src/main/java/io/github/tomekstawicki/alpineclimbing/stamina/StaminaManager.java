package io.github.tomekstawicki.alpineclimbing.stamina;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;

/**
 * Stamina is saved with the player and synced to that player only. It is absent for a rested player who
 * never climbed, and a new body after death starts full. Only the server changes it.
 */
public final class StaminaManager {
	/** Time standing on the ground before recovery starts. */
	private static final int REST_DELAY_TICKS = 20;

	public static final AttachmentType<Float> STAMINA = AttachmentRegistry.create(
			AlpineClimbing.id("stamina"), builder -> builder
					.persistent(Codec.FLOAT)
					.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

	private static final class Rest {
		Vec3 lastPosition;
		int groundTicks;
	}

	private static final Map<UUID, Rest> RESTING = new HashMap<>();

	private StaminaManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StaminaManager::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> RESTING.remove(listener.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RESTING.clear());
	}

	public static float get(Player player) {
		float value = player.getAttachedOrElse(STAMINA, StaminaRules.MAX);
		return Float.isFinite(value) ? Math.clamp(value, 0.0f, StaminaRules.MAX) : StaminaRules.MAX;
	}

	public static void set(Player player, float value) {
		// Altitude sickness lowers what can be recovered.
		float clamped = Math.clamp(value, 0.0f, AltitudeManager.staminaCap(player));

		if (clamped != get(player)) {
			player.setAttached(STAMINA, clamped);
		}
	}

	/** Recovery happens only with the feet on something and not on the wall. */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Rest rest = RESTING.computeIfAbsent(player.getUUID(), id -> new Rest());
			Vec3 position = player.position();
			boolean walking = rest.lastPosition != null && rest.lastPosition.distanceToSqr(position) > 1.0e-4;
			rest.lastPosition = position;

			if (player.isAlive() && get(player) > AltitudeManager.staminaCap(player)) {
				set(player, get(player));
			}

			if (!player.isAlive() || ClimbingManager.isClimbing(player) || !player.onGround()) {
				rest.groundTicks = 0;
				continue;
			}

			if (++rest.groundTicks > REST_DELAY_TICKS && !player.isSprinting()) {
				set(player, get(player)
						+ StaminaRules.restPerTick(ModConfig.get(), walking) * AltitudeManager.regenFactor(player));
			}
		}
	}
}
