package io.github.tomekstawicki.alpineclimbing.altitude;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingManager;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;
import io.github.tomekstawicki.alpineclimbing.registry.ModEffects;

/**
 * Follows every player's altitude once a second. The saved values are the truth; the status effects
 * only show them, so milk cannot cure the mountain.
 */
public final class AltitudeManager {
	private static final int PERIOD = 20;
	/** Sleeping this long is a night at the camp. */
	private static final int NIGHT_TICKS = 100;
	private static final long NIGHT_COOLDOWN = 20_000;
	private static final float NIGHT_BONUS = 0.5f;
	/** A fire this close warms. */
	private static final int WARMTH_RANGE = 4;
	/** Below level III, lack of air and cold never take the last three hearts. */
	private static final float HEALTH_FLOOR = 6.0f;
	/** Out of breath, sprinting waits until this much has come back. */
	private static final float BREATH_TO_SPRINT = 0.35f;
	private static final Identifier SLOW_ID = AlpineClimbing.id("altitude_slowness");
	public static final ResourceKey<DamageType> HYPOXIA_DAMAGE =
			ResourceKey.create(Registries.DAMAGE_TYPE, AlpineClimbing.id("hypoxia"));
	public static final ResourceKey<DamageType> FREEZING_DAMAGE =
			ResourceKey.create(Registries.DAMAGE_TYPE, AlpineClimbing.id("hypothermia"));

	/** Progress kept through death: 0 to 3. */
	public static final AttachmentType<Float> ACCLIMATIZATION = AttachmentRegistry.create(
			AlpineClimbing.id("acclimatization"), builder -> builder
					.persistent(Codec.FLOAT)
					.copyOnDeath()
					.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

	/** A new body after death starts healthy. */
	public static final AttachmentType<Condition> CONDITION = AttachmentRegistry.create(
			AlpineClimbing.id("condition"), builder -> builder
					.persistent(Condition.CODEC)
					.syncWith(Condition.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Breath left for sprinting, 1 is full. Not saved: logging in rests. */
	public static final AttachmentType<Float> BREATH = AttachmentRegistry.create(
			AlpineClimbing.id("breath"), builder -> builder
					.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

	/** Present while too winded to sprint. */
	public static final AttachmentType<Boolean> WINDED = AttachmentRegistry.create(
			AlpineClimbing.id("winded"), builder -> builder
					.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private static final Map<UUID, Integer> SLEEPING = new HashMap<>();
	private static final Map<UUID, Long> LAST_NIGHT = new HashMap<>();

	private AltitudeManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AltitudeManager::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> SLEEPING.remove(listener.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SLEEPING.clear();
			LAST_NIGHT.clear();
		});
	}

	public static float acclimatization(Player player) {
		float value = player.getAttachedOrElse(ACCLIMATIZATION, 0.0f);
		return Float.isFinite(value) ? Math.clamp(value, 0.0f, AltitudeRules.MAX_ACCLIMATIZATION) : 0.0f;
	}

	public static void setAcclimatization(Player player, float value) {
		if (value != acclimatization(player)) {
			player.setAttached(ACCLIMATIZATION, value);
		}
	}

	public static Condition condition(Player player) {
		return player.getAttachedOrElse(CONDITION, Condition.HEALTHY);
	}

	public static AltitudeRules.Thresholds thresholds(Level level) {
		return AltitudeRules.thresholds(ModConfig.get(), level.getMaxY());
	}

	public static float staminaCap(Player player) {
		return AltitudeRules.staminaCap(ModConfig.get(), condition(player).sicknessLevel());
	}

	public static float drainFactor(Player player) {
		Condition condition = condition(player);
		return AltitudeRules.drainFactor(ModConfig.get(), condition.hypoxiaLevel(), condition.therapy());
	}

	public static float regenFactor(Player player) {
		return AltitudeRules.regenFactor(ModConfig.get(), condition(player).exhaustionLevel());
	}

	public static double speedFactor(Player player) {
		Condition condition = condition(player);
		return AltitudeRules.speedFactor(ModConfig.get(), condition.sicknessLevel(), condition.exhaustionLevel(),
				condition.coldLevel());
	}

	public static float breath(Player player) {
		return player.getAttachedOrElse(BREATH, 1.0f);
	}

	public static boolean isWinded(Player player) {
		return player.getAttachedOrElse(WINDED, false);
	}

	/** Sprinting uses breath, faster the higher up; standing and walking bring it back. */
	private static void breathe(ServerPlayer player) {
		ModConfig config = ModConfig.get();

		if (!config.altitudeOnFoot || !affected(player)) {
			remove(player, BREATH);
			remove(player, WINDED);
			return;
		}

		Condition condition = condition(player);
		float severity = AltitudeRules.severity(thresholds(player.level()), player.getY());
		double seconds = AltitudeRules.sprintSeconds(severity, acclimatization(player), condition.therapy(),
				condition.sicknessLevel());
		float breath = breath(player);
		boolean winded = isWinded(player);

		if (seconds <= 0.0) {
			breath = 0.0f;
		} else if (player.isSprinting() && !ClimbingManager.isClimbing(player)) {
			breath -= (float) (1.0 / (seconds * PERIOD));
		} else {
			double recovery = 8.0 * (1.0 + 0.5 * severity);
			breath += (float) (1.0 / (recovery * PERIOD));
		}

		breath = Math.clamp(breath, 0.0f, 1.0f);
		winded = breath <= 0.0f || winded && breath < BREATH_TO_SPRINT;

		if (breath >= 1.0f) {
			remove(player, BREATH);
		} else if (breath != breath(player)) {
			player.setAttached(BREATH, breath);
		}

		if (!winded) {
			remove(player, WINDED);
		} else if (!isWinded(player)) {
			player.setAttached(WINDED, true);
			player.setSprinting(false);
		}
	}

	/** Removing what is not there would still be sent to the client, every tick. */
	private static void remove(ServerPlayer player, AttachmentType<?> type) {
		if (player.hasAttached(type)) {
			player.removeAttached(type);
		}
	}

	private static void walkingSpeed(ServerPlayer player, Condition condition) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);

		if (speed == null) {
			return;
		}

		double lost = ModConfig.get().altitudeOnFoot ? AltitudeRules.walkPenalty(ModConfig.get(),
				condition.sicknessLevel(), condition.exhaustionLevel(), condition.hypoxiaLevel(),
				condition.coldLevel()) : 0.0;

		if (lost > 0) {
			speed.addOrUpdateTransientModifier(
					new AttributeModifier(SLOW_ID, -lost, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			speed.removeModifier(SLOW_ID);
		}
	}

	/** Whether a fire, lava or lit furnace is close enough to warm up. */
	public static boolean isWarm(Player player) {
		BlockPos centre = player.blockPosition();

		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-WARMTH_RANGE, -2, -WARMTH_RANGE),
				centre.offset(WARMTH_RANGE, 2, WARMTH_RANGE))) {
			BlockState state = player.level().getBlockState(pos);

			if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.LAVA)
					|| state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)
					&& (state.getBlock() instanceof CampfireBlock || state.getBlock() instanceof AbstractFurnaceBlock)) {
				return true;
			}
		}

		return false;
	}

	/** One second of the weather on the body. */
	private static float chill(ServerPlayer player, float old, float severity, double seconds) {
		if (!ModConfig.get().coldEnabled) {
			return 0.0f;
		}

		if (severity > 0 && isWarm(player)) {
			return AltitudeRules.approach(old, 0.0f, seconds, 60.0, 8.0);
		}

		Level level = player.level();
		boolean open = level.canSeeSky(player.blockPosition());
		boolean suit = !GearManager.worn(player, GearSlot.SUIT).isEmpty();
		float target = AltitudeRules.coldTarget(severity, open && level.isDarkOutside(), open && level.isRaining(),
				player.isInWater(), suit);

		// The suit wears out only while it is needed.
		if (suit && severity > 0 && player.level().getServer().getTickCount() % (PERIOD * 10) == 0) {
			GearManager.damageWorn(player, GearSlot.SUIT, 1);
		}

		return AltitudeRules.approach(old, target, seconds, 60.0, 30.0);
	}

	/**
	 * Cold costs food. Cold or lack of air that lasts injures: slowly at level I, fast at level III,
	 * which alone can kill.
	 */
	private static void suffer(ServerPlayer player, Condition old, Condition now) {
		ModConfig config = ModConfig.get();

		if (now.coldLevel() > 0) {
			player.causeFoodExhaustion(0.1f * now.coldLevel());
		}

		boolean airless = AltitudeRules.injures(config, now.airless(), now.hypoxiaLevel());
		boolean frozen = AltitudeRules.injures(config, now.frozen(), now.coldLevel());

		if (airless && !AltitudeRules.injures(config, old.airless(), old.hypoxiaLevel())) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.hypoxia_injures"));
		} else if (frozen && !AltitudeRules.injures(config, old.frozen(), old.coldLevel())) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.cold_injures"));
		}

		if (airless) {
			injure(player, HYPOXIA_DAMAGE, now.hypoxiaLevel());
		}

		if (frozen) {
			injure(player, FREEZING_DAMAGE, now.coldLevel());
		}
	}

	private static void injure(ServerPlayer player, ResourceKey<DamageType> type, int level) {
		long second = player.level().getServer().getTickCount() / PERIOD;
		boolean deadly = level >= 3 && ModConfig.get().altitudeDamageCanKill;

		if (second % AltitudeRules.damageInterval(level) != 0 || !deadly && player.getHealth() <= HEALTH_FLOOR) {
			return;
		}

		player.hurtServer(player.level(), new DamageSource(player.level().registryAccess()
				.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type)), 1.0f);
	}

	/** While cold or lack of air is injuring, a full stomach does not heal. */
	public static boolean stopsHealing(Player player) {
		Condition condition = condition(player);
		ModConfig config = ModConfig.get();
		return AltitudeRules.injures(config, condition.airless(), condition.hypoxiaLevel())
				|| AltitudeRules.injures(config, condition.frozen(), condition.coldLevel());
	}

	/** Altitude matters only to a living body in the overworld. */
	private static boolean affected(ServerPlayer player) {
		return ModConfig.get().altitudeEnabled && !player.isCreative() && !player.isSpectator()
				&& player.level().dimension() == Level.OVERWORLD;
	}

	private static void tick(MinecraftServer server) {
		boolean second = server.getTickCount() % PERIOD == 0;

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive()) {
				continue;
			}

			watchSleep(player);
			breathe(player);

			if (second) {
				update(player);
			}
		}
	}

	private static void update(ServerPlayer player) {
		if (!affected(player)) {
			player.removeAttached(CONDITION);
			walkingSpeed(player, Condition.HEALTHY);
			show(player, Condition.HEALTHY, 0);
			return;
		}

		ModConfig config = ModConfig.get();
		AltitudeRules.Thresholds thresholds = thresholds(player.level());
		float severity = AltitudeRules.severity(thresholds, player.getY());
		Condition old = player.getAttached(CONDITION);

		if (old == null) {
			// Newly arrived (first join, respawn): not counted as a rapid ascent.
			old = new Condition(severity, 0, 0, 0, 0, 0, 0, 0, 0);
		}

		double seconds = config.altitudeTimeFactor;
		float acclimatization = AltitudeRules.acclimatize(acclimatization(player), severity, seconds,
				config.acclimatizationMinutesPerLevel * 60.0);
		setAcclimatization(player, acclimatization);

		// The tank empties in real time, whatever the speed of the body's changes.
		int therapy = OxygenManager.breathe(player, severity);

		boolean climbing = ClimbingManager.isClimbing(player);
		boolean effort = climbing ? !ClimbingManager.isOnRope(player) : player.isSprinting();
		boolean resting = player.isSleeping() || !climbing && player.onGround() && !player.isSprinting();
		float reference = AltitudeRules.follow(old.reference(), severity, seconds);
		double sicknessSeconds = config.sicknessMinutesPerLevel * 60.0;
		float sickness = AltitudeRules.approach(old.sickness(),
				AltitudeRules.sicknessTarget(severity, reference, acclimatization), seconds,
				sicknessSeconds, sicknessSeconds / 2.0);
		float hypoxia = AltitudeRules.approach(old.hypoxia(),
				AltitudeRules.hypoxiaTarget(severity, acclimatization, therapy), seconds, 30.0, 10.0);
		float exhaustion = AltitudeRules.exhaustion(old.exhaustion(), severity, effort, resting, seconds, 240.0);

		float cold = chill(player, old.cold(), severity, seconds);
		Condition condition = new Condition(reference, sickness, hypoxia, exhaustion,
				AltitudeRules.zone(thresholds, player.getY()), therapy, cold,
				AltitudeRules.expose(old.airless(), AltitudeRules.level(hypoxia, 3)),
				AltitudeRules.expose(old.frozen(), AltitudeRules.level(cold, 3)));

		if (!condition.equals(player.getAttached(CONDITION))) {
			player.setAttached(CONDITION, condition);
		}

		warn(player, old, condition);
		walkingSpeed(player, condition);
		suffer(player, old, condition);
		show(player, condition, AltitudeRules.level(acclimatization, 3));
	}

	private static void warn(ServerPlayer player, Condition old, Condition now) {
		if (now.sicknessLevel() > old.sicknessLevel()) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.sickness_" + now.sicknessLevel()));
		} else if (now.hypoxiaLevel() > old.hypoxiaLevel()) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.hypoxia"));
		} else if (now.coldLevel() > old.coldLevel()) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.cold_" + now.coldLevel()));
		} else if (now.exhaustionLevel() > old.exhaustionLevel()) {
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.altitude_exhaustion"));
		}
	}

	private static void show(ServerPlayer player, Condition condition, int acclimatization) {
		effect(player, ModEffects.altitudeSickness(), condition.sicknessLevel());
		effect(player, ModEffects.hypoxia(), condition.hypoxiaLevel());
		effect(player, ModEffects.altitudeExhaustion(), condition.exhaustionLevel());
		effect(player, ModEffects.oxygenTherapy(), condition.therapy());
		effect(player, ModEffects.hypothermia(), condition.coldLevel());
		effect(player, ModEffects.acclimatization(), acclimatization);
	}

	private static void effect(ServerPlayer player, Holder<MobEffect> effect, int level) {
		MobEffectInstance current = player.getEffect(effect);

		if (current != null && current.getAmplifier() == level - 1) {
			return;
		}

		if (current != null) {
			player.removeEffect(effect);
		}

		if (level > 0) {
			player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, level - 1,
					true, false, true));
		}
	}

	/** A night spent high up adapts the body more than the same time awake. */
	private static void watchSleep(ServerPlayer player) {
		UUID id = player.getUUID();

		if (player.isSleeping()) {
			SLEEPING.merge(id, 1, Integer::sum);
			return;
		}

		Integer slept = SLEEPING.remove(id);

		if (slept == null || slept < NIGHT_TICKS || !affected(player)) {
			return;
		}

		long now = player.level().getGameTime();
		float severity = AltitudeRules.severity(thresholds(player.level()), player.getY());
		float before = acclimatization(player);
		float after = Math.max(before, Math.min(Math.min(3.0f, severity * 2.0f), before + NIGHT_BONUS));

		if (after > before && now - LAST_NIGHT.getOrDefault(id, -NIGHT_COOLDOWN) >= NIGHT_COOLDOWN) {
			LAST_NIGHT.put(id, now);
			setAcclimatization(player, after);
			player.sendOverlayMessage(Component.translatable("message.alpineclimbing.night_at_camp"));
		}
	}
}
