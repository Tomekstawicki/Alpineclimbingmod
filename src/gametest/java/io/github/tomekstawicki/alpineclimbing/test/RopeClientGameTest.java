package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;

import io.github.tomekstawicki.alpineclimbing.client.AlpineClimbingClient;
import io.github.tomekstawicki.alpineclimbing.client.ClientClimb;
import io.github.tomekstawicki.alpineclimbing.client.render.RopeRendering;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;
import io.github.tomekstawicki.alpineclimbing.registry.ModBlocks;
import io.github.tomekstawicki.alpineclimbing.rope.Belay;
import io.github.tomekstawicki.alpineclimbing.rope.BelayManager;
import io.github.tomekstawicki.alpineclimbing.rope.PitonBlock;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;

/** Pitons, rope, a caught fall and the way down, in a real client and integrated server. */
@SuppressWarnings("UnstableApiUsage")
public class RopeClientGameTest implements FabricClientGameTest {
	private static final int HEIGHT = 10;

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		BlockPos base;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksRender();
			base = world.getServer().computeOnServer(RopeClientGameTest::findEasyColumn);
			world.getServer().runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(
					base.getX() - 1, base.getY(), base.getZ(), base.getX() + 1, base.getY() + HEIGHT - 1, base.getZ()));
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:ice_axe");
			world.getServer().runCommand("item replace entity @a weapon.offhand with alpineclimbing:ice_axe");
			world.getServer().runCommand("give @a alpineclimbing:rope");
			world.getServer().runCommand("give @a alpineclimbing:piton 8");

			world.getServer().runCommand("tp @a %s %d %s 180 0".formatted(
					base.getX() + 0.5, base.getY(), base.getZ() + 1.8));
			context.waitTicks(20);
			// Not fed well enough to heal by itself, so that the small damage of a caught fall can be seen.
			world.getServer().runOnServer(server -> {
				player(server).getFoodData().setFoodLevel(12);
				player(server).getFoodData().setSaturation(0);
			});
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(20);
			check(context.computeOnClient(client -> ClientClimb.isActive()), "not climbing");

			// A piton at the start ties the rope, another one higher up is the protection.
			context.getInput().pressKey(AlpineClimbingClient.pitonKey());
			context.waitTicks(20);
			BlockPos first = base.above(1).south();
			check(wear(world, first) == 0, "no first piton");
			check(points(world) == 1, "rope not tied");
			climbTo(context, base.getY() + 4);
			// The second one with the right button, the axes still in hand.
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(20);
			BlockPos second = base.above(5).south();
			check(wear(world, second) == 0, "no second piton");
			check(points(world) == 2, "second piton not clipped");
			climbTo(context, base.getY() + 6);
			context.takeScreenshot("rope");
			int segments = context.computeOnClient(client -> RopeRendering.drawnSegments());
			check(segments == 2, "rope segments drawn: " + segments);

			// Let go: the rope catches four blocks lower, with a little damage and wear.
			context.getInput().pressKey(AlpineClimbingClient.releaseKey());
			context.waitTicks(60);
			check(Math.abs(playerY(context) - (base.getY() + 2)) < 0.05, "not caught at the right height: " + playerY(context));
			check(hanging(context), "client does not know it hangs");
			check(world.getServer().computeOnServer(server -> ClimbingManager.isOnRope(player(server))), "not on rope");
			float health = world.getServer().computeOnServer(server -> player(server).getHealth());
			check(health < 20 && health > 18, "damage of a caught fall: " + health);
			check(wear(world, second) == 1, "piton not worn");
			int ropeWear = world.getServer().computeOnServer(server -> BelayManager.findRope(player(server)).getDamageValue());
			check(ropeWear == 2, "rope wear: " + ropeWear);
		}

		// Log out hanging on the rope and come back; wait past the time after which floating players are kicked.
		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(150);
			check(world.getServer().computeOnServer(server -> ClimbingManager.isOnRope(player(server))),
					"not on the rope after rejoining");
			check(Math.abs(playerY(context) - (base.getY() + 2)) < 0.05, "moved after rejoining: " + playerY(context));

			// Take the wall again, then sit back and slide down.
			context.getInput().pressKey(AlpineClimbingClient.ropeKey());
			context.waitTicks(20);
			check(!hanging(context) && context.computeOnClient(client -> ClientClimb.isActive()), "did not grab the wall");
			climbTo(context, base.getY() + 4);
			context.getInput().pressKey(AlpineClimbingClient.ropeKey());
			context.waitTicks(10);
			check(hanging(context), "did not sit on the rope");
			context.getInput().holdKey(options -> options.keyDown);
			context.waitFor(client -> !ClientClimb.isActive(), 100);
			context.getInput().releaseKey(options -> options.keyDown);
			context.waitTicks(20);
			check(Math.abs(playerY(context) - base.getY()) < 0.05, "not down: " + playerY(context));
			check(points(world) == 2, "rope lost on the way down");

			// The rope key on the ground, next to a piton already in the rope, unties.
			context.getInput().pressKey(AlpineClimbingClient.ropeKey());
			context.waitTicks(20);
			check(points(world) == 0, "still tied");

			// A worn piton pulls out under a fall and the one below holds.
			world.getServer().runOnServer(server -> {
				StaminaManager.set(player(server), 100);
				BlockPos second = base.above(5).south();
				BlockState state = player(server).level().getBlockState(second);
				player(server).level().setBlockAndUpdate(second, state.setValue(PitonBlock.WEAR, PitonBlock.MAX_WEAR));
				BelayManager.set(player(server), java.util.List.of(base.above(1).south(), second), false);
			});
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(20);
			climbTo(context, base.getY() + 5);
			context.getInput().pressKey(AlpineClimbingClient.releaseKey());
			context.waitTicks(60);
			check(wear(world, base.above(5).south()) == -1, "worn piton held");
			check(points(world) == 1, "points after pulling out: " + points(world));
			context.waitTicks(40);

			// Walking off the top of the wall while tied to a piton up there.
			int top = base.getY() + HEIGHT;
			tieOnTop(context, world, base.west().above(HEIGHT), base.getX() + 0.5, top, base.getZ() + 0.5);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> ClientClimb.isActive(), 100);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(40);
			check(hanging(context), "walked off and not hanging");
			double caughtAt = playerY(context);
			check(caughtAt > top - 5.5 && caughtAt < top - 1.5, "caught on foot at: " + (caughtAt - top));
			check(points(world) == 1, "untied by the fall");
			float hurt = world.getServer().computeOnServer(server -> player(server).getHealth());
			check(hurt > 17, "damage of a fall on foot: " + hurt);

			// Back onto the wall and over the edge again.
			context.getInput().pressKey(AlpineClimbingClient.ropeKey());
			context.waitTicks(20);
			check(!hanging(context), "did not grab the wall after the fall");
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> !ClientClimb.isActive(), 300);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(20);
			check(Math.abs(playerY(context) - top) < 0.05, "not back on top: " + (playerY(context) - top));

			// Walking along a long ledge: the rope holds the player back instead of coming undone.
			int high = base.getY() + 30;
			world.getServer().runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(
					base.getX() - 1, high - 1, base.getZ(), base.getX() + 1, high - 1, base.getZ() + 35));
			tieOnTop(context, world, new BlockPos(base.getX() - 1, high, base.getZ()),
					base.getX() + 0.5, high, base.getZ() + 0.5);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitTicks(200);
			double walked = context.computeOnClient(client -> client.player.getZ()) - base.getZ();
			context.getInput().releaseKey(options -> options.keyUp);
			check(walked > 17 && walked < 23, "walked on a rope: " + walked);
			check(points(world) == 1, "untied by walking");
		}
	}

	/** Puts a piton on top of a block, the player beside it facing south, and ties the two. */
	private static void tieOnTop(ClientGameTestContext context, TestSingleplayerContext world, BlockPos piton,
			double x, int y, double z) {
		world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			ClimbingManager.stop(player, null);
			player.removeAttached(BelayManager.BELAY);
			player.setHealth(20);
			player.level().setBlockAndUpdate(piton, ModBlocks.piton().defaultBlockState());
		});
		world.getServer().runCommand("tp @a %s %d %s 0 0".formatted(x, y, z));
		context.waitTicks(20);
		world.getServer().runOnServer(server -> BelayManager.set(player(server), java.util.List.of(piton), false));
		context.waitTicks(10);
	}

	private static void climbTo(ClientGameTestContext context, int y) {
		context.getInput().holdKey(options -> options.keyUp);
		context.waitFor(client -> client.player.getY() >= y - 0.01, 300);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
	}

	private static ServerPlayer player(MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	/** Wear of the piton at the position, or -1 when there is none. */
	private static int wear(TestSingleplayerContext world, BlockPos pos) {
		return world.getServer().computeOnServer(server -> {
			BlockState state = player(server).level().getBlockState(pos);
			return state.is(ModBlocks.piton()) ? state.getValue(PitonBlock.WEAR) : -1;
		});
	}

	private static int points(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Belay belay = BelayManager.get(player(server));
			return belay == null ? 0 : belay.points().size();
		});
	}

	private static boolean hanging(ClientGameTestContext context) {
		return context.computeOnClient((Minecraft client) -> {
			Belay belay = BelayManager.get(client.player);
			return belay != null && belay.hanging();
		});
	}

	private static double playerY(ClientGameTestContext context) {
		return context.computeOnClient((Minecraft client) -> client.player.getY());
	}

	private static BlockPos findEasyColumn(MinecraftServer server) {
		BlockPos feet = player(server).blockPosition().north(4);

		for (int offset = 0; offset < 2000; offset++) {
			BlockPos base = feet.east(offset % 2 == 0 ? offset / 2 : -offset / 2);
			boolean easy = true;

			for (int y = 1; y < HEIGHT; y++) {
				easy &= ClimbingSurfaces.NATURAL_HOLDS.holdAt(base.above(y), Direction.SOUTH, SurfaceType.ROCK)
						== HoldQuality.EASY;
			}

			if (easy) {
				return base;
			}
		}

		throw new AssertionError("no easy column found");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
