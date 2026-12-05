package io.github.tomekstawicki.alpineclimbing.climbing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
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
import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;
import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeRules;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.network.ClimbSyncPayload;
import io.github.tomekstawicki.alpineclimbing.gear.GearCondition;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModBlocks;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.rope.Belay;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.rope.PitonBlock;
import io.github.tomekstawicki.alpineclimbing.rope.RopeMath;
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

	/** Ways of losing the wall that a tied rope catches. */
	private static final Set<Refusal> FALLS = Set.of(Refusal.SLIPPED, Refusal.EXHAUSTED, Refusal.RELEASED,
			Refusal.LOST_GRIP, Refusal.NEEDS_TWO_AXES, Refusal.NEEDS_CRAMPONS, Refusal.GEAR_BROKE);
	/** Ticks per block when sliding down a rope and when climbing back up it. */
	private static final int ROPE_DOWN_TICKS = 8;
	private static final int ROPE_UP_TICKS = 40;

	/** A tied player on foot is caught once this far below the last footing... */
	private static final double FOOT_CATCH_AFTER = 1.5;
	/** ...but only over a drop deeper than this: smaller steps down are harmless. */
	private static final double HARMLESS_DROP = 3.5;
	/** Further than this in one tick is a teleport, not a fall. */
	private static final double TELEPORT = 8.0;
	/** A right-click this long after the previous one is a new click, not a held button. */
	private static final int CLICK_GAP_TICKS = 6;
	/** Time to press the release key again and unclip from the rope. */
	private static final int UNCLIP_TICKS = 60;

	/** Where a tied player on foot last stood; a NaN height means that this fall is not to be caught. */
	private record Footing(double height, Vec3 seen) {
	}

	private static final Map<UUID, Footing> FOOTING = new HashMap<>();

	private enum Mode {
		WALL,
		/** Dropping until the rope comes tight. */
		CATCH,
		/** Weight on the rope. */
		ROPE
	}

	private static final class Session {
		Mode mode = Mode.WALL;
		/** The rope key was pressed during a move: sit on the rope when it ends. */
		boolean wantsRope;
		/** The piton key was pressed during a move: hammer when it ends. */
		boolean wantsPiton;
		/** Server tick of the last right-click on the wall. */
		int lastClick;
		/** Until this server tick a second press of the release key unclips from the rope. */
		int unclipUntil;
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

			// Already on the wall: the right button hammers a piton.
			if (player instanceof ServerPlayer serverPlayer && isClimbing(serverPlayer)) {
				clickWall(serverPlayer);
				return InteractionResult.SUCCESS;
			}

			BlockPos target = hit.getBlockPos();
			Direction side = hit.getDirection();
			BlockState clicked = level.getBlockState(target);

			// A piton is in the way of the crosshair: use the wall it sits in.
			if (clicked.getBlock() instanceof PitonBlock) {
				side = clicked.getValue(PitonBlock.FACING);
				target = target.relative(side.getOpposite());
			}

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
			FOOTING.clear();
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
		session.lastClick = player.level().getServer().getTickCount();
		SESSIONS.put(player.getUUID(), session);
		player.setAttached(SAVED_CLIMB, new SavedClimb(anchor, face, false));
		BelayManager.setHanging(player, false);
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
			BelayManager.setHanging(player, false);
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

		boolean onRope = saved.onRope() && BelayManager.get(player) != null;

		if (!player.isAlive() || !onRope && holdingRefusal(player, saved.anchor(), saved.face()) != null
				|| !ClimbRules.isPathFree(player.level(), player, List.of(position, position))) {
			player.removeAttached(SAVED_CLIMB);
			return;
		}

		Session session = new Session(player.level(), saved.anchor(), saved.face());
		session.syncDelay = JOIN_SYNC_DELAY;
		session.mode = onRope ? Mode.ROPE : Mode.WALL;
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
				BelayManager.setHanging(player, false);
				clipPassedPitons(player, session.move.anchor(), session.face);
			} else if (session.move != null && session.elapsed >= session.moveTicks) {
				session.anchor = session.move.anchor();
				session.move = null;
				session.pause = ModConfig.get().movePauseTicks;

				if (session.mode == Mode.CATCH) {
					session.mode = Mode.ROPE;
				} else if (session.mode == Mode.ROPE) {
					session.pause = 0;
				} else {
					clipPassedPitons(player, session.anchor, session.face);
				}

				if (session.wantsPiton) {
					session.wantsPiton = false;
					hammerPiton(player);
				}

				if (session.wantsRope) {
					session.wantsRope = false;
					sitOnRope(player, session);
				}

				player.setAttached(SAVED_CLIMB,
						new SavedClimb(session.anchor, session.face, session.mode != Mode.WALL));
			}
		}

		ended.forEach((player, reason) -> {
			if (reason == Refusal.SLIPPED || reason == Refusal.EXHAUSTED) {
				FELL_UNTIL.put(player.getUUID(), server.getTickCount() + REGRAB_DELAY_TICKS);
			}

			fall(player, reason);
		});

		catchFallsOnFoot(server);
	}

	/** Advances one session and returns a reason when the player loses the wall. */
	private static Refusal tickSession(ServerPlayer player, Session session) {
		if (player.level() != session.level || !ClimbRules.canBeClimbing(player)) {
			return Refusal.LOST_GRIP;
		}

		if (session.mode != Mode.WALL) {
			return tickRope(player, session);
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
		float cost = (float) (ModConfig.get().staminaHangDrainPerSecond / 20.0) * AltitudeManager.drainFactor(player);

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

		Belay belay = BelayManager.get(player);

		if (belay != null && move.type() != ClimbRules.MoveType.DISMOUNT && RopeMath.used(session.level, belay.points(),
				move.path().getLast()) > ModConfig.get().ropeLength) {
			session.stalled = true;
			player.sendOverlayMessage(Refusal.ROPE_END.message());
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
			ticks = (int) Math.round(ticks * StaminaRules.slowdown(stamina) * AltitudeManager.speedFactor(player));
			SurfaceType target = ClimbingSurfaces.classify(session.level, move.anchor(), session.face);
			boolean ice = target.isIce()
					|| ClimbingSurfaces.classify(session.level, session.anchor, session.face).isIce();
			cost = StaminaRules.moveCost(config, move.hold(), direction) * AltitudeManager.drainFactor(player);

			if (ice) {
				cost *= (float) config.staminaIceCostFactor;
			}

			// The state of the gear before this strike decides whether it lets the climber down.
			float chance = StaminaRules.slipChance(config, stamina, move.hold())
					+ GearCondition.slipChance(config, worstGear(player, ice), move.hold())
					+ (move.hold() == HoldQuality.HARD
							? AltitudeRules.coldSlipChance(config, AltitudeManager.condition(player).coldLevel()) : 0.0f);
			double roll = slipRoll != null ? slipRoll.getAsDouble() : player.getRandom().nextFloat();
			slips = chance > 0.0f && roll < chance;
			wearGear(player, session, target, ice);
		}

		beginMove(player, session, move, ticks, cost);
		// The hand gives way halfway to the new hold.
		session.slipAt = slips ? Math.max(1, ticks / 2) : 0;
	}

	// ---- Rope ----

	/** Losing the wall: a tied rope may catch the climber, otherwise normal physics take over. */
	private static void fall(ServerPlayer player, Refusal reason) {
		Session session = SESSIONS.get(player.getUUID());

		boolean tiedFall = session != null && session.mode == Mode.WALL && FALLS.contains(reason)
				&& BelayManager.get(player) != null;

		if (tiedFall && catchFall(player, session)) {
			return;
		}

		stop(player, reason);

		if (tiedFall && ClimbRules.groundWithin(player.level(), player, player.position(), HARMLESS_DROP) == null) {
			missed(player);
		}
	}

	/** The rope cannot stop this fall before the ground does. */
	private static void missed(ServerPlayer player) {
		FOOTING.put(player.getUUID(), new Footing(Double.NaN, player.position()));
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.rope_missed"));
	}

	/** The release key: let go of the wall. */
	public static void release(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null) {
			return;
		}

		if (session.mode == Mode.ROPE) {
			int now = session.level.getServer().getTickCount();

			if (now < session.unclipUntil) {
				stop(player, null);
				BelayManager.untie(player, "message.alpineclimbing.untied");
			} else {
				session.unclipUntil = now + UNCLIP_TICKS;
				player.sendOverlayMessage(Component.translatable("message.alpineclimbing.unclip_again",
						Component.keybind("key.alpineclimbing.release")));
			}
		} else if (session.mode == Mode.WALL) {
			fall(player, Refusal.RELEASED);
		}
	}

	/** True while the climber's weight is on the rope, including the drop before it comes tight. */
	public static boolean isOnRope(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());
		return session != null && session.mode != Mode.WALL;
	}

	private static boolean catchFall(ServerPlayer player, Session session) {
		Belay belay = BelayManager.get(player);

		if (belay == null || player.level() != session.level || !ClimbRules.canBeClimbing(player)
				|| BelayManager.findRope(player).isEmpty()) {
			return false;
		}

		Vec3 feet = session.expectedPosition();
		Vec3 column = ClimbGeometry.hangingPosition(session.anchor, session.face);
		Vec3 start = new Vec3(column.x, feet.y, column.z);

		if (!ClimbRules.isPathFree(session.level, player, List.of(feet, start))) {
			return false;
		}

		List<BlockPos> points = new ArrayList<>(belay.points());

		while (!points.isEmpty()) {
			BlockPos protection = points.getLast();
			RopeMath.Catch result = RopeMath.planCatch(session.level, player, start, protection);

			if (!result.caught()) {
				// Hit the ground or a ledge first. The rope stays tied.
				return false;
			}

			if (!loadPiton(session.level, protection, RopeMath.pitonWear(result.distance()))) {
				pullOut(player, points);
				continue;
			}

			BlockPos anchor = new BlockPos(session.anchor.getX(), Mth.floor(result.endY()) + 1,
					session.anchor.getZ());
			return hang(player, session, points, anchor,
					List.of(feet, start, new Vec3(column.x, result.endY(), column.z)), result.distance());
		}

		return false;
	}

	private static void pullOut(ServerPlayer player, List<BlockPos> points) {
		points.removeLast();
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.piton_pulled"));
		BelayManager.set(player, points, false);
	}

	/** The rope comes tight at the end of the path; false when it breaks. */
	private static boolean hang(ServerPlayer player, Session session, List<BlockPos> points, BlockPos anchor,
			List<Vec3> path, double distance) {
		ItemStack rope = BelayManager.findRope(player);
		rope.hurtAndBreak(RopeMath.ropeWear(distance), session.level, player,
				item -> player.sendOverlayMessage(Component.translatable("message.alpineclimbing.rope_broke")));

		if (rope.isEmpty()) {
			player.removeAttached(BelayManager.BELAY);
			return false;
		}

		int ticks = Math.max(4, (int) Math.ceil(Math.sqrt(2.0 * distance / 0.06)));

		BelayManager.set(player, points, true);
		session.mode = Mode.CATCH;
		session.anchor = anchor;
		session.stalled = false;
		session.wantsRope = false;
		session.wantsPiton = false;
		session.pressed = ClimbDirection.NONE;
		beginMove(player, session, new ClimbRules.Move(ClimbRules.MoveType.STEP, null, anchor, path,
				HoldQuality.EASY), ticks, 0.0f);
		player.setAttached(SAVED_CLIMB, new SavedClimb(anchor, session.face, true));
		player.resetFallDistance();
		playSound(player, SoundEvents.LEAD_BREAK);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.caught"));

		// Last, because it can kill.
		float damage = RopeMath.damage(ModConfig.get(), distance);

		if (damage > 0 && !player.isCreative()) {
			player.hurtServer(session.level, player.damageSources().fall(), damage);
		}

		return true;
	}

	/** Watches tied players who are not climbing: the rope also holds a fall from a ledge or a summit. */
	private static void catchFallsOnFoot(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();

			if (!player.isAlive() || SESSIONS.containsKey(id) || BelayManager.get(player) == null) {
				FOOTING.remove(id);
				continue;
			}

			Vec3 position = player.position();
			Footing footing = FOOTING.get(id);

			if (footing == null || player.onGround() || player.onClimbable() || !ClimbRules.canBeClimbing(player)
					|| position.distanceTo(footing.seen()) > TELEPORT) {
				FOOTING.put(id, new Footing(position.y, position));
				continue;
			}

			double top = footing.height();
			FOOTING.put(id, new Footing(top, position));

			// False for NaN as well.
			if (!(top - position.y >= FOOT_CATCH_AFTER)) {
				continue;
			}

			double harmless = position.y - (top - HARMLESS_DROP);

			if (harmless > 0 && ClimbRules.groundWithin(player.level(), player, position, harmless) != null) {
				continue;
			}

			if (!catchOnFoot(player, top)) {
				missed(player);
			}
		}
	}

	/** Where a falling player ends up on the rope: next to a close wall, or free in the air. */
	private record Spot(BlockPos column, Direction face, double score) {
	}

	private static Spot hangingSpot(ServerPlayer player) {
		Vec3 position = player.position();
		BlockPos centre = BlockPos.containing(position);
		Spot best = null;

		for (Direction face : Direction.Plane.HORIZONTAL) {
			for (int x = -3; x <= 3; x++) {
				for (int z = -3; z <= 3; z++) {
					BlockPos anchor = centre.offset(x, 0, z).relative(face.getOpposite());
					Vec3 hanging = ClimbGeometry.hangingPosition(anchor, face);
					Vec3 beside = new Vec3(hanging.x, position.y, hanging.z);
					double distance = beside.distanceTo(position);

					if (distance > 3.0) {
						continue;
					}

					boolean wall = ClimbingSurfaces.classify(player.level(), anchor, face) != SurfaceType.NONE
							|| ClimbingSurfaces.classify(player.level(), anchor.below(), face) != SurfaceType.NONE;
					// A wall within a short swing is better than the nearest empty air.
					double score = distance + (wall ? 0.0 : 4.0);

					if ((best == null || score < best.score())
							&& ClimbRules.isPathFree(player.level(), player, List.of(position, beside))) {
						best = new Spot(anchor, face, score);
					}
				}
			}
		}

		return best;
	}

	private static boolean catchOnFoot(ServerPlayer player, double top) {
		Belay belay = BelayManager.get(player);
		Spot spot = hangingSpot(player);

		if (spot == null || BelayManager.findRope(player).isEmpty()) {
			return false;
		}

		ServerLevel level = player.level();
		Vec3 position = player.position();
		Vec3 hanging = ClimbGeometry.hangingPosition(spot.column(), spot.face());
		Vec3 start = new Vec3(hanging.x, position.y, hanging.z);
		List<BlockPos> points = new ArrayList<>(belay.points());

		while (!points.isEmpty()) {
			BlockPos protection = points.getLast();
			double endY = RopeMath.footCatchHeight(level, player, points, start, top, ModConfig.get().ropeLength);

			if (Double.isNaN(endY)) {
				return false;
			}

			double distance = top - endY;

			if (!loadPiton(level, protection, RopeMath.pitonWear(distance))) {
				pullOut(player, points);
				continue;
			}

			BlockPos anchor = new BlockPos(spot.column().getX(), Mth.floor(endY) + 1, spot.column().getZ());
			Session session = new Session(level, anchor, spot.face());
			SESSIONS.put(player.getUUID(), session);

			if (!hang(player, session, points, anchor,
					List.of(position, start, new Vec3(start.x, endY, start.z)), distance)) {
				// The rope broke: there is nothing to hang on.
				SESSIONS.remove(player.getUUID());
				return false;
			}

			// The fall damage of the jerk may have killed, which ends the session by itself.
			return true;
		}

		return false;
	}

	/** Puts the shock of a fall on a piton; false when it pulls out. */
	private static boolean loadPiton(ServerLevel level, BlockPos pos, int wear) {
		BlockState state = level.getBlockState(pos);

		if (!(state.getBlock() instanceof PitonBlock)) {
			return false;
		}

		int worn = state.getValue(PitonBlock.WEAR) + wear;

		if (worn > PitonBlock.MAX_WEAR) {
			level.destroyBlock(pos, false);
			return false;
		}

		level.setBlock(pos, state.setValue(PitonBlock.WEAR, worn), Block.UPDATE_ALL);
		return true;
	}

	private static Refusal tickRope(ServerPlayer player, Session session) {
		if (BelayManager.get(player) == null) {
			return Refusal.LOST_GRIP;
		}

		player.resetFallDistance();
		// A free-hanging climber touches nothing; the server must not take this for flying.
		player.connection.resetFlyingTicks();

		if (session.syncDelay > 0) {
			if (--session.syncDelay == 0) {
				send(player, ClimbSyncPayload.moving(session.face,
						List.of(ClimbGeometry.hangingPosition(session.anchor, session.face)), 0, false));
			}

			return null;
		}

		if (session.move != null) {
			session.elapsed++;
		}

		Vec3 expected = session.expectedPosition();
		double error = player.position().distanceTo(expected);

		if (session.mode == Mode.ROPE) {
			if (error > ABORT_DISTANCE) {
				return Refusal.LOST_GRIP;
			}

			ModConfig config = ModConfig.get();
			float stamina = StaminaManager.get(player);

			// Hanging in the harness rests a little, never as much as standing on a ledge.
			if (stamina < config.ropeRestLimit) {
				StaminaManager.set(player, (float) Math.min(config.ropeRestLimit,
						stamina + config.staminaRegenPerSecond / 4.0 / 20.0 * AltitudeManager.regenFactor(player)));
			}
		}

		if (error > CORRECTION_DISTANCE && session.mode == Mode.ROPE) {
			player.connection.teleport(expected.x, expected.y, expected.z, player.getYRot(), player.getXRot());
		}

		if (session.pressedTicks > 0 && --session.pressedTicks == 0) {
			session.pressed = ClimbDirection.NONE;
		}

		if (session.move == null && session.mode == Mode.ROPE) {
			startRopeMove(player, session);
		}

		return null;
	}

	/** Down the rope freely, or slowly and with effort back up it. */
	private static void startRopeMove(ServerPlayer player, Session session) {
		boolean fresh = session.pressed != ClimbDirection.NONE;
		ClimbDirection direction = fresh ? session.pressed : session.held;

		if (direction != ClimbDirection.UP && direction != ClimbDirection.DOWN || !fresh && session.stalled) {
			return;
		}

		session.pressed = ClimbDirection.NONE;
		Belay belay = BelayManager.get(player);
		Vec3 from = ClimbGeometry.hangingPosition(session.anchor, session.face);
		boolean up = direction == ClimbDirection.UP;

		if (!up) {
			Vec3 ground = ClimbRules.groundWithin(session.level, player, from, 1.0);

			if (ground != null) {
				beginMove(player, session, new ClimbRules.Move(ClimbRules.MoveType.DISMOUNT, null, session.anchor,
						List.of(from, ground), HoldQuality.EASY), ROPE_DOWN_TICKS, 0.0f);
				return;
			}
		}

		// At the edge of a ledge the rope can be used to pull up over it.
		if (up) {
			ClimbRules.Move over = ClimbRules.planMove(session.level, player, session.anchor, session.face,
					ClimbDirection.UP, ClimbingSurfaces.NATURAL_HOLDS);

			if (over.type() == ClimbRules.MoveType.TOP_OUT) {
				beginMove(player, session, over, ROPE_UP_TICKS * 2, 0.0f);
				return;
			}
		}

		BlockPos next = up ? session.anchor.above() : session.anchor.below();
		Vec3 to = ClimbGeometry.hangingPosition(next, session.face);
		Refusal refusal = null;

		if (up && to.y + RopeMath.HARNESS > RopeMath.point(session.level, belay.protection()).y + 0.5) {
			refusal = Refusal.AT_PROTECTION;
		} else if (!up && RopeMath.used(session.level, belay.points(), to) > ModConfig.get().ropeLength) {
			refusal = Refusal.ROPE_END;
		} else if (!ClimbRules.isPathFree(session.level, player, List.of(from, to))) {
			refusal = Refusal.NO_SPACE;
		}

		float cost = up && !player.isCreative()
				? (float) ModConfig.get().staminaHardMoveCost * AltitudeManager.drainFactor(player) : 0.0f;

		if (refusal == null && StaminaManager.get(player) < cost) {
			refusal = Refusal.TOO_TIRED;
		}

		if (refusal != null) {
			session.stalled = true;
			player.sendOverlayMessage(refusal.message());
			return;
		}

		if (cost > 0) {
			StaminaManager.set(player, StaminaManager.get(player) - cost);
		}

		beginMove(player, session, new ClimbRules.Move(ClimbRules.MoveType.STEP, null, next, List.of(from, to),
				HoldQuality.EASY), up ? ROPE_UP_TICKS : ROPE_DOWN_TICKS, 0.0f);
	}

	/** The rope key on the wall or rope: sit on the rope, or take hold of the wall again. */
	public static void ropeKey(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null) {
			BelayManager.ropeKeyOnGround(player);
			return;
		}

		if (session.mode == Mode.CATCH || session.syncDelay > 0) {
			return;
		}

		if (session.mode == Mode.WALL) {
			if (BelayManager.get(player) == null) {
				BlockPos piton = BelayManager.nearestPiton(player);

				if (BelayManager.findRope(player).isEmpty()) {
					player.sendOverlayMessage(Component.translatable("message.alpineclimbing.no_rope"));
				} else if (piton == null) {
					player.sendOverlayMessage(Component.translatable("message.alpineclimbing.no_piton_near"));
				} else {
					BelayManager.clip(player, piton);
				}
			} else if (session.move != null) {
				session.wantsRope = true;
			} else {
				sitOnRope(player, session);
				player.setAttached(SAVED_CLIMB, new SavedClimb(session.anchor, session.face, true));
			}
		} else if (session.move == null) {
			grabFromRope(player, session);
		}
	}

	private static void sitOnRope(ServerPlayer player, Session session) {
		if (BelayManager.get(player) == null) {
			return;
		}

		session.mode = Mode.ROPE;
		session.stalled = false;
		BelayManager.setHanging(player, true);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.on_rope"));
	}

	private static void grabFromRope(ServerPlayer player, Session session) {
		Refusal refusal;

		if (FELL_UNTIL.getOrDefault(player.getUUID(), 0) > session.level.getServer().getTickCount()) {
			return;
		} else if (!ClimbRules.hasTwoAxes(player)) {
			refusal = Refusal.NEEDS_TWO_AXES;
		} else if (!player.isCreative() && StaminaManager.get(player) < StaminaRules.MIN_TO_GRAB) {
			refusal = Refusal.TOO_TIRED;
		} else {
			refusal = ClimbRules.surfaceRefusal(session.level, session.anchor, session.face,
					ClimbingSurfaces.NATURAL_HOLDS, GearManager.hasCrampons(player));
		}

		if (refusal != null) {
			player.sendOverlayMessage(refusal.message());
			return;
		}

		session.mode = Mode.WALL;
		session.stalled = false;
		session.pause = ModConfig.get().movePauseTicks;
		BelayManager.setHanging(player, false);
		player.setAttached(SAVED_CLIMB, new SavedClimb(session.anchor, session.face, false));
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.grabbed"));
	}

	/** A right-click while on the wall; holding the button down counts only once. */
	private static void clickWall(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());
		int now = player.level().getServer().getTickCount();
		boolean fresh = now - session.lastClick > CLICK_GAP_TICKS;
		session.lastClick = now;

		if (fresh) {
			hammerPiton(player);
		}
	}

	/** The piton key: hammer a piton into the wall at the hands and clip the rope into it. */
	public static void hammerPiton(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.piton_by_hand"));
			return;
		}

		if (session.mode == Mode.CATCH || session.syncDelay > 0) {
			return;
		}

		if (session.move != null) {
			// Remembered until the hand is on the next hold.
			session.wantsPiton = true;
			return;
		}

		BlockPos pos = session.anchor.relative(session.face);
		BlockState present = session.level.getBlockState(pos);

		if (present.getBlock() instanceof PitonBlock) {
			BelayManager.clip(player, pos);
			return;
		}

		BlockState piton = ModBlocks.piton().defaultBlockState().setValue(PitonBlock.FACING, session.face);

		if (!present.canBeReplaced() || !present.getFluidState().isEmpty() || !piton.canSurvive(session.level, pos)) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.no_piton_here"));
			return;
		}

		ItemStack carried = ItemStack.EMPTY;

		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (player.getInventory().getItem(slot).is(holder -> holder.value() == ModItems.piton())) {
				carried = player.getInventory().getItem(slot);
				break;
			}
		}

		float cost = (float) ModConfig.get().pitonStaminaCost;

		if (!player.isCreative()) {
			if (carried.isEmpty()) {
				player.sendOverlayMessage(Component.translatable("message.alpineclimbing.no_piton"));
				return;
			}

			if (StaminaManager.get(player) < cost) {
				player.sendOverlayMessage(Refusal.TOO_TIRED.message());
				return;
			}

			StaminaManager.set(player, StaminaManager.get(player) - cost);
			carried.shrink(1);
		}

		session.level.setBlock(pos, piton, Block.UPDATE_ALL);
		playSound(player, SoundEvents.ANVIL_LAND);
		player.sendOverlayMessage(Component.translatable("message.alpineclimbing.piton_placed"));
		BelayManager.clip(player, pos);
	}

	/** Runs the rope through any piton the climber has come up to. */
	private static void clipPassedPitons(ServerPlayer player, BlockPos anchor, Direction face) {
		if (BelayManager.get(player) == null) {
			return;
		}

		Direction right = face.getOpposite().getClockWise();
		BlockPos column = anchor.relative(face);
		List<BlockPos> nearby = new ArrayList<>();

		for (int side = -1; side <= 1; side++) {
			for (int height = -1; height <= 1; height++) {
				nearby.add(column.relative(right, side).above(height));
			}
		}

		// Pitons on top of the ledge, passed when going over the edge.
		nearby.add(anchor.above());
		nearby.add(anchor.above().relative(face.getOpposite()));

		for (BlockPos pos : nearby) {
			if (player.level().getBlockState(pos).getBlock() instanceof PitonBlock) {
				BelayManager.clip(player, pos);
			}
		}
	}

	private static void playSound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound) {
		player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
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
