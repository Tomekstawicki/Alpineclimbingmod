package io.github.tomekstawicki.alpineclimbing.climbing;

/** What kind of climbing surface a block face is. */
public enum SurfaceType {
	/** Not a climbing surface at all. */
	NONE,
	/** Rock or metal polished so well that there is nothing to hold on to. */
	SMOOTH,
	ROCK,
	HARD_ROCK,
	ICE;

	public boolean isRock() {
		return this == ROCK || this == HARD_ROCK;
	}
}
