package io.github.tomekstawicki.alpineclimbing.altitude;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the altitude is doing to a body right now. Saved with the player and synced to that player.
 *
 * @param reference severity the body has caught up with
 * @param zone      0 low, 1 medium, 2 high, 3 extreme
 * @param therapy   flow of oxygen actually breathed: 0, 1 or 2
 * @param cold      how chilled the body is
 * @param airless   how long hypoxia has lasted, see AltitudeRules.expose
 * @param frozen    the same for cold
 */
public record Condition(float reference, float sickness, float hypoxia, float exhaustion, int zone, int therapy,
		float cold, int airless, int frozen) {
	public static final Condition HEALTHY = new Condition(0, 0, 0, 0, 0, 0, 0, 0, 0);

	public static final Codec<Condition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.fieldOf("reference").forGetter(Condition::reference),
			Codec.FLOAT.fieldOf("sickness").forGetter(Condition::sickness),
			Codec.FLOAT.fieldOf("hypoxia").forGetter(Condition::hypoxia),
			Codec.FLOAT.fieldOf("exhaustion").forGetter(Condition::exhaustion),
			Codec.INT.optionalFieldOf("zone", 0).forGetter(Condition::zone),
			Codec.INT.optionalFieldOf("therapy", 0).forGetter(Condition::therapy),
			Codec.FLOAT.optionalFieldOf("cold", 0.0f).forGetter(Condition::cold),
			Codec.INT.optionalFieldOf("airless", 0).forGetter(Condition::airless),
			Codec.INT.optionalFieldOf("frozen", 0).forGetter(Condition::frozen)
	).apply(instance, Condition::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, Condition> STREAM_CODEC =
			StreamCodec.of((buf, value) -> {
				buf.writeFloat(value.reference);
				buf.writeFloat(value.sickness);
				buf.writeFloat(value.hypoxia);
				buf.writeFloat(value.exhaustion);
				buf.writeByte(value.zone);
				buf.writeByte(value.therapy);
				buf.writeFloat(value.cold);
				buf.writeShort(value.airless);
				buf.writeShort(value.frozen);
			}, buf -> new Condition(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
					buf.readByte(), buf.readByte(), buf.readFloat(), buf.readShort(), buf.readShort()));

	public int sicknessLevel() {
		return AltitudeRules.level(sickness, 3);
	}

	public int hypoxiaLevel() {
		return AltitudeRules.level(hypoxia, 3);
	}

	public int coldLevel() {
		return AltitudeRules.level(cold, 3);
	}

	public int exhaustionLevel() {
		return AltitudeRules.level(exhaustion, 2);
	}
}
