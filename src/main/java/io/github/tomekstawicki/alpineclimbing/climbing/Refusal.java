package io.github.tomekstawicki.alpineclimbing.climbing;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/** Why the player cannot start or continue climbing. Every refusal is shown to the player. */
public enum Refusal {
	NEEDS_TWO_AXES,
	BAD_STATE,
	FALLING,
	NOT_CLIMBABLE,
	SMOOTH,
	NEEDS_CRAMPONS,
	NO_HOLD,
	NO_SPACE,
	TOO_FAR,
	PRESS_AGAIN,
	LOST_GRIP,
	RELEASED,
	TOO_TIRED,
	EXHAUSTED,
	SLIPPED,
	EDGE_TOO_FAR,
	GEAR_BROKE,
	ROPE_END,
	AT_PROTECTION;

	public Component message() {
		return Component.translatable("message.alpineclimbing." + name().toLowerCase(Locale.ROOT));
	}
}
