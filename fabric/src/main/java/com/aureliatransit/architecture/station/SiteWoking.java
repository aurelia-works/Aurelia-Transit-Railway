package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Woking (Southern Railway, 1938). Measured on OpenStreetMap: the building's outline, the platforms and the footbridge.
 * Scaled off a square-on photograph: the central block 7.4 m to its coping, the wings about 7 m, the entrance canopy 3 m up.
 * Estimated: what each room is used for, and the sizes of rooms behind the booking hall.
 */
final class SiteWoking extends StationSite {

	private static final String BRICK = "minecraft:bricks";
	private static final String CREAM = "aurelia_transit_architecture:uk_white_render";
	private static final String STONE = "minecraft:smooth_quartz";
	private static final String STEPS = "aurelia_transit_architecture:station_stair";
	private static final Skin SOUTHERN = new Skin(BRICK, STONE, "aurelia_transit_architecture:uk_blue_engineering_brick", CREAM,
			"aurelia_transit_architecture:metro_terrazzo_floor", "aurelia_transit_architecture:metro_quarry_floor", CREAM, "minecraft:smooth_stone",
			"minecraft:smooth_quartz_stairs", "minecraft:smooth_stone_slab", "aurelia_transit_architecture:uk_steel_window");
	private static final Skin CONCRETE = new Skin(CREAM, STONE, "aurelia_transit_architecture:metro_pale_concrete", null,
			"aurelia_transit_architecture:metro_quarry_floor", null, null, "aurelia_transit_architecture:uk_concrete_canopy", "minecraft:smooth_quartz_stairs",
			"minecraft:smooth_stone_slab", "aurelia_transit_architecture:uk_steel_window");

	SiteWoking() {
		super(-64, 202, -22, 46, 0, 24, 0, new Deck(-30, 142, 7.8, 14.4, false, true), new Deck(-55, 200, 20.4, 28.6, true, true),
				new Deck(-62, 200, 34.9, 43.8, true, false));
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.ART_DECO;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	boolean wires() {
		return false; // third rail
	}

	@Override
	double[] street() {
		return new double[]{14, -12, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", STONE, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] hall = m.rect(7, 20.8, -3.7, 7.9);
		final boolean[] west = m.polygon(1.2, 7.9, 1.2, .2, 1.5, -1.1, 2.2, -2.1, 3.2, -2.7, 4.2, -2.8, 7.6, -2.8, 7.6, 7.9);
		final boolean[] east = m.polygon(26.6, 7.9, 26.6, .2, 26.3, -1.1, 25.6, -2.1, 24.6, -2.7, 23.6, -2.8, 20.2, -2.8, 20.2, 7.9);
		m.mass(hall, SOUTHERN, 11, flat(1), storey(0, room("booking hall", Use.HALL, null)));
		m.mass(west, SOUTHERN, 10, flat(1), storey(0, room("waiting room", Use.WAITING, null)), storey(5, room("tea room", Use.CAFE, null)));
		m.mass(east, SOUTHERN, 10, flat(1), storey(0, room("ticket office", Use.TICKETS, null)), storey(5, room("meeting room", Use.LOUNGE, null)));
		m.mass(m.rect(26, 47, -.4, 7.9), SOUTHERN, 5, flat(1), storey(0, room("shop", Use.SHOP, m.rect(26, 33.5, -1, 8)),
				room("toilets", Use.TOILETS, m.rect(33.5, 40.6, -1, 8)), room("cycle store", Use.PLAIN, null)));
		m.mass(m.polygon(33, .2, 33, -10.2, 33.5, -11.5, 34.8, -12, 41.2, -12, 41.2, .2), SOUTHERN, 5, flat(1), storey(0, room("pavilion shop", Use.SHOP, null)));
		m.mass(both(m, m.rect(-24.8, 1.8, -.2, 7.9), m.polygon(-24.8, .4, -24.8, -11.5, -8, -11.5, -6.9, -11.1, -6.5, -10, -6.5, .4)), SOUTHERN, 5, flat(1),
				storey(0, room("food hall", Use.CAFE, null)));
		m.paving(m.rect(-30, 52, -21, 7.8), 0, "aurelia_transit_architecture:platform_paving_dark");
		platforms(m);
		m.fence(-30, 142, 7.8, 0, "aurelia_transit_architecture:station_fence", "aurelia_transit_architecture:platform_paving_dark");

		// the footbridge over all the platforms, a stair tower and a lift at each
		m.mass(m.rect(-5.3, -1.3, 8.6, 42.8), CONCRETE, 12, flat(0), storey(7, room("footbridge", Use.PASSAGE, null)));
		final double[] towers = {8.6, 22, 36.2};
		for (int t = 0; t < towers.length; t++) {
			final double d = towers[t];
			m.mass(m.rect(-1.9, 7.4, d, d + 4.6), CONCRETE, 14, flat(1), storey(0, room("stair " + (t + 1), Use.PLAIN, null)));
			m.gallery(m.rect(-1.9, 1.4, d, d + 4.6), 7, "aurelia_transit_architecture:metro_quarry_floor");
		}
		for (final double d : towers) {
			m.stairs(5.4, d + .6, Side.LEFT, 0, 7, 5, STEPS);
			m.cutAcross(7.4, d + 2.3, door(4, 1, 3));
			m.cutAcross(-1.6, d + 2.3, door(4, 8, 3));
			m.cutAcross(-1.6, d + 2.3, door(2, 1, 3)); // the store under the landing
			m.cut(3.5, d + 4.6, window(3, 9, 3));
			m.lift(-5.3, d + 1.4, Side.RIGHT, "aurelia_transit_architecture:uk_white_render", STONE, "aurelia_transit_architecture:uk_concrete_canopy", 0, 7);
		}
		for (final double d : new double[]{16.5, 19.5, 30.5, 33.5}) {
			m.cutAcross(-5.3, d, window(3, 9, 2));
			m.cutAcross(-1.3, d, window(3, 9, 2));
		}

		// the front: three doors between concrete piers, a tall window over each, strip windows upstairs in the rounded wings
		m.row(10.6, 17.2, -3.7, 2.2, door(2, 1, 3));
		m.row(10.6, 17.2, -3.7, 2.2, window(2, 6, 4));
		m.row(10.6, 17.2, 7.9, 2.2, door(2, 1, 3));
		for (final double a : new double[]{9.3, 18.6}) {
			m.cut(a, -3.7, window(2, 2, 2));
		}
		for (final double a : new double[]{3.6, 5.6, 22.2, 24.2}) {
			m.cut(a, -2.8, window(2, 7, 1));
			m.cut(a, 7.9, window(2, 7, 2));
		}
		m.cut(4.6, -2.8, window(2, 2, 2));
		m.cut(23.2, -2.8, door(2, 1, 3));
		m.cutAcross(7.3, 6, door(2, 1, 3)); // the waiting room is past the gates
		for (final double a : new double[]{20.5, 26.3}) {
			m.cutAcross(a, 2, door(3, 1, 3));
		}
		m.ticketWindows(20.5, -.4, 3, 0, Side.RIGHT);
		m.cutAcross(33.5, 5.4, door(2, 1, 3));
		m.cut(4.4, 7.9, door(2, 1, 3));
		m.cut(24, 7.9, window(2, 2, 2));
		m.cut(37, -12, window(3, 2, 2));
		m.cutAcross(33, -5.5, door(3, 1, 3));
		m.cutAcross(41.2, -5.5, window(4, 2, 2));
		m.cutAcross(-6.5, -5.5, door(3, 1, 3));
		m.cut(29.5, -.4, door(3, 1, 3));
		m.cut(43.8, -.4, door(3, 1, 3));
		for (final double a : new double[]{-22, -18.2, -14.4, -10.6}) {
			m.cut(a, -11.5, window(3, 2, 2));
			m.cut(a, 7.9, window(3, 2, 2));
		}
		m.cut(29.5, 7.9, window(3, 2, 2));
		m.cut(37, 7.9, window(3, 3, 1));
		m.cut(43.8, 7.9, window(3, 3, 1));
		m.stairs(3.2, 5.6, Side.STREET, 0, 5, 2, STEPS);
		m.stairs(24.8, 5.6, Side.STREET, 0, 5, 2, STEPS);

		// stone courses, piers, the canopy with the name on it and the two flagpoles
		for (final boolean[] wing : new boolean[][]{west, east}) {
			m.band(wing, 6, 6, STONE);
			m.band(wing, 8, 8, STONE);
		}
		m.piers(10.6, 17.2, -3.7, 2.2, 2, 1, 1, 10, STONE, STONE);
		m.porch(7.6, 20.2, -6.4, -3.7, 4, "aurelia_transit_architecture:uk_concrete_canopy", "minecraft:blue_concrete");
		m.lettering(name, 13.9, -6.4, 4);
		for (final double a : new double[]{9.2, 18.6}) {
			for (int y = 13; y <= 18; y++) {
				m.fix(m.i(-3.7), y, m.k(a), Role.FIXTURE, "aurelia_transit_architecture:sign_pole", Side.STREET, "");
			}
		}

		m.gates(7.6, 20.2, 4.6, 0, 6);
		final String post = "aurelia_transit_architecture:steel_column_round";
		final String beam = "aurelia_transit_architecture:roof_truss";
		m.canopy(-30, 72, 8, 14.4, 6, 6, new double[]{11.2}, post, beam, "aurelia_transit_architecture:uk_timber_canopy", "aurelia_transit_architecture:uk_canopy_valance");
		m.canopy(-50, 95, 20.4, 28.6, 6, 6, new double[]{22.6, 26.4}, post, beam, "aurelia_transit_architecture:uk_timber_canopy", "aurelia_transit_architecture:uk_canopy_valance");
		m.canopy(-50, 72, 34.9, 43.8, 6, 6, new double[]{37.4, 41.4}, post, beam, "aurelia_transit_architecture:uk_timber_canopy", "aurelia_transit_architecture:uk_canopy_valance");
	}

	private static boolean[] both(RoomModel m, boolean[] one, boolean[] other) {
		return RoomModel.both(one, other);
	}
}
