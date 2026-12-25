package org.mtr.aurelia.render.rail;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * The cells of one rail style that the per-frame path must leave alone this frame, because {@link RailDrawCache} drew them
 * from their buffers (or knows nothing in them is drawn). {@link #ALL} means the per-frame path has nothing left to do.
 */
public final class RailCellSkip {

	public static final RailCellSkip ALL = new RailCellSkip();

	private final LongOpenHashSet cells = new LongOpenHashSet();

	/** The last cell asked about: the pieces of a rail come one after another, so most are in the same cell as the one before. */
	private boolean asked;
	private long askedKey;
	private boolean answer;

	RailCellSkip() {
	}

	/** Whether the piece starting at this point is left to the cache. */
	public boolean skips(double x1, double z1) {
		if (this == ALL) {
			return true;
		}
		final long key = RailCells.key(x1, z1);
		if (!asked || key != askedKey) {
			asked = true;
			askedKey = key;
			answer = cells.contains(key);
		}
		return answer;
	}

	void clear() {
		cells.clear();
		asked = false;
	}

	void add(long cell) {
		cells.add(cell);
		asked = false;
	}
}
