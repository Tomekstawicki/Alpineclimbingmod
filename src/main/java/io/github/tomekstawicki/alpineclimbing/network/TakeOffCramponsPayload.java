package io.github.tomekstawicki.alpineclimbing.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/** Client to server: take the worn crampons off. */
public record TakeOffCramponsPayload() implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<TakeOffCramponsPayload> TYPE =
			new CustomPacketPayload.Type<>(AlpineClimbing.id("take_off_crampons"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TakeOffCramponsPayload> CODEC =
			StreamCodec.unit(new TakeOffCramponsPayload());

	@Override
	public CustomPacketPayload.Type<TakeOffCramponsPayload> type() {
		return TYPE;
	}
}
