package io.github.tomekstawicki.alpineclimbing.network;

import java.util.List;

import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/**
 * Server to client: either "climbing is over" or "follow this path for this many ticks".
 *
 * @param endsAfterPath the client leaves climbing mode by itself once the path is finished
 */
public record ClimbSyncPayload(boolean climbing, Direction face, List<Vec3> path, int ticks, boolean endsAfterPath)
		implements CustomPacketPayload {
	/** The longest path is the one down over an edge, with five points. */
	public static final int MAX_POINTS = 8;

	public static final CustomPacketPayload.Type<ClimbSyncPayload> TYPE =
			new CustomPacketPayload.Type<>(AlpineClimbing.id("climb_sync"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ClimbSyncPayload> CODEC =
			CustomPacketPayload.codec(ClimbSyncPayload::write, ClimbSyncPayload::read);

	public static ClimbSyncPayload stopped() {
		return new ClimbSyncPayload(false, Direction.NORTH, List.of(), 0, false);
	}

	public static ClimbSyncPayload moving(Direction face, List<Vec3> path, int ticks, boolean endsAfterPath) {
		return new ClimbSyncPayload(true, face, path, ticks, endsAfterPath);
	}

	public ClimbSyncPayload {
		if (path.size() > MAX_POINTS) {
			// Fail where the mistake is made, not as a disconnect on the other side.
			throw new IllegalArgumentException("Climb path with " + path.size() + " points");
		}
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(climbing);
		buf.writeByte(face.get3DDataValue());
		buf.writeByte(path.size());

		for (Vec3 point : path) {
			buf.writeDouble(point.x);
			buf.writeDouble(point.y);
			buf.writeDouble(point.z);
		}

		buf.writeVarInt(ticks);
		buf.writeBoolean(endsAfterPath);
	}

	private static ClimbSyncPayload read(RegistryFriendlyByteBuf buf) {
		boolean climbing = buf.readBoolean();
		Direction face = Direction.from3DDataValue(buf.readByte());
		int size = Math.min(buf.readByte(), MAX_POINTS);
		Vec3[] path = new Vec3[Math.max(size, 0)];

		for (int i = 0; i < path.length; i++) {
			path[i] = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
		}

		return new ClimbSyncPayload(climbing, face, List.of(path), buf.readVarInt(), buf.readBoolean());
	}

	@Override
	public CustomPacketPayload.Type<ClimbSyncPayload> type() {
		return TYPE;
	}
}
