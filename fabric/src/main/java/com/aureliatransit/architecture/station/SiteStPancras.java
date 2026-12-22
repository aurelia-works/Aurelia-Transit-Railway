package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.both;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.ridge;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Curve;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Part;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Storey;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * London St Pancras (Barlow 1868, Scott 1873). Measured on OpenStreetMap: the hotel's front, depth and towers on plan, the shed's
 * outline and its 30.5 m height, and platforms 5 to 10. Published: the shed's 73 m span and 210 m length, the clock tower's 82 m.
 * Scaled off a square-on photograph with that tower as the ruler: the eaves, the tower's stages. Estimated: the platforms' height
 * over the street, the west tower's height and every room. Deliberate changes: the west wing, which bends away at 15 degrees, stands
 * square, its curve in three steps; and platforms 1 to 4, which begin where the old shed ends, are drawn forward under it.
 */
final class SiteStPancras extends StationSite {

	private static final String BRICK = "minecraft:bricks";
	private static final String STONE = "minecraft:smooth_sandstone";
	private static final String PLINTH = "minecraft:polished_andesite";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String SLATE_STAIRS = "minecraft:deepslate_tile_stairs";
	private static final String SLATE_SLAB = "minecraft:deepslate_tile_slab";
	private static final String IRON = "aurelia_transit_architecture:steel_column_square";
	private static final String STEPS = "minecraft:smooth_quartz_stairs";
	private static final Skin GOTHIC = new Skin(BRICK, STONE, PLINTH, "aurelia_transit_architecture:uk_yellow_stock_brick", "aurelia_transit_architecture:metro_granite_floor", PLINTH, STONE,
			"minecraft:deepslate_tiles", SLATE_STAIRS, SLATE_SLAB, "minecraft:glass");

	/** The street, the hotel's four floors over the platforms, its eaves. */
	private static final int G = -8;
	private static final int[] FLOORS = {G, 0, 9, 17, 25};
	private static final int EAVES = 33;
	private static final int LOFTY = 42;
	private static final int WEST_TOP = 60;
	private static final int CLOCK_TOP = 68;
	/** The clock tower's tip, 82 m over the street. */
	private static final int SPIRE = 115;
	private static final int RANGE = 9;

	private static final double FRONT = -36;
	private static final double REAR = -17;
	private static final double WING = -66;
	private static final double HEADS = 24;
	private static final double SHED = 196;
	private static final double END = 214;
	/** The shed's feet, and the outer walls of the ranges beside it. */
	private static final double WEST_FOOT = -3;
	private static final double EAST_FOOT = 70.2;
	private static final double WEST_WALL = -9.6;
	private static final double EAST_WALL = 75.6;
	/** The clock tower's and the west tower's middles. */
	private static final double CLOCK_A = 72.2;
	private static final double CLOCK_D = -31.75;
	private static final double WEST_A = -34.5;
	private static final double WEST_D = -27.5;
	private static final double BAY = 4;

	SiteStPancras() {
		super(-79, 82, -71, END + 2, G, SPIRE + 2, HEADS, new Deck(.4, 6.8, HEADS - 7, END, false, true), new Deck(13, 20, HEADS - 7, END, true, true),
				new Deck(26, 35.4, HEADS - 7, END, true, true), new Deck(41.4, 50.5, HEADS - 7, END, true, true), new Deck(57.2, 64.9, HEADS - 7, END, true, true));
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.GOTHIC_BRICK;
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
		return new double[]{29, -50, G};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", STONE, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] west = m.rect(-26.4, 12, FRONT, REAR);
		final boolean[] middle = m.rect(11.4, 47, FRONT, REAR);
		final boolean[] east = m.rect(46.4, 67, FRONT, REAR);
		final boolean[] tower = m.rect(-43, -26, -38, REAR);
		final boolean[] clock = m.rect(66.4, 78, -37.5, -26);
		final boolean[] corner = m.rect(66.4, 75.6, -26.6, REAR);
		final boolean[] curve = both(m.rect(-48, -42.4, -34.5, REAR), m.rect(-52.4, -47.4, -39.5, REAR), m.rect(-56, -51.8, -44.5, REAR));
		final boolean[] wing = m.rect(-75, -55.4, WING, REAR);

		final RoomModel.Roof steep = pitched(true, hip(1.25, 14));
		// one ridge from tower to tower over the three parts of the front
		final RoomModel.Roof slates = pitched(true, (a, d, edge) -> Math.min(14, (9.5 - Math.abs(d - (FRONT + REAR) / 2)) * 1.9));
		m.mass(clock, GOTHIC, CLOCK_TOP, new RoomModel.Roof(0, java.util.List.of(SiteStPancras::crown), true),
				floors("clock tower ", Use.PLAIN, new int[]{G, 0, 9, 17, 25, EAVES, LOFTY}, "porch", "vestibule", "store", "study", "archive", "clock keeper's room", "clock chamber"));
		m.mass(tower, GOTHIC, WEST_TOP, new RoomModel.Roof(0, java.util.List.of(SiteStPancras::pavilion), true),
				floors("grand stair ", Use.LOUNGE, new int[]{G, 0, 9, 17, 25, EAVES, LOFTY, 51}, "hall", "first landing", "second landing", "third landing", "fourth landing", "tower room", "smoking room", "water tank room"));
		m.mass(middle, GOTHIC, EAVES, slates, storey(G, room("booking hall", Use.HALL, null)), storey(9, room("ladies' coffee room", Use.CAFE, null)), storey(17, room("reading room", Use.LOUNGE, null)),
				storey(25, room("music room", Use.LOUNGE, null)));
		m.mass(west, GOTHIC, EAVES, slates, floors("", Use.LOUNGE, FLOORS, "hotel lobby", "restaurant", "west lounge", "west drawing room", "west sitting room"));
		m.mass(east, GOTHIC, EAVES, slates, floors("", Use.TICKETS, FLOORS, "travel centre", "ticket office", "east lounge", "east drawing room", "east sitting room"));
		m.mass(corner, GOTHIC, EAVES, pitched(true, ridge((REAR - 26.6) / 2, 4.8, 66, 75, 1.9)), floors("corner ", Use.OFFICE, FLOORS, "kiosk", "parcels office", "office", "study", "attic"));
		m.mass(curve, GOTHIC, EAVES, pitched(true, hip(1.25, 11)), floors("", Use.LOUNGE, FLOORS, "hotel bar", "dining room", "curved lounge", "curved drawing room", "curved sitting room"));
		m.mass(wing, GOTHIC, EAVES, steep, split(m, FLOORS, "wing shops", "wing dining room", "wing lounge", "wing study", "wing sitting room"));
		sides(m);

		m.retain(m.rect(WEST_FOOT - 1.4, EAST_FOOT + 1.4, REAR, END - 1), G, -2, "aurelia_transit_architecture:uk_blue_engineering_brick", STONE);
		m.retain(m.rect(WEST_FOOT - 1.4, WEST_FOOT - .7, REAR, END - 1), -1, 0, STONE, STONE);
		m.retain(m.rect(EAST_FOOT + .7, EAST_FOOT + 1.4, REAR, END - 1), -1, 0, STONE, STONE);
		m.paving(m.rect(-78, 81, -70, REAR), G, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(EAST_WALL, 81, REAR, SHED), G, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(WEST_FOOT - 1, EAST_FOOT + 1, REAR, HEADS), 0, "aurelia_transit_architecture:metro_granite_floor");
		for (final double a : new double[]{WEST_FOOT, EAST_FOOT}) {
			m.paving(m.rect(a - 1, a + 1, HEADS, SHED), 0, "aurelia_transit_architecture:metro_granite_floor");
		}
		platforms(m);

		hall(m, name, middle);
		range(m, -26.4, 12, west);
		range(m, 46.4, 67, east);
		clock(m, clock);
		pavilion(m, tower);
		corner(m, corner);
		wing(m, curve, wing);
		m.gates(WEST_FOOT - .6, EAST_FOOT + .6, 12, 0, 20);
		m.shed(WEST_FOOT, EAST_FOOT, REAR + 1.4, SHED, false, new RoomModel.Vault(new double[]{WEST_FOOT, EAST_FOOT}, 7, 39, 0, new double[]{0, .52}, Curve.POINTED), 9, IRON, "minecraft:deepslate_tiles",
				"minecraft:glass", true, true);
	}

	/** One room to a floor: the names in the floors' order. */
	private static Storey[] floors(String side, Use use, int[] levels, String... names) {
		final Storey[] out = new Storey[levels.length];
		for (int n = 0; n < levels.length; n++) {
			final String name = names[n];
			final Use upstairs = name.contains("landing") || name.contains("tank") ? Use.PASSAGE : name.contains("restaurant") || name.contains("dining") || name.contains("bar") ? Use.CAFE : Use.LOUNGE;
			out[n] = storey(levels[n], room(side + name, use == Use.LOUNGE || levels[n] > 0 && use == Use.TICKETS ? upstairs : use, null));
		}
		return out;
	}

	/** The wing's floors, a partition half way along each. */
	private static Storey[] split(RoomModel m, int[] levels, String... names) {
		final Storey[] out = new Storey[levels.length];
		for (int n = 0; n < levels.length; n++) {
			final Use use = levels[n] == G ? Use.SHOP : levels[n] == 0 ? Use.CAFE : Use.LOUNGE;
			final Part front = room("front " + names[n], use, m.rect(-76, -55, WING - 1, -42));
			out[n] = storey(levels[n], front, room("back " + names[n], use, null));
		}
		return out;
	}

	/**
	 * The clock tower's roof: a gable over each dial, a pinnacle at each corner, a steep slate roof up to an upright stage and the tall
	 * spire on it. The stages are scaled off a photograph between the dial and the tip.
	 */
	private static double crown(double a, double d, double edge) {
		final double x = Math.abs(a - CLOCK_A);
		final double z = Math.abs(d - CLOCK_D);
		final double off = Math.max(x, z);
		final double corner = Math.max(Math.abs(x - 4.9), Math.abs(z - 4.9));
		if (corner < 1.1) {
			return corner < .45 ? 16 : corner < .8 ? 10 : 5;
		}
		final double gable = 9 * Math.max(0, 1 - Math.min(x, z) / 4);
		// the spire is two blocks across, then four, and stands on a stage of six
		final double roof = off < .7 ? SPIRE - CLOCK_TOP : off < 1.35 ? 35 : off < 2 ? 24 : 19 * (1 - (off - 2) / 3.7);
		return Math.max(1, Math.max(gable, roof));
	}

	/** The west tower's: a steep hipped roof between four spired turrets. */
	private static double pavilion(double a, double d, double edge) {
		final double corner = Math.max(Math.abs(Math.abs(a - WEST_A) - 7.2), Math.abs(Math.abs(d - WEST_D) - 9.2));
		return corner < 1.4 ? corner < .5 ? 22 : corner < .9 ? 15 : 7 : Math.max(1, Math.min(18, edge * 1.6 - 3));
	}

	/** The booking hall: a great pointed arch from the street, two stairs and two lifts to the gallery behind the terrace's doors. */
	private static void hall(RoomModel m, String name, boolean[] outline) {
		final double mid = 29.2;
		m.cut(mid, FRONT, portal(9, G + 1, 13, Head.POINTED).lights(2));
		m.archivolt(mid, FRONT, 0, 5, 7, 1, 1, STONE);
		for (final int s : new int[]{-1, 1}) {
			m.cut(mid + s * 9, FRONT, portal(5, G + 1, 7, Head.POINTED).lights(1));
			m.cut(mid + s * 14.4, FRONT, portal(5, G + 1, 7, Head.POINTED).lights(1));
			m.cut(mid + s * 9, FRONT, window(4, 2, 5, Head.POINTED).lights(1));
			m.cut(mid + s * 14.4, FRONT, window(4, 2, 5, Head.POINTED).lights(1));
		}
		m.gallery(m.rect(11.4, 47, -23.4, REAR), 0, GOTHIC.floor());
		m.stairs(17, -28.7, Side.TRACKS, G, 0, 6, STEPS);
		m.stairs(37.4, -28.7, Side.TRACKS, G, 0, 6, STEPS);
		m.lift(26.4, -20.1, Side.RIGHT, "aurelia_transit_architecture:clear_float_glass", IRON, IRON, G, 0);
		m.lift(32.6, -20.8, Side.LEFT, "aurelia_transit_architecture:clear_float_glass", IRON, IRON, G, 0);
		m.cut(mid, REAR - .3, arch(7, 1, 7, Head.POINTED));
		for (final double a : new double[]{mid - 14, mid - 9.5, mid + 9.5, mid + 14}) {
			m.cut(a, REAR - .3, arch(5, 1, 6, Head.POINTED));
		}
		upper(m, 13, 45.4, 13, 45.4);
		stringing(m, outline);
		m.gablet(mid, 5, FRONT, EAVES, 4, 12, 2, BRICK, STONE, "minecraft:chiseled_sandstone");
		m.dormers(12, 24, FRONT + 1.6, BAY, BRICK, "minecraft:glass", SLATE_STAIRS, SLATE_SLAB);
		m.dormers(34.6, 46.4, FRONT + 1.6, BAY, BRICK, "minecraft:glass", SLATE_STAIRS, SLATE_SLAB);
		m.chimney(16, -26.5, 2, 7, BRICK, STONE);
		m.chimney(42.4, -26.5, 2, 7, BRICK, STONE);
		m.lettering(name, mid, FRONT, 7);
	}

	/** Paired lancets on the three floors over the first, front and back. */
	private static void upper(RoomModel m, double a0, double a1, double b0, double b1) {
		for (final double[] wall : new double[][]{{a0, a1, FRONT}, {b0, b1, REAR - .3}}) {
			m.row(wall[0], wall[1], wall[2], BAY, window(4, 11, 5, Head.POINTED).lights(1).plain());
			m.row(wall[0], wall[1], wall[2], BAY, window(4, 19, 4, Head.ROUND).lights(1).plain());
			m.row(wall[0], wall[1], wall[2], BAY, window(4, 27, 4, Head.POINTED).lights(1).plain());
		}
	}

	/** Stone courses at every floor and a bracketed cornice at the eaves. */
	private static void stringing(RoomModel m, boolean[] outline) {
		m.band(outline, 0, 0, STONE);
		m.band(outline, 8, 9, STONE);
		m.band(outline, 17, 17, STONE);
		m.band(outline, 25, 25, STONE);
		m.band(outline, EAVES - 1, EAVES, STONE);
		m.cornice(outline, 8, CORNICE);
		m.cornice(outline, EAVES - 1, CORNICE);
	}

	/** A stretch of the front between the hall and a tower. */
	private static void range(RoomModel m, double a0, double a1, boolean[] outline) {
		m.row(a0 + 1.4, a1 - 1.4, FRONT, BAY, portal(4, G + 1, 6, Head.POINTED).lights(1).plain());
		m.row(a0 + 1.4, a1 - 1.4, FRONT, BAY, window(4, 2, 5, Head.POINTED).lights(1).plain());
		// the west range's back wall is clear of the shed only from its foot on
		final double rear = Math.max(a0 + 1.4, WEST_FOOT + 1);
		m.row(rear, a1 - 1.4, REAR - .3, BAY * 2, door(4, 1, 5));
		upper(m, a0 + 1.4, a1 - 1.4, rear, a1 - 1.4);
		stringing(m, outline);
		m.gablet((a0 + a1) / 2, 2.7, FRONT, EAVES, 2, 8, 2, BRICK, STONE, null);
		m.dormers(a0 + 1, a1 - 1, FRONT + 1.6, BAY, BRICK, "minecraft:glass", SLATE_STAIRS, SLATE_SLAB);
		for (double a = a0 + 6; a < a1 - 3; a += 9) {
			m.chimney(a, -26.5, 2, 7, BRICK, STONE);
		}
		for (final double a : new double[]{a0 + .3, a1 - .3}) {
			for (final int y : FLOORS) {
				m.cutAcross(a, y == G ? -32.6 : -20, door(3, y + 1, 4));
			}
		}
	}

	private static void clock(RoomModel m, boolean[] outline) {
		final int[] climb = {G, 0, 9, 17, 25, EAVES, LOFTY};
		for (int n = 0; n + 1 < climb.length; n++) {
			m.stairs(n % 2 == 0 ? 69 : 74, -34.6, Side.TRACKS, climb[n], climb[n + 1], 3, STEPS);
		}
		final int[] sills = {2, 11, 19, 27, 35};
		m.cut(CLOCK_A, -37.5, portal(5, G + 1, 6, Head.POINTED).lights(1));
		m.cutAcross(78, CLOCK_D, window(4, G + 2, 5, Head.POINTED).lights(1));
		for (final double s : new double[]{-2, 2}) {
			for (final int y : sills) {
				m.cut(CLOCK_A + s, -37.5, window(3, y, 5, Head.POINTED));
				m.cutAcross(78, CLOCK_D + s, window(3, y, 5, Head.POINTED));
			}
			// the tall lights under the corbelled stage
			m.cut(CLOCK_A + s, -37.5, window(4, 45, 9, Head.POINTED).lights(1));
			m.cutAcross(78, CLOCK_D + s, window(4, 45, 9, Head.POINTED).lights(1));
			m.cut(CLOCK_A + s, -26.3, window(4, 45, 9, Head.POINTED).lights(1));
			m.cutAcross(66.7, CLOCK_D + s, window(4, 48, 6, Head.POINTED).lights(1));
		}
		for (final int y : new int[]{0, 9, 17, 25, 33, 43, 51, 55, 56}) {
			m.band(outline, y, y, STONE);
		}
		m.cornice(outline, 8, CORNICE);
		m.cornice(outline, 42, CORNICE);
		m.cornice(outline, 55, CORNICE);
		m.cornice(outline, 57, CORNICE);
		m.cornice(outline, CLOCK_TOP - 1, CORNICE);
		m.quoins(outline, G + 2, 54, STONE);
		for (final Side side : Side.values()) {
			m.facing(side);
			final double a = side == Side.LEFT ? 66.4 : side == Side.RIGHT ? 78 : CLOCK_A;
			final double d = side == Side.STREET ? -37.5 : side == Side.TRACKS ? -26 : CLOCK_D;
			m.dial(a, d, 63, 4.2, STONE, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		}
		m.facing(Side.STREET);
	}

	/** The west tower: the hotel's porch, its great stair floor by floor, tall lights over the eaves. */
	private static void pavilion(RoomModel m, boolean[] outline) {
		final int[] climb = {G, 0, 9, 17, 25, EAVES, LOFTY, 51};
		for (int n = 0; n + 1 < climb.length; n++) {
			m.stairs(n % 2 == 0 ? -40 : -35, -32, Side.TRACKS, climb[n], climb[n + 1], 4, STEPS);
		}
		m.cut(WEST_A, -38, portal(7, G + 1, 6, Head.POINTED).lights(2));
		m.archivolt(WEST_A, -38, -3, 3.6, 5.4, 1, 1, STONE);
		for (final double s : new double[]{-5, 5}) {
			m.cut(WEST_A + s, -38, window(3, G + 2, 5, Head.POINTED));
		}
		for (final int y : new int[]{2, 11, 19, 27, 35, 44, 53}) {
			m.row(-42, -27, -38, 4.6, window(4, y, 5, Head.POINTED).lights(1).plain());
			m.row(-42, -27, REAR - .3, 4.6, window(4, y, 5, Head.POINTED).lights(1).plain());
			if (y > EAVES) {
				m.rowAcross(-43, -37, REAR - 1, 4.6, window(4, y, 5, Head.POINTED).lights(1).plain());
			}
			if (y > EAVES + 14) {
				// over the front's ridge
				m.rowAcross(-26.3, -37, REAR - 1, 4.6, window(4, y, 5, Head.POINTED).lights(1).plain());
			}
		}
		stringing(m, outline);
		m.band(outline, 42, 42, STONE);
		m.band(outline, 51, 51, STONE);
		m.band(outline, WEST_TOP - 1, WEST_TOP, STONE);
		m.cornice(outline, 42, CORNICE);
		m.cornice(outline, WEST_TOP - 1, CORNICE);
		m.quoins(outline, G + 2, WEST_TOP - 2, STONE);
	}

	/** The bay behind the clock tower, its gable to Pancras Road. */
	private static void corner(RoomModel m, boolean[] outline) {
		for (final int y : FLOORS) {
			m.cutAcross(66.7, -21.6, door(3, y + 1, 4));
			m.cutAcross(66.7, -28.4, door(2, y + 1, 4));
			for (final double d : new double[]{-24, -20}) {
				m.cutAcross(75.6, d, window(3, y + 2, y > 9 ? 4 : 5, Head.POINTED));
			}
		}
		stringing(m, outline);
	}

	/** The curve in three steps and the wing that comes forward to the street. */
	private static void wing(RoomModel m, boolean[] curve, boolean[] wing) {
		for (final int y : FLOORS) {
			final RoomModel.Cut light = window(4, y + 2, y > 9 ? 4 : 5, Head.POINTED).lights(1).plain();
			m.cut(-45.4, -34.5, light);
			m.cut(-50.2, -39.5, light);
			m.cutAcross(-48, -37, light);
			m.cutAcross(-52.4, -42, light);
			m.row(-55, -43, REAR - .3, BAY, light);
			m.cutAcross(-42.7, -20, door(3, y + 1, 4));
			m.cutAcross(-55.7, -20, door(3, y + 1, 4));
			m.cut(-64.6, -42, door(3, y + 1, 4));
			m.row(-74, -56.4, WING, BAY, y == G ? portal(4, G + 1, 6, Head.POINTED).lights(1).plain() : light);
			m.row(-74, -56.4, REAR - .3, BAY, light);
			m.rowAcross(-75, WING + 1, -43, BAY, light);
			m.rowAcross(-75, -41, REAR - 1, BAY, light);
			m.rowAcross(-55.4, WING + 2, -46, BAY, y == G ? portal(4, G + 1, 6, Head.POINTED).lights(1).plain() : light);
		}
		stringing(m, curve);
		stringing(m, wing);
		m.quoins(wing, G + 2, EAVES - 2, STONE);
		m.gablet(-65.2, 4.4, WING, EAVES, 3, 12, 2, BRICK, STONE, "minecraft:chiseled_sandstone");
		for (final double d : new double[]{-54, -45, -33, -24}) {
			m.chimney(-65.2, d, 2, 7, BRICK, STONE);
		}
	}

	/** The ranges along the shed: shops on the street, offices over them on the platforms' level, a roof falling away from the shed. */
	private static void sides(RoomModel m) {
		final double[] ends = {REAR - .6, 34, 88, 142, SHED};
		final String[] shops = {"north shop", "third shop", "second shop", "first shop"};
		for (final int s : new int[]{-1, 1}) {
			final String side = s < 0 ? "west " : "east ";
			final double in = s < 0 ? WEST_FOOT - .8 : EAST_FOOT + .8;
			final double out = s < 0 ? WEST_WALL : EAST_WALL;
			final double a0 = Math.min(in, out);
			final double a1 = Math.max(in, out);
			final Part[] low = new Part[4];
			final Part[] high = new Part[4];
			for (int n = 0; n < 4; n++) {
				final boolean[] area = n == 0 ? null : m.rect(a0 - 1, a1 + 1, ends[4 - n], ends[4 - n + 1] + 1);
				low[n == 0 ? 3 : n - 1] = room(side + shops[n == 0 ? 3 : n - 1], Use.SHOP, area);
				high[n == 0 ? 3 : n - 1] = room(side + "office " + (n == 0 ? 1 : 5 - n), Use.OFFICE, area);
			}
			m.mass(m.rect(a0, a1, REAR - .6, SHED), GOTHIC, RANGE, pitched(true, (a, d, edge) -> 1 + Math.abs(a - out) * 1.1), storey(G, low), storey(0, high));
			final double mid = (a0 + a1) / 2;
			for (final int y : new int[]{G, 0}) {
				m.cut(mid, REAR - .6, door(3, y + 1, 4));
				for (int n = 1; n < 4; n++) {
					m.cut(mid, ends[n], door(3, y + 1, 4));
				}
			}
			m.rowAcross(in, -14, 6, 9, door(3, 1, 4));
			for (int n = 0; n < 4; n++) {
				final double d0 = ends[n] + (n == 0 ? 2 : 1);
				final double d1 = ends[n + 1] - 1;
				m.rowAcross(out, d0, d1, BAY * 1.5, s > 0 ? portal(5, G + 1, 6, Head.POINTED).lights(1) : window(4, G + 2, 5, Head.POINTED).lights(1));
				m.rowAcross(out, d0, d1, BAY * 1.5, window(5, 2, 5, Head.POINTED).lights(1));
				for (double d = d0 + 6; d < d1 - 2; d += 12) {
					m.chimney(out - s * 1.7, d, 2, 4, BRICK, STONE);
				}
			}
			final boolean[] outline = m.rect(a0, a1, REAR - .6, SHED);
			m.band(outline, 0, 0, STONE);
			m.band(outline, RANGE - 1, RANGE, STONE);
			m.cornice(outline, RANGE - 1, CORNICE);
		}
	}
}
