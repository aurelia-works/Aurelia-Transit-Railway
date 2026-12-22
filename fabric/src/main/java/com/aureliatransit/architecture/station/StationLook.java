package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.gable;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.mansard;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.ridge;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Roof;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import java.util.List;

/**
 * How a {@link DesignedSite} is built and dressed: the materials of a region and period, and one of five ways of composing a front
 * that real stations share. The rooms are the same behind all of them; the look decides roofs, openings and stonework.
 */
final class StationLook {

	/** The way a front is composed. */
	enum Manner {
		/** Brick under steep slate or tile gables, paired windows, chimneys: the country and suburban station. */
		GABLED,
		/** Stone or render, round arches between piers, a deep cornice, a pediment with the clock: the terminus of 1850 to 1910. */
		CLASSICAL,
		/** Brick banded with stone, two towers beside a stepped gable, dormers in high roofs. */
		TOWERED,
		/** White walls and flat roofs of different heights, tall windows between fins, a clock tower to one side: 1930s. */
		MODERNE,
		/** A glazed hall under one thin roof, long low wings beside it: from 1960 on. */
		GLAZED
	}

	/** The top of the highest thing a design may build, in blocks. */
	static final int HIGHEST = 62;

	private static final String ATA = "aurelia_transit_architecture:";
	private static final String GRANITE = ATA + "metro_granite_floor";
	private static final String TERRAZZO = ATA + "metro_terrazzo_floor";
	private static final String QUARRY = ATA + "metro_quarry_floor";
	private static final String RENDER = ATA + "uk_white_render";
	private static final String QUARTZ = "minecraft:smooth_quartz";
	private static final String SANDSTONE = "minecraft:smooth_sandstone";
	private static final String ANDESITE = "minecraft:polished_andesite";
	private static final String GLASS = "minecraft:glass";
	private static final String CLOCK = ATA + "station_analog_clock";
	private static final String[] SLATE = {"minecraft:deepslate_tiles", "minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab"};
	private static final String[] TILE = {"minecraft:bricks", "minecraft:brick_stairs", "minecraft:brick_slab"};
	private static final String[] LEAD = {"minecraft:smooth_stone", "minecraft:stone_stairs", "minecraft:smooth_stone_slab"};
	private static final String[] COPPER = {"minecraft:oxidized_cut_copper", "minecraft:oxidized_cut_copper_stairs", "minecraft:oxidized_cut_copper_slab"};
	private static final String[] ORANGE = {"minecraft:cut_copper", "minecraft:cut_copper_stairs", "minecraft:cut_copper_slab"};

	/** What the look draws a front on: the building's sizes in blocks from the middle of its front, and its outlines. */
	record Front(StationScale scale, int hall, int deep, int hallTop, int wingTop, boolean[] outline, List<boolean[]> wings, int left, int right, int stairHall, int end,
			int[] sides, List<boolean[]> towers, boolean gallery) {
	}

	/** The footbridge's walls, its roof, and the bay and shape of its windows. */
	record Bridge(Skin skin, int top, Roof roof, double pitch, int wide, int sill, int high) {
		Cut window(int floor) {
			return new Cut(wide, floor + sill, high, 0, Head.FLAT, false, 0);
		}
	}

	/** What the hall's roof is, where the manner leaves a choice. */
	private enum Crown {
		PLAIN, DOME, BARREL
	}

	private final Manner manner;
	private final Crown crown;
	private final Skin skin;
	private final String cornice;
	private final int bench;
	private final long seed;

	private StationLook(Manner manner, Crown crown, Skin skin, String cornice, int bench, long seed) {
		this.manner = manner;
		this.crown = crown;
		this.skin = skin;
		this.cornice = cornice;
		this.bench = bench;
		this.seed = seed;
	}

	static StationLook of(StationSpec spec) {
		final StationLook look = plain(spec);
		final Crown crown = spec.buildingScale() == StationScale.COMPACT ? Crown.PLAIN : switch (spec.building()) {
			case ANTWERP, KUALA_LUMPUR -> Crown.DOME;
			case BANGKOK, BEAUX_ARTS, BERLIN, HONG_KONG -> Crown.BARREL;
			default -> Crown.PLAIN;
		};
		return new StationLook(look.manner, crown, look.skin, look.cornice, look.bench, look.seed);
	}

	/** The look of a station that says nothing of a building, from its style and its platforms' roofs. */
	private static BuildingStyle building(StationSpec spec) {
		return spec.building() != BuildingStyle.NONE ? spec.building() : switch (spec.style()) {
			case GERMAN_SBAHN -> BuildingStyle.CONCRETE;
			case METRO -> BuildingStyle.MODERNIST;
			case MODERN, DUTCH -> BuildingStyle.MODERN;
		};
	}

	private static StationLook plain(StationSpec spec) {
		final long seed = spec.seed();
		return switch (building(spec)) {
			case NONE, MODERN -> look(Manner.GLAZED, RENDER, QUARTZ, GRANITE, RENDER, ATA + "utrecht_light_grey_floor_tile", null, LEAD, ATA + "curtain_wall_glass", 1, seed);
			case CONCRETE -> look(Manner.GLAZED, ATA + "munich_exposed_concrete", ATA + "munich_board_formed_concrete", ATA + "munich_board_formed_concrete", RENDER, GRANITE, null, LEAD, ATA + "curtain_wall_glass", 1, seed);
			case MODERNIST -> look(Manner.GLAZED, ATA + "uk_blue_engineering_brick", QUARTZ, ATA + "uk_blue_engineering_brick", ATA + "metro_pale_concrete", TERRAZZO, QUARRY, LEAD, ATA + "curtain_wall_glass", 1, seed);
			case BERLIN -> look(Manner.GLAZED, ATA + "metro_steel_cladding", QUARTZ, GRANITE, RENDER, GRANITE, null, LEAD, ATA + "blue_tinted_glass", 1, seed);
			case HONG_KONG -> look(Manner.GLAZED, "minecraft:white_concrete", QUARTZ, GRANITE, RENDER, GRANITE, null, LEAD, ATA + "low_iron_glass", 1, seed);
			case BEIJING -> look(Manner.GLAZED, ATA + "metro_pale_concrete", QUARTZ, GRANITE, RENDER, GRANITE, null, LEAD, ATA + "grey_tinted_glass", 1, seed);
			case ART_DECO -> look(Manner.MODERNE, RENDER, QUARTZ, "minecraft:polished_blackstone", RENDER, TERRAZZO, QUARRY, LEAD, ATA + "uk_steel_window", 0, seed);
			case VICTORIAN -> look(Manner.GABLED, ATA + "uk_yellow_stock_brick", ATA + "uk_red_brick_dressing", ATA + "uk_blue_engineering_brick", RENDER, QUARRY, null, SLATE, GLASS, 0, seed);
			case AMSTERDAM -> look(Manner.TOWERED, "minecraft:bricks", SANDSTONE, "minecraft:cut_sandstone", ATA + "uk_yellow_stock_brick", GRANITE, ANDESITE, SLATE, GLASS, 0, seed);
			case GOTHIC_BRICK -> look(Manner.TOWERED, "minecraft:bricks", SANDSTONE, ANDESITE, ATA + "uk_yellow_stock_brick", GRANITE, ANDESITE, SLATE, GLASS, 0, seed);
			case TOKYO -> look(Manner.TOWERED, "minecraft:bricks", QUARTZ, ANDESITE, QUARTZ, ATA + "antwerp_marble_floor_tile", null, SLATE, GLASS, 0, seed);
			case CLINKER -> look(Manner.TOWERED, ATA + "hamburg_clinker_brick", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, ATA + "munich_terrazzo_floor", null, SLATE, GLASS, 0, seed);
			case MUMBAI -> look(Manner.TOWERED, ATA + "frankfurt_sandstone_ashlar", SANDSTONE, "minecraft:cut_sandstone", SANDSTONE, ATA + "antwerp_marble_floor_tile", ANDESITE, TILE, GLASS, 0, seed);
			case SANDSTONE -> look(Manner.CLASSICAL, ATA + "frankfurt_sandstone_ashlar", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, GLASS, 0, seed);
			case ANTWERP -> look(Manner.CLASSICAL, ATA + "antwerp_ornate_limestone", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", null, SLATE, GLASS, 0, seed);
			case BEAUX_ARTS -> look(Manner.CLASSICAL, ATA + "roma_travertine", QUARTZ, ATA + "frankfurt_sandstone_rusticated", ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", null, COPPER, GLASS, 0, seed);
			case PARIS -> look(Manner.CLASSICAL, "minecraft:cut_sandstone", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, GLASS, 0, seed);
			case MILAN -> look(Manner.CLASSICAL, "minecraft:polished_diorite", QUARTZ, ANDESITE, ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", ANDESITE, LEAD, GLASS, 0, seed);
			case ZURICH -> look(Manner.CLASSICAL, SANDSTONE, "minecraft:cut_sandstone", ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, GLASS, 0, seed);
			case BANGKOK -> look(Manner.CLASSICAL, "minecraft:white_terracotta", QUARTZ, "minecraft:smooth_stone", RENDER, ATA + "roma_polished_floor", null, ORANGE, GLASS, 0, seed);
			case KUALA_LUMPUR -> look(Manner.CLASSICAL, RENDER, QUARTZ, "minecraft:smooth_stone", RENDER, QUARRY, null, TILE, GLASS, 0, seed);
		};
	}

	private static StationLook look(Manner manner, String wall, String trim, String plinth, String lining, String floor, String inlay, String[] roof, String glass, int bench, long seed) {
		final String stone = trim.startsWith("minecraft:") ? trim : SANDSTONE;
		return new StationLook(manner, Crown.PLAIN, new Skin(wall, stone, plinth, lining, floor, inlay, lining, roof[0], roof[1], roof[2], glass), RoomModel.STAIRS.get(stone), bench, seed);
	}

	Skin skin() {
		return skin;
	}

	String stone() {
		return skin.trim();
	}

	String cap() {
		return manner == Manner.GLAZED || manner == Manner.MODERNE ? ATA + "uk_concrete_canopy" : skin.roof();
	}

	String lift() {
		return manner == Manner.GLAZED ? ATA + "clear_float_glass" : skin.wall();
	}

	String steps() {
		return ATA + "station_stair";
	}

	String paving() {
		return ATA + "platform_paving_dark";
	}

	Skin tunnel() {
		return new Skin(ATA + "metro_pale_concrete", skin.trim(), ATA + "metro_pale_concrete", null, GRANITE, null, null, ATA + "metro_pale_concrete", cornice, "minecraft:smooth_stone_slab", skin.glass());
	}

	private static final String[] ACCENTS = {"blue", "green", "red", "orange"};

	/** What the seed decides of it, by name. */
	String choice() {
		return manner == Manner.GLAZED ? " accent " + accent() : "";
	}

	private String accent() {
		return ACCENTS[(int) Math.floorMod(seed >> 3, (long) ACCENTS.length)];
	}

	/** The later looks have one colour of their own, which passengers meet again on the gates, the machines and the stalls. */
	RoomModel.Kit kit() {
		return new RoomModel.Kit(ATA + (bench == 0 ? "wooden_bench" : "steel_bench"), ATA + "hall_pendant_lamp", ATA + "metro_recessed_light", skin.trim(), ATA + "ticket_vending_machine",
				manner == Manner.GLAZED ? ATA + "shop_fascia_" + accent() : null);
	}

	/** Whether this look crosses its tracks by a bridge when the words leave it open; the older ones tunnel. */
	boolean overTracks() {
		return manner == Manner.GLAZED || manner == Manner.MODERNE || manner == Manner.GABLED;
	}

	/** Whether its viaducts are brick or stone arches; the later looks stand on concrete frames. */
	boolean arched() {
		return manner == Manner.GABLED || manner == Manner.CLASSICAL || manner == Manner.TOWERED;
	}

	/** The head of this look's arches and doorways. */
	Head head() {
		return manner == Manner.CLASSICAL || manner == Manner.TOWERED ? Head.ROUND : manner == Manner.GABLED ? Head.SEGMENT : Head.FLAT;
	}

	// Heights

	int hallTop(StationScale scale, int half, boolean gallery) {
		final int least = gallery ? 15 : 0;
		return Math.max(least, switch (scale) {
			case COMPACT -> manner == Manner.MODERNE || manner == Manner.GLAZED ? 9 : 7;
			case CITY -> manner == Manner.GABLED ? 11 : 14;
			case GRAND -> manner == Manner.GLAZED ? 19 : manner == Manner.TOWERED ? 23 : 22;
		});
	}

	/** Whether a hall of this look is lit from its flat roof. */
	boolean daylit(StationScale scale) {
		return crown == Crown.PLAIN && scale != StationScale.COMPACT && (manner == Manner.GLAZED || manner == Manner.MODERNE);
	}

	int wingTop(StationScale scale) {
		return switch (scale) {
			case COMPACT -> 6;
			case CITY -> manner == Manner.CLASSICAL || manner == Manner.TOWERED ? 8 : 7;
			case GRAND -> manner == Manner.GLAZED || manner == Manner.MODERNE ? 11 : 13;
		};
	}

	/** Blocks the hall stands out from its wings. */
	int proud(StationScale scale) {
		return scale == StationScale.COMPACT ? 1 : scale == StationScale.CITY ? 2 : 3;
	}

	// Towers

	/** The sides of the hall a tower stands on: both, or one, which the seed decides. */
	int[] towers(StationScale scale, int hall) {
		if (hall < 12 || manner != Manner.TOWERED && manner != Manner.MODERNE) {
			return new int[0];
		}
		final int side = (seed & 1) == 0 ? -1 : 1;
		return manner == Manner.TOWERED && (scale == StationScale.GRAND || (seed >> 1 & 3) == 0) ? new int[]{-1, 1} : new int[]{side};
	}

	int towerWide(StationScale scale) {
		return manner == Manner.MODERNE ? 6 : scale == StationScale.GRAND ? 9 : 7;
	}

	/** The row a tower's front stands on, proud of the hall's. */
	int towerFrom(StationScale scale) {
		return -proud(scale) - 2;
	}

	int towerTop(StationScale scale, int hallTop) {
		return hallTop + (manner == Manner.MODERNE ? 9 : scale == StationScale.GRAND ? 8 : 7);
	}

	Roof spire(double half) {
		return manner == Manner.MODERNE ? flat(1) : pitched(true, hip(2.4, 9));
	}

	// Roofs; sizes in metres

	Roof hallRoof(StationScale scale, double half, double front, double back) {
		if (crown == Crown.DOME) {
			// open from the hall's floor to the top of the dome
			final double middle = (front + back) / 2;
			final double r = Math.min(half, (back - front) / 2) - m(2);
			return pitched(false, hip(.5, 2), RoomModel.dome(0, middle, r, scale == StationScale.GRAND ? 17 : 11));
		}
		if (crown == Crown.BARREL) {
			return pitched(false, RoomModel.barrel(-half, half, scale == StationScale.GRAND ? 13 : 9));
		}
		return switch (manner) {
			case GABLED -> pitched(true, gable(0, half, front, back, scale == StationScale.GRAND ? .75 : 1));
			case CLASSICAL -> pitched(true, gable(0, half, front, back, .4));
			case TOWERED -> pitched(true, hip(1.6, scale == StationScale.GRAND ? 13 : 9));
			case MODERNE -> flat(1);
			case GLAZED -> flat(0);
		};
	}

	Roof wingRoof(StationScale scale, double deep, double front) {
		return switch (manner) {
			case GABLED -> pitched(true, ridge(front + deep / 2, deep / 2, -1e4, 1e4, .9));
			case CLASSICAL -> scale == StationScale.GRAND ? pitched(true, mansard(2, 4, .5, 6)) : flat(2);
			case TOWERED -> pitched(true, hip(1, scale == StationScale.GRAND ? 5 : 7));
			case MODERNE, GLAZED -> flat(1);
		};
	}

	/** The roof of an elevated station's entrance, which stands in front of its viaduct. */
	Roof entranceRoof(double half, double front, double back) {
		return switch (manner) {
			case GABLED -> pitched(true, gable(0, half, front, back, .7));
			case CLASSICAL, TOWERED -> pitched(true, hip(1, 4));
			case MODERNE, GLAZED -> flat(1);
		};
	}

	/** Whether a great station of this look has a hall of glass across its tracks. */
	boolean crossed() {
		return manner == Manner.GLAZED;
	}

	/** The glass hall across a viaduct's tracks, its posts in the given rows. */
	void crossHall(RoomModel m, double half, double d0, double d1, double[] rows) {
		m.crossHall(half, d0, d1, rows, 32, 16, ATA + "steel_column_square", "minecraft:light_gray_concrete", GLASS);
	}

	/** Its front: doors under one tall window each, the name over them. */
	void entrance(RoomModel m, String name, double half, double front, int street) {
		final int high = 3 - street;
		m.row(-half + m(2), half - m(2), front, m(7), arched() ? portal(5, street + 1, high, head()).lights(2) : new Cut(6, street + 1, high, 3, Head.FLAT, false, 0));
		if (arched()) {
			m.piers(-half + m(2), half - m(2), front, m(7), 5, 1, street + 1, 3, skin.wall(), skin.trim());
		}
		m.porch(-half - m(1), half + m(1), front - m(4), front, street + 5, ATA + "uk_concrete_canopy", skin.trim());
		m.lettering(name, 0, front - m(4), street + 5);
		final boolean shallow = front > m(-8);
		for (final int s : new int[]{-1, 1}) {
			m.cutAcross(s * half, front / 2, shallow ? window(2, street + 3, high - 3) : arched() ? window(3, street + 3, high - 3, head()).lights(1) : window(4, street + 3, high - 2).plain());
		}
	}

	/** The low roof of the rooms behind a great station's gallery. */
	Roof rearRoof() {
		return flat(1);
	}

	Roof endRoof(double wide) {
		return switch (manner) {
			case GABLED -> pitched(true, hip(1, 9));
			case CLASSICAL -> pitched(true, mansard(2.4, 6, .5, 8));
			case TOWERED -> pitched(true, hip(1.8, 11));
			case MODERNE, GLAZED -> flat(1);
		};
	}

	Roof towerRoof(double half) {
		return manner == Manner.GABLED || manner == Manner.TOWERED ? pitched(true, hip(1, 6)) : flat(1);
	}

	Bridge bridge() {
		final Skin plain = switch (manner) {
			case GABLED, TOWERED -> new Skin(skin.wall(), skin.trim(), skin.wall(), null, QUARRY, null, null, skin.roof(), skin.roofStairs(), skin.roofSlab(), GLASS);
			case CLASSICAL, MODERNE -> new Skin(skin.wall(), skin.trim(), skin.trim(), null, QUARRY, null, null, ATA + "uk_concrete_canopy", skin.roofStairs(), skin.roofSlab(), skin.glass());
			case GLAZED -> new Skin(ATA + "metro_steel_cladding", skin.trim(), skin.trim(), null, GRANITE, null, null, ATA + "uk_concrete_canopy", skin.roofStairs(), skin.roofSlab(), skin.glass());
		};
		return manner == Manner.GLAZED ? new Bridge(plain, 12, flat(0), 3.4, 4, 2, 3)
				: manner == Manner.GABLED || manner == Manner.TOWERED ? new Bridge(plain, 12, pitched(false, hip(.7, 3)), 2.7, 2, 2, 2) : new Bridge(plain, 12, flat(1), 3.4, 4, 3, 2);
	}

	// Fronts

	private static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	/** Windows, doors, stonework, the name and the clock. */
	void front(RoomModel m, String name, Front f) {
		wings(m, f);
		ends(m, f);
		upper(m, f);
		m.pylon(name, m(f.hall()), m(-proud(f.scale())));
		switch (manner) {
			case GABLED -> gabled(m, name, f);
			case CLASSICAL -> classical(m, name, f);
			case TOWERED -> towered(m, name, f);
			case MODERNE -> moderne(m, name, f);
			case GLAZED -> glazed(m, name, f);
		}
	}

	/** The windows of the wings, one to a bay on both long sides, and what stands between them. */
	private void wings(RoomModel m, Front f) {
		final boolean grand = f.scale() == StationScale.GRAND;
		for (final int s : new int[]{-1, 1}) {
			final int from = f.hall() + (s > 0 ? f.stairHall() : 0);
			final int wide = s < 0 ? f.left() : f.right();
			if (wide == 0) {
				continue;
			}
			final double a0 = m(s < 0 ? -from - wide : from);
			final double a1 = m(s < 0 ? -from : from + wide);
			final Cut front = switch (manner) {
				case GABLED -> window(3, 2, 3, Head.SEGMENT).lights(1);
				case CLASSICAL, TOWERED -> grand ? window(3, 2, 8, Head.ROUND).lights(1) : window(3, 2, 4, Head.ROUND);
				case MODERNE -> grand ? window(4, 2, 7).lights(1) : window(4, 2, 3);
				case GLAZED -> grand ? window(5, 1, 8).plain() : window(5, 1, Math.min(5, f.wingTop() - 2)).plain();
			};
			free(m, a0, a1, 0, front);
			final Cut back = switch (manner) {
				case GABLED -> window(3, 2, 3, Head.SEGMENT).lights(1);
				case CLASSICAL, TOWERED -> window(3, 2, 4, Head.ROUND);
				case MODERNE -> window(4, 2, 3);
				case GLAZED -> window(4, 2, 3).plain();
			};
			free(m, a0, a1, m(f.deep()), back);
			if (grand) {
				// daylight into the gallery over the rooms' roof
				free(m, a0, a1, m(8), window(3, 9, 2).plain());
			}
			if (manner == Manner.CLASSICAL || manner == Manner.TOWERED) {
				m.piers(a0, a1, 0, m(6), 3, 1, 1, f.wingTop() - 2, manner == Manner.CLASSICAL ? skin.trim() : skin.wall(), skin.trim());
			}
		}
		for (final boolean[] wing : f.wings()) {
			trims(m, wing);
		}
	}

	/** A row of windows that leaves out the bays where a door is cut already. */
	private static void free(RoomModel m, double a0, double a1, double d, Cut cut) {
		m.rowWhereWhole(a0, a1, d, m(6), cut);
	}

	/** Courses and a cornice round one part of the building, at its own height. */
	private void trims(RoomModel m, boolean[] outline) {
		final int top = m.top(outline);
		if (manner == Manner.GLAZED) {
			m.band(outline, top, top + 1, skin.trim());
			return;
		}
		if (manner == Manner.GABLED) {
			m.quoins(outline, 1, top - 1, ATA + "uk_red_brick_dressing");
			m.band(outline, top - 1, top - 1, ATA + "uk_red_brick_dressing");
			return;
		}
		m.band(outline, top - 1, top, skin.trim());
		m.cornice(outline, top - 1, manner == Manner.MODERNE ? "minecraft:smooth_quartz_slab" : cornice);
		if (manner == Manner.TOWERED) {
			m.quoins(outline, 2, top - 2, skin.trim());
			m.band(outline, 5, 5, skin.trim());
		}
	}

	/** The sides and the backs that show over lower roofs and over the platforms: the same bays as the front, window and pier. */
	private void upper(RoomModel m, Front f) {
		final Side[] sides = {Side.LEFT, Side.RIGHT, Side.TRACKS};
		for (final Side side : sides) {
			sided(m, f.outline(), side, f.wingTop() + 2);
			for (final boolean[] tower : f.towers()) {
				m.bays(tower, side, 9, window(3, 9, m.top(tower) - 17, head()).lights(1), m(towerWide(f.scale())), null, null);
			}
		}
	}

	/** The hall across the ends of a terminus's tracks: a cornice of its own, and bays where its ends show. */
	void concourse(RoomModel m, boolean[] outline) {
		trims(m, outline);
		sided(m, outline, Side.LEFT, 2);
		sided(m, outline, Side.RIGHT, 2);
	}

	/** One side of a building in this look's bays, its windows from a height up. */
	void sided(RoomModel m, boolean[] outline, Side side, int low) {
		final int high = Math.min(7, m.top(outline) - low - 1);
		switch (manner) {
			case GABLED -> m.bays(outline, side, low, window(3, low, high, Head.SEGMENT).lights(1), m(7), skin.wall(), ATA + "uk_red_brick_dressing");
			case CLASSICAL, TOWERED -> m.bays(outline, side, low, window(3, low, high, Head.ROUND).lights(1), m(7), skin.wall(), skin.trim());
			case MODERNE -> m.bays(outline, side, low, window(4, low, high).lights(1), m(7), skin.trim(), skin.trim());
			case GLAZED -> m.bays(outline, side, low, window(5, low, high).plain(), m(6), null, null);
		}
	}

	/** Windows in the end walls. */
	private void ends(RoomModel m, Front f) {
		for (final int s : new int[]{-1, 1}) {
			final int at = f.hall() + (s < 0 ? f.left() : f.right() + f.stairHall()) + f.end();
			for (final boolean[] wing : f.wings()) {
				sided(m, wing, s < 0 ? Side.LEFT : Side.RIGHT, 2);
			}
			if (f.end() > 0) {
				final int middle = s * (at - f.end() / 2);
				m.cut(m(middle), m(-1), manner == Manner.GLAZED ? window(9, 1, 9).plain() : portal(5, 1, 10, head()).lights(2));
				m.cut(m(middle), m(f.deep()), window(3, 2, 4, head()));
			}
		}
	}

	private void gabled(RoomModel m, String name, Front f) {
		final double d = m(-proud(f.scale()));
		final int half = f.hall();
		final int top = f.hallTop();
		final boolean compact = f.scale() == StationScale.COMPACT;
		final String red = ATA + "uk_red_brick_dressing";
		trims(m, f.outline());
		m.cut(0, d, portal(compact ? 4 : 5, 1, 5, Head.SEGMENT));
		m.rowWhereWhole(m(-half + 2), m(half - 2), d, m(compact ? half * 2 - 7 : 6), window(3, 2, 3, Head.SEGMENT).lights(1));
		if (!compact) {
			m.band(f.outline(), 6, 6, red);
			tall(m, f, d, 6, 3, 8, top - 2, Head.SEGMENT, 1);
		}
		m.dial(0, d, top + (compact ? 3 : 5), 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		m.lettering(name, 0, d, compact ? top - 1 : top);
		final int porch = compact ? 5 : 6;
		m.porch(m(-half - 1), m(half + 1), d - m(4), d, porch, ATA + "uk_timber_canopy", ATA + "uk_canopy_valance");
		m.colonnade(m(-half), m(half), d - m(3), m(compact ? 7 : 8), porch, 1, ATA + "amsterdam_cast_iron_shed_leg", ATA + "amsterdam_cast_iron_shed_leg");
		for (final int s : new int[]{-1, 1}) {
			m.chimney(m(s * (half + (s < 0 ? f.left() : f.right() + f.stairHall()) - 5)), m(f.deep() / 2.0 - 1), 2, 3, red, skin.wall());
		}
	}

	/** Windows of an upper tier across the hall's front, and across its back where it looks over the platforms. */
	private void tall(RoomModel m, Front f, double d, int pitch, int wide, int from, int to, Head head, int lights) {
		if (to - from < 3) {
			return;
		}
		final Cut cut = window(wide, from, to - from + 1, head).lights(lights);
		final int[] clear = clear(f);
		m.rowWhereWhole(m(clear[0]), m(clear[1]), d, m(pitch), cut);
		if (!f.gallery()) {
			m.rowWhereWhole(m(-f.hall() + 2), m(f.hall() - 2), m(f.deep()), m(pitch), cut);
		}
	}

	/** The stretch of the hall's front between its towers. */
	private int[] clear(Front f) {
		final int[] out = {-f.hall() + 2, f.hall() - 2};
		for (final int s : f.sides()) {
			out[s < 0 ? 0 : 1] = s * (f.hall() - towerWide(f.scale()));
		}
		return out;
	}

	private void classical(RoomModel m, String name, Front f) {
		final double d = m(-proud(f.scale()));
		final int half = f.hall();
		final int top = f.hallTop();
		final boolean grand = f.scale() == StationScale.GRAND;
		m.band(f.outline(), top - 1, top, skin.trim());
		if (crown == Crown.BARREL) {
			// the vault shows on the front as one great window over the doors
			m.row(m(-half + 2), m(half - 2), d, m(6), portal(4, 1, 5, Head.FLAT));
			final int wide = 2 * half - 9;
			m.greatWindow(0, d, 9, wide, top + (grand ? 9 : 6) - 9, 4);
			m.archivolt(0, d, 9, wide / 2.0 + 1, wide / 2.0 + 2.6, top + (grand ? 9 : 6) - 8, 1, skin.trim());
			m.porch(m(-half - 1), m(half + 1), d - m(5), d, 7, skin.trim(), skin.trim());
			m.colonnade(m(-half), m(half), d - m(5), m(6), 7, 1, skin.trim(), skin.trim());
			m.lettering(name, 0, d - m(5), 7);
			return;
		}
		final int doors = grand ? 5 : 3;
		final double pitch = m((2 * half - 4.0) / doors);
		final int wide = Math.min(7, (2 * half - 4) / doors - 3);
		if (f.scale() == StationScale.COMPACT) {
			m.row(m(-half + 2), m(half - 2), d, pitch, portal(wide, 1, top - 2, Head.ROUND));
		} else {
			// doors under a course, the hall's great windows over them, columns through both
			m.row(m(-half + 2), m(half - 2), d, pitch, portal(wide, 1, 5, Head.FLAT));
			m.band(f.outline(), 6, 6, skin.trim());
			m.rowWhereWhole(m(-half + 2), m(half - 2), d, pitch, window(wide, 8, top - 10, Head.ROUND).lights(2));
			if (!f.gallery()) {
				m.rowWhereWhole(m(-half + 2), m(half - 2), m(f.deep()), pitch, window(wide, 9, top - 11, Head.ROUND).lights(2));
			}
		}
		m.piers(m(-half + 2), m(half - 2), d, pitch, wide, 2, 1, top - 2, skin.wall(), skin.trim());
		m.cornice(f.outline(), top - 1, cornice);
		m.lettering(name, 0, d, top);
		if (crown == Crown.DOME) {
			m.gablet(0, m(6), d, top, 5, 4, 1, skin.wall(), skin.trim(), null);
			m.dial(0, d, top + 5, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		} else if (f.scale() != StationScale.COMPACT) {
			m.dial(0, d, top + 4, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		}
	}

	private void towered(RoomModel m, String name, Front f) {
		final double d = m(-proud(f.scale()));
		final int top = f.hallTop();
		final boolean grand = f.scale() == StationScale.GRAND;
		final int[] clear = clear(f);
		final double middle = m((clear[0] + clear[1]) / 2.0);
		if (f.scale() == StationScale.COMPACT) {
			m.cut(0, d, portal(5, 1, top - 2, Head.ROUND));
			m.rowWhereWhole(m(clear[0]), m(clear[1]), d, m(f.hall() * 2 - 7), window(3, 2, 4, Head.ROUND));
		} else {
			m.row(m(clear[0]), m(clear[1]), d, m(7), portal(4, 1, grand ? 6 : top - 4, Head.ROUND).lights(grand ? 0 : 1));
			if (grand) {
				m.band(f.outline(), 7, 7, skin.trim());
			}
			tall(m, f, d, 7, 4, 9, top - 3, Head.ROUND, 2);
			m.piers(m(clear[0]), m(clear[1]), d, m(7), 4, 1, 1, top - 2, skin.wall(), skin.trim());
		}
		m.band(f.outline(), top - 1, top, skin.trim());
		m.quoins(f.outline(), 2, top - 2, skin.trim());
		m.cornice(f.outline(), top - 1, cornice);
		m.gablet(middle, m(grand ? 7 : 5), d, top, grand ? 5 : 3, grand ? 9 : 6, 2, skin.wall(), skin.trim(), null);
		m.lettering(name, middle, d, top + 2);
		m.dormers(m(clear[0] + 1), m(clear[1] - 1), d + m(3), m(6), skin.wall(), "minecraft:mangrove_planks", skin.roofStairs(), skin.roofSlab());
		for (int t = 0; t < f.towers().size(); t++) {
			final boolean[] tower = f.towers().get(t);
			final int s = f.sides()[t];
			final int wide = towerWide(f.scale());
			final int high = m.top(tower);
			final double a = middle(f, s);
			final double face = m(towerFrom(f.scale()));
			opened(m, f, s, wide, Math.min(7, top - 2));
			m.cut(a, face, window(3, 2, 5, Head.ROUND).lights(1));
			m.cut(a, face, window(3, 9, high - 17, Head.ROUND).lights(1));
			for (final int y : new int[]{7, top, high - 8}) {
				m.band(tower, y, y, skin.trim());
			}
			m.dial(a, face, high - 4, wide >= 9 ? 3.2 : 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
			m.quoins(tower, 2, high - 1, skin.trim());
			m.cornice(tower, high - 1, cornice);
			m.lantern(a, face + m(wide / 2), skin.trim(), "minecraft:sandstone_wall", skin.roof(), skin.roofStairs());
		}
	}

	/** The arches a tower's foot opens to the hall through. */
	private void opened(RoomModel m, Front f, int s, int wide, int high) {
		final int from = towerFrom(f.scale());
		// between the lined front wall of the hall and the tower's own back wall
		final int inner = 2 - proud(f.scale());
		final int rows = wide - 6;
		if (rows >= 2) {
			m.cutAcross(m(s < 0 ? -f.hall() + wide - 1 : f.hall() - wide), m(inner + rows / 2), RoomModel.arch(rows, 1, high, head()));
		}
		m.cut(middle(f, s), m(from + wide - 1), RoomModel.arch(wide - 4, 1, high, head()));
	}

	/** Where an opening is centred on a tower. */
	private double middle(Front f, int s) {
		final int wide = towerWide(f.scale());
		return m(s < 0 ? -f.hall() + wide / 2 : f.hall() - wide + wide / 2);
	}

	private void moderne(RoomModel m, String name, Front f) {
		final double d = m(-proud(f.scale()));
		final int half = f.hall();
		final int top = f.hallTop();
		final double pitch = m(6);
		final int[] clear = clear(f);
		m.row(m(clear[0]), m(clear[1]), d, pitch, door(3, 1, 3));
		m.rowWhereWhole(m(clear[0]), m(clear[1]), d, pitch, window(4, 6, top - 8).lights(1));
		m.piers(m(clear[0]), m(clear[1]), d, pitch, 4, 1, 6, top - 1, skin.trim(), skin.trim());
		if (!f.gallery()) {
			m.rowWhereWhole(m(-half + 2), m(half - 2), m(f.deep()), pitch, window(4, 7, top - 9).lights(1));
		}
		m.porch(m(-half - 3), m(half + 3), d - m(4), d, 5, ATA + "uk_concrete_canopy", skin.trim());
		m.lettering(name, m((clear[0] + clear[1]) / 2.0), d - m(4), 5);
		for (int t = 0; t < f.towers().size(); t++) {
			final int s = f.sides()[t];
			final int wide = towerWide(f.scale());
			final int high = m.top(f.towers().get(t));
			final double a = middle(f, s);
			opened(m, f, s, wide, 4);
			m.cut(a, m(towerFrom(f.scale())), window(2, 7, high - 15));
			m.dial(a, m(towerFrom(f.scale())), high - 4, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
			for (final int y : new int[]{high - 8, high}) {
				m.band(f.towers().get(t), y, y, skin.trim());
			}
		}
	}

	private void glazed(RoomModel m, String name, Front f) {
		final double d = m(-proud(f.scale()));
		final int half = f.hall();
		final int top = f.hallTop();
		// one sheet of glass from the pavement to the roof, its middle bays opening as doors
		final int each = (half - 5) / 6;
		for (int n = -each; n <= each; n++) {
			m.cut(m(6 * n), d, new Cut(5, 1, top - 2, Math.abs(n) <= each / 2 ? 3 : 0, Head.FLAT, false, 0));
		}
		if (crown == Crown.BARREL) {
			final int rise = f.scale() == StationScale.GRAND ? 13 : 9;
			m.greatWindow(0, d, top + 1, 2 * half - 7, rise - 3, 3);
			m.porch(m(-half - 2), m(half + 2), d - m(5), d, 7, ATA + "uk_concrete_canopy", skin.trim());
			m.colonnade(m(-half), m(half), d - m(4), m(6), 7, 1, ATA + "steel_column_round", ATA + "steel_column_round");
			m.lettering(name, 0, d - m(5), 7);
			return;
		}
		m.porch(m(-half - 3), m(half + 3), d - m(5), m(f.deep() + 1), top + 1, ATA + "uk_concrete_canopy", skin.trim());
		m.colonnade(m(-half - 1), m(half + 1), d - m(4), m(6), top + 1, 1, ATA + "steel_column_round", ATA + "steel_column_round");
		m.lettering(name, 0, d - m(5), top + 1);
	}

	// Over the platforms

	/** A canopy over a platform, which runs along the front or, at a terminus, away from it. */
	void canopy(RoomModel m, StationSpec spec, double a0, double a1, double d0, double d1, boolean along) {
		final StylePalette palette = StylePalette.of(spec);
		final double from = along ? d0 : a0;
		final double wide = along ? d1 - d0 : a1 - a0;
		final double[] rows = wide > m(9) ? new double[]{from + m(3), from + wide - m(4)} : new double[]{from + wide / 2};
		m.canopy(a0, a1, d0, d1, along, 6, 6, rows, palette.blockId(Role.COLUMN), ATA + "roof_truss", palette.blockId(Role.ROOF), palette.blockId(Role.ROOF_EDGE), spec.canopy());
	}

	void shed(RoomModel m, StationSpec spec, boolean head, double[] feet, double a0, double a1, double d0, double d1, int spring) {
		final RoomModel.Curve curve = switch (spec.shed()) {
			case POINTED -> RoomModel.Curve.POINTED;
			case GABLED -> RoomModel.Curve.GABLED;
			case FLAT -> RoomModel.Curve.STRAIGHT;
			case ARCH, MULTI_ARCH -> RoomModel.Curve.ROUND;
		};
		double widest = 0;
		for (int n = 0; n + 1 < feet.length; n++) {
			widest = Math.max(widest, feet[n + 1] - feet[n]);
		}
		final double rise = curve == RoomModel.Curve.STRAIGHT ? 2 : Math.min(28, widest * StationGeometry.BLOCKS_PER_METRE * (curve == RoomModel.Curve.GABLED ? .3 : .38));
		final StylePalette palette = StylePalette.of(spec);
		// glass from gutter to gutter where the words ask for it, else in bands
		final double[] glazed = palette.roofMaterialGlass() ? new double[]{0, .94} : new double[]{0, .22, .5, .72};
		m.shed(a0, a1, d0, d1, !head, new RoomModel.Vault(feet, spring, rise, .1, glazed, curve), 9, ATA + "metro_steel_cladding",
				spec.shed().arched() ? "minecraft:light_gray_concrete" : palette.blockId(Role.ROOF), GLASS, true, true);
	}
}
