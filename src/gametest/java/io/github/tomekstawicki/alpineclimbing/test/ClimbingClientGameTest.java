package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;

import io.github.tomekstawicki.alpineclimbing.client.AlpineClimbingClient;
import io.github.tomekstawicki.alpineclimbing.client.ClientClimb;
import io.github.tomekstawicki.alpineclimbing.client.ClimbingHud;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;
import io.github.tomekstawicki.alpineclimbing.climbing.HoldQuality;
import io.github.tomekstawicki.alpineclimbing.climbing.SurfaceType;

/** Plays the whole climb in a real client and integrated server, using only keys. */
@SuppressWarnings("UnstableApiUsage")
public class ClimbingClientGameTest implements FabricClientGameTest {
	private static final int HEIGHT = 5;

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		BlockPos base;
		double restingY;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksRender();
			base = world.getServer().computeOnServer(ClimbingClientGameTest::findEasyColumn);
			world.getServer().runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(
					base.getX() - 1, base.getY(), base.getZ(), base.getX() + 1, base.getY() + HEIGHT - 1, base.getZ()));
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:ice_axe");
			world.getServer().runCommand("item replace entity @a weapon.offhand with alpineclimbing:ice_axe");

			grabWall(context, world, base);
			check(context.computeOnClient(client -> ClimbingHud.hasHints()), "no hints shown on the wall");

			// Climb two blocks and make sure it is not faster than the design speed (28 + 4 ticks a block).
			context.getInput().holdKey(options -> options.keyUp);
			int taken = context.waitFor(client -> client.player.getY() >= base.getY() + 1.99, 200);
			context.getInput().releaseKey(options -> options.keyUp);
			check(taken >= 45, "climbed two blocks too fast: " + taken + " ticks");
			context.takeScreenshot("climbing");

			// Hang still for longer than the 80 ticks after which floating players get kicked.
			context.waitTicks(60);
			restingY = playerY(context);
			context.waitTicks(120);
			check(Math.abs(playerY(context) - restingY) < 0.01, "slid while holding still");
			checkClimbing(context, world, true, "lost the wall while resting");
		}

		// Log out on the wall and come back.
		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(60);
			checkClimbing(context, world, true, "not climbing after rejoining");
			check(Math.abs(playerY(context) - restingY) < 0.05, "moved after rejoining: " + playerY(context));

			// Over the top.
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> !ClientClimb.isActive(), 400);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(30);
			checkClimbing(context, world, false, "still climbing on the summit");
			check(Math.abs(playerY(context) - (base.getY() + HEIGHT)) < 0.05, "not on the summit: " + playerY(context));
			checkHealth(world, "hurt while topping out");

			// Let go with the key: vanilla physics take over.
			grabWall(context, world, base);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> client.player.getY() >= base.getY() + 0.99, 200);
			context.getInput().releaseKey(options -> options.keyUp);
			context.getInput().pressKey(AlpineClimbingClient.releaseKey());
			context.waitTicks(40);
			checkClimbing(context, world, false, "release key did nothing");
			check(Math.abs(playerY(context) - base.getY()) < 0.05, "did not fall to the ground: " + playerY(context));

			// Climb back down to the ground.
			grabWall(context, world, base);
			context.getInput().holdKey(options -> options.keyDown);
			context.waitFor(client -> !ClientClimb.isActive(), 200);
			context.getInput().releaseKey(options -> options.keyDown);
			checkClimbing(context, world, false, "still climbing on the ground");

			// Losing an axe ends the climb.
			grabWall(context, world, base);
			world.getServer().runCommand("item replace entity @a weapon.offhand with minecraft:air");
			context.waitTicks(20);
			checkClimbing(context, world, false, "climbing with one axe");
		}
	}

	private static void grabWall(ClientGameTestContext context, TestSingleplayerContext world, BlockPos base) {
		world.getServer().runCommand("tp @a %s %d %s 180 0".formatted(
				base.getX() + 0.5, base.getY(), base.getZ() + 1.8));
		context.waitTicks(20);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(20);
		checkClimbing(context, world, true, "right click did not start climbing");
	}

	/** A column north of the player whose south faces all have easy holds. */
	private static BlockPos findEasyColumn(MinecraftServer server) {
		ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
		BlockPos feet = player.blockPosition().north(4);

		for (int offset = 0; offset < 64; offset++) {
			BlockPos base = feet.east(offset);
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

	private static double playerY(ClientGameTestContext context) {
		return context.computeOnClient((Minecraft client) -> client.player.getY());
	}

	private static void checkClimbing(ClientGameTestContext context, TestSingleplayerContext world,
			boolean expected, String message) {
		boolean client = context.computeOnClient(minecraft -> ClientClimb.isActive());
		boolean server = world.getServer().computeOnServer(
				instance -> ClimbingManager.isClimbing(instance.getPlayerList().getPlayers().getFirst()));
		check(client == expected && server == expected, message + " (client " + client + ", server " + server + ")");
	}

	private static void checkHealth(TestSingleplayerContext world, String message) {
		float health = world.getServer().computeOnServer(
				server -> server.getPlayerList().getPlayers().getFirst().getHealth());
		check(health >= 20.0f, message + ": health " + health);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
