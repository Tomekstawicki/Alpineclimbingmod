package io.github.tomekstawicki.alpineclimbing.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/** Client to server: take off, put on, or change the oxygen flow. The server checks what is possible. */
public record GearActionPayload(int action, int slot) implements CustomPacketPayload {
	public static final int TAKE_OFF = 0;
	public static final int PUT_ON = 1;
	public static final int CYCLE_FLOW = 2;

	public static final CustomPacketPayload.Type<GearActionPayload> TYPE =
			new CustomPacketPayload.Type<>(AlpineClimbing.id("gear_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, GearActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, GearActionPayload::action,
			ByteBufCodecs.VAR_INT, GearActionPayload::slot,
			GearActionPayload::new);

	@Override
	public CustomPacketPayload.Type<GearActionPayload> type() {
		return TYPE;
	}
}
