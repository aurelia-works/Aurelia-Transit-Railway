package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.AirportGeometry.Area;
import java.util.ArrayList;
import java.util.List;

/**
 * A turning pad at a runway end, paved so the end link's inner edge sweeps round a fillet into the runway's shoulder instead of
 * stopping in a square corner. The rectangle is {@link AirportGeometry#turnPad}; this is what is paved.
 */
public final class TurnPad {
	private TurnPad() {
	}

	/** Radius, in cells, of the edge line round the fillet from the end link into the shoulder. */
	static final int FILLET = 8;

	/** The pad's paved cells as one-row taxiway areas. */
	public static List<Area> areas(AirportGeometry g, boolean high) {
		final List<Area> out = new ArrayList<>();
		final int[] rows = rows(g, high);
		for (int v = rows[0]; v <= rows[1]; v++) {
			out.add(new Area(AirportGeometry.Kind.TAXIWAY, low(g, high, v), highSide(g, high, v), v, v, AirportGeometry.OPEN_CLEARANCE));
		}
		return out;
	}

	/** True when (u, v) is paved by the pad. */
	public static boolean contains(AirportGeometry g, boolean high, int u, int v) {
		final int[] rows = rows(g, high);
		return v >= rows[0] && v <= rows[1] && u >= low(g, high, v) && u <= highSide(g, high, v);
	}

	/** First and last row the pad paves: its rectangle, and on the link's side the fillet beyond it. */
	static int[] rows(AirportGeometry g, boolean high) {
		final Area pad = g.turnPad(high);
		final double[] f = fillet(g, high);
		if (f == null) {
			return new int[]{pad.v0(), pad.v1()};
		}
		final int far = (int) Math.round(f[1]);
		return new int[]{Math.min(pad.v0(), far), Math.max(pad.v1(), far)};
	}

	/** First paved column of row {@code v} on the low-u side, the side the end link joins. */
	public static int low(AirportGeometry g, boolean high, int v) {
		final double[] f = fillet(g, high);
		if (f == null) {
			return g.turnPad(high).u0();
		}
		final int sign = high ? -1 : 1;
		final double cv = f[1];
		if ((v - (cv - sign * FILLET)) * sign <= 0) {
			// from the runway's end to the link's inner edge the pad keeps its full width
			return g.turnPad(high).u0();
		}
		if ((v - cv) * sign > 0) {
			return target(g);
		}
		// outside a circle half a cell in from the line, so the line's edge cells are paved
		final double dv = v - cv;
		final double boundary = f[0] + Math.sqrt(Math.max(0, (FILLET - 0.5) * (FILLET - 0.5) - dv * dv));
		return Math.min(target(g), (int) Math.ceil(boundary - 0.5));
	}

	/** Last paved column of row {@code v} on the high-u side, beyond the runway: the pad's edge, or the shoulder's past its rows. */
	public static int highSide(AirportGeometry g, boolean high, int v) {
		final Area pad = g.turnPad(high);
		return v < pad.v0() || v > pad.v1() ? pad.u0() + pad.u1() - target(g) : pad.u1();
	}

	/**
	 * The fillet between the end link's inner edge and the shoulder, as {@code {cu, cv}}: the centre of its edge line, a circle of
	 * {@link #FILLET} cells tangent to the link's edge row and to the last pad column before the shoulder. Null when no link joins
	 * this pad.
	 */
	public static double[] fillet(AirportGeometry g, boolean high) {
		final int[] link = link(g, high);
		if (link == null) {
			return null;
		}
		final int sign = high ? -1 : 1;
		final int inner = high ? link[0] : link[1];
		return new double[]{target(g) - 1 - FILLET, inner + sign * FILLET};
	}

	/** The end link whose rows overlap this pad, or null. */
	static int[] link(AirportGeometry g, boolean high) {
		final Area pad = g.turnPad(high);
		for (final int[] link : g.links()) {
			if (link[1] >= pad.v0() && link[0] <= pad.v1()) {
				return link;
			}
		}
		return null;
	}

	/**
	 * Where a link's edge line on row {@code v} gives way to a pad's fillet line, or NaN when it does not: the fillet starts on the
	 * end link's inner edge row.
	 */
	public static double filletStart(AirportGeometry g, int v) {
		if (!g.spec().turnPads()) {
			return Double.NaN;
		}
		for (final boolean high : new boolean[]{false, true}) {
			final double[] f = fillet(g, high);
			final int sign = high ? -1 : 1;
			if (f != null && v == (int) Math.round(f[1] - sign * FILLET)) {
				return f[0];
			}
		}
		return Double.NaN;
	}

	/**
	 * The first column a link's painted edge line on row {@code v} leaves to the pad, or NaN: the fillet's start on the end link's
	 * inner edge, and one past the pad's edge on its outer edge, where the line turns the corner into the pad's own edge.
	 */
	public static double edgeStop(AirportGeometry g, int v) {
		final double fillet = filletStart(g, v);
		if (!Double.isNaN(fillet) || !g.spec().turnPads()) {
			return fillet;
		}
		for (final boolean high : new boolean[]{false, true}) {
			final int[] link = link(g, high);
			if (link != null && v == (high ? link[1] : link[0])) {
				return g.turnPad(high).u0() + 1;
			}
		}
		return Double.NaN;
	}

	/** The fillet's edge line, from the link's inner edge to the last pad column before the shoulder. Empty with no link. */
	public static List<TaxiwayPaint.Strip> filletLine(AirportGeometry g, boolean high) {
		final List<TaxiwayPaint.Strip> out = new ArrayList<>();
		final double[] f = fillet(g, high);
		if (f != null) {
			final int sign = high ? -1 : 1;
			TaxiwayPaint.arc(out, f[0], f[1], FILLET, FILLET, -sign * Math.PI / 2, 0, Double.MAX_VALUE);
		}
		return out;
	}

	/** First shoulder column on the low side (the runway's edge with no shoulder): where the fillet ends. */
	static int target(AirportGeometry g) {
		return g.runwayU0().get(0) - g.dims().shoulder();
	}
}
