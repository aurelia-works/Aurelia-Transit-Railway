package com.aureliatransit.architecture.station;

import java.util.ArrayList;
import java.util.List;

/**
 * Flat pavement drawn over the block staircase beside a curved edge line. Pavement is placed in whole blocks, so round a curve
 * its edge steps; this fills each notch between the stepped paving and the curved yellow line with a band in the pavement's own
 * texture, out to one smooth arc. The arc is a circle tangent to the two straight pavement edges the curve joins, drawn just
 * far enough out that no paved block pokes past it.
 */
public final class PaveFill {
	private PaveFill() {
	}

	/** One rung of a band: from a point on the edge line to the matching point on the smooth edge. Bands are rungs in order. */
	public record Rung(double u0, double v0, double u1, double v1) {
	}

	/** A band drawn in the pavement's texture, or in the grass's where paved blocks stick out into the grass. */
	public record Band(boolean grass, List<Rung> rungs) {
	}

	/** Which cells are paved, in plan cells (a cell spans half a cell either side of its number). */
	public interface Paved {
		boolean at(int u, int v);
	}

	/** How far the smooth edge may move from the concentric one to take in a paved block, in cells. */
	private static final double REACH = 4;
	private static final double SEARCH = 0.05;
	private static final double EPS = 1e-6;
	/**
	 * How far a paved block's corner may stand past the smooth edge, in blocks. By a tangent the edge leaves the straight side
	 * slowly, so the blocks along the side always stand a hair past it; this much is under two of a texture's sixteen pixels.
	 */
	private static final double TOLERANCE = 0.1;

	/**
	 * The band outside an end link's curve, where the taxiway turns into the link ({@link TaxiwayPaint#outerEdge}): from the yellow
	 * line out to a smooth edge over the corner {@link TaxiwayCurve#cutCells} gave back to grass.
	 */
	public static List<Rung> endTurn(AirportGeometry g, int[] link) {
		final int[] turn = TaxiwayCurve.endTurn(g, link);
		if (turn == null) {
			return new ArrayList<>();
		}
		final int side = turn[2];
		final int lineV = side > 0 ? link[1] : link[0];
		final double ru = turn[0] - (g.taxiU0() + 1);
		final double rv = Math.abs(turn[1] - lineV);
		final java.util.Set<Long> cut = TaxiwayCurve.cutCells(g);
		final Paved taxiway = (u, v) -> u >= g.taxiU0() && u <= g.taxiU1() && v >= g.taxiV0() && v <= g.taxiV1()
				&& !cut.contains(TaxiwayCurve.key(u, v));
		return band(turn[0], turn[1], ru, rv, Math.PI, Math.PI - side * Math.PI / 2, g.taxiU0() - 0.5, lineV + side * 0.5, 1, -side,
				true, taxiway);
	}

	/**
	 * Grass over the paved blocks that stick into the grass inside a turning pad's fillet ({@link TurnPad#filletLine}). The pad
	 * paves every block that reaches past the circle half a block in from the line, so the blocks' corners stand up to a block and a
	 * half inside it; this band, out to that circle, gives the grass back a smooth edge. Empty with no link.
	 */
	public static List<Rung> turnPad(AirportGeometry g, boolean high) {
		final double[] f = TurnPad.fillet(g, high);
		if (f == null) {
			return new ArrayList<>();
		}
		final int sign = high ? -1 : 1;
		final double edge = TurnPad.FILLET - 0.5;
		// a little past each tangent, so the half block a tooth keeps beyond the line's end is covered too
		final double past = 0.6 / edge;
		return ring(f[0], f[1], edge - Math.sqrt(2), edge, -sign * (Math.PI / 2 + past), past * sign, TaxiwayPaint.STEP);
	}

	/**
	 * Grass over the half block the pad paves beyond its fillet line's far end, between the line and the shoulder, where the
	 * pad's last row is wider than the rows past it. Empty with no link.
	 */
	public static List<Rung> turnPadEnd(AirportGeometry g, boolean high) {
		final double[] f = TurnPad.fillet(g, high);
		final List<Rung> out = new ArrayList<>();
		if (f != null) {
			final int sign = high ? -1 : 1;
			final double u0 = TurnPad.target(g) - 1.5;
			out.add(new Rung(u0, f[1], u0 + 1, f[1]));
			out.add(new Rung(u0, f[1] + sign * 0.5, u0 + 1, f[1] + sign * 0.5));
		}
		return out;
	}

	/** Rungs across the ring between radius r0 and r1 round (cu, cv), from angle a0 to a1. */
	static List<Rung> ring(double cu, double cv, double r0, double r1, double a0, double a1, double step) {
		final List<Rung> out = new ArrayList<>();
		final int n = Math.max(2, (int) Math.ceil(r1 * Math.abs(a1 - a0) / step));
		for (int i = 0; i <= n; i++) {
			final double a = a0 + (a1 - a0) * i / n;
			out.add(new Rung(cu + r0 * Math.cos(a), cv + r0 * Math.sin(a), cu + r1 * Math.cos(a), cv + r1 * Math.sin(a)));
		}
		return out;
	}

	/**
	 * The band for one curve. The edge line is the ellipse round (lu, lv) with radii (ru, rv), from angle a0 to a1 (u = cos,
	 * v = sin). The two straight pavement edges meet at (ku, kv); the smooth edge is the circle tangent to both, its centre at
	 * (ku + su * r, kv + sv * r). {@code convex}: the pavement lies inside that circle (the outside of a bend); otherwise outside
	 * it (a fillet filling a corner). Empty when no band fits.
	 */
	public static List<Rung> band(double lu, double lv, double ru, double rv, double a0, double a1, double ku, double kv, int su, int sv,
			boolean convex, Paved paved) {
		final double r = radius(ku, kv, su, sv, Math.min(Math.abs(ku - lu), Math.abs(kv - lv)), convex, paved);
		final List<Rung> out = new ArrayList<>();
		if (r <= 0) {
			return out;
		}
		final double cu = ku + su * r;
		final double cv = kv + sv * r;
		final int n = Math.max(2, (int) Math.ceil(Math.max(Math.max(ru, rv), r) * Math.abs(a1 - a0) / TaxiwayPaint.STEP));
		for (int i = 0; i <= n; i++) {
			final double a = a0 + (a1 - a0) * i / n;
			final double iu = lu + ru * Math.cos(a);
			final double iv = lv + rv * Math.sin(a);
			final double ou = cu + r * Math.cos(a);
			final double ov = cv + r * Math.sin(a);
			// the line must lie on the pavement side of the smooth edge, or the band would turn inside out
			final double d = Math.hypot(iu - cu, iv - cv);
			if (convex ? d > r + EPS : d < r - EPS) {
				return new ArrayList<>();
			}
			out.add(new Rung(iu, iv, ou, ov));
		}
		return out;
	}

	/**
	 * The smooth edge's radius: from {@code start} (the circle concentric with the edge line), moved toward more pavement until
	 * every paved cell in the corner lies on the pavement side of it. 0 when none within {@link #REACH} does.
	 */
	static double radius(double ku, double kv, int su, int sv, double start, boolean convex, Paved paved) {
		for (double moved = 0; moved <= REACH + EPS; moved += SEARCH) {
			final double r = convex ? start - moved : start + moved;
			if (r > 0.5 && fits(ku, kv, su, sv, r, convex, paved)) {
				return r;
			}
		}
		return 0;
	}

	/** True when no paved cell in the corner's box (side r from the corner toward the centre) crosses the circle of radius r. */
	static boolean fits(double ku, double kv, int su, int sv, double r, boolean convex, Paved paved) {
		final double cu = ku + su * r;
		final double cv = kv + sv * r;
		final int uFrom = (int) Math.floor(Math.min(ku, cu));
		final int uTo = (int) Math.ceil(Math.max(ku, cu));
		final int vFrom = (int) Math.floor(Math.min(kv, cv));
		final int vTo = (int) Math.ceil(Math.max(kv, cv));
		for (int u = uFrom; u <= uTo; u++) {
			for (int v = vFrom; v <= vTo; v++) {
				// cells whose centre lies in the box
				if ((u - ku) * su < 0 || (u - cu) * su > 0 || (v - kv) * sv < 0 || (v - cv) * sv > 0 || !paved.at(u, v)) {
					continue;
				}
				for (final double du : new double[]{-0.5, 0.5}) {
					for (final double dv : new double[]{-0.5, 0.5}) {
						final double d = Math.hypot(u + du - cu, v + dv - cv);
						if (convex ? d > r + TOLERANCE : d < r - TOLERANCE) {
							return false;
						}
					}
				}
			}
		}
		return true;
	}
}
