package io.github.tomekstawicki.alpineclimbing.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbDirection;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.climbing.Refusal;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;

public final class ModNetworking {
	private ModNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ClimbSyncPayload.TYPE, ClimbSyncPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClimbInputPayload.TYPE, ClimbInputPayload.CODEC);

		PayloadTypeRegistry.serverboundPlay().register(TakeOffCramponsPayload.TYPE, TakeOffCramponsPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TakeOffCramponsPayload.TYPE,
				(payload, context) -> GearManager.takeOffCrampons(context.player()));

		// Fabric runs play receivers on the server thread.
		ServerPlayNetworking.registerGlobalReceiver(ClimbInputPayload.TYPE, (payload, context) -> {
			if (payload.release()) {
				ClimbingManager.stop(context.player(), Refusal.RELEASED);
			} else {
				ClimbingManager.input(context.player(), ClimbDirection.byId(payload.direction()));
			}
		});
	}
}
