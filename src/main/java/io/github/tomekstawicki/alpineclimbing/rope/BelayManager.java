package io.github.tomekstawicki.alpineclimbing.rope;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

/**
 * Who is tied to what. The belay is saved with the player and synced to everyone, who can then see the
 * rope. Only the server changes it; absent means not tied.
 */
public final class BelayManager {
	/** How far from the harness a piton can be to tie or clip the rope by hand. */
	private static final double REACH = 2.5;
	/** The rope may be this much over its length (stretch) when it is clipped. */
	private static final double GIVE = 2.0;
	/** The client holds a walking player back; only something much stronger tears the rope off. */
	private static final double BREAKS_AWAY = 8.0;

	public static final AttachmentType<Belay> BELAY = AttachmentRegistry.create(
			AlpineClimbing.id("belay"), builder -> builder
					.persistent(Belay.CODEC)
					.syncWith(Belay.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private BelayManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BelayManager::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				player.removeAttached(BELAY);
			}
		});
	}

	/** The tied rope, or null. */
	public static Belay get(Player player) {
		return player.getAttached(BELAY);
	}

	public static void set(Player player, List<BlockPos> points, boolean hanging) {
		if (points.isEmpty()) {
			player.removeAttached(BELAY);
			return;
		}

		Belay belay = new Belay(points, hanging);

		if (!belay.equals(get(player))) {
			player.setAttached(BELAY, belay);
		}
	}

	public static void setHanging(Player player, boolean hanging) {
		Belay belay = get(player);

		if (belay != null) {
			set(player, belay.points(), hanging);
		}
	}

	public static void untie(ServerPlayer player, String messageKey) {
		if (get(player) != null) {
			player.removeAttached(BELAY);
			message(player, messageKey);
		}
	}

	/** The rope that would be used: the first one carried, or an empty stack. */
	public static ItemStack findRope(Player player) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);

			if (stack.is(holder -> holder.value() == ModItems.rope())) {
				return stack;
			}
		}

		return ItemStack.EMPTY;
	}

	/** The rope key, when not on the wall: tie, clip into another piton, or untie. */
	public static void ropeKeyOnGround(ServerPlayer player) {
		BlockPos piton = nearestPiton(player);
		Belay belay = get(player);

		if (belay != null) {
			if (piton != null && !belay.points().contains(piton)) {
				clip(player, piton);
			} else {
				untie(player, "message.alpineclimbing.untied");
			}
		} else if (findRope(player).isEmpty()) {
			message(player, "message.alpineclimbing.no_rope");
		} else if (piton == null) {
			message(player, "message.alpineclimbing.no_piton_near");
		} else {
			clip(player, piton);
		}
	}

	/** Ties a carried rope to the piton, or runs the tied rope through it. */
	public static void clip(ServerPlayer player, BlockPos piton) {
		Belay belay = get(player);

		if (belay == null && findRope(player).isEmpty()) {
			return;
		}

		List<BlockPos> points = belay == null ? new ArrayList<>() : new ArrayList<>(belay.points());

		if (points.contains(piton) || points.size() >= Belay.MAX_POINTS) {
			return;
		}

		points.add(piton.immutable());

		if (belay != null && RopeMath.used(player.level(), points, player.position())
				> ModConfig.get().ropeLength + GIVE) {
			message(player, "message.alpineclimbing.rope_end");
			return;
		}

		set(player, points, belay != null && belay.hanging());
		sound(player, SoundEvents.CHAIN_PLACE);
		message(player, belay == null ? "message.alpineclimbing.tied" : "message.alpineclimbing.clipped");
	}

	/** The closest piton within reach of the harness, or null. */
	public static BlockPos nearestPiton(Player player) {
		Vec3 harness = player.position().add(0, RopeMath.HARNESS, 0);
		BlockPos centre = BlockPos.containing(harness);
		BlockPos best = null;
		double bestDistance = REACH * REACH;

		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-3, -3, -3), centre.offset(3, 3, 3))) {
			if (player.level().getBlockState(pos).getBlock() instanceof PitonBlock) {
				double distance = Vec3.atCenterOf(pos).distanceToSqr(harness);

				if (distance <= bestDistance) {
					best = pos.immutable();
					bestDistance = distance;
				}
			}
		}

		return best;
	}

	/** Pitons that are gone leave the rope; without a rope, or dragged far beyond it, it comes undone. */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Belay belay = get(player);

			if (belay == null || !player.isAlive()) {
				continue;
			}

			List<BlockPos> points = new ArrayList<>(belay.points());
			points.removeIf(pos -> player.level().isLoaded(pos)
					&& !(player.level().getBlockState(pos).getBlock() instanceof PitonBlock));

			if (points.isEmpty() || findRope(player).isEmpty() || player.isSpectator()) {
				untie(player, "message.alpineclimbing.untied");
				continue;
			}

			set(player, points, belay.hanging());

			// On the wall the moves themselves respect the length, and a fall is for the rope to catch.
			if (!ClimbingManager.isClimbing(player) && player.onGround()
					&& RopeMath.used(player.level(), points, player.position()) > ModConfig.get().ropeLength + BREAKS_AWAY) {
				untie(player, "message.alpineclimbing.untied_too_far");
			}
		}
	}

	private static void message(ServerPlayer player, String key) {
		player.sendOverlayMessage(Component.translatable(key));
	}

	private static void sound(ServerPlayer player, SoundEvent sound) {
		player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
	}
}
