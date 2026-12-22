package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Surbiton (J. R. Scott, Southern Railway, 1937). Measured on OpenStreetMap: the booking hall, its two wings, the corridor behind
 * them, the enclosed bridge 10.5 m wide, the building at its far end and both island platforms.
 * Scaled off photographs against the people in them: the hall 10.5 m high, the left wing 5.5 m with a taller block behind it, the
 * right wing 4.6 m, the door canopy 3.3 m up, the clock tower 3.7 m square and 8 m over the bridge.
 * Estimated: every room behind the hall, the stairs' places on the platforms, and how high the street lies over the rails.
 * Changed on purpose: the platforms, which curve by some 8 m over their length, are straight; the bridge ends square.
 */
final class SiteSurbiton extends StationSite {

	private static final String RENDER = "aurelia_transit_architecture:uk_white_render";
	private static final String STONE = "minecraft:smooth_quartz";
	private static final String FINS = "minecraft:smooth_quartz_stairs";
	private static final String FAIENCE = "minecraft:polished_blackstone";
	private static final String SLAB = "aurelia_transit_architecture:uk_concrete_canopy";
	private static final String GLASS = "aurelia_transit_architecture:uk_steel_window";
	private static final String QUARRY = "aurelia_transit_architecture:metro_quarry_floor";
	private static final String TERRAZZO = "aurelia_transit_architecture:metro_terrazzo_floor";
	private static final String STEPS = "aurelia_transit_architecture:station_stair";
	/** The front, its rooms plastered inside. */
	private static final Skin MODERNE = new Skin(RENDER, STONE, FAIENCE, RENDER, TERRAZZO, QUARRY, RENDER, "minecraft:smooth_stone", FINS, "minecraft:smooth_stone_slab", GLASS);
	/** The bridge and the stairs: concrete walls one block thick. */
	private static final Skin CONCRETE = new Skin(RENDER, STONE, "aurelia_transit_architecture:metro_pale_concrete", null, QUARRY, null, null, SLAB, FINS,
			"minecraft:smooth_stone_slab", GLASS);

	/** The bridge's floor, and its roof. */
	private static final int UP = 7;
	private static final int ROOF = 13;
	private static final double HALL = 34.25;

	SiteSurbiton() {
		super(-99, 157, -17, 86, 0, 34, 0, new Deck(-97, 155, 22.7, 32.7, true, true), new Deck(-97, 155, 46, 57.4, true, true));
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
		return new double[]{HALL, -9, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", STONE, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] hall = m.rect(25, 43.5, 0, 15.4);
		final boolean[] left = m.polygon(18.4, 7, 18.4, 1.4, 21.2, 1.4, 21.6, .5, 22.6, 0, 25.6, 0, 25.6, 7);
		final boolean[] behind = m.rect(18.4, 25.6, 6.4, 15.4);
		final boolean[] right = m.polygon(42.9, 15.4, 42.9, 1, 57.5, 1, 57.5, 2.4, 60.5, 2.4, 60.5, 15.4);
		final boolean[] bridge = m.rect(15.5, 26, 18.8, 72);
		final boolean[] tower = m.rect(11.9, 16.1, 14.6, 18.7);
		m.mass(hall, MODERNE, 16, flat(0), storey(0, room("booking hall", Use.HALL, null)));
		m.mass(left, MODERNE, 8, flat(1), storey(0, room("coffee shop", Use.CAFE, null)));
		m.mass(behind, MODERNE, 11, flat(1), storey(0, room("newsagent", Use.SHOP, null)));
		m.mass(right, MODERNE, 6, flat(1), storey(0, room("ticket office", Use.TICKETS, m.rect(42, 50, 0, 16)), room("toilets", Use.TOILETS, m.rect(50, 55, 0, 16)),
				room("bookshop", Use.SHOP, null)));
		m.mass(m.rect(15.5, 40.6, 14.8, 19.4), CONCRETE, ROOF, flat(1), storey(0, room("stair lobby", Use.PASSAGE, null)));
		m.mass(tower, CONCRETE, 25, flat(0), storey(0, room("tower store", Use.PLAIN, null)), storey(UP, room("clock tower", Use.PLAIN, null)));
		m.mass(bridge, CONCRETE, ROOF, flat(1), storey(UP, room("bridge", Use.PASSAGE, null)));
		m.mass(m.rect(1, 26, 71.4, 83), CONCRETE, ROOF, flat(1), storey(0, room("west hall", Use.HALL, null)));
		m.gallery(m.rect(15.5, 29.7, 14.8, 19.4), UP, QUARRY);
		m.gallery(m.rect(15.5, 26, 71.4, 83), UP, QUARRY);
		m.paving(m.rect(8, 66, -16, 15.4), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(-4, 31, 71.4, 85.4), 0, "aurelia_transit_architecture:platform_paving_dark");
		platforms(m);

		// up from the hall to the bridge, down from it to each island under a sloping roof, and out at the far side
		m.stairs(33.4, 16.9, Side.LEFT, 0, UP, 3, STEPS);
		m.cut(23, 19, door(5, UP + 1, 4));
		m.cut(20.7, 71.6, door(7, UP + 1, 4));
		m.stairs(11, 80, Side.RIGHT, 0, UP, 4, STEPS);
		m.lift(15.5, 76.6, Side.RIGHT, RENDER, STONE, SLAB, 0, UP);
		final double[] islands = {27.7, 51.7};
		for (int n = 0; n < islands.length; n++) {
			final double d = islands[n];
			m.mass(m.rect(25.4, 36, d - 2.4, d + 2.4), CONCRETE, 6, pitched(false, (a, at, edge) -> Math.max(0, Math.min(6, 6 - (a - 27.4) * StationGeometry.BLOCKS_PER_METRE))),
					storey(0, room("stair " + (n + 1), Use.PLAIN, null)));
			m.gallery(m.rect(25.4, 27.4, d - 2.4, d + 2.4), UP, QUARRY);
			m.stairs(31.8, d - 1.5, Side.LEFT, 0, UP, 4, STEPS);
			m.cutAcross(25.8, d, door(4, UP + 1, 3));
			m.cutAcross(36, d, door(4, 1, 3));
			m.lift(15.5, d - .9, Side.RIGHT, RENDER, STONE, SLAB, 0, UP);
			// a waiting room under the canopy
			m.mass(m.rect(-9, 5, d - 2.2, d + 2.2), CONCRETE, 5, flat(0), storey(0, room("platform waiting room " + (n + 1), Use.WAITING, null)));
			m.cutAcross(5, d, door(2, 1, 3));
			m.row(-7, 3, d - 2.2, 3.4, window(3, 2, 2));
			m.row(-7, 3, d + 2.2, 3.4, window(3, 2, 2));
		}
		m.lift(20.6, 15.2, Side.TRACKS, RENDER, STONE, SLAB, 0, UP);

		// the front: four doors in black faience under the canopy, four tall finned windows between piers under one lintel
		m.row(HALL - 8, HALL + 8, 0, 4, door(3, 1, 3));
		m.row(HALL - 8, HALL + 8, 0, 4, window(5, 6, 8).lights(1));
		m.band(m.rect(25.6, 43, 0, .7), 1, 4, FAIENCE);
		m.piers(HALL - 8, HALL + 8, 0, 4, 5, 1, 6, 13, STONE, STONE);
		m.block(HALL, 0, 27, 14, 14, 1, STONE);
		m.lettering(name, HALL, 0, 15);
		m.porch(25, 43.5, -3, 0, 5, SLAB, "minecraft:black_concrete");
		m.porch(43.5, 61.2, .3, 1, 5, SLAB, STONE);
		m.porch(17.7, 21.6, .7, 1.4, 5, SLAB, STONE);
		m.cut(23.4, 0, window(2, 2, 2));
		m.cut(20.8, 1.4, door(2, 1, 3));
		for (final double a : new double[]{46.5, 52.6}) {
			m.cut(a, 1, window(3, 2, 2));
		}
		m.cut(56.6, 1, door(2, 1, 3));
		m.cutAcross(60.5, 9, window(4, 2, 2));
		m.cutAcross(18.4, 4, window(3, 2, 2));
		m.cutAcross(18.4, 10.6, window(4, 7, 2));
		m.cutAcross(18.4, 10.6, window(4, 2, 2));

		// between the rooms
		m.cutAcross(25.3, 4, door(3, 1, 3));
		m.cutAcross(25.3, 11, door(3, 1, 3));
		m.cutAcross(43.2, 11.5, door(2, 1, 3));
		m.ticketWindows(43.2, 5, 4, 0, Side.RIGHT);
		m.cutAcross(50, 11.5, door(2, 1, 3));
		m.cutAcross(55, 11.5, door(2, 1, 3));
		m.row(29, 38, 15.1, 4.4, door(3, 1, 3));
		m.cutAcross(15.8, 16.7, door(2, 1, 3));
		m.cutAcross(15.8, 16.7, door(2, UP + 1, 3));

		// strip windows along the bridge, and round the building at its far end
		for (final double d : new double[]{21.2, 34, 37, 40, 43, 58.6, 61.8, 65, 68.2}) {
			m.cutAcross(15.5, d, window(4, UP + 3, 2));
			m.cutAcross(26, d, window(4, UP + 3, 2));
		}
		for (final double a : new double[]{28.5, 31.8, 35.1, 38.2}) {
			m.cut(a, 19.4, window(4, UP + 3, 2));
		}
		m.row(4, 9, 83, 4.4, door(3, 1, 3));
		m.row(3.5, 24, 83, 3.6, window(4, UP + 3, 2));
		m.row(3.5, 13, 71.4, 3.6, window(4, UP + 3, 2));
		m.cutAcross(1, 77, window(5, UP + 3, 2));
		m.cutAcross(26, 77, window(5, UP + 3, 2));
		m.porch(1, 12, 83, 85.2, 5, SLAB, STONE);

		// the clock tower: ribs round its head, a slab over it, a dial towards the street and towards the platforms
		for (int y = 18; y <= 22; y++) {
			m.cornice(tower, y, "minecraft:smooth_quartz_slab");
		}
		m.cornice(tower, 25, "minecraft:smooth_quartz_slab");
		m.dial(14, 14.6, 15, 1.3, STONE, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		m.cut(14, 14.6, window(1, 19, 4));

		m.gates(25.6, 42.9, 12.6, 0, 6);
		final String post = "aurelia_transit_architecture:steel_column_round";
		final String beam = "aurelia_transit_architecture:roof_truss";
		for (final double[] deck : new double[][]{{22.7, 32.7}, {46, 57.4}}) {
			m.canopy(-60, 90, deck[0], deck[1], 6, 5, new double[]{deck[0] + 1.6, deck[1] - 1.6}, post, beam, SLAB, STONE);
		}
	}
}
