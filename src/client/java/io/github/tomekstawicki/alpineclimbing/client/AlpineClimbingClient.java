package io.github.tomekstawicki.alpineclimbing.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.client.render.CramponsRendering;
import io.github.tomekstawicki.alpineclimbing.client.render.OxygenRendering;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.client.render.RopeRendering;
import io.github.tomekstawicki.alpineclimbing.client.render.SuitRendering;
import io.github.tomekstawicki.alpineclimbing.network.ClimbSyncPayload;
import io.github.tomekstawicki.alpineclimbing.network.RopeActionPayload;
import io.github.tomekstawicki.alpineclimbing.network.GearActionPayload;

public class AlpineClimbingClient implements ClientModInitializer {
	private static KeyMapping releaseKey;
	private static KeyMapping takeOffKey;

	private static KeyMapping gearKey;
	private static KeyMapping flowKey;
	private static KeyMapping ropeKey;
	private static KeyMapping pitonKey;

	public static KeyMapping gearKey() {
		return gearKey;
	}

	public static KeyMapping flowKey() {
		return flowKey;
	}

	public static KeyMapping ropeKey() {
		return ropeKey;
	}

	public static KeyMapping pitonKey() {
		return pitonKey;
	}

	public static KeyMapping takeOffKey() {
		return takeOffKey;
	}

	public static KeyMapping releaseKey() {
		return releaseKey;
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(AlpineClimbing.id("climbing"));
		releaseKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.release", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, category));
		takeOffKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.take_off_crampons", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, category));
		ropeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.rope", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, category));
		pitonKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.piton", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, category));
		gearKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.gear", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, category));
		flowKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.alpineclimbing.flow", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, category));
		CramponsRendering.register();
		SuitRendering.register();
		OxygenRendering.register();
		RopeRendering.register();

		ClientPlayNetworking.registerGlobalReceiver(ClimbSyncPayload.TYPE,
				(payload, context) -> ClientClimb.receive(context.client(), payload));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> ClientClimb.reset());
		// Before vanilla reads the keys, so that item-moving keys can be swallowed while climbing.
		ClientTickEvents.START_CLIENT_TICK.register(ClientClimb::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(AlpineClimbingClient::endTick);
		HudElementRegistry.addLast(AlpineClimbing.id("climbing"), new ClimbingHud());
	}

	private static void endTick(Minecraft client) {
		while (releaseKey.consumeClick()) {
			ClientClimb.release();
		}

		while (takeOffKey.consumeClick()) {
			if (client.player != null) {
				ClientPlayNetworking.send(new GearActionPayload(GearActionPayload.TAKE_OFF, GearSlot.CRAMPONS.ordinal()));
			}
		}

		while (gearKey.consumeClick()) {
			if (client.player != null) {
				client.gui.setScreen(new GearScreen());
			}
		}

		while (flowKey.consumeClick()) {
			if (client.player != null) {
				ClientPlayNetworking.send(new GearActionPayload(GearActionPayload.CYCLE_FLOW, 0));
			}
		}

		while (ropeKey.consumeClick()) {
			if (client.player != null) {
				ClientPlayNetworking.send(new RopeActionPayload(false));
			}
		}

		while (pitonKey.consumeClick()) {
			if (client.player != null) {
				ClientPlayNetworking.send(new RopeActionPayload(true));
			}
		}

		ClimbingHud.update(client);
	}
}
