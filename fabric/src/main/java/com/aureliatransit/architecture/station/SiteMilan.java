package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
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
 * Milano Centrale (Stacchini, 1931). Measured on OpenStreetMap: the ten platforms and the line their buffers stand on. Published:
 * the 207 m front, the five sheds' spans (72.8 m by 36 m high, two of 44.9 m, two of 21 m), the head gallery 24 m deep, the tracks
 * 7.4 m over the street. Scaled off a square-on photograph: the central block's width and the heights of its order, attic and
 * wings. Estimated: the depth of the front ranges and every room but the three great halls. The luggage platforms are left out
 * and the platforms stop at 235 m of their 320.
 */
final class SiteMilan extends StationSite {

	private static final String STONE = "aurelia_transit_architecture:roma_travertine";
	private static final String TRIM = "minecraft:smooth_quartz";
	private static final String GREY = "minecraft:polished_andesite";
	private static final String CORNICE = "minecraft:smooth_quartz_stairs";
	private static final String STEEL = "aurelia_transit_architecture:steel_column_square";
	private static final Skin MARBLE = new Skin(STONE, TRIM, GREY, "aurelia_transit_architecture:antwerp_polished_marble_wall", "aurelia_transit_architecture:antwerp_marble_floor_tile", GREY,
			TRIM, "minecraft:weathered_cut_copper", "minecraft:weathered_cut_copper_stairs", "minecraft:weathered_cut_copper_slab", "minecraft:glass");

	private static final int G = -11;
	/** The front's upper storey, its cornice, and the great attic's top. */
	private static final int UP = 12;
	private static final int WING = 23;
	private static final int ATTIC = 43;
	private static final double MID = 103.5;
	private static final double HEADS = 88;

	SiteMilan() {
		super(-4, 211, -26, 323, G, 56, HEADS, decks());
	}

	private static Deck[] decks() {
		final double[][] faces = {{10.4, 19.3}, {27.9, 36.8}, {45.7, 54.6}, {63.2, 72.5}, {81.2, 90.1}, {99, 107.9}, {116.7, 125.6}, {134.5, 143.6}, {152.3, 161.5}, {170, 179}};
		final Deck[] decks = new Deck[faces.length];
		for (int n = 0; n < faces.length; n++) {
			decks[n] = new Deck(faces[n][0], faces[n][1], HEADS - 8, 323, true, true);
		}
		return decks;
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.MILAN;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	int rise() {
		return -G;
	}

	@Override
	double[] street() {
		return new double[]{MID, -20, G};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", TRIM, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] front = m.rect(MID - 25.8, MID + 25.8, -4, 52.7);
		final boolean[] head = m.rect(0, 207, 52, 78);
		// the carriage gallery runs through the front; the ticket hall behind it is open to the attic, whose windows light it
		m.mass(front, MARBLE, ATTIC, new RoomModel.Roof(0, java.util.List.of(SiteMilan::attic), false),
				storey(G, room("carriage gallery", Use.PASSAGE, m.rect(0, 207, -5, 23.4)), room("ticket hall", Use.TICKETS, null)),
				storey(21, room("ticket hall", Use.PLAIN, null)));
		m.gallery(m.rect(MID - 25, MID + 25, 46, 52), 0, MARBLE.floor());
		m.mass(head, MARBLE, WING, pitched(false, (a, d, edge) -> 12 * Math.sqrt(Math.max(0, 1 - Math.pow((d - 65) / 13, 2)))),
				storey(G, room("lower hall", Use.HALL, null)), storey(0, room("head gallery", Use.HALL, null)));
		final String[] west = {"west carriage gallery", "left luggage", "first class waiting room", "restaurant", "west offices"};
		final String[] east = {"east carriage gallery", "market", "second class waiting room", "bookshop", "east offices"};
		for (int t = 0; t < 2; t++) {
			final String[] names = t == 0 ? west : east;
			final double a0 = t == 0 ? 0 : MID + 25.2;
			final double a1 = t == 0 ? MID - 25.2 : 207;
			m.mass(m.rect(a0, a1, 0, 21), MARBLE, WING, pitched(true, (a, d, edge) -> Math.min(edge, 7 * Math.sqrt(Math.max(0, 1 - Math.pow((d - 10.5) / 10.5, 2))))),
					storey(G, room(names[0], Use.PASSAGE, null)), storey(0, room(names[2], Use.WAITING, null)), storey(UP, room(names[4], Use.OFFICE, null)));
			m.mass(m.rect(a0, a1, 20.4, 52.7), MARBLE, UP, flat(2), storey(G, room(names[1], Use.SHOP, null)), storey(0, room(names[3], t == 0 ? Use.CAFE : Use.SHOP, null)));
		}
		m.retain(m.rect(-.7, 207.7, 77.4, 322), G, -2, "aurelia_transit_architecture:uk_blue_engineering_brick", TRIM);
		m.retain(m.rect(-.7, 0, 77.4, 322), -1, 0, STONE, TRIM);
		m.retain(m.rect(207, 207.7, 77.4, 322), -1, 0, STONE, TRIM);
		m.paving(m.rect(-3, 210, -25, 0), G, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(0, 207, 78, HEADS), 0, "aurelia_transit_architecture:metro_granite_floor");
		for (final double a : new double[]{1.1, 22.2, 184.8, 205.6}) {
			// a strip of ground for the shed's feet, the luggage platforms' among them
			m.paving(m.rect(a - .6, a + .8, HEADS, 322), 0, "aurelia_transit_architecture:metro_granite_floor");
		}
		platforms(m);

		ways(m);
		centre(m, name, front);
		for (int t = 0; t < 2; t++) {
			wing(m, t == 0 ? 0 : MID + 25.8, t == 0 ? MID - 25.8 : 207, t == 0);
		}
		gallery(m, head);
		m.shed(1.1, 205.9, 78.6, 322, false, new RoomModel.Vault(new double[]{1.1, 22.2, 67.1, 139.9, 184.8, 205.9}, 8, 44, .08, new double[]{0, .1, .3, .72}, RoomModel.Curve.ROUND), 12, STEEL,
				"minecraft:gray_concrete", "minecraft:glass", true, true);
	}

	/** A low roof, and along the front three segmental heads over the attic's windows. */
	private static double attic(double a, double d, double edge) {
		final double off = Math.min(Math.abs(a - MID), Math.abs(Math.abs(a - MID) - 14.5)) / 6;
		return d < -2 && off < 1 ? 1 + 4 * Math.sqrt(1 - off * off) : d < 0 ? 1 : Math.max(1, 5 - Math.abs(a - MID) / 6);
	}

	/** Two great stairs from the ticket hall up to the head gallery, lifts beside them, and the way on to the upper gallery along both walls. */
	private static void ways(RoomModel m) {
		final String steps = "minecraft:smooth_quartz_stairs";
		m.stairs(MID - 17.4, 36.6, Side.TRACKS, G, 0, 9, steps);
		m.stairs(MID + 11.4, 36.6, Side.TRACKS, G, 0, 9, steps);
		m.lift(MID - 7, 49.6, Side.RIGHT, "aurelia_transit_architecture:clear_float_glass", STEEL, STEEL, G, 0);
		m.lift(MID + 7, 48.9, Side.LEFT, "aurelia_transit_architecture:clear_float_glass", STEEL, STEEL, G, 0);
		m.gallery(m.rect(MID - 25, MID - 21.6, 31.4, 38), 11, MARBLE.floor());
		m.gallery(m.rect(MID + 21.6, MID + 25, 31.4, 38), 11, MARBLE.floor());
		m.stairs(MID - 22.4, 46.6, Side.STREET, 0, 11, 3, steps);
		m.stairs(MID + 24, 46.6, Side.STREET, 0, 11, 3, steps);
		m.stairs(MID - 22.4, 31.2, Side.STREET, 11, 21, 3, steps);
		m.stairs(MID + 24, 31.2, Side.STREET, 11, 21, 3, steps);
	}

	private static void centre(RoomModel m, String name, boolean[] front) {
		for (final double a : new double[]{MID - 14.5, MID, MID + 14.5}) {
			// the three portals, and over each a three-light window under a low arch in the attic
			m.cut(a, -4, arch(11, G + 1, 22, Head.FLAT));
			m.cut(a, 22.8, arch(9, G + 1, 14, Head.FLAT));
			m.cut(a, -4, window(5, 27, 9).lights(0));
			m.cut(a - 4, -4, window(2, 27, 9));
			m.cut(a + 4, -4, window(2, 27, 9));
			m.dressings(a, -4, 7, 26, 38, TRIM);
			m.cut(a, 52.4, arch(9, G + 1, 7, Head.FLAT));
			m.cut(a, 52.4, arch(9, 1, 13, Head.ROUND));
		}
		for (final double a : new double[]{MID - 21.7, MID - 7.2, MID + 7.2, MID + 21.7}) {
			// paired columns of the giant order, a console over each pair and a pier through the attic
			for (final double c : new double[]{-1.5, 1.5}) {
				m.column(a + c, -4, G + 1, 14, 2, TRIM, STONE);
			}
			m.block(a, -4, 7, 15, 22, 1, STONE);
			m.block(a, -4, 3, 24, 41, 1, TRIM);
		}
		for (final double a : new double[]{MID - 24, MID + 24}) {
			m.block(a, -4, 5, G + 1, 23, 3, STONE);
			m.horse(a, -6, 24, TRIM);
		}
		m.band(front, 15, 15, TRIM);
		m.band(front, 23, 23, TRIM);
		m.band(front, 25, 25, TRIM);
		m.cornice(front, 16, CORNICE);
		m.cornice(front, 22, CORNICE);
		m.cornice(front, 41, CORNICE);
		m.lettering(name, MID, -4, 20);
		// the hall's own sides stand clear of the wings
		for (final double a : new double[]{MID - 25.8, MID + 25.8}) {
			m.rowAcross(a, 26, 51, 6, window(4, 26, 11, Head.ROUND).lights(1));
		}
		for (final double a : new double[]{MID - 25.5, MID + 25.5}) {
			m.cutAcross(a, 8, arch(9, G + 1, 9, Head.FLAT));
			m.cutAcross(a, 41.6, door(4, G + 1, 4));
			m.cutAcross(a, 49.4, door(4, 1, 5));
		}
	}

	/** A wing: portico arches below, tall windows between piers over them, a square-headed row under the cornice. */
	private static void wing(RoomModel m, double a0, double a1, boolean left) {
		final double pitch = 7.4;
		final double b0 = left ? 2.6 : a0 + 2;
		final double b1 = left ? a1 - 2 : 204.4;
		m.row(b0, b1, 0, pitch, arch(5, G + 1, 7, Head.FLAT));
		m.row(b0, b1, 0, pitch, window(7, 2, 8).lights(2));
		m.row(b0, b1, 0, pitch, window(5, UP + 3, 4).lights(1));
		m.piers(b0, b1, 0, pitch, 7, 2, G + 1, WING - 4, STONE, TRIM);
		m.row(b0, b1, 20.8, pitch, door(4, G + 1, 5));
		m.row(b0, b1, 20.8, pitch * 2, door(4, 1, 5));
		m.row(b0, b1, 20.8, pitch, window(4, UP + 4, 4).lights(1));
		m.row(b0, b1, 52.4, pitch * 2, door(5, 1, 5));
		m.row(b0, b1, 52.4, pitch * 2, door(5, G + 1, 5));
		final double end = left ? 0 : 207;
		m.rowAcross(end, 24, 51, pitch, window(5, 2, 7).lights(2));
		m.rowAcross(end, 24, 51, pitch, window(5, G + 3, 5).lights(2));
		m.rowAcross(end, 1, 20, pitch, window(5, 2, 8).lights(2));
		m.rowAcross(end, 1, 20, pitch, window(5, UP + 3, 4).lights(1));
		m.cutAcross(end, 8, arch(7, G + 1, 7, Head.FLAT));
		m.stairs(left ? a1 - 5 : a0 + 5, left ? 14.4 : 14.4 - 1.4, left ? Side.LEFT : Side.RIGHT, 0, UP, 3, "minecraft:smooth_quartz_stairs");
		final boolean[] outline = m.rect(left ? 0 : a0 - .6, left ? a1 + .6 : 207, 0, 21);
		m.band(outline, 0, 0, TRIM);
		m.band(outline, UP, UP, TRIM);
		m.cornice(outline, UP - 1, CORNICE);
		m.cornice(outline, WING - 1, CORNICE);
		m.skylight(m.rect(a0 + 8, a1 - 8, 30, 44), UP, "minecraft:glass");
	}

	/** The head gallery: a glazed barrel vault on a tall order, open to the platforms through a row of arches. */
	private static void gallery(RoomModel m, boolean[] head) {
		m.row(2, 205, 77.8, 8.9, arch(8, 1, 14, Head.ROUND));
		m.piers(2, 205, 77.8, 8.9, 8, 1, 1, WING - 2, STONE, TRIM);
		m.row(2, 77, 52.2, 8.9, window(6, UP + 4, 6, Head.ROUND).lights(2));
		m.row(130, 205, 52.2, 8.9, window(6, UP + 4, 6, Head.ROUND).lights(2));
		m.cutAcross(0, 65, window(13, UP - 6, 17, Head.ROUND).lights(3));
		m.cutAcross(207, 65, window(13, UP - 6, 17, Head.ROUND).lights(3));
		m.cutAcross(0, 65, door(5, 1, 4));
		m.skylight(m.rect(4, 203, 61, 69), WING, "minecraft:glass");
		m.gates(0, 207, 79.6, 0, 30);
		m.cornice(head, WING - 1, CORNICE);
	}
}
