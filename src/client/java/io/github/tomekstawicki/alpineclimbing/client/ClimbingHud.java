package io.github.tomekstawicki.alpineclimbing.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;
import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeRules;
import io.github.tomekstawicki.alpineclimbing.altitude.Condition;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbRules;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;
import io.github.tomekstawicki.alpineclimbing.gear.GearCondition;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.rope.Belay;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.rope.PitonBlock;
import io.github.tomekstawicki.alpineclimbing.rope.RopeMath;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaRules;

/**
 * Small hints under the crosshair: the quality of the hold being looked at, and on the wall which
 * directions are open. Symbols differ as well as colours.
 */
public class ClimbingHud implements HudElement {
	private static final int GREEN = 0xFF7CFC6A;
	private static final int YELLOW = 0xFFFFD83D;
	private static final int RED = 0xFFFF6B5E;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int ORANGE = 0xFFFF9A2E;
	private static final int BAR_WIDTH = 70;

	private record Line(Component text, int x, int y, int color) {
	}

	/** Computed once per tick, drawn every frame. */
	private static List<Line> lines = List.of();

	static void update(Minecraft client) {
		LocalPlayer player = client.player;
		List<Line> result = new ArrayList<>();

		if (player != null && client.level != null) {
			if (ClientClimb.isActive()) {
				climbingHints(client, player, result);
			} else {
				targetHint(client, player, result);
			}
		}

		lines = result;
	}

	/** Visible for the client game test. */
	public static boolean hasHints() {
		return !lines.isEmpty();
	}

	private static void climbingHints(Minecraft client, LocalPlayer player, List<Line> result) {
		result.add(new Line(Component.translatable("hud.alpineclimbing.release",
				AlpineClimbingClient.releaseKey().getTranslatedKeyMessage()), 0, 40, WHITE));
		Belay belay = BelayManager.get(player);

		if (belay != null && belay.hanging()) {
			result.clear();
			result.add(new Line(Component.translatable("hud.alpineclimbing.on_rope"), 0, 25, WHITE));
			result.add(new Line(Component.translatable("hud.alpineclimbing.rope_grab",
					AlpineClimbingClient.ropeKey().getTranslatedKeyMessage()), 0, 40, WHITE));
			return;
		}

		pitonHint(player, result);
		BlockPos anchor = ClientClimb.restingAnchor();

		if (anchor == null) {
			return;
		}

		if (belay != null && !fallIsHeld(client, player, belay)) {
			result.add(new Line(Component.translatable("hud.alpineclimbing.no_protection"), 0, 73, ORANGE));
		}

		arrow(client, player, anchor, ClimbDirection.UP, "↑", 0, 14, result);
		arrow(client, player, anchor, ClimbDirection.LEFT, "←", -14, 25, result);
		arrow(client, player, anchor, ClimbDirection.DOWN, "↓", 0, 25, result);
		arrow(client, player, anchor, ClimbDirection.RIGHT, "→", 14, 25, result);
	}

	/** How to hammer a piton: the axes cannot be put away on the wall, so it has to be said. */
	private static void pitonHint(LocalPlayer player, List<Line> result) {
		int pitons = 0;

		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);

			if (stack.is(holder -> holder.value() == ModItems.piton())) {
				pitons += stack.getCount();
			}
		}

		if (pitons > 0) {
			result.add(new Line(Component.translatable("hud.alpineclimbing.hammer",
					AlpineClimbingClient.pitonKey().getTranslatedKeyMessage(), pitons), 0, 62, WHITE));
		}
	}

	/** Whether the rope would stop a fall from here before the ground does. */
	private static boolean fallIsHeld(Minecraft client, LocalPlayer player, Belay belay) {
		return RopeMath.planCatch(client.level, player, player.position(), belay.protection()).caught()
				// Close to the ground there is nothing to warn about.
				|| ClimbRules.groundWithin(client.level, player, player.position(), 3.0) != null;
	}

	private static void arrow(Minecraft client, LocalPlayer player, BlockPos anchor, ClimbDirection direction,
			String symbol, int x, int y, List<Line> result) {
		ClimbRules.Move move = ClimbRules.planMove(client.level, player, anchor, ClientClimb.face(), direction,
				ClimbingSurfaces.NATURAL_HOLDS);

		if (move.type() == ClimbRules.MoveType.BLOCKED) {
			result.add(new Line(Component.literal("×"), x, y, RED));
		} else if (move.type() != ClimbRules.MoveType.STEP) {
			result.add(new Line(Component.literal(symbol), x, y, WHITE));
		} else if (move.hold() == HoldQuality.HARD && !player.isCreative()
				&& (StaminaManager.get(player) < StaminaRules.TIRED
						|| ClimbingManager.worstGear(player, ClimbingSurfaces
								.classify(client.level, move.anchor(), ClientClimb.face()).isIce()) < GearCondition.WORN)) {
			// Tired or badly equipped and facing a hard hold: this move may end in a fall, so say so before it is made.
			result.add(new Line(Component.literal(symbol + "!!"), x, y, ORANGE));
			result.add(new Line(Component.translatable("hud.alpineclimbing.slip_risk"), 0, 51, ORANGE));
		} else if (move.hold() == HoldQuality.HARD) {
			result.add(new Line(Component.literal(symbol + "!"), x, y, YELLOW));
		} else {
			result.add(new Line(Component.literal(symbol), x, y, GREEN));
		}
	}

	private static void targetHint(Minecraft client, LocalPlayer player, List<Line> result) {
		if (client.hitResult instanceof BlockHitResult pitonHit && pitonHit.getType() == HitResult.Type.BLOCK) {
			BlockState state = client.level.getBlockState(pitonHit.getBlockPos());

			if (state.getBlock() instanceof PitonBlock) {
				int wear = state.getValue(PitonBlock.WEAR);
				result.add(hint("piton_wear_" + wear, wear == 0 ? GREEN : wear == 1 ? YELLOW : RED));
				result.add(new Line(Component.translatable("hud.alpineclimbing.rope_key",
						AlpineClimbingClient.ropeKey().getTranslatedKeyMessage()), 0, 25, WHITE));
				return;
			}
		}

		boolean holdsAxe = player.getMainHandItem().is(holder -> holder.value() == ModItems.iceAxe())
				|| player.getOffhandItem().is(holder -> holder.value() == ModItems.iceAxe());

		if (!holdsAxe || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}

		BlockPos target = hit.getBlockPos();
		Direction side = hit.getDirection();

		// Looking at the top of a ledge: describe the wall below the edge that would be climbed down.
		if (side == Direction.UP) {
			target = ClimbRules.ledgeAt(client.level, target);
			side = ClimbRules.isAbove(player, target)
					? ClimbRules.findEdge(client.level, target, hit.getLocation())
					: null;

			if (side == null) {
				return;
			}

			result.add(new Line(Component.translatable("hud.alpineclimbing.edge"), 0, 25, WHITE));
		}

		SurfaceType type = ClimbingSurfaces.classify(client.level, target, side);

		switch (type) {
			case NONE -> { }
			case SMOOTH -> result.add(hint("smooth", RED));
			case ICE, HARD_ICE, ROCK, HARD_ROCK -> {
				if (type.isIce() && !GearManager.hasCrampons(player)) {
					result.add(hint("ice", YELLOW));
					return;
				}

				HoldQuality hold = ClimbingSurfaces.NATURAL_HOLDS.holdAt(target, side, type);
				result.add(switch (hold) {
					case EASY -> hint("hold_easy", GREEN);
					case HARD -> hint("hold_hard", YELLOW);
					case NONE -> hint("hold_none", RED);
				});
			}
		}
	}

	private static Line hint(String key, int color) {
		return new Line(Component.translatable("hud.alpineclimbing." + key), 0, 14, color);
	}

	/** How much of the tied rope is in use. */
	private static void ropeLength(Minecraft client, GuiGraphicsExtractor graphics) {
		LocalPlayer player = client.player;

		if (player == null || client.level == null || player.isSpectator()) {
			return;
		}

		Belay belay = BelayManager.get(player);

		if (belay == null) {
			return;
		}

		int length = ModConfig.get().ropeLength;
		int used = (int) Math.ceil(RopeMath.used(client.level, belay.points(), player.position()));
		graphics.text(client.font, Component.translatable("hud.alpineclimbing.rope_length", used, length),
				graphics.guiWidth() / 2 + 118, graphics.guiHeight() - 34, used >= length - 2 ? ORANGE : WHITE, true);
	}

	/** Worn crampons with their durability bar, above the stamina bar. */
	private static void wornGear(Minecraft client, GuiGraphicsExtractor graphics) {
		LocalPlayer player = client.player;

		if (player == null || player.isSpectator()) {
			return;
		}

		ItemStack crampons = GearManager.crampons(player);

		if (!crampons.isEmpty()) {
			int left = graphics.guiWidth() / 2 + 98;
			int top = graphics.guiHeight() - 39;
			graphics.item(crampons, left, top);
			graphics.itemDecorations(client.font, crampons, left, top);
		}
	}

	/** What the effects are doing right now, so that nobody has to guess. */
	private static void penalties(Minecraft client, GuiGraphicsExtractor graphics, LocalPlayer player,
			Condition condition, int y) {
		ModConfig config = ModConfig.get();
		List<Line> result = new ArrayList<>();
		int cap = Math.round(AltitudeRules.staminaCap(config, condition.sicknessLevel()));

		if (cap < 100) {
			result.add(panel(Component.translatable("hud.alpineclimbing.penalty_cap", cap), YELLOW));
		}

		int drain = Math.round((AltitudeRules.drainFactor(config, condition.hypoxiaLevel(), condition.therapy()) - 1) * 100);

		if (drain > 0) {
			result.add(panel(Component.translatable("hud.alpineclimbing.penalty_drain", drain), YELLOW));
		}

		int regen = Math.round((1 - AltitudeRules.regenFactor(config, condition.exhaustionLevel())) * 100);

		if (regen > 0) {
			result.add(panel(Component.translatable("hud.alpineclimbing.penalty_regen", regen), YELLOW));
		}

		long walk = Math.round(AltitudeRules.walkPenalty(config, condition.sicknessLevel(), condition.exhaustionLevel(),
				condition.hypoxiaLevel(), condition.coldLevel()) * 100);

		if (walk > 0 && config.altitudeOnFoot) {
			result.add(panel(Component.translatable("hud.alpineclimbing.penalty_walk", walk), YELLOW));
		}

		if (condition.coldLevel() > 0) {
			result.add(panel(Component.translatable("hud.alpineclimbing.cold"), ORANGE));
		}

		if (AltitudeManager.breath(player) < 1.0f) {
			result.add(panel(Component.translatable("hud.alpineclimbing.breath",
					Math.round(AltitudeManager.breath(player) * 100)), AltitudeManager.isWinded(player) ? RED : WHITE));
		}

		injury(config, condition.airless(), condition.hypoxiaLevel(), "hypoxia", result);
		injury(config, condition.frozen(), condition.coldLevel(), "cold", result);

		for (Line line : result) {
			graphics.text(client.font, line.text(), 6, y, line.color(), true);
			y += 11;
		}
	}

	/** A countdown to the damage, then the warning that it is happening. */
	private static void injury(ModConfig config, int exposure, int level, String cause, List<Line> result) {
		if (!config.altitudeDamage || level <= 0) {
			return;
		}

		if (AltitudeRules.injures(config, exposure, level)) {
			result.add(panel(Component.translatable("hud.alpineclimbing.injury_" + cause), RED));
		} else {
			int seconds = (config.altitudeDamageGraceSeconds - exposure + level - 1) / level;
			result.add(panel(Component.translatable("hud.alpineclimbing.injury_in_" + cause, seconds), ORANGE));
		}
	}

	private static Line panel(Component text, int color) {
		return new Line(text, 6, 0, color);
	}

	/** The edges of the view show what is wrong: violet for sickness, grey for air, icy for cold. */
	private static void screenEdges(Minecraft client, GuiGraphicsExtractor graphics) {
		LocalPlayer player = client.player;

		if (player == null || !ModConfig.get().altitudeScreenEffects) {
			return;
		}

		Condition condition = AltitudeManager.condition(player);

		if (condition.sicknessLevel() >= 3) {
			vignette(graphics, 0x0A0514, 60, 50);
		}

		if (condition.hypoxiaLevel() >= 2) {
			vignette(graphics, 0x101010, condition.hypoxiaLevel() >= 3 ? 70 : 40, 25);
		}

		if (condition.coldLevel() >= 2) {
			vignette(graphics, 0xCFEBFF, condition.coldLevel() >= 3 ? 90 : 50, 0);
		}
	}

	/** Thin frames, each fainter than the one outside it, pulsing like a slow heartbeat. */
	private static void vignette(GuiGraphicsExtractor graphics, int rgb, int alpha, int beat) {
		double pulse = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() % 3000L / 3000.0 * Math.PI * 2.0);
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		int steps = 16;
		int step = Math.max(2, Math.min(width, height) / 80);

		for (int i = 0; i < steps; i++) {
			double fade = 1.0 - (double) i / steps;
			int colour = (int) ((alpha + beat * pulse) * fade * fade) << 24 | rgb;
			int near = i * step;
			int far = near + step;
			graphics.fill(near, near, width - near, far, colour);
			graphics.fill(near, height - far, width - near, height - near, colour);
			graphics.fill(near, far, far, height - far, colour);
			graphics.fill(width - far, far, width - near, height - far, colour);
		}
	}

	/** Top left: where you are, how used to it, and how much oxygen is left. */
	private static void altitudePanel(Minecraft client, GuiGraphicsExtractor graphics) {
		LocalPlayer player = client.player;
		String mode = ModConfig.get().altitudeHud;

		if (player == null || client.level == null || player.isSpectator() || player.isCreative()
				|| mode.equals("off") || !ModConfig.get().altitudeEnabled) {
			return;
		}

		Condition condition = AltitudeManager.condition(player);
		float acclimatization = AltitudeManager.acclimatization(player);
		ItemStack mask = GearManager.worn(player, GearSlot.MASK);
		ItemStack tank = GearManager.worn(player, GearSlot.TANK);
		boolean apparatus = !mask.isEmpty() || !tank.isEmpty();

		if (!mode.equals("always") && condition.zone() == 0 && !apparatus && AltitudeManager.breath(player) >= 1.0f) {
			return;
		}

		int zone = condition.zone();
		int zoneColor = zone == 0 ? GREEN : zone == 1 ? WHITE : zone == 2 ? YELLOW : RED;
		graphics.text(client.font, Component.translatable("hud.alpineclimbing.altitude", player.getBlockY(),
				Component.translatable("hud.alpineclimbing.zone_" + zone)), 6, 6, zoneColor, true);
		int level = (int) acclimatization;
		int percent = level >= 3 ? 100 : (int) ((acclimatization - level) * 100);
		graphics.text(client.font, Component.translatable("hud.alpineclimbing.acclimatization", level, percent),
				6, 17, WHITE, true);

		penalties(client, graphics, player, condition, apparatus ? 39 : 28);

		if (!apparatus) {
			return;
		}

		Component line;
		int color = WHITE;

		if (mask.isEmpty()) {
			line = Component.translatable("hud.alpineclimbing.no_mask");
			color = ORANGE;
		} else if (tank.isEmpty()) {
			line = Component.translatable("hud.alpineclimbing.no_tank");
			color = ORANGE;
		} else if (OxygenManager.left(tank) == 0) {
			line = Component.translatable("hud.alpineclimbing.tank_empty");
			color = RED;
		} else {
			float share = OxygenManager.share(tank);
			line = Component.translatable("hud.alpineclimbing.oxygen", (int) Math.ceil(share * 100),
					Component.translatable("hud.alpineclimbing.flow_" + OxygenManager.flow(player)));
			color = share < 0.2f ? ORANGE : WHITE;
		}

		graphics.text(client.font, line, 6, 28, color, true);
	}

	/** To the right of the hotbar, shown while climbing and until stamina is full again. */
	private static void staminaBar(Minecraft client, GuiGraphicsExtractor graphics) {
		LocalPlayer player = client.player;

		if (player == null || player.isCreative() || player.isSpectator()) {
			return;
		}

		float stamina = StaminaManager.get(player);

		float cap = AltitudeManager.staminaCap(player);

		if (!ClientClimb.isActive() && stamina >= cap && cap >= StaminaRules.MAX) {
			return;
		}

		int left = graphics.guiWidth() / 2 + 98;
		int top = graphics.guiHeight() - 9;
		int color = stamina < StaminaRules.CRITICAL ? RED : stamina < StaminaRules.TIRED ? ORANGE : GREEN;

		// Blink the frame when nearly spent.
		boolean blink = stamina < StaminaRules.CRITICAL && (player.tickCount / 5) % 2 == 0;
		graphics.fill(left - 1, top - 1, left + BAR_WIDTH + 1, top + 6, blink ? WHITE : 0xFF000000);
		graphics.fill(left, top, left + BAR_WIDTH, top + 5, 0xFF3A3A3A);
		graphics.fill(left, top, left + Math.round(BAR_WIDTH * stamina / StaminaRules.MAX), top + 5, color);
		// The part that altitude sickness has taken away.
		graphics.fill(left + Math.round(BAR_WIDTH * cap / StaminaRules.MAX), top, left + BAR_WIDTH, top + 5,
				0xFF6B2A2A);
		graphics.text(client.font, Component.translatable("hud.alpineclimbing.stamina"), left, top - 11, WHITE, true);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		int centreX = graphics.guiWidth() / 2;
		int centreY = graphics.guiHeight() / 2;
		screenEdges(client, graphics);
		staminaBar(client, graphics);
		wornGear(client, graphics);
		ropeLength(client, graphics);
		altitudePanel(client, graphics);

		for (Line line : lines) {
			graphics.centeredText(client.font, line.text(), centreX + line.x(), centreY + line.y(), line.color());
		}
	}
}
