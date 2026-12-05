package io.github.tomekstawicki.alpineclimbing.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;

public final class ModNetworking {
	private ModNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ClimbSyncPayload.TYPE, ClimbSyncPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClimbInputPayload.TYPE, ClimbInputPayload.CODEC);

		PayloadTypeRegistry.serverboundPlay().register(GearActionPayload.TYPE, GearActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GearActionPayload.TYPE, (payload, context) -> {
			if (!context.player().isAlive() || context.player().isSpectator()) {
				return;
			}

			GearSlot slot = GearSlot.byId(payload.slot());

			if (payload.action() == GearActionPayload.CYCLE_FLOW) {
				OxygenManager.cycleFlow(context.player());
			} else if (slot != null && payload.action() == GearActionPayload.TAKE_OFF) {
				GearManager.takeOff(context.player(), slot);
			} else if (slot != null && payload.action() == GearActionPayload.PUT_ON) {
				GearManager.equipFromInventory(context.player(), slot);
			}
		});

		PayloadTypeRegistry.serverboundPlay().register(RopeActionPayload.TYPE, RopeActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RopeActionPayload.TYPE, (payload, context) -> {
			if (!context.player().isAlive() || context.player().isSpectator()) {
				return;
			}

			if (payload.piton()) {
				ClimbingManager.hammerPiton(context.player());
			} else {
				ClimbingManager.ropeKey(context.player());
			}
		});

		// Fabric runs play receivers on the server thread.
		ServerPlayNetworking.registerGlobalReceiver(ClimbInputPayload.TYPE, (payload, context) -> {
			if (payload.release()) {
				ClimbingManager.release(context.player());
			} else {
				ClimbingManager.input(context.player(), ClimbDirection.byId(payload.direction()));
			}
		});
	}
}
