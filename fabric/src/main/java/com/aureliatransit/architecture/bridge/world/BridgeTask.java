package com.aureliatransit.architecture.bridge.world;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;

/**
 * Work the bridge generator does over several server ticks. {@link BridgeSessions} runs tasks until their time budget is
 * spent, so a long bridge or undo never holds one tick for its whole length.
 */
interface BridgeTask {

	/** Works until done or {@code deadline} ({@link System#nanoTime()}); true when done. */
	boolean step(long deadline);

	/** The rail this task writes blocks along, which no other task may work on meanwhile; null when none. */
	default String rail() {
		return null;
	}

	/** Every block position this task may write, as {@code BlockPos.asLong()}; a task sharing one has to wait. */
	default LongSet cells() {
		return LongSets.EMPTY_SET;
	}

	/** The dimension {@link #cells} are in. */
	default String dimension() {
		return null;
	}

	/** Called once after {@link #step} returns true. */
	void finish();
}
