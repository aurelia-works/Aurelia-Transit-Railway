package org.mtr.test;

import org.junit.jupiter.api.Test;
import org.mtr.aurelia.render.rail.RailCells;
import org.mtr.mod.render.RailLod;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rail pieces drawn from vertex buffers are skipped on the per-frame path by cell. If the two disagree about a piece's
 * cell, or a cell is called uniform while it spans a detail level, rails show gaps or are drawn twice.
 */
public final class RailCellsTest {

	@Test
	public void negativeCoordinatesKeyToTheCellBelow() {
		assertEquals(RailCells.pack(-1, 0), RailCells.key(-0.01, 0));
		assertEquals(RailCells.pack(-1, -1), RailCells.key(-16, -0.5));
		assertEquals(RailCells.pack(0, 0), RailCells.key(15.99, 0));
		final long key = RailCells.key(-16.01, 16);
		assertEquals(-2, RailCells.cellX(key));
		assertEquals(1, RailCells.cellZ(key));
	}

	@Test
	public void aCellAcrossADetailBoundaryIsNotUniform() {
		// Camera at the origin; simple tier past 48 blocks, far tier past 128
		assertNull(tier(RailCells.key(40, 0)));
		assertNull(tier(RailCells.key(-40, -1)));
		assertEquals(RailLod.Tier.FULL, tier(RailCells.key(16, 0)));
		assertEquals(RailLod.Tier.SIMPLE, tier(RailCells.key(80, 0)));
		assertEquals(RailLod.Tier.FAR, tier(RailCells.key(200, 0)));
		assertEquals(RailLod.Tier.FAR, RailCells.uniformTier(0, 1000, 3, 8, true));
	}

	@Test
	public void aCellAcrossTheRenderDistanceStaysPerFrame() {
		assertEquals(RailCells.INSIDE, RailCells.range(10, 19, 20));
		assertEquals(RailCells.EDGE, RailCells.range(10, 20.5, 20));
		assertEquals(RailCells.OUTSIDE, RailCells.range(20.5, 30, 20));
	}

	private static RailLod.Tier tier(long key) {
		return RailCells.uniformTier(RailCells.nearest(key, 0, 0), RailCells.farthest(key, 0, 0), 3, 8, false);
	}
}
