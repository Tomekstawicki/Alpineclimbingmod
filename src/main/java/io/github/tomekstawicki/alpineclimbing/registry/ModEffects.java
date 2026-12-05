package io.github.tomekstawicki.alpineclimbing.registry;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;

/**
 * The altitude effects and the cold. They carry no behaviour of their own: they show the values kept by
 * AltitudeManager, which applies what they mean.
 */
public final class ModEffects {
	private static Holder<MobEffect> altitudeSickness;
	private static Holder<MobEffect> acclimatization;
	private static Holder<MobEffect> hypoxia;
	private static Holder<MobEffect> altitudeExhaustion;
	private static Holder<MobEffect> oxygenTherapy;

	private static Holder<MobEffect> hypothermia;

	private ModEffects() {
	}

	public static Holder<MobEffect> altitudeSickness() {
		return altitudeSickness;
	}

	public static Holder<MobEffect> acclimatization() {
		return acclimatization;
	}

	public static Holder<MobEffect> hypoxia() {
		return hypoxia;
	}

	public static Holder<MobEffect> altitudeExhaustion() {
		return altitudeExhaustion;
	}

	public static Holder<MobEffect> oxygenTherapy() {
		return oxygenTherapy;
	}

	public static Holder<MobEffect> hypothermia() {
		return hypothermia;
	}

	public static void register() {
		hypothermia = register("hypothermia", MobEffectCategory.HARMFUL, 0x9FD8FF);
		altitudeSickness = register("altitude_sickness", MobEffectCategory.HARMFUL, 0x8A6F5A);
		acclimatization = register("acclimatization", MobEffectCategory.BENEFICIAL, 0x6CBF4E);
		hypoxia = register("hypoxia", MobEffectCategory.HARMFUL, 0x4A6FB0);
		altitudeExhaustion = register("altitude_exhaustion", MobEffectCategory.HARMFUL, 0xB08A30);
		oxygenTherapy = register("oxygen_therapy", MobEffectCategory.BENEFICIAL, 0xA8DCFF);
	}

	private static Holder<MobEffect> register(String name, MobEffectCategory category, int color) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, AlpineClimbing.id(name),
				new AltitudeEffect(category, color));
	}

	private static final class AltitudeEffect extends MobEffect {
		AltitudeEffect(MobEffectCategory category, int color) {
			super(category, color);
		}
	}
}
