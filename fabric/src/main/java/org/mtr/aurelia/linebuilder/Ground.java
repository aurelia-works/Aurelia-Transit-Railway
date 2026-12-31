package org.mtr.aurelia.linebuilder;

/** The land as the line planner sees it, one column at a time. The game reads it from the world; tests make one up. */
public interface Ground {

	/** No land was found, or its chunk is not loaded. */
	int UNKNOWN = Integer.MIN_VALUE;

	/** The highest block of the land itself, trees and plants not counted; under water the bed. */
	int top(int x, int z);

	/** Whether water or lava stands on the land here. */
	boolean wet(int x, int z);

	/** Whether the land's top block was put there by somebody: a house, a road, a station. */
	boolean built(int x, int z);
}
