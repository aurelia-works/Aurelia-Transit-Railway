package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Frankfurt (Main) Hauptbahnhof (Eggert and Faust, 1888). Measured on OpenStreetMap: the building's outline, the five halls'
 * widths and length, and their heights (28 m the three great ones, 20 m the outer two). Scaled off a square-on photograph with the
 * 30 m arch as the ruler: the front's cornices, arches, pylons and the Atlas over it. Estimated: where the platforms lie in the
 * halls (none are mapped), the rooms of the wings, and that the platforms end with the halls.
 */
final class SiteFrankfurt extends StationSite {

	private static final String STONE = "aurelia_transit_architecture:frankfurt_sandstone_ashlar";
	private static final String RUSTIC = "aurelia_transit_architecture:frankfurt_sandstone_rusticated";
	private static final String TRIM = "minecraft:smooth_sandstone";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String STEEL = "aurelia_transit_architecture:steel_column_square";
	private static final String BRONZE = "minecraft:oxidized_copper";
	private static final Skin SANDSTONE = new Skin(STONE, TRIM, RUSTIC, TRIM, "aurelia_transit_architecture:metro_granite_floor", "minecraft:polished_andesite", TRIM, "minecraft:deepslate_tiles",
			"minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab", "minecraft:glass");

	private static final double MID = 134.5;
	private static final double BACK = 60.5;
	private static final double HEADS = 80;
	private static final double END = 250;
	private static final double[] HALLS = {16.5, 50.6, 107.2, 163.8, 219.9, 254.5};
	/** The wings' upper floor and cornice, and the pylons' beside the arch. */
	private static final int UP = 10;
	private static final int WING = 20;
	private static final int PYLON = 34;

	SiteFrankfurt() {
		super(0, 270, -22, END + 2, 0, 58, HEADS, decks());
	}

	private static Deck[] decks() {
		final java.util.List<Deck> decks = new java.util.ArrayList<>();
		for (int h = 0; h + 1 < HALLS.length; h++) {
			final double wide = HALLS[h + 1] - HALLS[h];
			final int n = wide > 50 ? 3 : 2;
			for (int p = 0; p < n; p++) {
				final double c = HALLS[h] + (p + .5) * wide / n;
				decks.add(new Deck(c - 4.6, c + 4.6, HEADS - 7, END, true, true));
			}
		}
		return decks.toArray(new Deck[0]);
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.SANDSTONE;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	double[] street() {
		return new double[]{MID, -16, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", TRIM, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] centre = m.rect(MID - 24, MID + 24, 2, BACK);
		m.mass(centre, SANDSTONE, PYLON, pitched(false, (a, d, edge) -> 13 * Math.max(0, 1 - Math.pow((a - MID) / 20.5, 2))), storey(0, room("reception hall", Use.HALL, null)));
		for (int t = 0; t < 2; t++) {
			final int s = t == 0 ? -1 : 1;
			final String side = t == 0 ? "south " : "north ";
			final double first = partition(m, s, 49);
			final double second = partition(m, s, 74);
			final double upper = partition(m, s, 60);
			// the bay beside the great arch, the long wing set back behind it, the corner pavilion
			m.mass(strip(m, s, 23.4, 30, 4, BACK), SANDSTONE, WING, pitched(true, hip(.6, 5)), storey(0, room(side + "side hall", Use.HALL, null)), storey(UP, room(side + "stair landing", Use.PLAIN, null)));
			m.mass(strip(m, s, 29.4, 97, 27, BACK), SANDSTONE, WING, pitched(true, hip(.7, 7)),
					storey(0, room(side + "travel centre", Use.TICKETS, strip(m, s, 23, first, 26, 62)), room(side + "food hall", Use.CAFE, strip(m, s, first, second, 26, 62)), room(side + "market", Use.SHOP, null)),
					storey(UP, room(side + "lounge", Use.LOUNGE, strip(m, s, 23, upper, 26, 62)), room(side + "offices", Use.OFFICE, null)));
			m.mass(strip(m, s, 96.4, 130, 38, BACK), SANDSTONE, WING + 4, pitched(true, hip(1, 9)), storey(0, room(side + "bookshop", Use.SHOP, null)), storey(UP, room(side + "archive", Use.OFFICE, null)));
		}
		m.paving(m.rect(1, 269, -20, BACK), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(HALLS[0], HALLS[5], BACK, HEADS), 0, "aurelia_transit_architecture:metro_granite_floor");
		for (final double a : HALLS) {
			m.paving(m.rect(a - .6, a + .8, HEADS, END), 0, "aurelia_transit_architecture:metro_granite_floor");
		}
		platforms(m);
		front(m, name, centre);
		for (final int s : new int[]{-1, 1}) {
			wing(m, s);
		}
		m.shed(HALLS[0], HALLS[5], BACK + .7, END, false, new RoomModel.Vault(HALLS, 8, 34, .1, new double[]{0, .22, .5, .72}, RoomModel.Curve.ROUND), 9.3, STEEL, "minecraft:light_gray_concrete", "minecraft:glass", true, true);
	}

	/** A rectangle at the same distance either side of the middle. */
	private static boolean[] strip(RoomModel m, int side, double from, double to, double d0, double d1) {
		return side < 0 ? m.rect(MID - to, MID - from, d0, d1) : m.rect(MID + from, MID + to, d0, d1);
	}

	/** How far from the middle a partition stands: between two of the wing's windows. */
	private static double partition(RoomModel m, int s, double off) {
		return s * (m.between(s < 0 ? MID - 96 : MID + 31, s < 0 ? MID - 31 : MID + 96, 6, 5, MID + s * off) - MID);
	}

	/** The great arch: a fan window over three doors, between two pylons, Atlas and the globe on its crown. */
	private static void front(RoomModel m, String name, boolean[] centre) {
		m.band(centre, 1, 9, RUSTIC);
		m.greatWindow(MID, 2, 23, 43, 17, 4);
		m.archivolt(MID, 2, 23, 21.6, 25, 17, 1, TRIM);
		m.archivolt(MID, 2, 23, 25, 27, 17, 2, STONE);
		for (int n = -1; n <= 1; n++) {
			m.cut(MID + n * 10.6, 2, portal(9, 1, 14, Head.ROUND).lights(2));
			m.archivolt(MID + n * 10.6, 2, 11, 4.6, 6.4, 6, 1, TRIM);
			// out to the cross platform
			m.cut(MID + n * 10.6, BACK, portal(9, 1, 14, Head.ROUND).lights(2));
		}
		m.greatWindow(MID, BACK, 23, 33, 13, 4);
		for (final double a : new double[]{MID - 5.3, MID + 5.3, MID - 15.6, MID + 15.6}) {
			m.block(a, 2, 4, 1, 19, 1, RUSTIC);
		}
		for (final int s : new int[]{-1, 1}) {
			m.block(MID + s * 20.4, 2, 9, 1, 20, 2, RUSTIC);
			m.block(MID + s * 20.4, 2, 9, 21, 22, 3, TRIM);
			m.block(MID + s * 20.4, 2, 7, 23, PYLON - 1, 1, STONE);
			m.figure(MID + s * 20.4, 0, 23, TRIM);
			m.lantern(MID + s * 21.6, 4.6, STONE, "minecraft:sandstone_wall", "minecraft:smooth_sandstone", CORNICE);
		}
		m.band(centre, 21, 21, TRIM);
		m.cornice(centre, 21, CORNICE);
		m.cornice(centre, PYLON - 1, CORNICE);
		m.panel(MID, 2, 9, 23, 25, TRIM);
		m.panel(MID, 2, 7, 26, 30, TRIM);
		m.dial(MID, 2, 27, 2.6, TRIM, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		m.lettering("hauptbahnhof", MID, 2, 20);
		m.globe(MID, 3.4, TRIM, BRONZE);
	}

	private static void wing(RoomModel m, int s) {
		final double in = MID + s * 26.9;
		m.cut(in, 4, portal(4, 1, 8, Head.ROUND));
		m.archivolt(in, 4, 7, 2.6, 4.2, 2, 1, TRIM);
		m.cut(in, 4, window(4, UP + 5, 3));
		m.cut(in, BACK, door(5, 1, 6));
		for (final double d : new double[]{14, 51}) {
			m.cutAcross(MID + s * 23.7, d, RoomModel.arch(9, 1, 7, Head.ROUND));
		}
		m.cutAcross(MID + s * 29.7, 44, door(5, 1, 5));
		m.cutAcross(MID + s * 29.7, 56, door(3, UP + 1, 4));
		for (final double to : new double[]{partition(m, s, 49), partition(m, s, 74)}) {
			m.cutAcross(MID + s * to, 44, door(5, 1, 5));
		}
		m.cutAcross(MID + s * partition(m, s, 60), 44, door(3, UP + 1, 4));
		m.cutAcross(MID + s * 96.7, 50, door(3, 1, 4));
		m.cutAcross(MID + s * 96.7, 50, door(3, UP + 1, 4));
		m.stairs(s < 0 ? 106.4 : 160.4, 34, Side.TRACKS, 0, UP, 3, "minecraft:smooth_quartz_stairs");
		final double a0 = s < 0 ? MID - 96 : MID + 31;
		final double a1 = s < 0 ? MID - 31 : MID + 96;
		final double pitch = 6;
		m.row(a0, a1, 27, pitch, portal(5, 1, 8, Head.ROUND).lights(2));
		m.row(a0, a1, 27, pitch, window(4, UP + 3, 5, Head.ROUND).lights(1));
		m.piers(a0, a1, 27, pitch, 5, 2, 1, WING - 2, RUSTIC, TRIM);
		m.row(a0, a1, BACK, pitch * 2, door(5, 1, 5));
		m.row(a0, a1, BACK, pitch, window(4, UP + 3, 5, Head.ROUND).lights(1));
		final double c0 = s < 0 ? MID - 129 : MID + 97.4;
		final double c1 = s < 0 ? MID - 97.4 : MID + 129;
		m.row(c0, c1, 38, pitch, portal(5, 1, 8, Head.ROUND).lights(2));
		m.row(c0, c1, 38, pitch, window(4, UP + 3, 7, Head.ROUND).lights(1));
		m.piers(c0, c1, 38, pitch, 5, 2, 1, WING + 2, RUSTIC, TRIM);
		m.rowAcross(MID + s * 130, 39, 59, pitch, window(4, 3, 5, Head.ROUND).lights(1));
		m.rowAcross(MID + s * 130, 39, 59, pitch, window(4, UP + 3, 7, Head.ROUND).lights(1));
		m.rowAcross(MID + s * 30, 5, 26, pitch, window(4, 3, 6, Head.ROUND).lights(1));
		m.rowAcross(MID + s * 30, 5, 26, pitch, window(4, UP + 3, 5, Head.ROUND).lights(1));
		for (final boolean[] outline : new boolean[][]{strip(m, s, 23.4, 30, 4, BACK), strip(m, s, 29.4, 97, 27, BACK)}) {
			m.band(outline, UP, UP, TRIM);
			m.band(outline, WING - 1, WING, TRIM);
			m.cornice(outline, WING - 1, CORNICE);
		}
		final boolean[] corner = strip(m, s, 96.4, 130, 38, BACK);
		m.band(corner, UP, UP, TRIM);
		m.band(corner, WING + 3, WING + 4, TRIM);
		m.cornice(corner, WING + 3, CORNICE);
		m.quoins(corner, 2, WING + 2, RUSTIC);
	}
}
