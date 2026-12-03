package io.github.tomekstawicki.alpineclimbing.climbing;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.network.ClimbSyncPayload;
import io.github.tomekstawicki.alpineclimbing.gear.GearCondition;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaRules;

/**
 * Server side of climbing. The server alone decides when a climb starts, which moves happen and how long
 * they take. The client animates the approved path, and the server checks that it stays on it.
 */
public final class ClimbingManager {
	/** Ticks of the short move that brings the player to the first hold. */
	private static final int ATTACH_TICKS = 8;
	/** How long a short key press is remembered while another move is still running. */
	private static final int PRESS_MEMORY_TICKS = 20;
	/** Client position further than this from the expected one gets corrected. */
	private static final double CORRECTION_DISTANCE = 1.25;
	/** Further than this means something else moved the player (for example a teleport command). */
	private static final double ABORT_DISTANCE = 4.0;
	private static final int JOIN_SYNC_DELAY = 5;
	/** After falling off, the wall cannot be caught again for this long. */
	private static final int REGRAB_DELAY_TICKS = 40;

	/** Random numbers from 0 to 1 that decide slipping; null means the player's own random. For tests. */
	public static DoubleSupplier slipRoll;

	public static final AttachmentType<SavedClimb> SAVED_CLIMB = AttachmentRegistry.create(
			AlpineClimbing.id("climb"), builder -> builder.persistent(SavedClimb.CODEC));

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/** Server tick until which a player who fell cannot grab again. */
	private static final Map<UUID, Integer> FELL_UNTIL = new HashMap<>();

	private static final class Session {
		final ServerLevel level;
		final Direction face;
		BlockPos anchor;
		ClimbRules.Move move;
		int moveTicks;
		int elapsed;
		int pause;
		ClimbDirection held = ClimbDirection.NONE;
		ClimbDirection pressed = ClimbDirection.NONE;
		int pressedTicks;
		/** Set after a refused move so that the message is not repeated every tick. */
		boolean stalled;
		int syncDelay;
		/** Stamina still to be paid for the current move, per tick. */
		float costPerTick;
		/** Tick of the current move at which the hand slips, or 0. */
		int slipAt;
		/** Counts strikes so that the two axes take turns. */
		int strikes;
		/** A piece of gear broke during this climb: that is the reason to give if it ends in a fall. */
		boolean gearBroke;

		Session(ServerLevel level, BlockPos anchor, Direction face) {
			this.level = level;
			this.anchor = anchor;
			this.face = face;
		}

		Vec3 expectedPosition() {
			if (move == null) {
				return ClimbGeometry.hangingPosition(anchor, face);
			}

			return ClimbGeometry.along(move.path(), (double) elapsed / moveTicks);
		}
	}

	private ClimbingManager() {
	}

	public static void register() {
		// Right-clicking a wall with an ice axe in the main hand grabs it. Right-clicking the top of a
		// ledge next to a drop climbs down over the edge.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator()
					|| !player.getMainHandItem().is(holder -> holder.value() == ModItems.iceAxe())) {
				return InteractionResult.PASS;
			}

			BlockPos target = hit.getBlockPos();
			Direction side = hit.getDirection();

			if (side == Direction.UP) {
				target = ClimbRules.ledgeAt(level, target);
				side = ClimbRules.isAbove(player, target)
						? ClimbRules.findEdge(level, target, hit.getLocation())
						: null;
			}

			if (side == null || ClimbingSurfaces.classify(level, target, side) == SurfaceType.NONE) {
				return InteractionResult.PASS;
			}

			if (player instanceof ServerPlayer serverPlayer) {
				tryStart(serverPlayer, target, side);
			}

			return InteractionResult.SUCCESS;
		});

		ServerTickEvents.END_SERVER_TICK.register(ClimbingManager::tick);
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> restore(listener.getPlayer()));
		// Only forget the running state: the saved climb stays with the player data.
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> SESSIONS.remove(listener.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SESSIONS.clear();
			FELL_UNTIL.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				stop(player, null);
			}
		});
	}

	public static boolean isClimbing(ServerPlayer player) {
		return SESSIONS.containsKey(player.getUUID());
	}

	public static void tryStart(ServerPlayer player, BlockPos anchor, Direction face) {
		if (isClimbing(player)) {
			return;
		}

		if (FELL_UNTIL.getOrDefault(player.getUUID(), 0) > player.level().getServer().getTickCount()) {
			return;
		}

		ClimbRules.Move move = ClimbRules.planStart(player.level(), player, anchor, face, ClimbingSurfaces.NATURAL_HOLDS);

		if (move.type() == ClimbRules.MoveType.BLOCKED) {
			player.sendOverlayMessage(move.refusal().message());
			return;
		}

		Session session = new Session(player.level(), anchor, face);
		SESSIONS.put(player.getUUID(), session);
		player.setAttached(SAVED_CLIMB, new SavedClimb(anchor, face));
		// Going over an edge is a long movement, as slow as pulling up over it.
		int ticks = ClimbRules.isAbove(player, anchor) ? ModConfig.get().easyMoveTicks * 2 : ATTACH_TICKS;
		beginMove(player, session, move, ticks, 0.0f);
	}

	public static void input(ServerPlayer player, ClimbDirection direction) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null || session.held == direction) {
			return;
		}

		session.held = direction;
		session.stalled = false;

		if (direction != ClimbDirection.NONE) {
			session.pressed = direction;
			session.pressedTicks = PRESS_MEMORY_TICKS;
		}
	}

	/** Ends the climb; normal physics (including vanilla fall damage) take over. */
	public static void stop(ServerPlayer player, Refusal reason) {
		boolean wasClimbing = SESSIONS.remove(player.getUUID()) != null;
		player.removeAttached(SAVED_CLIMB);

		if (wasClimbing) {
			send(player, ClimbSyncPayload.stopped());

			if (reason != null) {
				player.sendOverlayMessage(reason.message());
			}
		}
	}

	private static void restore(ServerPlayer player) {
		SavedClimb saved = player.getAttached(SAVED_CLIMB);

		if (saved == null) {
			return;
		}

		Vec3 position = ClimbGeometry.hangingPosition(saved.anchor(), saved.face());

		if (!player.isAlive() || holdingRefusal(player, saved.anchor(), saved.face()) != null
				|| !ClimbRules.isPathFree(player.level(), player, List.of(position, position))) {
			player.removeAttached(SAVED_CLIMB);
			return;
		}

		Session session = new Session(player.level(), saved.anchor(), saved.face());
		session.syncDelay = JOIN_SYNC_DELAY;
		SESSIONS.put(player.getUUID(), session);
		player.connection.teleport(position.x, position.y, position.z, ClimbGeometry.wallYaw(saved.face()), player.getXRot());
	}

	/** Why the held block can no longer be held, or null. */
	private static Refusal holdingRefusal(ServerPlayer player, BlockPos pos, Direction face) {
		SurfaceType type = ClimbingSurfaces.classify(player.level(), pos, face);

		if (type.isIce()) {
			return GearManager.hasCrampons(player) ? null : Refusal.NEEDS_CRAMPONS;
		}

		return type.isRock() ? null : Refusal.LOST_GRIP;
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Session>> iterator = SESSIONS.entrySet().iterator();
		Map<ServerPlayer, Refusal> ended = new HashMap<>();

		while (iterator.hasNext()) {
			Map.Entry<UUID, Session> entry = iterator.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());

			if (player == null) {
				iterator.remove();
				continue;
			}

			Session session = entry.getValue();
			Refusal end = tickSession(player, session);

			if (end != null) {
				ended.put(player, end);
			} else if (session.move != null && session.elapsed >= session.moveTicks
					&& session.move.type() != ClimbRules.MoveType.STEP) {
				// Reached the top or the ground: a normal end, the client finishes on its own.
				iterator.remove();
				player.removeAttached(SAVED_CLIMB);
			} else if (session.move != null && session.elapsed >= session.moveTicks) {
				session.anchor = session.move.anchor();
				session.move = null;
				session.pause = ModConfig.get().movePauseTicks;
				player.setAttached(SAVED_CLIMB, new SavedClimb(session.anchor, session.face));
			}
		}

		ended.forEach((player, reason) -> {
			if (reason == Refusal.SLIPPED || reason == Refusal.EXHAUSTED) {
				FELL_UNTIL.put(player.getUUID(), server.getTickCount() + REGRAB_DELAY_TICKS);
			}

			stop(player, reason);
		});
	}

	/** Advances one session and returns a reason when the player loses the wall. */
	private static Refusal tickSession(ServerPlayer player, Session session) {
		if (player.level() != session.level || !ClimbRules.canBeClimbing(player)) {
			return Refusal.LOST_GRIP;
		}

		if (!ClimbRules.hasTwoAxes(player)) {
			return session.gearBroke ? Refusal.GEAR_BROKE : Refusal.NEEDS_TWO_AXES;
		}

		BlockPos holding = session.move == null ? session.anchor : session.move.anchor();

		Refusal surface = holdingRefusal(player, holding, session.face);

		if (surface != null) {
			return session.gearBroke ? Refusal.GEAR_BROKE : surface;
		}

		player.resetFallDistance();

		if (session.syncDelay > 0) {
			if (--session.syncDelay == 0) {
				Vec3 position = ClimbGeometry.hangingPosition(session.anchor, session.face);
				send(player, ClimbSyncPayload.moving(session.face, List.of(position), 0, false));
			}

			return null;
		}

		if (session.move != null) {
			session.elapsed++;
		}

		if (!player.isCreative()) {
			Refusal fall = spendStamina(player, session);

			if (fall != null) {
				return fall;
			}
		}

		Vec3 expected = session.expectedPosition();
		double error = player.position().distanceTo(expected);

		if (error > ABORT_DISTANCE) {
			return Refusal.LOST_GRIP;
		}

		if (error > CORRECTION_DISTANCE) {
			player.connection.teleport(expected.x, expected.y, expected.z, player.getYRot(), player.getXRot());
		}

		if (session.pressedTicks > 0 && --session.pressedTicks == 0) {
			session.pressed = ClimbDirection.NONE;
		}

		if (session.move == null) {
			if (session.pause > 0) {
				session.pause--;
			} else {
				startNextMove(player, session);
			}
		}

		return null;
	}

	/** Pays for hanging and for the current move; returns why the player falls off, or null. */
	private static Refusal spendStamina(ServerPlayer player, Session session) {
		float before = StaminaManager.get(player);
		float cost = (float) (ModConfig.get().staminaHangDrainPerSecond / 20.0);

		if (session.move != null && session.elapsed <= session.moveTicks) {
			cost += session.costPerTick;
		}

		float after = before - cost;
		StaminaManager.set(player, after);

		if (after <= 0.0f) {
			return Refusal.EXHAUSTED;
		}

		if (session.move != null && session.slipAt > 0 && session.elapsed >= session.slipAt) {
			return Refusal.SLIPPED;
		}

		if (before >= StaminaRules.CRITICAL && after < StaminaRules.CRITICAL) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.critical"));
		} else if (before >= StaminaRules.TIRED && after < StaminaRules.TIRED) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.tired"));
		}

		return null;
	}

	private static void startNextMove(ServerPlayer player, Session session) {
		boolean fresh = session.pressed != ClimbDirection.NONE;
		ClimbDirection direction = fresh ? session.pressed : session.held;

		if (direction == ClimbDirection.NONE || (!fresh && session.stalled)) {
			return;
		}

		session.pressed = ClimbDirection.NONE;
		session.pressedTicks = 0;
		ClimbRules.Move move = ClimbRules.planMove(session.level, player, session.anchor, session.face,
				direction, ClimbingSurfaces.NATURAL_HOLDS);

		if (move.type() == ClimbRules.MoveType.BLOCKED) {
			session.stalled = true;
			player.sendOverlayMessage(move.refusal().message());
			return;
		}

		// A difficult hold needs a deliberate new press; just holding the key is not enough.
		if (move.hold() == HoldQuality.HARD && !fresh) {
			session.stalled = true;
			player.sendOverlayMessage(Refusal.PRESS_AGAIN.message());
			return;
		}

		session.stalled = false;
		ModConfig config = ModConfig.get();
		int ticks = move.hold() == HoldQuality.HARD ? config.hardMoveTicks : config.easyMoveTicks;

		if (move.type() == ClimbRules.MoveType.TOP_OUT) {
			ticks *= 2;
		}

		float cost = 0.0f;
		boolean slips = false;

		// Stepping down onto the ground is free.
		if (!player.isCreative() && move.type() != ClimbRules.MoveType.DISMOUNT) {
			float stamina = StaminaManager.get(player);
			ticks = (int) Math.round(ticks * StaminaRules.slowdown(stamina));
			SurfaceType target = ClimbingSurfaces.classify(session.level, move.anchor(), session.face);
			boolean ice = target.isIce()
					|| ClimbingSurfaces.classify(session.level, session.anchor, session.face).isIce();
			cost = StaminaRules.moveCost(config, move.hold(), direction);

			if (ice) {
				cost *= (float) config.staminaIceCostFactor;
			}

			// The state of the gear before this strike decides whether it lets the climber down.
			float chance = StaminaRules.slipChance(config, stamina, move.hold())
					+ GearCondition.slipChance(config, worstGear(player, ice), move.hold());
			double roll = slipRoll != null ? slipRoll.getAsDouble() : player.getRandom().nextFloat();
			slips = chance > 0.0f && roll < chance;
			wearGear(player, session, target, ice);
		}

		beginMove(player, session, move, ticks, cost);
		// The hand gives way halfway to the new hold.
		session.slipAt = slips ? Math.max(1, ticks / 2) : 0;
	}

	/** Share of durability left on the most worn piece of gear in use. */
	public static float worstGear(Player player, boolean ice) {
		float worst = Math.min(GearCondition.left(player.getMainHandItem()), GearCondition.left(player.getOffhandItem()));
		return ice ? Math.min(worst, GearCondition.left(GearManager.crampons(player))) : worst;
	}

	/** One axe strikes for each move; hard material wears it twice as fast. Crampons wear on ice. */
	private static void wearGear(ServerPlayer player, Session session, SurfaceType target, boolean ice) {
		EquipmentSlot slot = session.strikes++ % 2 == 0 ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		ItemStack axe = player.getItemBySlot(slot);
		float before = GearCondition.left(axe);
		axe.hurtAndBreak(target == SurfaceType.HARD_ROCK || target == SurfaceType.HARD_ICE ? 2 : 1, player, slot);

		session.gearBroke |= axe.isEmpty();

		if (before >= GearCondition.WORN && !axe.isEmpty() && GearCondition.left(axe) < GearCondition.WORN) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.axe_worn"));
		}

		if (ice) {
			float cramponsBefore = GearCondition.left(GearManager.crampons(player));
			GearManager.damageCrampons(player, 1);
			session.gearBroke |= !GearManager.hasCrampons(player);

			if (cramponsBefore >= GearCondition.WORN && GearManager.hasCrampons(player)
					&& GearCondition.left(GearManager.crampons(player)) < GearCondition.WORN) {
				player.sendOverlayMessage(Component.translatable("message.alpineclimbing.crampons_worn"));
			}
		}
	}

	private static void beginMove(ServerPlayer player, Session session, ClimbRules.Move move, int ticks, float cost) {
		session.costPerTick = cost / ticks;
		session.slipAt = 0;
		session.move = move;
		session.moveTicks = ticks;
		session.elapsed = 0;
		send(player, ClimbSyncPayload.moving(session.face, move.path(), ticks, move.type() != ClimbRules.MoveType.STEP));
	}

	private static void send(ServerPlayer player, ClimbSyncPayload payload) {
		if (ServerPlayNetworking.canSend(player, ClimbSyncPayload.TYPE)) {
			ServerPlayNetworking.send(player, payload);
		}
	}
}
