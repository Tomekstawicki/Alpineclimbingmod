package io.github.tomekstawicki.alpineclimbing.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/** Client to server: which way the player wants to move, or that they let go of the wall. */
public record ClimbInputPayload(int direction, boolean release) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<ClimbInputPayload> TYPE =
			new CustomPacketPayload.Type<>(AlpineClimbing.id("climb_input"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ClimbInputPayload> CODEC = CustomPacketPayload.codec(
			(payload, buf) -> {
				buf.writeByte(payload.direction);
				buf.writeBoolean(payload.release);
			},
			buf -> new ClimbInputPayload(buf.readByte(), buf.readBoolean()));

	@Override
	public CustomPacketPayload.Type<ClimbInputPayload> type() {
		return TYPE;
	}
}
