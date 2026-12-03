package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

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
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModItems;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;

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
			buildWall(world, base);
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
			float afterClimb = clientStamina(context);
			check(afterClimb < 98, "climbing was free: " + afterClimb);
			context.waitTicks(120);
			check(clientStamina(context) < afterClimb - 1, "no stamina lost while hanging, or it recovered on the wall");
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

			// Stand on top, look down at the edge, climb over it and all the way back to the ground.
			world.getServer().runCommand("tp @a %s %d %s 0 78".formatted(
					base.getX() + 0.5, base.getY() + HEIGHT, base.getZ() + 0.5));
			context.waitTicks(20);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(90);
			checkClimbing(context, world, true, "could not climb down over the edge");
			check(Math.abs(playerY(context) - (base.getY() + HEIGHT - 2)) < 0.05,
					"not hanging below the edge: " + playerY(context));
			context.getInput().holdKey(options -> options.keyDown);
			context.waitFor(client -> !ClientClimb.isActive(), 300);
			context.getInput().releaseKey(options -> options.keyDown);
			context.waitTicks(20);
			check(Math.abs(playerY(context) - base.getY()) < 0.05, "did not reach the ground: " + playerY(context));
			checkHealth(world, "hurt while climbing down");

			// The same wall with a snow block on top: up over the snow, then down over it again.
			world.getServer().runCommand("setblock %d %d %d minecraft:snow_block".formatted(
					base.getX(), base.getY() + HEIGHT, base.getZ()));
			setStamina(world, 100);
			grabWall(context, world, base);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> !ClientClimb.isActive(), 400);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(30);
			checkClimbing(context, world, false, "still climbing on the snow");
			check(Math.abs(playerY(context) - (base.getY() + HEIGHT + 1)) < 0.05,
					"not on top of the snow: " + playerY(context));
			world.getServer().runCommand("tp @a %s %d %s 0 78".formatted(
					base.getX() + 0.5, base.getY() + HEIGHT + 1, base.getZ() + 0.5));
			context.waitTicks(20);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(90);
			checkClimbing(context, world, true, "could not climb down over the snow");
			check(Math.abs(playerY(context) - (base.getY() + HEIGHT - 2)) < 0.05,
					"not hanging below the snow: " + playerY(context));
			context.getInput().holdKey(options -> options.keyDown);
			context.waitFor(client -> !ClientClimb.isActive(), 300);
			context.getInput().releaseKey(options -> options.keyDown);
			context.waitTicks(20);
			checkHealth(world, "hurt around the snow cap");
			world.getServer().runCommand("setblock %d %d %d minecraft:air".formatted(
					base.getX(), base.getY() + HEIGHT, base.getZ()));
			setStamina(world, 100);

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

			// Rest on the ground gives stamina back.
			setStamina(world, 40);
			context.waitTicks(80);
			check(clientStamina(context) > 50, "no recovery on the ground: " + clientStamina(context));

			// Running out of stamina on the wall means a fall.
			setStamina(world, 100);
			grabWall(context, world, base);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> client.player.getY() >= base.getY() + 1.99, 200);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(40);
			setStamina(world, 1);
			context.waitTicks(80);
			checkClimbing(context, world, false, "still hanging with no stamina");
			check(Math.abs(playerY(context) - base.getY()) < 0.05, "did not fall when exhausted: " + playerY(context));

			// A tired climber slips on a hard hold (the dice are fixed so that the test is repeatable).
			BlockPos hard = world.getServer().computeOnServer(server -> findHardSecondHold(base));
			buildWall(world, hard);
			setStamina(world, 100);
			grabWall(context, world, hard);
			setStamina(world, 20);
			world.getServer().runOnServer(server -> ClimbingManager.slipRoll = () -> 0.0);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> !ClientClimb.isActive(), 100);
			context.getInput().releaseKey(options -> options.keyUp);
			world.getServer().runOnServer(server -> ClimbingManager.slipRoll = null);
			context.waitTicks(40);
			checkClimbing(context, world, false, "did not slip");
			float left = clientStamina(context);
			check(left > 10, "ran out instead of slipping: " + left);

			// Ice: refused without crampons, climbed with them.
			BlockPos ice = world.getServer().computeOnServer(server -> findEasyIceColumn(base));
			buildWall(world, ice, "packed_ice");
			setStamina(world, 100);
			standBefore(context, world, ice);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(20);
			checkClimbing(context, world, false, "climbed ice without crampons");

			// Put the crampons on by using them, looking at the sky.
			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:crampons");
			world.getServer().runCommand("tp @a %s %d %s 0 -80".formatted(
					ice.getX() + 0.5, ice.getY(), ice.getZ() + 4.5));
			context.waitTicks(20);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(20);
			check(context.computeOnClient(client -> GearManager.hasCrampons(client.player)), "crampons not put on");

			// Drawing them on the player model must not break anything.
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(20);
			context.takeScreenshot("crampons");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:ice_axe");
			world.getServer().runCommand("item replace entity @a weapon.offhand with alpineclimbing:ice_axe");
			grabWall(context, world, ice);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> client.player.getY() >= ice.getY() + 1.99, 200);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(20);
			int axeWear = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				return player.getMainHandItem().getDamageValue() + player.getOffhandItem().getDamageValue();
			});
			check(axeWear >= 2, "axes did not wear: " + axeWear);
			int cramponWear = context.computeOnClient(client -> GearManager.crampons(client.player).getDamageValue());
			check(cramponWear >= 2, "crampons did not wear: " + cramponWear);

			context.getInput().pressKey(AlpineClimbingClient.takeOffKey());
			context.waitTicks(10);
			check(context.computeOnClient(client -> GearManager.hasCrampons(client.player)), "taken off on the wall");

			// Crampons about to break give way, and the climber falls from the ice.
			world.getServer().runOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				ItemStack worn = GearManager.crampons(player).copy();
				worn.setDamageValue(worn.getMaxDamage() - 1);
				GearManager.setCrampons(player, worn);
			});
			context.getInput().holdKey(options -> options.keyUp);
			context.waitFor(client -> !ClientClimb.isActive(), 100);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(30);
			checkClimbing(context, world, false, "still on ice without crampons");
			check(!context.computeOnClient(client -> GearManager.hasCrampons(client.player)), "broken crampons kept");

			// Taking off on the ground returns them to the inventory.
			world.getServer().runOnServer(server -> GearManager.setCrampons(
					server.getPlayerList().getPlayers().getFirst(), new ItemStack(ModItems.crampons())));
			context.waitTicks(10);
			context.getInput().pressKey(AlpineClimbingClient.takeOffKey());
			context.waitTicks(20);
			check(world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				return !GearManager.hasCrampons(player)
						&& player.getInventory().contains(stack -> stack.is(holder -> holder.value() == ModItems.crampons()));
			}), "crampons not back in the inventory");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:ice_axe");
			world.getServer().runCommand("item replace entity @a weapon.offhand with alpineclimbing:ice_axe");

			// Losing an axe ends the climb.
			setStamina(world, 100);
			grabWall(context, world, base);
			world.getServer().runCommand("item replace entity @a weapon.offhand with minecraft:air");
			context.waitTicks(20);
			checkClimbing(context, world, false, "climbing with one axe");

			// Worn crampons drop on death.
			world.getServer().runCommand("clear @a");
			world.getServer().runOnServer(server -> GearManager.setCrampons(
					server.getPlayerList().getPlayers().getFirst(), new ItemStack(ModItems.crampons())));
			world.getServer().runCommand("kill @a");
			context.waitTicks(20);
			check(world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				return !GearManager.hasCrampons(player) && !player.level().getEntitiesOfClass(ItemEntity.class,
						player.getBoundingBox().inflate(6),
						item -> item.getItem().is(holder -> holder.value() == ModItems.crampons())).isEmpty();
			}), "crampons did not drop on death");
			context.runOnClient(client -> client.player.respawn());
			context.waitTicks(40);
		}
	}

	private static void buildWall(TestSingleplayerContext world, BlockPos base) {
		buildWall(world, base, "stone");
	}

	private static void buildWall(TestSingleplayerContext world, BlockPos base, String block) {
		world.getServer().runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(
				base.getX() - 1, base.getY(), base.getZ(), base.getX() + 1, base.getY() + HEIGHT - 1, base.getZ(),
				block));
	}

	/** A column far from the other walls whose ice faces are all easy. */
	private static BlockPos findEasyIceColumn(BlockPos first) {
		for (int offset = 12; offset < 600; offset++) {
			BlockPos base = first.west(offset);
			boolean easy = true;

			for (int y = 1; y < HEIGHT; y++) {
				easy &= ClimbingSurfaces.NATURAL_HOLDS.holdAt(base.above(y), Direction.SOUTH, SurfaceType.ICE)
						== HoldQuality.EASY;
			}

			if (easy) {
				return base;
			}
		}

		throw new AssertionError("no easy ice column found");
	}

	/** A column with an easy hold at head height and a hard one right above it, away from the first wall. */
	private static BlockPos findHardSecondHold(BlockPos first) {
		for (int offset = 5; offset < 200; offset++) {
			BlockPos base = first.east(offset);

			if (ClimbingSurfaces.NATURAL_HOLDS.holdAt(base.above(1), Direction.SOUTH, SurfaceType.ROCK) == HoldQuality.EASY
					&& ClimbingSurfaces.NATURAL_HOLDS.holdAt(base.above(2), Direction.SOUTH, SurfaceType.ROCK)
							== HoldQuality.HARD) {
				return base;
			}
		}

		throw new AssertionError("no hard hold found");
	}

	private static void setStamina(TestSingleplayerContext world, float value) {
		world.getServer().runOnServer(
				server -> StaminaManager.set(server.getPlayerList().getPlayers().getFirst(), value));
	}

	private static float clientStamina(ClientGameTestContext context) {
		return context.computeOnClient((Minecraft client) -> StaminaManager.get(client.player));
	}

	private static void standBefore(ClientGameTestContext context, TestSingleplayerContext world, BlockPos base) {
		world.getServer().runCommand("tp @a %s %d %s 180 0".formatted(
				base.getX() + 0.5, base.getY(), base.getZ() + 1.8));
		context.waitTicks(20);
	}

	private static void grabWall(ClientGameTestContext context, TestSingleplayerContext world, BlockPos base) {
		standBefore(context, world, base);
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
