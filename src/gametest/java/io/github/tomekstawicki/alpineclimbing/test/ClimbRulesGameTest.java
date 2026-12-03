package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbGeometry;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbRules;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldProvider;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.Refusal;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;

/**
 * Wall: x 2..4, y 2..5, at z 2, climbed from the south. Floor at y 1.
 */
public class ClimbRulesGameTest {
	private static final HoldProvider EASY = (pos, face, type) -> HoldQuality.EASY;
	private static final HoldProvider NOTHING = (pos, face, type) -> HoldQuality.NONE;
	private static final Direction FACE = Direction.SOUTH;

	@GameTest
	public void needsTwoAxes(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 0);
		expectStart(helper, player, EASY, Refusal.NEEDS_TWO_AXES, "no axes");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.iceAxe()));
		expectStart(helper, player, EASY, Refusal.NEEDS_TWO_AXES, "one axe");
		helper.succeed();
	}

	@GameTest
	public void tooTiredToGrab(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 2);
		StaminaManager.set(player, 5);
		expectStart(helper, player, EASY, Refusal.TOO_TIRED, "grab without strength");
		helper.succeed();
	}

	@GameTest
	public void cannotCatchTheWallWhileFalling(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 2);
		player.fallDistance = 6.0;
		expectStart(helper, player, EASY, Refusal.FALLING, "grab during a long fall");
		helper.succeed();
	}

	@GameTest
	public void refusesWrongSurfaces(GameTestHelper helper) {
		Player player = climber(helper, 2);

		build(helper, Blocks.SMOOTH_STONE);
		expectStart(helper, player, EASY, Refusal.SMOOTH, "smooth stone");
		build(helper, Blocks.DIRT);
		expectStart(helper, player, EASY, Refusal.NOT_CLIMBABLE, "dirt");
		build(helper, Blocks.PACKED_ICE);
		expectStart(helper, player, EASY, Refusal.NEEDS_CRAMPONS, "ice");
		build(helper, Blocks.STONE);
		expectStart(helper, player, NOTHING, Refusal.NO_HOLD, "face without a hold");
		helper.succeed();
	}

	@GameTest
	public void cramponsOpenIceButNotSmoothStone(GameTestHelper helper) {
		Player player = climber(helper, 2);
		GearManager.setCrampons(player, new ItemStack(ModItems.crampons()));
		build(helper, Blocks.PACKED_ICE);
		expectStart(helper, player, EASY, null, "ice with crampons");
		build(helper, Blocks.SMOOTH_STONE);
		expectStart(helper, player, EASY, Refusal.SMOOTH, "smooth stone with crampons");
		GearManager.setCrampons(player, ItemStack.EMPTY);
		build(helper, Blocks.PACKED_ICE);
		expectStart(helper, player, EASY, Refusal.NEEDS_CRAMPONS, "ice after taking them off");
		helper.succeed();
	}

	@GameTest
	public void recognisesRockKinds(GameTestHelper helper) {
		BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 2));
		build(helper, Blocks.STONE);
		require(helper, ClimbingSurfaces.classify(helper.getLevel(), pos, FACE) == SurfaceType.ROCK, "stone");
		require(helper, ClimbingSurfaces.classify(helper.getLevel(), pos, Direction.UP) == SurfaceType.NONE, "top face");
		build(helper, Blocks.DEEPSLATE);
		require(helper, ClimbingSurfaces.classify(helper.getLevel(), pos, FACE) == SurfaceType.HARD_ROCK, "deepslate");
		helper.succeed();
	}

	@GameTest
	public void hangingPlayerTouchesTheWallWithoutOverlapping(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 2);
		Vec3 position = ClimbGeometry.hangingPosition(anchor(helper, 4), FACE);
		require(helper, helper.getLevel().noCollision(player, ClimbGeometry.box(position)), "hitbox inside a block");
		// This is the margin the server uses to decide whether a player is floating.
		require(helper, !helper.getLevel().noCollision(player, ClimbGeometry.box(position).inflate(0.0625)),
				"too far from the wall: the server would kick for flying");
		helper.succeed();
	}

	@GameTest
	public void plansARoute(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 2);

		ClimbRules.Move start = ClimbRules.planStart(helper.getLevel(), player, anchor(helper, 3), FACE, EASY);
		require(helper, start.type() == ClimbRules.MoveType.STEP, "start refused: " + start.refusal());

		ClimbRules.Move up = plan(helper, player, 3, ClimbDirection.UP);
		require(helper, up.type() == ClimbRules.MoveType.STEP && up.anchor().equals(anchor(helper, 4)), "up: " + up);

		ClimbRules.Move down = plan(helper, player, 3, ClimbDirection.DOWN);
		require(helper, down.type() == ClimbRules.MoveType.DISMOUNT, "down to the ground: " + down);

		ClimbRules.Move right = plan(helper, player, 4, ClimbDirection.RIGHT);
		require(helper, right.type() == ClimbRules.MoveType.STEP && right.anchor().equals(anchor(helper, 4).east()),
				"right of a climber facing north is east: " + right);

		ClimbRules.Move top = plan(helper, player, 5, ClimbDirection.UP);
		require(helper, top.type() == ClimbRules.MoveType.TOP_OUT, "top: " + top);
		double ledge = helper.absolutePos(new BlockPos(3, 6, 2)).getY();
		require(helper, Math.abs(top.path().getLast().y - ledge) < 1.0e-6, "top ends at the wrong height");
		helper.succeed();
	}

	@GameTest
	public void climbsDownOverTheEdge(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		Player player = climber(helper, 2);
		BlockPos ledge = anchor(helper, 5);
		Vec3 centre = Vec3.atBottomCenterOf(ledge.above());

		// The wall is one block thick: the clicked point chooses the side.
		require(helper, ClimbRules.findEdge(helper.getLevel(), ledge, centre.add(0, 0, 0.4)) == Direction.SOUTH, "south");
		require(helper, ClimbRules.findEdge(helper.getLevel(), ledge, centre.add(0, 0, -0.4)) == Direction.NORTH, "north");
		// Close the drop behind the wall: then the bottom block has no edge to climb down.
		helper.setBlock(new BlockPos(3, 1, 1), Blocks.STONE);
		require(helper, ClimbRules.findEdge(helper.getLevel(), anchor(helper, 2), centre) == null, "no drop at the bottom");

		player.snapTo(centre.x, centre.y, centre.z);
		ClimbRules.Move move = ClimbRules.planStart(helper.getLevel(), player, ledge, FACE, EASY);
		require(helper, move.type() == ClimbRules.MoveType.STEP, "refused: " + move.refusal());
		require(helper, move.path().getLast().equals(ClimbGeometry.hangingPosition(ledge, FACE)), "wrong end");

		player.snapTo(centre.x, centre.y, centre.z + 3);
		move = ClimbRules.planStart(helper.getLevel(), player, ledge, FACE, EASY);
		require(helper, move.refusal() == Refusal.EDGE_TOO_FAR, "from afar: " + move.refusal());
		helper.succeed();
	}

	@GameTest
	public void pullsOverSnowOnTheTop(GameTestHelper helper) {
		buildLow(helper);
		Player player = climber(helper, 2);
		BlockState layers = Blocks.SNOW.defaultBlockState();
		BlockState block = Blocks.SNOW_BLOCK.defaultBlockState();

		expectTopOut(helper, player, 0.25, "three layers", layers.setValue(SnowLayerBlock.LAYERS, 3));
		expectTopOut(helper, player, 0.875, "eight layers", layers.setValue(SnowLayerBlock.LAYERS, 8));
		expectTopOut(helper, player, 1.0, "snow block", block);
		expectTopOut(helper, player, 2.0, "two snow blocks", block, block);
		expectTopOut(helper, player, 2.125, "layer on two snow blocks", block, block,
				layers.setValue(SnowLayerBlock.LAYERS, 2));

		for (int y = 4; y <= 6; y++) {
			helper.setBlock(new BlockPos(3, y, 2), block);
		}

		ClimbRules.Move up = plan(helper, player, 3, ClimbDirection.UP);
		require(helper, up.type() == ClimbRules.MoveType.BLOCKED, "climbed a thick snow wall: " + up);
		helper.succeed();
	}

	@GameTest
	public void climbsDownOverASnowCap(GameTestHelper helper) {
		buildLow(helper);
		helper.setBlock(new BlockPos(3, 4, 2), Blocks.SNOW_BLOCK);
		helper.setBlock(new BlockPos(3, 5, 2), Blocks.SNOW_BLOCK);
		Player player = climber(helper, 2);
		BlockPos ledge = ClimbRules.ledgeAt(helper.getLevel(), anchor(helper, 5));
		require(helper, ledge.equals(anchor(helper, 3)), "ledge under the snow: " + ledge);

		Vec3 top = Vec3.atBottomCenterOf(anchor(helper, 6));
		player.snapTo(top.x, top.y, top.z);
		ClimbRules.Move move = ClimbRules.planStart(helper.getLevel(), player, ledge, FACE, EASY);
		require(helper, move.type() == ClimbRules.MoveType.STEP, "refused: " + move.refusal());
		helper.succeed();
	}

	/** Puts the given snow on top of the wall and expects to end up standing the given height above the rock. */
	private static void expectTopOut(GameTestHelper helper, Player player, double height, String what,
			BlockState... snow) {
		for (int i = 0; i < 3; i++) {
			helper.setBlock(new BlockPos(3, 4 + i, 2), i < snow.length ? snow[i] : Blocks.AIR.defaultBlockState());
		}

		ClimbRules.Move up = plan(helper, player, 3, ClimbDirection.UP);
		require(helper, up.type() == ClimbRules.MoveType.TOP_OUT, what + ": " + up);
		double ledge = helper.absolutePos(new BlockPos(3, 4, 2)).getY();
		double end = up.path().getLast().y - ledge;
		require(helper, Math.abs(end - height) < 1.0e-6, what + ": ends at " + end);
	}

	/** A wall two blocks high (y 2..3), leaving room for snow and a player below the ceiling of the test area. */
	private static void buildLow(GameTestHelper helper) {
		build(helper, Blocks.STONE);

		for (int x = 2; x <= 4; x++) {
			helper.setBlock(new BlockPos(x, 4, 2), Blocks.AIR);
			helper.setBlock(new BlockPos(x, 5, 2), Blocks.AIR);
		}
	}

	@GameTest
	public void overhangBlocksTheWay(GameTestHelper helper) {
		build(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
		Player player = climber(helper, 2);
		ClimbRules.Move up = plan(helper, player, 3, ClimbDirection.UP);
		require(helper, up.refusal() == Refusal.NO_SPACE, "climbed into a block: " + up);
		helper.succeed();
	}

	@GameTest
	public void naturalHoldsAreStableAndMixed(GameTestHelper helper) {
		int easy = 0;
		int none = 0;

		for (int i = 0; i < 10_000; i++) {
			BlockPos pos = new BlockPos(i % 100, 64 + i / 1000, i / 100);
			HoldQuality first = ClimbingSurfaces.NATURAL_HOLDS.holdAt(pos, FACE, SurfaceType.ROCK);
			require(helper, first == ClimbingSurfaces.NATURAL_HOLDS.holdAt(pos, FACE, SurfaceType.ROCK), "not stable");
			easy += first == HoldQuality.EASY ? 1 : 0;
			none += first == HoldQuality.NONE ? 1 : 0;
		}

		require(helper, easy > 6500 && easy < 7500, "easy holds on rock: " + easy);
		require(helper, none > 500 && none < 1100, "faces without holds on rock: " + none);
		helper.succeed();
	}

	private static void build(GameTestHelper helper, Block wall) {
		for (int x = 2; x <= 4; x++) {
			for (int z = 2; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}

			for (int y = 2; y <= 5; y++) {
				helper.setBlock(new BlockPos(x, y, 2), wall);
			}
		}
	}

	private static BlockPos anchor(GameTestHelper helper, int y) {
		return helper.absolutePos(new BlockPos(3, y, 2));
	}

	/** A player standing on the floor in front of the middle of the wall. */
	private static Player climber(GameTestHelper helper, int axes) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos floor = helper.absolutePos(new BlockPos(3, 2, 3));
		player.snapTo(floor.getX() + 0.5, floor.getY(), floor.getZ() + 0.8);

		if (axes >= 2) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.iceAxe()));
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.iceAxe()));
		}

		return player;
	}

	private static ClimbRules.Move plan(GameTestHelper helper, Player player, int y, ClimbDirection direction) {
		return ClimbRules.planMove(helper.getLevel(), player, anchor(helper, y), FACE, direction, EASY);
	}

	private static void expectStart(GameTestHelper helper, Player player, HoldProvider holds, Refusal expected,
			String what) {
		ClimbRules.Move move = ClimbRules.planStart(helper.getLevel(), player, anchor(helper, 3), FACE, holds);
		require(helper, move.refusal() == expected, what + ": expected " + expected + ", got " + move.refusal());
	}

	private static void require(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(Component.literal(message));
		}
	}
}
