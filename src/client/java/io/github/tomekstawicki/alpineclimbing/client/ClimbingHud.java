package io.github.tomekstawicki.alpineclimbing.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbRules;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;

/**
 * Small hints under the crosshair: the quality of the hold being looked at, and on the wall which
 * directions are open. Symbols differ as well as colours.
 */
public class ClimbingHud implements HudElement {
	private static final int GREEN = 0xFF7CFC6A;
	private static final int YELLOW = 0xFFFFD83D;
	private static final int RED = 0xFFFF6B5E;
	private static final int WHITE = 0xFFFFFFFF;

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
		BlockPos anchor = ClientClimb.restingAnchor();

		if (anchor == null) {
			return;
		}

		arrow(client, player, anchor, ClimbDirection.UP, "↑", 0, 14, result);
		arrow(client, player, anchor, ClimbDirection.LEFT, "←", -14, 25, result);
		arrow(client, player, anchor, ClimbDirection.DOWN, "↓", 0, 25, result);
		arrow(client, player, anchor, ClimbDirection.RIGHT, "→", 14, 25, result);
	}

	private static void arrow(Minecraft client, LocalPlayer player, BlockPos anchor, ClimbDirection direction,
			String symbol, int x, int y, List<Line> result) {
		ClimbRules.Move move = ClimbRules.planMove(client.level, player, anchor, ClientClimb.face(), direction,
				ClimbingSurfaces.NATURAL_HOLDS);

		if (move.type() == ClimbRules.MoveType.BLOCKED) {
			result.add(new Line(Component.literal("×"), x, y, RED));
		} else if (move.type() != ClimbRules.MoveType.STEP) {
			result.add(new Line(Component.literal(symbol), x, y, WHITE));
		} else if (move.hold() == HoldQuality.HARD) {
			result.add(new Line(Component.literal(symbol + "!"), x, y, YELLOW));
		} else {
			result.add(new Line(Component.literal(symbol), x, y, GREEN));
		}
	}

	private static void targetHint(Minecraft client, LocalPlayer player, List<Line> result) {
		boolean holdsAxe = player.getMainHandItem().is(holder -> holder.value() == ModItems.iceAxe())
				|| player.getOffhandItem().is(holder -> holder.value() == ModItems.iceAxe());

		if (!holdsAxe || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}

		SurfaceType type = ClimbingSurfaces.classify(client.level, hit.getBlockPos(), hit.getDirection());

		switch (type) {
			case NONE -> { }
			case SMOOTH -> result.add(hint("smooth", RED));
			case ICE -> result.add(hint("ice", YELLOW));
			case ROCK, HARD_ROCK -> {
				HoldQuality hold = ClimbingSurfaces.NATURAL_HOLDS.holdAt(hit.getBlockPos(), hit.getDirection(), type);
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

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		int centreX = graphics.guiWidth() / 2;
		int centreY = graphics.guiHeight() / 2;

		for (Line line : lines) {
			graphics.centeredText(client.font, line.text(), centreX + line.x(), centreY + line.y(), line.color());
		}
	}
}
