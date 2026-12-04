package io.github.tomekstawicki.alpineclimbing.rope;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A tied rope: the pitons it runs through, from the first to the last, which protects the climber.
 *
 * @param hanging the climber's weight is on the rope rather than on the wall
 */
public record Belay(List<BlockPos> points, boolean hanging) {
	public static final int MAX_POINTS = 32;

	public static final Codec<Belay> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.listOf().fieldOf("points").forGetter(Belay::points),
			Codec.BOOL.optionalFieldOf("hanging", false).forGetter(Belay::hanging)
	).apply(instance, Belay::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, Belay> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Belay::points,
			ByteBufCodecs.BOOL, Belay::hanging,
			Belay::new);

	public Belay {
		points = List.copyOf(points);
	}

	public BlockPos protection() {
		return points.getLast();
	}
}
