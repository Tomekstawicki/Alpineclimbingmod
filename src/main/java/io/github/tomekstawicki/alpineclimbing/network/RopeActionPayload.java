package io.github.tomekstawicki.alpineclimbing.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/** Client to server: the piton key (true) or the rope key (false) was pressed. */
public record RopeActionPayload(boolean piton) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<RopeActionPayload> TYPE =
			new CustomPacketPayload.Type<>(AlpineClimbing.id("rope_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, RopeActionPayload> CODEC = CustomPacketPayload.codec(
			(payload, buf) -> buf.writeBoolean(payload.piton),
			buf -> new RopeActionPayload(buf.readBoolean()));

	@Override
	public CustomPacketPayload.Type<RopeActionPayload> type() {
		return TYPE;
	}
}
