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

import com.aureliatransit.architecture.station.RoomDecor.Finish;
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
	private static final String PANES = ATA + "uk_steel_window";
	private static final String SASH = ATA + "wired_glass";
	private static final String CLOCK = ATA + "station_analog_clock";
	private static final String[] SLATE = {"minecraft:deepslate_tiles", "minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab"};
	private static final String[] TILE = {"minecraft:bricks", "minecraft:brick_stairs", "minecraft:brick_slab"};
	private static final String[] LEAD = {"minecraft:smooth_stone", "minecraft:stone_stairs", "minecraft:smooth_stone_slab"};
	private static final String[] COPPER = {"minecraft:oxidized_cut_copper", "minecraft:oxidized_cut_copper_stairs", "minecraft:oxidized_cut_copper_slab"};
	private static final String[] ORANGE = {"minecraft:cut_copper", "minecraft:cut_copper_stairs", "minecraft:cut_copper_slab"};

	/** What the look draws a front on: the building's sizes in blocks from the middle of its front, and its outlines. */
	record Front(StationScale scale, StationScheme scheme, int hall, int deep, int hallTop, int wingTop, boolean[] outline, List<boolean[]> wings, int stairHall, int stand,
			int[] sides, List<boolean[]> towers, boolean gallery, double[] feet) {

		int from(int s) {
			return hall + (s > 0 ? stairHall : 0);
		}

		int wide(int s) {
			return scheme.wing(s).wide();
		}

		int edge(int s) {
			return from(s) + wide(s) + scheme.wing(s).end();
		}
	}

	/** The footbridge's walls, its roof, and the bay and shape of its windows. */
	record Bridge(Skin skin, int top, Roof roof, double pitch, int wide, int sill, int high) {
		Cut window(int floor) {
			return new Cut(wide, floor + sill, high, 0, Head.FLAT, false, 0);
		}
	}

	/** What the hall's roof is, where the manner leaves a choice. */
	private enum Crown {
		PLAIN, DOME, BARREL,
		/** One low curve over the whole hall. */
		ARC,
		/** Its towers end in domes. */
		CUPOLAS
	}

	private final Manner manner;
	private final Crown crown;
	private final Skin skin;
	private final String cornice;
	private final int bench;
	private final long seed;
	private final Finish finish;
	/** Whether a later look has a clock tower by its hall. */
	private final boolean slab;
	/** What composes the whole building, where its style has a family of its own. */
	private final StationFamily family;

	private StationLook(Manner manner, Crown crown, Skin skin, String cornice, int bench, long seed, Finish finish, boolean slab, StationFamily family) {
		this.manner = manner;
		this.crown = crown;
		this.skin = skin;
		this.cornice = cornice;
		this.bench = bench;
		this.seed = seed;
		this.finish = finish;
		this.slab = slab;
		this.family = family;
	}

	static StationLook of(StationSpec spec) {
		final StationLook look = plain(spec);
		final Crown crown = spec.buildingScale() == StationScale.COMPACT ? Crown.PLAIN : switch (spec.building()) {
			case ANTWERP, KUALA_LUMPUR -> Crown.DOME;
			case BANGKOK, BEAUX_ARTS, BERLIN, HONG_KONG -> Crown.BARREL;
			case TOKYO, MUMBAI -> Crown.CUPOLAS;
			// a modern station with an arched shed has a hall to match
			default -> look.manner == Manner.GLAZED && spec.roof() == RoofType.HALL && spec.shed().arched() ? Crown.BARREL : Crown.PLAIN;
		};
		// the later looks leave the shape of the hall open: under one flat roof, under one low curve, or beside a clock tower
		final boolean open = look.manner == Manner.GLAZED && crown == Crown.PLAIN && spec.building() != BuildingStyle.BEIJING;
		final int shape = open && spec.building() != BuildingStyle.CONCRETE ? Math.floorMod(spec.seed() != 0 ? (int) (spec.seed() ^ spec.seed() >>> 32) >> 5 : spec.trackCount() * 7 + spec.platformLength() / 10 + (spec.terminus() ? 1 : 0), 3) : 0;
		final BuildingStyle building = building(spec);
		final String ceiling = ceiling(building);
		return new StationLook(look.manner, shape == 1 ? Crown.ARC : crown, ceiling == null ? look.skin : look.skin.ceiling(ceiling), look.cornice, look.bench, look.seed, finish(building, look.accent(), look.skin.trim()), shape == 2 && (spec.buildingScale() != StationScale.COMPACT || spec.mezzanine()), StationFamily.of(building, look.skin, look.cornice));
	}

	/** The look of a station that says nothing of a building, from its style and its platforms' roofs. */
	static BuildingStyle building(StationSpec spec) {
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
			case VICTORIAN -> look(Manner.GABLED, ATA + "uk_yellow_stock_brick", ATA + "uk_red_brick_dressing", ATA + "uk_blue_engineering_brick", RENDER, QUARRY, null, SLATE, SASH, 0, seed);
			case AMSTERDAM -> look(Manner.TOWERED, "minecraft:bricks", SANDSTONE, "minecraft:cut_sandstone", ATA + "uk_yellow_stock_brick", GRANITE, ANDESITE, SLATE, PANES, 0, seed);
			case GOTHIC_BRICK -> look(Manner.TOWERED, "minecraft:bricks", SANDSTONE, ANDESITE, ATA + "uk_yellow_stock_brick", GRANITE, ANDESITE, SLATE, PANES, 0, seed);
			case TOKYO -> look(Manner.TOWERED, "minecraft:bricks", QUARTZ, ANDESITE, QUARTZ, ATA + "antwerp_marble_floor_tile", null, SLATE, PANES, 0, seed);
			case CLINKER -> look(Manner.TOWERED, ATA + "hamburg_clinker_brick", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, ATA + "munich_terrazzo_floor", null, SLATE, PANES, 0, seed);
			case MUMBAI -> look(Manner.TOWERED, ATA + "frankfurt_sandstone_ashlar", SANDSTONE, "minecraft:cut_sandstone", SANDSTONE, ATA + "antwerp_marble_floor_tile", ANDESITE, TILE, PANES, 0, seed);
			case SANDSTONE -> look(Manner.CLASSICAL, ATA + "frankfurt_sandstone_ashlar", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, PANES, 0, seed);
			case ANTWERP -> look(Manner.CLASSICAL, ATA + "antwerp_ornate_limestone", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", null, SLATE, PANES, 0, seed);
			case BEAUX_ARTS -> look(Manner.CLASSICAL, ATA + "roma_travertine", QUARTZ, ATA + "frankfurt_sandstone_rusticated", ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", null, COPPER, PANES, 0, seed);
			case PARIS -> look(Manner.CLASSICAL, "minecraft:cut_sandstone", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, PANES, 0, seed);
			case MILAN -> look(Manner.CLASSICAL, "minecraft:polished_diorite", QUARTZ, ANDESITE, ATA + "antwerp_polished_marble_wall", ATA + "antwerp_marble_floor_tile", ANDESITE, LEAD, PANES, 0, seed);
			case ZURICH -> look(Manner.CLASSICAL, SANDSTONE, "minecraft:cut_sandstone", ATA + "frankfurt_sandstone_rusticated", SANDSTONE, GRANITE, ANDESITE, SLATE, PANES, 0, seed);
			case BANGKOK -> look(Manner.CLASSICAL, "minecraft:white_terracotta", QUARTZ, "minecraft:smooth_stone", RENDER, ATA + "roma_polished_floor", null, ORANGE, PANES, 0, seed);
			case KUALA_LUMPUR -> look(Manner.CLASSICAL, RENDER, QUARTZ, "minecraft:smooth_stone", RENDER, QUARRY, null, TILE, PANES, 0, seed);
		};
	}

	private static StationLook look(Manner manner, String wall, String trim, String plinth, String lining, String floor, String inlay, String[] roof, String glass, int bench, long seed) {
		final String stone = trim.startsWith("minecraft:") ? trim : SANDSTONE;
		return new StationLook(manner, Crown.PLAIN, new Skin(wall, stone, plinth, lining, floor, inlay, lining, roof[0], roof[1], roof[2], glass), RoomModel.STAIRS.get(stone), bench, seed, null, false, null);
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

	/** The older looks have steps of their own stone. */
	String steps() {
		// steps of a harder, darker stone than the walls, so a flight can be told from the wall beside it
		return manner == Manner.CLASSICAL || manner == Manner.TOWERED || manner == Manner.GABLED ? "minecraft:polished_andesite_stairs" : ATA + "station_stair";
	}

	String paving() {
		return ATA + "platform_paving_dark";
	}

	Skin tunnel() {
		return new Skin(ATA + "metro_pale_concrete", skin.trim(), ATA + "metro_pale_concrete", null, GRANITE, null, null, ATA + "metro_pale_concrete", cornice, "minecraft:smooth_stone_slab", skin.glass());
	}

	private static final String[] ACCENTS = {"blue", "green", "red", "orange"};

	/** What the seed decides of it, by name: the roof of a hall only where there is one to see, not under a range's roof or a shed's. */
	String choice(boolean roof) {
		return manner == Manner.GLAZED ? " accent " + accent() + (roof ? " " + crown + (slab ? " tower" : "") : "") : "";
	}

	private String accent() {
		return ACCENTS[(int) Math.floorMod(seed >> 3, (long) ACCENTS.length)];
	}

	/** The later looks have one colour of their own, which passengers meet again on the gates, the machines and the stalls. */
	RoomModel.Kit kit() {
		return new RoomModel.Kit(ATA + (bench == 0 ? "wooden_bench" : "steel_bench"), ATA + "hall_pendant_lamp", skin.trim(), ATA + "ticket_vending_machine",
				manner == Manner.GLAZED ? ATA + "shop_fascia_" + accent() : null, finish);
	}

	private static final String OAK = "minecraft:dark_oak_planks";
	private static final String SPRUCE = "minecraft:spruce_planks";
	private static final String TIMBER = "minecraft:spruce_planks";
	private static final String WASH = "minecraft:white_terracotta";
	private static final String STONE_BEAM = "minecraft:cut_sandstone";
	private static final String GRANITE_RED = "minecraft:polished_granite";
	private static final String BLACK = "minecraft:polished_blackstone";

	/** The second materials of each building's public rooms: what its walls are tiled or panelled with, its beams, its floor's borders. */
	private static Finish finish(BuildingStyle building, String accent, String trim) {
		return switch (building) {
			case NONE, MODERN -> new Finish(ATA + "rotterdam_timber_slat_ceiling", 5, GRANITE, null, trim, ANDESITE, false, "birch");
			case CONCRETE -> new Finish(ATA + "metro_tile_" + accent, 4, GRANITE, null, ATA + "munich_board_formed_concrete", ATA + "rotterdam_black_stone_floor", false, "oak");
			case MODERNIST -> new Finish(ATA + "metro_tile_yellow", 3, BLACK, null, trim, QUARRY, false, "birch");
			case BERLIN -> new Finish("minecraft:red_terracotta", 4, BLACK, null, trim, ATA + "rotterdam_black_stone_floor", false, "birch");
			case HONG_KONG -> new Finish(ATA + "metro_tile_" + accent, 5, GRANITE, null, trim, ATA + "metro_blue_grey_tile", false, "jungle");
			case BEIJING -> new Finish("minecraft:red_terracotta", 5, GRANITE, null, "minecraft:mangrove_planks", ATA + "rotterdam_black_stone_floor", true, "cherry");
			case ART_DECO -> new Finish("minecraft:dark_prismarine", 3, BLACK, WASH, trim, BLACK, false, "birch");
			case VICTORIAN -> new Finish(ATA + "metro_tile_green", 3, ATA + "uk_blue_engineering_brick", ATA + "uk_yellow_stock_brick", OAK, ATA + "uk_blue_engineering_brick", false, "oak");
			case AMSTERDAM -> new Finish(ATA + "metro_ochre_tile", 3, ANDESITE, RENDER, OAK, QUARRY, false, "birch");
			case GOTHIC_BRICK -> new Finish(ATA + "metro_tile_green", 3, BLACK, RENDER, OAK, QUARRY, false, "oak");
			case TOKYO -> new Finish(TIMBER, 3, BLACK, ATA + "roma_travertine", OAK, BLACK, true, "cherry");
			case CLINKER -> new Finish(ATA + "metro_blue_grey_tile", 3, BLACK, RENDER, OAK, ATA + "hamburg_clinker_brick", false, "birch");
			case MUMBAI -> new Finish(GRANITE_RED, 3, BLACK, "minecraft:terracotta", "minecraft:mangrove_planks", GRANITE_RED, true, "jungle");
			case SANDSTONE -> new Finish(GRANITE_RED, 3, BLACK, RENDER, SPRUCE, GRANITE_RED, true, "birch");
			case ANTWERP -> new Finish(GRANITE_RED, 3, BLACK, ATA + "antwerp_ornate_limestone", STONE_BEAM, GRANITE_RED, true, "oak");
			case BEAUX_ARTS -> new Finish(ATA + "roma_travertine", 3, BLACK, ATA + "roma_travertine", STONE_BEAM, GRANITE_RED, true, "birch");
			case PARIS -> new Finish(TIMBER, 3, BLACK, RENDER, OAK, GRANITE_RED, true, "oak");
			case MILAN -> new Finish(BLACK, 3, "minecraft:polished_deepslate", ATA + "roma_travertine", trim, GRANITE_RED, true, "spruce");
			case ZURICH -> new Finish(TIMBER, 3, ANDESITE, RENDER, OAK, GRANITE_RED, true, "spruce");
			case BANGKOK -> new Finish(TIMBER, 3, ANDESITE, WASH, "minecraft:mangrove_planks", QUARRY, true, "jungle");
			case KUALA_LUMPUR -> new Finish(ATA + "metro_ochre_tile", 3, ANDESITE, WASH, "minecraft:mangrove_planks", TERRAZZO, true, "jungle");
		};
	}

	/** What a building's ceilings are made of, where they are not plastered. */
	private static String ceiling(BuildingStyle building) {
		return switch (building) {
			case NONE, MODERN -> ATA + "rotterdam_timber_slat_ceiling";
			case VICTORIAN, BANGKOK, KUALA_LUMPUR -> "minecraft:oak_planks";
			case AMSTERDAM, GOTHIC_BRICK, BEIJING -> SPRUCE;
			default -> null;
		};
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
		if (family != null) {
			return family.head();
		}
		return manner == Manner.CLASSICAL || manner == Manner.TOWERED ? Head.ROUND : manner == Manner.GABLED ? Head.SEGMENT : Head.FLAT;
	}

	// Heights

	int hallTop(StationScale scale, StationScheme.Kind kind, boolean gallery) {
		if (kind.low()) {
			return scale == StationScale.COMPACT ? 7 : 9;
		}
		final int least = gallery ? 15 : 0;
		if (family != null) {
			return Math.max(least, family.hallTop(scale));
		}
		return Math.max(least, switch (scale) {
			case COMPACT -> 9;
			case CITY -> manner == Manner.GABLED ? 11 : 14;
			case GRAND -> manner == Manner.GLAZED ? 19 : manner == Manner.TOWERED ? 23 : 22;
		});
	}

	/** Whether a hall of this look is lit from its flat roof. */
	boolean daylit(StationScale scale) {
		return crown == Crown.PLAIN && scale != StationScale.COMPACT && (manner == Manner.GLAZED || manner == Manner.MODERNE);
	}

	int wingTop(StationScale scale) {
		if (family != null) {
			return family.wingTop(scale);
		}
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
	int[] towers(StationScale scale, StationScheme scheme, int hall) {
		if (hall < 12 || family == null && manner != Manner.TOWERED && manner != Manner.MODERNE && !slab) {
			return new int[0];
		}
		if (scheme.kind().low() || scheme.kind() == StationScheme.Kind.SCREEN) {
			return new int[0];
		}
		if (family == null && scheme.tower() != 0) {
			return new int[]{scheme.tower()}; // the corner of the station, seen from far down the street
		}
		final int side = scheme.tower() != 0 ? scheme.tower() : (seed & 1) == 0 ? -1 : 1;
		if (family != null) {
			return family.towers(scale, side);
		}
		return manner == Manner.TOWERED && (scale == StationScale.GRAND || (seed >> 1 & 3) == 0) ? new int[]{-1, 1} : new int[]{side};
	}

	int towerWide(StationScale scale) {
		if (family != null) {
			return family.towerWide(scale);
		}
		return manner == Manner.MODERNE || slab ? 6 : scale == StationScale.GRAND ? 9 : 7;
	}

	int towerTop(StationScale scale, int hallTop) {
		if (family != null) {
			return family.towerTop(scale, hallTop);
		}
		return hallTop + (manner == Manner.MODERNE || slab ? 9 : scale == StationScale.GRAND ? 8 : 7);
	}

	Roof spire(double half) {
		if (family != null) {
			return family.spire(half);
		}
		return manner == Manner.MODERNE || slab ? flat(1)
				: crown == Crown.CUPOLAS ? pitched(true, RoomModel.cloister(half * StationGeometry.BLOCKS_PER_METRE - 1, half * StationGeometry.BLOCKS_PER_METRE + .5)) : pitched(true, hip(2.4, 9));
	}

	// Roofs; sizes in metres

	Roof hallRoof(StationScale scale, double half, double front, double back, int[] towers) {
		if (family != null) {
			double from = -half;
			double to = half;
			for (final int s : towers) {
				from += s < 0 ? m(towerWide(scale)) : 0;
				to -= s > 0 ? m(towerWide(scale)) : 0;
			}
			return family.hallRoof(scale, from, to, front, back);
		}
		if (crown == Crown.DOME) {
			// open from the hall's floor to the top of the dome
			final double middle = (front + back) / 2;
			final double r = Math.min(half, (back - front) / 2) - m(2);
			return pitched(false, hip(.5, 2), RoomModel.dome(0, middle, r, scale == StationScale.GRAND ? 17 : 11));
		}
		if (crown == Crown.BARREL) {
			return pitched(false, RoomModel.barrel(-half, half, scale == StationScale.GRAND ? 13 : 9));
		}
		if (crown == Crown.ARC) {
			return pitched(false, (a, d, edge) -> Math.max(0, arc(scale) * (1 - a * a / (half * half))));
		}
		return switch (manner) {
			case GABLED -> pitched(true, gable(0, half, front, back, scale == StationScale.GRAND ? .75 : 1));
			case CLASSICAL -> pitched(true, gable(0, half, front, back, .4));
			case TOWERED -> pitched(true, hip(1.6, scale == StationScale.GRAND ? 13 : 9));
			case MODERNE -> flat(1);
			case GLAZED -> flat(0);
		};
	}

	/** The arches of a train shed over the hall before it, with the same feet. */
	Roof vaults(double[] feet, int top) {
		final RoomModel.Form[] forms = new RoomModel.Form[feet.length - 1];
		for (int n = 0; n + 1 < feet.length; n++) {
			forms[n] = RoomModel.barrel(feet[n], feet[n + 1], vaultRise(feet[n + 1] - feet[n], top));
		}
		return pitched(false, forms);
	}

	/** Blocks an arch rises over its springing, in the proportion of the train shed's. */
	private static int vaultRise(double wide, int top) {
		return (int) Math.min(HIGHEST - top - 6, wide * StationGeometry.BLOCKS_PER_METRE * .38);
	}

	/** The roof a low station's hall shares with the rooms beside it: a ridge from the house to the far gable, or one great hip with its eaves well out. */
	Roof longRoof(StationScheme.Kind kind, double deep) {
		return switch (manner) {
			case GABLED, TOWERED -> kind == StationScheme.Kind.HOUSE ? pitched(true, ridge(deep / 2, deep / 2, -1e4, 1e4, .9)) : pitched(true, hip(.8, 9));
			case CLASSICAL -> pitched(true, hip(.7, 8));
			case MODERNE, GLAZED -> flat(1);
		};
	}

	/** The gable of a stationmaster's house, its ridge from the street to the tracks. */
	Roof houseRoof(double middle, double half) {
		return pitched(false, gable(middle, half, -1e4, 1e4, manner == Manner.CLASSICAL ? .8 : 1.1));
	}

	/** How high the one low curve over a hall rises. */
	private static int arc(StationScale scale) {
		return scale == StationScale.GRAND ? 9 : scale == StationScale.CITY ? 7 : 4;
	}

	Roof wingRoof(StationScale scale, double deep, double front) {
		if (family != null) {
			return family.wingRoof(scale, deep, front);
		}
		return switch (manner) {
			case GABLED -> pitched(true, ridge(front + deep / 2, deep / 2, -1e4, 1e4, .9));
			case CLASSICAL -> scale == StationScale.GRAND ? pitched(true, mansard(2, 4, .5, 6)) : flat(2);
			case TOWERED -> pitched(true, hip(1, scale == StationScale.GRAND ? 5 : 7));
			case MODERNE, GLAZED -> flat(1);
		};
	}

	/** The roof of an elevated station's entrance, which stands in front of its viaduct. */
	Roof entranceRoof(double half, double front, double back) {
		if (family != null) {
			return pitched(true, gable(0, half, front, back, .9));
		}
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

	/** The front of a station under a viaduct: one arch from the pavement to the deck, seen from the end of the street, plain bays of windows beside it. */
	void entrance(RoomModel m, String name, double half, double front, int street) {
		final int wide = (int) Math.round(2 * half * StationGeometry.BLOCKS_PER_METRE);
		final boolean shallow = front > m(-8);
		if (!arched()) {
			// glass between fins under a roof that comes out over the pavement
			final double pitch = StationFamily.odd(2, wide - 2, 6, 5);
			m.row(-half + m(2), half - m(2), front, pitch, new Cut(5, street + 1, 3 - street, 3, Head.FLAT, false, 0));
			m.piers(-half + m(2), half - m(2), front, pitch, 5, 1, street + 1, 3, finish == null ? skin.trim() : finish.dado(), skin.trim());
			m.porch(-half - m(3), half + m(3), front - m(5), front, 6, ATA + "uk_concrete_canopy", skin.trim());
			m.colonnade(-half - m(1), half + m(1), front - m(4), m(9), 6, 1, ATA + "steel_column_round", ATA + "steel_column_round");
			named(m, name, 0, front - m(5), 6);
			m.placard(name, 0, front, street + 6, ATA + "steel_panel_dark");
		} else {
			final int bay = wide >= 26 ? 11 : 5;
			final int high = 1 - street;
			final Cut arch = new Cut(bay, street + 1, high, 4, head(), false, bay > 5 ? 2 : 1);
			m.cut(0, front, arch);
			m.orders(0, front, arch, 2, skin.trim(), skin.wall());
			final int aside = (wide - bay) / 2 - 2;
			for (final int s : new int[]{-1, 1}) {
				final double at = s < 0 ? -m((bay + aside) / 2 + 2) : m((bay + aside) / 2 + 1);
				m.cut(at, front, window(3, street + 2, 3, head()));
				m.cut(at, front, window(3, street + 8, high - 8, head()));
				m.block(s * (half - m(1)), front, 2, street + 1, 4, 1, skin.trim());
			}
			named(m, name, 0, front, 6);
			if (manner == Manner.GABLED || family != null) {
				m.dial(0, front, 11, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
			}
		}
		for (final int s : new int[]{-1, 1}) {
			m.cutAcross(s * half, front / 2, shallow ? window(2, street + 3, -street) : arched() ? window(3, street + 3, -street, head()).lights(1) : window(4, street + 3, 1 - street).plain());
		}
	}

	/** The low roof of the rooms behind a great station's gallery. */
	Roof rearRoof() {
		return flat(1);
	}

	Roof endRoof(double wide) {
		if (family != null) {
			return family.endRoof(wide);
		}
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
		return manner == Manner.GLAZED ? new Bridge(plain, 12, flat(0), 3.4, 4, 1, 4)
				: manner == Manner.GABLED || manner == Manner.TOWERED ? new Bridge(plain, 12, pitched(false, hip(.7, 3)), 2.7, 3, 2, 3) : new Bridge(plain, 12, flat(1), 3.4, 4, 2, 3);
	}

	// Fronts

	private static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	/** The name in white letters, on a board dark enough to read them from. */
	void named(RoomModel m, String name, double a, double d, int y) {
		m.nameboard(name, a, d, y, manner == Manner.GLAZED ? ATA + "shop_fascia_" + accent() : manner == Manner.GABLED ? ATA + "uk_blue_engineering_brick" : "minecraft:polished_blackstone");
		m.lettering(name, a, d, y);
	}

	/** Windows, doors, stonework, the name and the clock. */
	void front(RoomModel m, String name, Front f) {
		wings(m, f);
		ends(m, f);
		upper(m, f);
		m.pylon(name, m(f.hall()), m(-f.stand()));
		if (f.scheme().kind().low()) {
			low(m, name, f);
			return;
		}
		if (f.scheme().kind() == StationScheme.Kind.SCREEN) {
			screen(m, name, f);
			return;
		}
		if (family != null) {
			family.hall(m, name, f, this, clear(f));
			return;
		}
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
			final int from = f.from(s);
			final int wide = f.wide(s);
			if (wide == 0) {
				continue;
			}
			final double a0 = m(s < 0 ? -from - wide : from);
			final double a1 = m(s < 0 ? -from : from + wide);
			if (family != null) {
				family.range(m, f, a0, a1, 0, true);
				family.range(m, f, a0, a1, m(f.deep()), false);
				if (grand) {
					free(m, a0, a1, m(8), window(3, 9, 2).plain());
				}
				accents(m, f, s, from, wide / 6);
				continue;
			}
			final Cut front = switch (manner) {
				case GABLED -> window(3, 2, 3, Head.SEGMENT);
				case CLASSICAL, TOWERED -> window(3, 2, f.scale() == StationScale.COMPACT ? 3 : 4, Head.ROUND);
				case MODERNE -> window(4, 2, 3);
				case GLAZED -> grand ? window(5, 1, 8).plain() : window(5, 1, Math.min(5, f.wingTop() - 2)).plain();
			};
			free(m, a0, a1, 0, front);
			if (manner == Manner.GLAZED) {
				// fins between the sheets and a shelf over them
				m.piers(a0, a1, 0, m(6), 5, 1, 1, front.high(), ATA + "steel_panel_dark", ATA + "steel_panel_dark");
				m.brow(a0, a1, 0, front.high() + 1, 2, "minecraft:smooth_stone_slab");
			}
			if (grand && manner != Manner.GLAZED) {
				// a second storey of windows over a course, lower than the first
				free(m, a0, a1, 0, manner == Manner.MODERNE ? window(4, 7, 2) : window(3, 8, 3, manner == Manner.TOWERED ? Head.ROUND : manner == Manner.GABLED ? Head.SEGMENT : Head.FLAT));
			}
			final Cut back = switch (manner) {
				case GABLED -> window(3, 2, 3, Head.SEGMENT);
				case CLASSICAL, TOWERED -> window(3, 2, f.scale() == StationScale.COMPACT ? 3 : 4, Head.ROUND);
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
			accents(m, f, s, from, wide / 6);
		}
		for (final boolean[] wing : f.wings()) {
			trims(m, wing);
		}
	}

	/** What breaks a long wing's row of like bays: one in three under a gable, a pediment or a raised parapet, and dormers in the slate between. */
	private void accents(RoomModel m, Front f, int s, int from, int bays) {
		if (manner == Manner.GLAZED) {
			return;
		}
		for (int b = 0; b < bays; b++) {
			final double a = m(s < 0 ? -from - (b + 1) * 6 + 3 : from + b * 6 + 2);
			final boolean accent = bays % 3 == 0 ? b % 3 == 1 : bays >= 5 && b == bays / 2;
			if (family != null) {
				family.accent(m, f, a, accent);
			} else if (accent) {
				switch (manner) {
					case GABLED -> m.gablet(a, m(3), 0, f.wingTop(), 1, 4, 1, skin.wall(), ATA + "uk_red_brick_dressing", skin.trim(), false);
					case CLASSICAL -> m.gablet(a, m(3), 0, f.wingTop(), 2, 2, 1, skin.wall(), skin.trim(), null, false);
					case TOWERED -> m.gablet(a, m(3), 0, f.wingTop(), 2, 4, 2, skin.wall(), skin.trim(), null, false);
					default -> m.gablet(a, m(3), 0, f.wingTop(), 3, 0, 1, skin.wall(), skin.trim(), null, false);
				}
			} else if ((manner == Manner.GABLED || manner == Manner.TOWERED) && b % 3 != 1) {
				m.dormers(a, a, m(3), m(6), skin.wall(), "minecraft:mangrove_planks", skin.roofStairs(), skin.roofSlab());
			}
		}
	}

	/** A shop's front to the street or to a gallery: wide windows beside its door, a painted board over them, and out of doors a striped awning. */
	void shopfront(RoomModel m, double a0, double a1, double d, int shop, boolean awning) {
		m.rowWhereWhole(a0, a1, d, m(6), new Cut(5, 1, 3, 0, Head.FLAT, false, 0));
		final String colour = manner == Manner.GLAZED ? accent() : ACCENTS[Math.floorMod(shop, ACCENTS.length)];
		m.fascia(a0, a1, d, 5, ATA + "shop_fascia_" + colour, awning && manner != Manner.GLAZED && manner != Manner.MODERNE
				? List.of(switch (colour) {
					case "blue" -> "minecraft:warped_slab";
					case "green" -> "minecraft:dark_prismarine_slab";
					case "red" -> "minecraft:mangrove_slab";
					default -> "minecraft:cut_copper_slab";
				}, "minecraft:smooth_quartz_slab") : List.of());
	}

	/** A row of windows that leaves out the bays where a door is cut already. */
	private static void free(RoomModel m, double a0, double a1, double d, Cut cut) {
		m.rowWhereWhole(a0, a1, d, m(6), cut);
	}

	/** Courses and a cornice round one part of the building, at its own height. */
	private void trims(RoomModel m, boolean[] outline) {
		if (family != null) {
			family.trims(m, outline);
			return;
		}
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
			// down to the ground at the end of a building whose rooms are all on the other side
			sided(m, f.outline(), side, side.dk != 0 && f.edge(side.dk) == f.hall() ? 2 : f.wingTop() + 2);
			for (final boolean[] tower : family != null ? List.<boolean[]>of() : f.towers()) {
				m.bays(tower, side, 9, window(3, 9, m.top(tower) - 17, head()), m(towerWide(f.scale())), null, null);
			}
		}
	}

	/** The hall across the ends of a terminus's tracks: a cornice of its own, and bays where its ends show. */
	void concourse(RoomModel m, boolean[] outline) {
		trims(m, outline);
		sided(m, outline, Side.LEFT, 2);
		sided(m, outline, Side.RIGHT, 2);
	}

	/** A part of the building beside the hall with a front of its own, as a stair hall has. */
	void block(RoomModel m, boolean[] outline) {
		trims(m, outline);
		sided(m, outline, Side.STREET, 2);
		sided(m, outline, Side.LEFT, 2);
		sided(m, outline, Side.RIGHT, 2);
	}

	/** One side of a building in this look's bays, its windows from a height up. */
	void sided(RoomModel m, boolean[] outline, Side side, int low) {
		if (family != null) {
			family.sided(m, outline, side, low);
			return;
		}
		final int high = Math.min(7, m.top(outline) - low - 1);
		switch (manner) {
			case GABLED -> m.bays(outline, side, low, window(3, low, high, Head.SEGMENT), m(7), skin.wall(), ATA + "uk_red_brick_dressing");
			case CLASSICAL, TOWERED -> m.bays(outline, side, low, window(3, low, high, Head.ROUND), m(7), skin.wall(), skin.trim());
			case MODERNE -> m.bays(outline, side, low, window(4, low, high).lights(1), m(7), skin.trim(), skin.trim());
			case GLAZED -> m.bays(outline, side, low, window(5, low, high).plain(), m(6), null, null);
		}
	}

	/** Windows in the end walls. */
	private void ends(RoomModel m, Front f) {
		for (final int s : new int[]{-1, 1}) {
			final StationScheme.Wing wing = f.scheme().wing(s);
			for (final boolean[] outline : f.wings()) {
				sided(m, outline, s < 0 ? Side.LEFT : Side.RIGHT, 2);
			}
			if (wing.end() > 0) {
				final int middle = s * (f.edge(s) - wing.end() / 2);
				final int high = Math.min(10, f.wingTop() + 1);
				if (f.scheme().kind() == StationScheme.Kind.HOUSE) {
					// two storeys of windows, the room behind them one under an open roof
					m.cut(m(middle), m(wing.front()), window(5, 2, 3, head()).lights(2));
					m.cut(m(middle), m(wing.front()), window(3, f.wingTop() + 1, 3, head()));
				} else if (f.scheme().kind() == StationScheme.Kind.SCREEN) {
					m.cut(m(middle), 0, manner == Manner.GLAZED ? window(9, 1, f.wingTop() - 3).plain() : window(5, 2, f.wingTop() - 4, head()).lights(2));
				} else if (family != null) {
					family.pavilion(m, f, m(middle), m(wing.front()), wing.end());
				} else {
					m.cut(m(middle), m(wing.front()), manner == Manner.GLAZED && f.scale() == StationScale.GRAND ? window(9, 1, 9).plain() : portal(5, 1, high, head()).lights(2));
				}
				m.cut(m(middle), m(f.deep()), window(3, 2, 4, head()));
			}
		}
	}

	/** A hall that lies in the range beside it: a wide way in under a verandah along the whole of it, its name in a gable over the door. */
	private void low(RoomModel m, String name, Front f) {
		final boolean house = f.scheme().kind() == StationScheme.Kind.HOUSE;
		final int half = f.hall();
		final int top = f.hallTop();
		trims(m, f.outline());
		sided(m, f.outline(), Side.LEFT, 2);
		sided(m, f.outline(), Side.RIGHT, 2);
		if (house) {
			m.cut(0, 0, portal(5, 1, 4, head()));
			m.rowWhereWhole(m(-half + 2), m(half - 2), 0, m(half * 2 - 7), window(3, 2, 3, head()));
		} else {
			// open to the street the whole width of the hall
			m.row(m(f.edge(-1) == half ? 4 - half : 1 - half), m(f.edge(1) == half || f.stairHall() > 0 ? half - 4 : half - 1), 0, m(5), portal(4, 1, 4, Head.FLAT));
		}
		final int left = -half - f.wide(-1);
		final int right = half + f.stairHall() == f.from(1) && f.stairHall() == 0 ? half + f.wide(1) : half;
		final int reach = house ? 0 : 2;
		final String sheet = manner == Manner.GABLED ? ATA + "uk_timber_canopy" : manner == Manner.GLAZED || manner == Manner.MODERNE ? ATA + "uk_concrete_canopy" : ATA + "uk_hardwood_canopy";
		final String edge = manner == Manner.GABLED ? ATA + "uk_canopy_valance" : manner == Manner.GLAZED || manner == Manner.MODERNE ? skin.trim() : ATA + "uk_hardwood_canopy_fascia";
		final int eaves = Math.min(6, top - 1);
		m.porch(m(left - reach), m(right + reach), m(-4), 0, eaves, sheet, edge);
		m.colonnade(m(left - reach + 1), m(right + reach - 1), m(-3), m(6), eaves, 1, post(), post());
		if (manner == Manner.GLAZED || manner == Manner.MODERNE) {
			named(m, name, 0, m(-4), eaves);
		} else {
			m.gablet(0, m(Math.max(5, name.length() / 2 + 2)), 0, top, 2, 4, 1, skin.wall(), skin.trim(), null, false);
			named(m, name, 0, 0, top + 1);
		}
		for (final int s : new int[]{-1, 1}) {
			final StationScheme.Wing wing = f.scheme().wing(s);
			if (house && wing.end() > 0) {
				final double middle = m(s * (f.edge(s) - wing.end() / 2 - (s < 0 ? 0 : 1)));
				m.chimney(m(s * (f.from(s) + 2)), m(f.deep() / 2.0), 2, 3, ATA + "uk_red_brick_dressing", skin.wall());
				m.dial(middle, m(wing.front()), f.wingTop() + 6, 1.4, skin.trim(), "minecraft:white_concrete", CLOCK);
			}
		}
	}

	/** The ends of the train shed's arches on the street: a great window in each under a ring of stone, doors along the whole foot, a clock where two arches meet. */
	private void screen(RoomModel m, String name, Front f) {
		final int half = f.hall();
		final int top = f.hallTop();
		final boolean modern = (manner == Manner.GLAZED || manner == Manner.MODERNE) && (family == null || head() == Head.FLAT);
		trims(m, f.outline());
		if (family != null && !modern) {
			m.quoins(f.outline(), 2, top - 2, skin.trim());
		}
		m.row(m(-half + 3), m(half - 3), 0, m(8), portal(5, 1, 5, modern || manner == Manner.CLASSICAL ? Head.FLAT : head()));
		final double[] feet = f.feet();
		for (int n = 0; n + 1 < feet.length; n++) {
			final double middle = (feet[n] + feet[n + 1]) / 2;
			final int span = (int) ((feet[n + 1] - feet[n]) * StationGeometry.BLOCKS_PER_METRE);
			final int wide = (int) (span * .7) / 2 * 2 + 1;
			final int high = top + vaultRise(feet[n + 1] - feet[n], top) - 9 - (modern ? 2 : 4);
			m.greatWindow(middle, 0, 9, wide, high, modern ? 5 : 4);
			if (!modern) {
				m.archivolt(middle, 0, 9, wide / 2.0 + 1, wide / 2.0 + 2.6, high + 1, 1, skin.trim());
			}
		}
		for (int n = 1; n + 1 < feet.length; n++) {
			if (!modern) {
				m.dial(feet[n], 0, top - 2, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
			}
		}
		final String sheet = modern ? ATA + "uk_concrete_canopy" : manner == Manner.GABLED ? ATA + "uk_timber_canopy" : GLASS;
		final String edge = modern ? skin.trim() : manner == Manner.GABLED ? ATA + "uk_canopy_valance" : ATA + "steel_panel_dark";
		m.porch(m(-half - 1), m(half + 1), m(-5), 0, 7, sheet, edge);
		m.colonnade(m(-half), m(half), m(-4), m(8), 7, 1, post(), post());
		named(m, name, 0, m(-5), 7);
	}

	/** What a verandah stands on. */
	private String post() {
		return switch (manner) {
			case GABLED, TOWERED -> ATA + "amsterdam_cast_iron_shed_leg";
			case CLASSICAL -> skin.trim();
			case MODERNE, GLAZED -> ATA + "steel_column_round";
		};
	}

	private void gabled(RoomModel m, String name, Front f) {
		final double d = m(-f.stand());
		final int half = f.hall();
		final int top = f.hallTop();
		final boolean compact = f.scale() == StationScale.COMPACT;
		final String red = ATA + "uk_red_brick_dressing";
		trims(m, f.outline());
		m.cut(0, d, portal(compact ? 4 : 5, 1, 5, Head.SEGMENT));
		m.rowWhereWhole(m(-half + 2), m(half - 2), d, m(compact ? half * 2 - 7 : 6), window(3, 2, 3, Head.SEGMENT));
		if (!compact) {
			m.band(f.outline(), 6, 6, red);
			tall(m, f, d, 6, 3, 8, top - 2, Head.SEGMENT, 0);
		}
		m.dial(0, d, top + (compact ? 3 : 5), 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		named(m, name, 0, d, compact ? top - 1 : top);
		final int porch = compact ? 5 : 6;
		m.porch(m(-half - 1), m(half + 1), d - m(4), d, porch, ATA + "uk_timber_canopy", ATA + "uk_canopy_valance");
		m.colonnade(m(-half), m(half), d - m(3), m(compact ? 7 : 8), porch, 1, ATA + "amsterdam_cast_iron_shed_leg", ATA + "amsterdam_cast_iron_shed_leg");
		for (final int s : new int[]{-1, 1}) {
			m.chimney(m(s * (f.from(s) + f.wide(s) - 5)), m(f.deep() / 2.0 - 1), 2, 3, red, skin.wall());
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
		final double d = m(-f.stand());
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
			named(m, name, 0, d - m(5), 7);
			return;
		}
		if (f.scale() == StationScale.COMPACT) {
			// one wide door between two windows and two piers, the name in the frieze over them
			m.cut(0, d, portal(4, 1, top - 4, Head.ROUND));
			for (final int s : new int[]{-1, 1}) {
				// a hall made wider by what its wings left over has broad windows, not more blank wall
				m.cut(m(s * (half > 10 ? (half + 2) / 2.0 : half - 3)), d, half > 10 ? window(4, 2, top - 6, Head.ROUND).lights(2) : window(2, 2, top - 6, Head.ROUND));
			}
			m.piers(m(-half + 2), m(half - 2), d, m(2 * half), 6, 1, 1, top - 3, skin.wall(), skin.trim());
			m.cornice(f.outline(), top - 1, cornice);
			named(m, name, 0, d, top - 2);
			return;
		}
		final int doors = grand ? 5 : 3;
		final double pitch = m((2 * half - 4.0) / doors);
		final int wide = Math.min(7, (2 * half - 4) / doors - 3);
		// doors under a course, the hall's great windows over them, columns through both
		m.row(m(-half + 2), m(half - 2), d, pitch, portal(wide, 1, 5, Head.FLAT));
		m.band(f.outline(), 6, 6, skin.trim());
		// a glass roof on iron over each door, so the piers run past them to the cornice, and obelisks at its ends
		for (int n = 0; n < doors; n++) {
			final double at = (n - (doors - 1) / 2.0) * pitch;
			m.porch(at - m(wide / 2.0 + 1), at + m(wide / 2.0 + 1), d - m(4), d, 6, GLASS, ATA + "steel_panel_dark");
		}
		for (final int s : new int[]{-1, 1}) {
			m.obelisk(m(s * (half - 1)), d + m(1), skin.trim());
		}
		m.rowWhereWhole(m(-half + 2), m(half - 2), d, pitch, window(wide, 8, top - 11, Head.ROUND).lights(wide > 5 ? 3 : wide > 4 ? 2 : 0));
		if (!f.gallery()) {
			m.rowWhereWhole(m(-half + 2), m(half - 2), m(f.deep()), pitch, window(wide, 9, top - 11, Head.ROUND).lights(wide > 5 ? 3 : wide > 4 ? 2 : 0));
		}
		m.piers(m(-half + 2), m(half - 2), d, pitch, wide, 2, 1, top - 4, skin.wall(), skin.trim());
		m.cornice(f.outline(), top - 1, cornice);
		named(m, name, 0, d, top - 3);
		if (crown == Crown.DOME) {
			m.gablet(0, m(6), d, top, 5, 4, 1, skin.wall(), skin.trim(), null);
			m.dial(0, d, top + 5, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		} else {
			m.dial(0, d, top + 4, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
		}
	}

	private void towered(RoomModel m, String name, Front f) {
		final double d = m(-f.stand());
		final int top = f.hallTop();
		final boolean grand = f.scale() == StationScale.GRAND;
		final int[] clear = clear(f);
		final double middle = m((clear[0] + clear[1]) / 2.0);
		if (f.scale() == StationScale.COMPACT) {
			m.cut(0, d, portal(5, 1, top - 2, Head.ROUND));
			m.rowWhereWhole(m(clear[0]), m(clear[1]), d, m(f.hall() * 2 - 7), window(3, 2, 4, Head.ROUND));
		} else {
			final double pitch = StationFamily.odd(clear[0], clear[1], 7, 4);
			m.row(m(clear[0]), m(clear[1]), d, pitch, portal(4, 1, grand ? 6 : top - 4, Head.ROUND));
			if (grand) {
				m.band(f.outline(), 7, 7, skin.trim());
			}
			m.rowWhereWhole(m(clear[0]), m(clear[1]), d, pitch, window(4, 9, Math.max(3, top - 11), Head.ROUND));
			if (!f.gallery()) {
				m.rowWhereWhole(m(-f.hall() + 2), m(f.hall() - 2), m(f.deep()), m(7), window(4, 9, Math.max(3, top - 11), Head.ROUND));
			}
			m.piers(m(clear[0]), m(clear[1]), d, pitch, 4, 1, 1, top - 2, skin.wall(), skin.trim());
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
			final double face = m(-f.stand() - 2);
			opened(m, f, s, wide, Math.min(7, top - 2));
			m.cut(a, face, window(3, 2, 5, Head.ROUND));
			m.cut(a, face, window(3, 9, high - 17, Head.ROUND));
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
	void opened(RoomModel m, Front f, int s, int wide, int high) {
		final int from = -f.stand() - 2;
		// between the lined front wall of the hall and the tower's own back wall
		final int inner = 2 - f.stand();
		final int rows = wide - 6;
		if (rows >= 2) {
			m.cutAcross(m(s < 0 ? -f.hall() + wide - 1 : f.hall() - wide), m(inner + rows / 2), RoomModel.arch(rows, 1, high, head()));
		}
		m.cut(middle(f, s), m(from + wide - 1), RoomModel.arch(wide - 4, 1, high, head()));
	}

	/** Where an opening is centred on a tower. */
	double middle(Front f, int s) {
		final int wide = towerWide(f.scale());
		return m(s < 0 ? -f.hall() + wide / 2 : f.hall() - wide + wide / 2);
	}

	private void moderne(RoomModel m, String name, Front f) {
		final double d = m(-f.stand());
		final int top = f.hallTop();
		final int[] clear = clear(f);
		final double middle = m((clear[0] + clear[1]) / 2.0);
		final boolean compact = f.scale() == StationScale.COMPACT;
		if (f.scale() == StationScale.GRAND) {
			// doors along the whole foot of a great hall, and a fin between every two bays
			m.row(m(clear[0]), m(clear[1]), d, m(6), door(3, 1, 3));
			m.rowWhereWhole(m(clear[0]), m(clear[1]), d, m(6), window(4, 6, top - 8).lights(1));
			m.piers(m(clear[0]), m(clear[1]), d, m(6), 4, 1, 6, top - 1, skin.trim(), skin.trim());
			canopied(m, name, f, middle, d);
			return;
		}
		// the way in under one tall sheet of glass between two fins, windows to both sides of it
		final int bay = compact ? 5 : 11;
		final double pitch = m(6);
		m.cut(middle, d, new Cut(bay, 1, 4, 4, Head.FLAT, false, 0));
		if (top >= 11) {
			m.cut(middle, d, new Cut(bay, 7, top - 9, 0, Head.FLAT, false, bay > 5 ? 3 : 1));
		}
		m.rowWhereWhole(m(clear[0]), middle - m(bay / 2 + 2), d, pitch, window(3, 2, 3));
		m.rowWhereWhole(middle + m(bay / 2 + 3), m(clear[1]), d, pitch, window(3, 2, 3));
		if (top >= 11) {
			m.rowWhereWhole(m(clear[0]), middle - m(bay / 2 + 2), d, pitch, window(3, 8, top - 11));
			m.rowWhereWhole(middle + m(bay / 2 + 3), m(clear[1]), d, pitch, window(3, 8, top - 11));
		}
		for (final int s : new int[]{-1, 1}) {
			m.block(middle + m(s * (bay / 2 + 1.5)), d, 2, 1, top + 1, 2, skin.trim());
		}
		canopied(m, name, f, middle, d);
	}

	/** What both fronts have: windows over the tracks, the canopy with the name on it, and the tower. */
	private void canopied(RoomModel m, String name, Front f, double middle, double d) {
		final int half = f.hall();
		if (!f.gallery()) {
			m.rowWhereWhole(m(-half + 2), m(half - 2), m(f.deep()), m(6), window(4, 7, f.hallTop() - 9).lights(1));
		}
		m.porch(m(-half - 3), m(half + 3), d - m(4), d, 5, ATA + "uk_concrete_canopy", skin.trim());
		named(m, name, middle, d - m(4), 5);
		slabTowers(m, f);
	}

	/** The flat-topped towers of the later looks: a slit of glass and a dial. */
	private void slabTowers(RoomModel m, Front f) {
		for (int t = 0; t < f.towers().size(); t++) {
			final int s = f.sides()[t];
			final int wide = towerWide(f.scale());
			final int high = m.top(f.towers().get(t));
			final double a = middle(f, s);
			opened(m, f, s, wide, 4);
			m.cut(a, m(-f.stand() - 2), window(2, 7, high - 15));
			m.dial(a, m(-f.stand() - 2), high - 4, 2.2, skin.trim(), "minecraft:white_concrete", CLOCK);
			for (final int y : new int[]{high - 8, high}) {
				m.band(f.towers().get(t), y, y, skin.trim());
			}
		}
	}

	private void glazed(RoomModel m, String name, Front f) {
		final double d = m(-f.stand());
		final int half = f.hall();
		final int top = f.hallTop();
		// one sheet of glass from the pavement to the roof, its middle bays opening as doors
		final int each = (half - 5) / 6;
		final int[] clear = clear(f);
		for (int n = -each; n <= each; n++) {
			if (6 * n - 3 >= clear[0] && 6 * n + 3 <= clear[1] || f.sides().length == 0) {
				m.cut(m(6 * n), d, new Cut(5, 1, top - 2, Math.abs(n) <= each / 2 ? 3 : 0, Head.FLAT, false, 0));
			}
		}
		if (each == 0 && half >= 8) {
			// a small hall has one door, between two tall windows
			for (final int s : new int[]{-1, 1}) {
				m.cut(m(s * (half - 3)), d, new Cut(2, 1, top - 2, 0, Head.FLAT, false, 0));
			}
		}
		if (finish != null) {
			// fins of the hall's own panelling between the sheets
			m.piers(m(-6 * each - 2), m(6 * each + 3), d, m(6), 5, 1, 1, top - 1, finish.dado(), skin.trim());
		}
		slabTowers(m, f);
		if (crown == Crown.ARC) {
			// the curve shows on the front, glazed to its rim
			m.gableWindow(0, d, top + 1, 2 * half - 7, 5, Head.SEGMENT);
			m.porch(m(-half - 2), m(half + 2), d - m(5), d, 6, ATA + "uk_concrete_canopy", ATA + "shop_fascia_" + accent());
			m.colonnade(m(-half), m(half), d - m(4), m(6), 6, 1, ATA + "steel_column_round", ATA + "steel_column_round");
			named(m, name, 0, d - m(5), 6);
			return;
		}
		if (crown == Crown.BARREL) {
			final int rise = f.scale() == StationScale.GRAND ? 13 : 9;
			m.greatWindow(0, d, top + 1, 2 * half - 7, rise - 3, 3);
			m.porch(m(-half - 2), m(half + 2), d - m(5), d, 7, ATA + "uk_concrete_canopy", skin.trim());
			m.colonnade(m(-half), m(half), d - m(4), m(6), 7, 1, ATA + "steel_column_round", ATA + "steel_column_round");
			named(m, name, 0, d - m(5), 7);
			return;
		}
		m.porch(m(-half - 3), m(half + 3), d - m(5), m(f.deep() + 1), top + 1, ATA + "uk_concrete_canopy", skin.trim());
		m.colonnade(m(-half - 1), m(half + 1), d - m(4), m(6), top + 1, 1, ATA + "steel_column_round", ATA + "steel_column_round");
		if (f.scale() == StationScale.COMPACT) {
			named(m, name, 0, d - m(5), top + 1);
			return;
		}
		if (!m.standing(name, 0, d - m(4), top + 2, m(2 * half + 2), "minecraft:" + accent() + "_concrete")) {
			named(m, name, 0, d - m(5), top + 1);
		}
		// under the great roof a low one over the doors, with the name again where those who come in look
		m.porch(m(clear[0] - 2), m(clear[1] + 3), d - m(3), d, 5, ATA + "steel_panel_dark", ATA + "shop_fascia_" + accent());
		m.placard(name, 0, d - m(2), 6, ATA + "steel_panel_dark");
	}

	// Over the platforms

	/** What the platforms' canopies are made of: what the words ask for, else boards at the older stations, a slab in the 1930s, and hardwood or steel in our time. */
	String canopySheet(StationSpec spec) {
		final String asked = StylePalette.of(spec).blockId(Role.ROOF);
		if (spec.roofMaterial() != RoofMaterial.STYLE_DEFAULT) {
			return asked;
		}
		return switch (manner) {
			case GABLED -> ATA + "uk_timber_canopy";
			case TOWERED -> ATA + "uk_hardwood_canopy";
			case CLASSICAL -> asked;
			case MODERNE -> ATA + "uk_concrete_canopy";
			case GLAZED -> asked.equals(ATA + "canopy_flat") && (slab || crown == Crown.ARC) ? ATA + "uk_hardwood_canopy" : asked;
		};
	}

	/** A canopy over a platform, which runs along the front or, at a terminus, away from it. */
	void canopy(RoomModel m, StationSpec spec, double a0, double a1, double d0, double d1, boolean along) {
		final StylePalette palette = StylePalette.of(spec);
		final double from = along ? d0 : a0;
		final double wide = along ? d1 - d0 : a1 - a0;
		final double[] rows = wide > m(9) ? new double[]{from + m(3), from + wide - m(4)} : new double[]{from + wide / 2};
		final String sheet = canopySheet(spec);
		final boolean plain = sheet.equals(ATA + "canopy_flat");
		final String edge = switch (manner) {
			case GABLED, TOWERED, CLASSICAL -> ATA + "uk_canopy_valance";
			case MODERNE -> ATA + "uk_concrete_canopy_edge";
			case GLAZED -> sheet.equals(ATA + "uk_hardwood_canopy") ? ATA + "uk_hardwood_canopy_fascia" : palette.blockId(Role.ROOF_EDGE);
		};
		final String strip = plain && (manner == Manner.CLASSICAL || manner == Manner.GLAZED) ? ATA + "canopy_skylight" : null;
		m.canopy(a0, a1, d0, d1, along, 6, manner == Manner.MODERNE || manner == Manner.GLAZED ? 8 : 6, rows, palette.blockId(Role.COLUMN), ATA + "roof_truss", sheet, strip, edge, spec.canopy());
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
		final double rise = curve == RoomModel.Curve.STRAIGHT ? 2 : Math.min(HIGHEST - spring - 4, widest * StationGeometry.BLOCKS_PER_METRE * (curve == RoomModel.Curve.GABLED ? .3 : .38));
		final StylePalette palette = StylePalette.of(spec);
		final boolean arched = spec.shed().arched();
		final boolean older = arched && manner != Manner.GLAZED && manner != Manner.MODERNE;
		// glass from gutter to gutter where the words ask for it, else in bands; the sheds of the older looks are slated and boarded between them
		final double[] glazed = palette.roofMaterialGlass() || arched && !older ? new double[]{0, .94} : older ? new double[]{0, .46} : new double[]{0, .22, .5, .72};
		m.shed(a0, a1, d0, d1, !head, new RoomModel.Vault(feet, spring, rise, .1, glazed, curve), 9, older ? ATA + "steel_panel_dark" : ATA + "metro_steel_cladding",
				older ? skin.roof() : arched ? "minecraft:light_gray_concrete" : palette.blockId(Role.ROOF), older ? "minecraft:spruce_planks" : null, GLASS, true, true);
	}
}
