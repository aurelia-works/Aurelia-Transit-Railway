package org.mtr.aurelia.render.rail;

import org.mtr.mod.render.RailLod;

import javax.annotation.Nullable;

/**
 * The areas rails are built in: 16 by 16 block columns, keyed by the start of each rail piece. A piece belongs to the cell
 * its start ({@code x1, z1} of {@code RailMath.render}) is in, so the built buffers and the per-frame path agree on it.
 */
public final class RailCells {

	/** The whole cell is inside the render distance. */
	public static final int INSIDE = 0;
	/** The whole cell is outside the render distance: none of its pieces are drawn. */
	public static final int OUTSIDE = 1;
	/** The render distance's edge crosses the cell: only some of its pieces are drawn, so it stays on the per-frame path. */
	public static final int EDGE = 2;

	public static final int SIZE = 16;
	/** Distances are compared a little wide, so a cell is never called uniform when rounding puts one piece across a boundary. */
	private static final double MARGIN = 1E-3;

	private RailCells() {
	}

	public static long key(double x, double z) {
		return pack(Math.floorDiv((long) Math.floor(x), SIZE), Math.floorDiv((long) Math.floor(z), SIZE));
	}

	public static long pack(long cellX, long cellZ) {
		return (cellX << 32) | (cellZ & 0xFFFFFFFFL);
	}

	public static int cellX(long key) {
		return (int) (key >> 32);
	}

	public static int cellZ(long key) {
		return (int) key;
	}

	public static double minX(long key) {
		return (double) cellX(key) * SIZE;
	}

	public static double minZ(long key) {
		return (double) cellZ(key) * SIZE;
	}

	/** Horizontal distance from a point to the nearest point of the cell (0 inside it). */
	public static double nearest(long key, double x, double z) {
		return RailLod.boxDistance(x, z, minX(key), minZ(key), minX(key) + SIZE, minZ(key) + SIZE);
	}

	/** Horizontal distance from a point to the farthest corner of the cell. */
	public static double farthest(long key, double x, double z) {
		return RailLod.farthestBoxDistance(x, z, minX(key), minZ(key), minX(key) + SIZE, minZ(key) + SIZE);
	}

	/** Where a cell lies against the render distance (the per-frame path draws a piece when its start is at most this far). */
	public static int range(double nearest, double farthest, double renderDistance) {
		if (farthest + MARGIN <= renderDistance) {
			return INSIDE;
		}
		if (nearest - MARGIN > renderDistance) {
			return OUTSIDE;
		}
		return EDGE;
	}

	/**
	 * The detail level every piece of a cell gets ({@link RailLod#tier}), or null when the cell spans two levels. The tier only
	 * grows with distance, so the nearest and the farthest point decide it.
	 */
	@Nullable
	public static RailLod.Tier uniformTier(double nearest, double farthest, int simpleChunks, int farChunks, boolean cheapShadowPass) {
		final RailLod.Tier near = RailLod.tier(Math.max(0, nearest - MARGIN), simpleChunks, farChunks, cheapShadowPass);
		final RailLod.Tier far = RailLod.tier(farthest + MARGIN, simpleChunks, farChunks, cheapShadowPass);
		return near == far ? near : null;
	}
}
