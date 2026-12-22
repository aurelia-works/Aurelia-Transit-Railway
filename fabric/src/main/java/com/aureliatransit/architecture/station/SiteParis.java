package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Curve;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Paris Gare du Nord (Hittorff, 1864). Measured on OpenStreetMap: the front to the half metre (161 m: end pavilions, wings, the pier
 * groups either side of the 17.6 m arch), the halls' outline (135 by 172 m) and where platforms 3 and 4 lie and begin. Scaled off
 * photographs with those widths as the ruler: the pavilions' cornice at 19 m and the central arch. Estimated: the gable's 28 m, the
 * other platforms, spaced evenly from the measured one, and every room. The nave's columns stand on platforms, so it is 43 m wide
 * where the real one is 35. Left out: the glass hall of 2001 beside the front, the low-level station and the platforms past 250 m.
 */
final class SiteParis extends StationSite {

	private static final String STONE = "aurelia_transit_architecture:antwerp_ornate_limestone";
	private static final String TRIM = "minecraft:smooth_quartz";
	private static final String PLINTH = "minecraft:smooth_sandstone";
	private static final String CORNICE = "minecraft:smooth_quartz_stairs";
	private static final String IRON = "aurelia_transit_architecture:steel_column_square";
	private static final Skin LIMESTONE = new Skin("minecraft:cut_sandstone", TRIM, PLINTH, TRIM, "aurelia_transit_architecture:metro_granite_floor", "minecraft:polished_andesite", TRIM,
			"minecraft:light_gray_concrete", "minecraft:andesite_stairs", "minecraft:andesite_slab", "minecraft:glass");

	private static final double MID = 80.6;
	private static final double WIDE = 161.2;
	/** Half the gabled front, and its wall line. */
	private static final double HALF = 37.2;
	private static final double FRONT = 2;
	private static final double BACK = 24;
	private static final double HEADS = 57;
	private static final double SHED = 195;
	private static final double END = 250;
	private static final double PITCH = 14.2;
	/** Where the halls end on the east, past the wing's inner corner; on the west a range of rooms runs beside them. */
	private static final double EAST = 156.6;
	private static final int UP = 9;
	private static final int THIRD = 18;
	private static final int WING = 18;
	private static final int PAVILION = 28;
	private static final int EAVES = 28;
	private static final int GABLE = 14;

	SiteParis() {
		super(-4, WIDE + 4, -14, END + 2, 0, 56, HEADS, decks());
	}

	private static Deck[] decks() {
		final Deck[] decks = new Deck[9];
		for (int n = 0; n < 9; n++) {
			// the last runs on to the hall's east wall
			decks[n] = new Deck(centre(n) - 3.1, n == 8 ? EAST : centre(n) + 3.1, HEADS - 7, END, true, n < 8);
		}
		return decks;
	}

	/** The middle of a platform; the first is platform 3 and 4 as measured, the fourth and sixth carry the nave's columns. */
	private static double centre(int n) {
		return MID + (n - 3.5) * PITCH;
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.PARIS;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	double[] street() {
		return new double[]{MID, -9, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", TRIM, "aurelia_transit_architecture:ticket_vending_machine");
	}

	/** The front gable's height over its eaves, in blocks. */
	private static double gable(double a) {
		return 1 + GABLE * Math.max(0, 1 - Math.abs(a - MID) / HALF);
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] centre = m.rect(MID - HALF, MID + HALF, FRONT, BACK);
		m.mass(centre, LIMESTONE, EAVES, pitched(false, (a, d, edge) -> gable(a)), storey(0, room("departures hall", Use.HALL, null)));
		for (final int s : new int[]{-1, 1}) {
			final String side = s < 0 ? "west " : "east ";
			m.mass(strip(m, s, MID - 21.7, MID, .6, 14), LIMESTONE, PAVILION, flat(2), storey(0, room(side + "booking hall", Use.TICKETS, null)),
					storey(UP, room(side + "offices", Use.OFFICE, null)), storey(THIRD, room(side + "board room", Use.OFFICE, null)));
			m.mass(strip(m, s, HALF - .6, MID - 21.1, FRONT, BACK), LIMESTONE, WING, flat(2), storey(0, room(side + (s < 0 ? "café" : "shops"), s < 0 ? Use.CAFE : Use.SHOP, null)), storey(UP, room(side + "lounge", Use.LOUNGE, null)));
			if (s > 0) {
				continue;
			}
			m.mass(strip(m, s, MID - 21.6, MID - 5.5, 13.4, 115), LIMESTONE, WING, flat(2),
					storey(0, room(side + "left luggage", Use.SHOP, strip(m, s, 50, 90, 0, cut(m, 45))), room(side + "waiting room", Use.WAITING, strip(m, s, 50, 90, 0, cut(m, 80))), room(side + "restaurant", Use.CAFE, null)),
					storey(UP, room(side + "station offices", Use.OFFICE, strip(m, s, 50, 90, 0, cut(m, 62))), room(side + "control room", Use.OFFICE, null)));
		}
		m.paving(m.rect(-3, WIDE + 3, -13, BACK + .4), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(-3, 6, BACK, 116), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(21, EAST, BACK, HEADS), 0, "aurelia_transit_architecture:metro_granite_floor");
		m.paving(m.rect(21, 23, HEADS, SHED), 0, "aurelia_transit_architecture:metro_granite_floor");
		platforms(m);
		front(m, centre);
		for (final int s : new int[]{-1, 1}) {
			side(m, s);
		}
		range(m);
		sheds(m);
	}

	private static double cut(RoomModel m, double d) {
		return 13.4 + Math.round((d - 13.4) / 6) * 6;
	}

	private static boolean[] strip(RoomModel m, int side, double from, double to, double d0, double d1) {
		return side < 0 ? m.rect(MID - to, MID - from, d0, d1) : m.rect(MID + from, MID + to, d0, d1);
	}

	/** One straight pitch over the great hall on two rows of tall columns, a lower one over the tracks each side. */
	private static void sheds(RoomModel m) {
		final String sheet = "minecraft:gray_concrete";
		final String glass = "minecraft:glass";
		m.shed(centre(1), centre(6), BACK + .7, SHED, false, new RoomModel.Vault(new double[]{centre(1), centre(2), centre(5), centre(6)}, 17, 24, 0, new double[]{0, .5}, Curve.STRAIGHT), 11.4, IRON, sheet, glass, false, true);
		m.shed(22, centre(1), BACK + .7, SHED, false, new RoomModel.Vault(new double[]{22, centre(1)}, 12, 6, 0, new double[]{0, .4}, Curve.STRAIGHT), 11.4, IRON, sheet, glass, false, true);
		m.shed(centre(6), EAST - 1, BACK + .7, SHED, false, new RoomModel.Vault(new double[]{centre(6), centre(8), EAST - 1}, 12, 9, 0, new double[]{0, .4}, Curve.STRAIGHT), 11.4, IRON, sheet, glass, false, true);
	}

	/** Hittorff's front: a great arch between two lesser ones, giant pilasters in pairs, a statue of a city over every pair and Paris on the peak. */
	private static void front(RoomModel m, boolean[] centre) {
		m.cut(MID, FRONT, window(27, 11, 20, Head.ROUND).lights(3));
		m.archivolt(MID, FRONT, 17, 13.6, 16.4, 14, 1, TRIM);
		m.row(MID - 9.4, MID + 9.4, FRONT, 2.67, portal(3, 1, 7, Head.FLAT));
		m.block(MID, FRONT, 27, 8, 10, 1, TRIM);
		for (int n = -3; n <= 3; n++) {
			if (n != 0) {
				m.figure(MID + n * 2.67 - Math.signum(n) * 1.33, FRONT, 11, TRIM);
			}
		}
		m.panel(MID, FRONT, 5, 17, 23, TRIM);
		m.dial(MID, FRONT, 21, 2.4, TRIM, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		m.lettering("gare du nord", MID, FRONT, 9);
		for (final int s : new int[]{-1, 1}) {
			final double arch = MID + s * 24.4;
			m.cut(arch, FRONT, window(11, 10, 13, Head.ROUND).lights(3));
			m.archivolt(arch, FRONT, 17, 5.6, 7.4, 6, 1, TRIM);
			m.row(arch - 4, arch + 4, FRONT, 2.67, portal(3, 1, 6, Head.FLAT));
			m.block(arch, FRONT, 11, 7, 9, 1, TRIM);
			for (final double group : new double[]{15.2, 32.7}) {
				final double c = MID + s * group;
				for (final double off : new double[]{-3.2, 3.2}) {
					m.column(c + off, FRONT, 1, 23, 3, "minecraft:quartz_pillar", TRIM);
					final int half = (int) (2 * gable(c + off));
					m.figure(c + off, FRONT, EAVES + half / 2 + half % 2 + 1, TRIM);
				}
				m.cut(c, FRONT, window(3, 2, 6, Head.ROUND));
				m.cut(c, FRONT, window(3, 12, 7, Head.ROUND));
				m.block(c, FRONT, 14, 24, 26, 2, TRIM);
			}
		}
		for (int n = -1; n <= 1; n++) {
			m.figure(MID + n * 2.2, FRONT, EAVES + GABLE + (n == 0 ? 4 : 2), TRIM);
		}
		m.block(MID, FRONT, 3, EAVES + GABLE - 3, EAVES + GABLE + 3, 1, TRIM);
		m.cornice(centre, EAVES - 1, CORNICE);
		// on to the platforms: the hall is open to the shed the whole way across
		m.row(MID - 36, MID + 36, BACK, 8, arch(9, 1, 14, Head.ROUND));
		m.greatWindow(MID, BACK, 19, 55, 14, 4);
	}

	/** A wing of shops, and the pavilion at its end. */
	private static void side(RoomModel m, int s) {
		final double in = MID + s * HALF;
		final double out = MID + s * (MID - 21.4);
		final double w0 = Math.min(in, out) + 1;
		final double w1 = Math.max(in, out) - 1;
		final double pitch = 4;
		m.row(w0, w1, FRONT, pitch, portal(4, 1, 7, Head.ROUND));
		m.row(w0, w1, FRONT, pitch, window(4, UP + 2, 5, Head.ROUND));
		m.piers(w0, w1, FRONT, pitch, 4, 1, 1, WING - 2, TRIM, TRIM);
		m.row(w0, w1, BACK, pitch * 2, door(5, 1, 5));
		m.row(w0, w1, BACK, pitch, window(4, UP + 2, 5, Head.ROUND));
		final double p0 = s < 0 ? 0 : MID + MID - 21.7;
		final double p1 = p0 + 21.7;
		final double mid = (p0 + p1) / 2;
		for (final double off : new double[]{-4.2, 0, 4.2}) {
			m.cut(mid + off, .6, portal(4, 1, 7, Head.FLAT));
			m.cut(mid + off, .6, window(4, UP + 2, 5));
			m.cut(mid + off, .6, window(4, THIRD + 2, 6, Head.ROUND));
		}
		for (final double off : new double[]{-9.4, -6.8, 6.8, 9.4}) {
			m.column(mid + off, .6, 1, PAVILION - 6, 3, "minecraft:quartz_pillar", TRIM);
		}
		for (final double off : new double[]{-8.1, 8.1}) {
			m.block(mid + off, .6, 9, PAVILION + 1, PAVILION + 2, 1, TRIM);
			m.figure(mid + off, .6, PAVILION + 3, TRIM);
		}
		final double end = MID + s * MID;
		m.facing(s < 0 ? Side.LEFT : Side.RIGHT);
		for (final double d : new double[]{4.4, 7.3, 10.2}) {
			m.cutAcross(end, d, window(3, 2, 6));
			m.cutAcross(end, d, window(3, UP + 2, 5));
			m.cutAcross(end, d, window(3, THIRD + 2, 6, Head.ROUND));
		}
		m.column(end, 2.7, 1, PAVILION - 6, 3, "minecraft:quartz_pillar", TRIM);
		m.column(end, 11.9, 1, PAVILION - 6, 3, "minecraft:quartz_pillar", TRIM);
		m.facing(Side.STREET);
		final double inner = MID + s * (MID - 21.4);
		final boolean[] pavilion = strip(m, s, MID - 21.7, MID, .6, 14);
		m.band(pavilion, UP, UP, TRIM);
		m.band(pavilion, PAVILION - 5, PAVILION - 4, TRIM);
		m.cornice(pavilion, PAVILION - 1, CORNICE);
		final boolean[] wing = strip(m, s, HALF - .6, MID - 21.1, FRONT, BACK);
		m.band(wing, UP, UP, TRIM);
		m.cornice(wing, WING - 1, CORNICE);
		// inside: hall to wing to pavilion to range, and the same way round upstairs
		m.cutAcross(in, 13, arch(9, 1, 7, Head.ROUND));
		m.cutAcross(inner, 7.6, door(5, 1, 5));
		m.cutAcross(inner, 7.6, door(3, UP + 1, 4));
		m.stairs(MID + s * 47, 9, Side.TRACKS, 0, UP, 3, "minecraft:smooth_quartz_stairs");
		m.stairs(mid - s * 5, s < 0 ? 5 : 3, s < 0 ? Side.LEFT : Side.RIGHT, UP, THIRD, 3, "minecraft:smooth_quartz_stairs");
	}

	/** The range that runs back beside the tracks on the west. */
	private static void range(RoomModel m) {
		m.facing(Side.LEFT);
		final double wall = 5.5;
		m.rowAcross(wall, 15, 114, 6, portal(4, 1, 7, Head.ROUND).lights(2));
		m.rowAcross(wall, 15, 114, 6, window(4, UP + 2, 5, Head.ROUND).lights(2));
		m.piers(15, 114, wall, 6, 4, 2, 1, WING - 2, TRIM, TRIM);
		m.facing(Side.STREET);
		final double inner = 21.4;
		m.rowAcross(inner, 27, 114, 12, door(5, 1, 5));
		m.rowAcross(inner, 27, 114, 6, window(4, UP + 2, 5, Head.ROUND).lights(2));
		m.row(wall + 1, inner - 1, 115, 5, window(4, 2, 5, Head.ROUND));
		m.row(wall + 1, inner - 1, 115, 5, window(4, UP + 2, 5, Head.ROUND));
		final boolean[] outline = m.rect(wall, 21.6, 13.4, 115);
		m.band(outline, UP, UP, TRIM);
		m.cornice(outline, WING - 1, CORNICE);
		m.cut(14, 13.7, door(5, 1, 5));
		m.cut(14, 13.7, door(3, UP + 1, 4));
		m.cut(14, cut(m, 45), door(5, 1, 5));
		m.cut(14, cut(m, 80), door(5, 1, 5));
		m.cut(14, cut(m, 62), door(3, UP + 1, 4));
	}
}
