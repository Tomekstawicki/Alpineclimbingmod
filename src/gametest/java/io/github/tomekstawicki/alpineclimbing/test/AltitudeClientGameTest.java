package io.github.tomekstawicki.alpineclimbing.test;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;

import io.github.tomekstawicki.alpineclimbing.altitude.AltitudeManager;
import io.github.tomekstawicki.alpineclimbing.altitude.Condition;
import io.github.tomekstawicki.alpineclimbing.client.AlpineClimbingClient;
import io.github.tomekstawicki.alpineclimbing.client.GearScreen;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModEffects;
import io.github.tomekstawicki.alpineclimbing.stamina.StaminaManager;

/** Rushing up high, the effects, oxygen, the gear screen and what survives logging out. */
@SuppressWarnings("UnstableApiUsage")
public class AltitudeClientGameTest implements FabricClientGameTest {
	private static final int HIGH = 250;

	@Override
	public void runTest(ClientGameTestContext context) {
		double factor = ModConfig.get().altitudeTimeFactor;

		boolean canKill = ModConfig.get().altitudeDamageCanKill;

		try {
			// The test stays up long; it must not die of it on a slow machine.
			ModConfig.get().altitudeDamageCanKill = false;
			run(context);
		} finally {
			ModConfig.get().altitudeDamageCanKill = canKill;
			ModConfig.get().altitudeTimeFactor = factor;
		}
	}

	private static void run(ClientGameTestContext context) {
		TestWorldSave save;
		float acclimatization;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksRender();
			BlockPos feet = world.getServer().computeOnServer(server -> player(server).blockPosition());
			world.getServer().runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(
					feet.getX() - 3, HIGH - 1, feet.getZ() - 3, feet.getX() + 3, HIGH - 1, feet.getZ() + 3));
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("tp @a %d %d %d".formatted(feet.getX(), feet.getY(), feet.getZ()));
			context.waitTicks(60);
			check(condition(world).zone() == 0 && condition(world).sicknessLevel() == 0, "sick in the valley");

			// Straight up to the extreme altitude, with time running sixty times faster.
			world.getServer().runCommand("tp @a %d %d %d".formatted(feet.getX(), HIGH, feet.getZ()));
			ModConfig.get().altitudeTimeFactor = 60;
			context.waitTicks(120);
			ModConfig.get().altitudeTimeFactor = 1;
			context.waitTicks(40);
			Condition sick = condition(world);
			check(sick.zone() == 3, "zone: " + sick);
			check(sick.sicknessLevel() >= 1 && sick.hypoxiaLevel() >= 1, "no effects: " + sick);
			check(context.computeOnClient(client -> client.player.hasEffect(ModEffects.altitudeSickness())
					&& client.player.hasEffect(ModEffects.hypoxia())), "client shows no effects");
			check(context.computeOnClient(client -> AltitudeManager.condition(client.player).zone() == 3),
					"condition not synced");
			float cap = world.getServer().computeOnServer(server -> AltitudeManager.staminaCap(player(server)));
			float stamina = world.getServer().computeOnServer(server -> StaminaManager.get(player(server)));
			check(cap < 100 && stamina <= cap, "stamina " + stamina + " over the limit " + cap);

			// Lasting lack of air injures, and a full stomach does not heal it.
			world.getServer().runOnServer(server -> {
				Condition now = AltitudeManager.condition(player(server));
				player(server).setHealth(20);
				player(server).getFoodData().setFoodLevel(20);
				player(server).getFoodData().setSaturation(10);
				player(server).setAttached(AltitudeManager.CONDITION, new Condition(now.reference(), now.sickness(),
						3.4f, now.exhaustion(), now.zone(), now.therapy(), now.cold(), 240, now.frozen()));
			});
			context.waitTicks(140);
			float hurt = world.getServer().computeOnServer(server -> player(server).getHealth());
			check(hurt <= 19 && hurt >= 5, "health after lasting hypoxia: " + hurt);
			context.takeScreenshot("hypoxia_injury");

			// Cold without a suit, warmer with one.
			check(sick.cold() >= 1, "not cold: " + sick);
			check(context.computeOnClient(client -> client.player.hasEffect(ModEffects.hypothermia())), "no cold icon");
			world.getServer().runCommand("give @a alpineclimbing:alpine_suit");
			context.waitTicks(10);
			world.getServer().runOnServer(server -> GearManager.equipFromInventory(player(server), GearSlot.SUIT));
			context.waitTicks(60);
			check(condition(world).cold() < sick.cold(), "suit does not warm: " + condition(world));

			// Severe sickness: slower walking, no sprint, darkened edges of the view.
			double normal = world.getServer().computeOnServer(
					server -> player(server).getAttributeBaseValue(Attributes.MOVEMENT_SPEED));
			world.getServer().runOnServer(server -> {
				Condition now = AltitudeManager.condition(player(server));
				player(server).setAttached(AltitudeManager.CONDITION, new Condition(now.reference(), 3.4f,
						now.hypoxia(), now.exhaustion(), now.zone(), now.therapy(), now.cold(), now.airless(), now.frozen()));
			});
			context.waitTicks(30);
			double speed = world.getServer().computeOnServer(
					server -> player(server).getAttributeValue(Attributes.MOVEMENT_SPEED));
			check(speed < normal * 0.9, "walking speed " + speed + " of " + normal);
			check(context.computeOnClient(client -> AltitudeManager.isWinded(client.player)), "client not winded");
			check(!context.computeOnClient(client -> {
				client.player.setSprinting(true);
				return client.player.isSprinting();
			}), "sprinting while severely sick");
			context.takeScreenshot("severe_sickness");

			// Mask from the hand, tank from the gear screen's request.
			world.getServer().runCommand("item replace entity @a weapon.mainhand with alpineclimbing:oxygen_mask");
			world.getServer().runCommand("give @a alpineclimbing:oxygen_tank");
			context.waitTicks(10);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			world.getServer().runOnServer(server -> GearManager.equipFromInventory(player(server), GearSlot.TANK));
			context.waitTicks(100);
			Condition breathing = condition(world);
			check(breathing.therapy() == 1, "no therapy: " + breathing);
			check(breathing.hypoxia() < sick.hypoxia(), "hypoxia not eased: " + breathing);
			check(context.computeOnClient(client -> client.player.hasEffect(ModEffects.oxygenTherapy())), "no icon");
			int used = tankDamage(world);
			check(used >= 3 && used <= 8, "oxygen used: " + used);

			context.getInput().pressKey(AlpineClimbingClient.flowKey());
			context.waitTicks(40);
			check(condition(world).therapy() == 2, "flow II: " + condition(world));
			context.takeScreenshot("altitude");

			context.getInput().pressKey(AlpineClimbingClient.gearKey());
			context.waitTicks(10);
			check(context.computeOnClient((Minecraft client) -> client.gui.screen() instanceof GearScreen), "no screen");
			context.takeScreenshot("gear_screen");
			context.computeOnClient((Minecraft client) -> {
				client.gui.setScreen(null);
				return true;
			});
			context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			context.takeScreenshot("oxygen_worn");
			context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));

			// An almost empty tank runs out.
			world.getServer().runOnServer(server -> {
				var tank = GearManager.worn(player(server), GearSlot.TANK).copy();
				tank.setDamageValue(tank.getMaxDamage() - 3);
				GearManager.setWorn(player(server), GearSlot.TANK, tank);
			});
			context.waitTicks(60);
			check(condition(world).therapy() == 0, "therapy from an empty tank");
			check(world.getServer().computeOnServer(
					server -> OxygenManager.left(GearManager.worn(player(server), GearSlot.TANK))) == 0, "not empty");

			world.getServer().runOnServer(server -> AltitudeManager.setAcclimatization(player(server), 1.5f));
			context.waitTicks(30);
			acclimatization = world.getServer().computeOnServer(
					server -> AltitudeManager.acclimatization(player(server)));
			check(context.computeOnClient(client -> client.player.hasEffect(ModEffects.acclimatization())),
					"no acclimatization effect");
		}

		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(30);
			float after = world.getServer().computeOnServer(server -> AltitudeManager.acclimatization(player(server)));
			check(after >= acclimatization, "acclimatization lost: " + after);
			check(condition(world).sicknessLevel() >= 1, "cured by logging out");
			check(world.getServer().computeOnServer(
					server -> !GearManager.worn(player(server), GearSlot.MASK).isEmpty()), "mask lost");

			// Creative players do not feel the mountain.
			world.getServer().runCommand("gamemode creative @a");
			context.waitTicks(40);
			check(!context.computeOnClient(client -> client.player.hasEffect(ModEffects.altitudeSickness())),
					"creative player is sick");
			check(world.getServer().computeOnServer(server -> player(server).getAttributeValue(Attributes.MOVEMENT_SPEED)
					== player(server).getAttributeBaseValue(Attributes.MOVEMENT_SPEED)), "creative player is slow");
		}
	}

	private static ServerPlayer player(MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	private static Condition condition(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> AltitudeManager.condition(player(server)));
	}

	private static int tankDamage(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(
				server -> GearManager.worn(player(server), GearSlot.TANK).getDamageValue());
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
