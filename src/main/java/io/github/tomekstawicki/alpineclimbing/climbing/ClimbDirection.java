package io.github.tomekstawicki.alpineclimbing.climbing;

/** Movement relative to the wall, as seen by the climber facing it. */
public enum ClimbDirection {
	NONE,
	UP,
	DOWN,
	LEFT,
	RIGHT;

	public static ClimbDirection byId(int id) {
		return id >= 0 && id < values().length ? values()[id] : NONE;
	}
}
