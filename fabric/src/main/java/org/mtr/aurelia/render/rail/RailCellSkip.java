package org.mtr.aurelia.render.rail;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * The cells of one rail style that the per-frame path must leave alone this frame, because {@link RailDrawCache} drew them
 * from their buffers (or knows nothing in them is drawn). {@link #ALL} means the per-frame path has nothing left to do.
 */
public final class RailCellSkip {

	public static final RailCellSkip ALL = new RailCellSkip();

	private final LongOpenHashSet cells = new LongOpenHashSet();

	RailCellSkip() {
	}

	/** Whether the piece starting at this point is left to the cache. */
	public boolean skips(double x1, double z1) {
		return this == ALL || cells.contains(RailCells.key(x1, z1));
	}

	void clear() {
		cells.clear();
	}

	void add(long cell) {
		cells.add(cell);
	}
}
