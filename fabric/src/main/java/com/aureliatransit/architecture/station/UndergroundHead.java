package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Form;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Storey;
import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Arrays;
import java.util.List;

/**
 * The great hall of an underground terminus. One room stands from the level of the trains to a roof over the street: from the
 * street its galleries lead down, flight under flight, to the arches with the gates, behind which every platform starts.
 *
 * <p>Measured, and used to set the rules: Grand Central's concourse is 84 by 37 m and 38 m high, on the level of its upper
 * tracks (Wikipedia, Structurae); at West Kowloon the platforms lie 25 m down, tickets, arrivals and departures on a level each
 * between them and the street, under one roof 25 m high (tlb.gov.hk, Dezeen). Everything else is an estimate.
 *
 * <p>In the blocks of {@link UndergroundSite}. From the tracks to the street, rows run {@code tracks} (the fence behind the buffer
 * stops), {@code gates} (the wall with the arches), {@code back} (the wall between the hall and the rooms along the front),
 * {@code face} (the front) and {@code edge} (the last row of the site).
 */
final class UndergroundHead {

	private static final String ATA = "aurelia_transit_architecture:";
	/** Rows between the buffer stops and the gates, of a gallery, of the rooms along the front and of the pavement before it. */
	private static final int CROSS = 14;
	private static final int GALLERY = 10;
	private static final int ROOMS = 15;
	private static final int PAVEMENT = 14;
	/** The longest hall: as Grand Central's. */
	private static final int LONGEST = 126;
	/** Cells across a flight: escalators, and by a single flight a stair. */
	private static final int WIDE = 8;
	private static final int BANK = 6;
	/** The platforms' ceiling, and the highest thing a site may build. */
	private static final int LOW = 8;
	private static final int HIGHEST = 93;

	private final UndergroundLook look;
	private final int ground;
	private final int rail0;
	private final int rail1;
	final int z0;
	final int z1;
	final int tracks;
	final int gates;
	final int back;
	final int face;
	final int edge;
	/** The floors of the galleries, the hall's own first and the street's last. */
	private final int[] levels;
	/** Half the width of the balcony before the flights, and where the hall's roof starts and what it rises. */
	private final int balcony;
	private final int spring;
	private final int rise;

	/** @param first the last row of the platforms towards the street */
	UndergroundHead(UndergroundLook look, int ground, int rail0, int rail1, int first) {
		this.look = look;
		this.ground = ground;
		this.rail0 = rail0;
		this.rail1 = rail1;
		final int n = Math.max(1, Math.min(Math.round(ground / 9f), ground / 8)); // no gallery so low that its flights come down to people's heads
		levels = new int[n + 1];
		for (int j = 0; j <= n; j++) {
			levels[j] = ground * j / n;
		}
		final int long_ = Math.max(62, Math.min(LONGEST, rail1 - rail0 + 1));
		final int deep = Math.max(34, Math.min(56, long_ * 9 / 20));
		z0 = (rail0 + rail1 + 1 - long_) / 2;
		z1 = z0 + long_ - 1;
		tracks = first - StationGeometry.OVERRUN - 2;
		gates = tracks - CROSS - 1;
		back = gates - deep - 1;
		face = back - ROOMS - 1;
		edge = face - PAVEMENT;
		balcony = long_ >= 90 ? 8 : 4;
		final int open = HIGHEST - ground;
		final int high = Math.max(12, deep * 9 / 20);
		final int crown = Math.max(6, deep * 7 / 20);
		spring = ground + (high + crown <= open ? high : open * high / (high + crown));
		rise = high + crown <= open ? crown : open * crown / (high + crown);
	}

	int top() {
		return spring + rise + 2;
	}

	private int middle() {
		return (z0 + z1 + 1) / 2;
	}

	/** The rooms, the first built of which own the walls between them: the hall, the rooms along its front, and what is beside and under them. */
	void rooms(UndergroundSite site, RoomModel m) {
		final Skin skin = look.head;
		final double a0 = UndergroundSite.m(back);
		final double a1 = UndergroundSite.m(gates + 1);
		final Form roof = look.glazed ? sweep() : RoomModel.barrel(a0, a1, rise);
		m.mass(site.box(m, back, gates + 1, z0 - 1, z1 + 2), look.glazed ? skin.roof(skin.glass(), skin.roofStairs(), skin.roofSlab()) : skin, spring, pitched(false, roof),
				storey(0, room("great hall", Use.HALL, null)));
		final Storey[] storeys = new Storey[levels.length];
		for (int j = 0; j < levels.length; j++) {
			storeys[j] = storey(levels[j], parts(site, m, j));
		}
		if (!look.glazed) {
			m.mass(pavilion(site, m), skin, attic(), flat(1), storey(ground, room("entrance hall", Use.PASSAGE, null)));
		}
		m.mass(site.box(m, face, back + 1, z0 - 1, z1 + 2), skin, front(), flat(1), storeys);
		// under the pavement: a service corridor, and off it the rooms that need no daylight
		m.mass(site.box(m, edge, face + 1, z0 - 1, z1 + 2), look.concourse, 6, flat(0), storey(0, service(site, m)));
		// beside the hall, where the tracks are wider than it: what passengers need who wait behind the gates
		for (final int s : new int[]{-1, 1}) {
			final int from = s < 0 ? z0 - 2 : z1 + 2;
			final int room = s < 0 ? from - rail0 : rail1 - from;
			for (int n = 0; n < Math.min(3, room / 16); n++) {
				final int near = from + s * (n * 16 + 2);
				final int far = near + s * 14;
				final Use use = WAITING[Math.floorMod((s < 0 ? 0 : 3) + n, WAITING.length)];
				m.mass(site.box(m, gates - 11, gates + 1, Math.min(near, far), Math.max(near, far) + 1), look.concourse, 6, flat(0),
						storey(0, room(NAMES.get(use) + " by the platforms " + (s < 0 ? "left" : "right") + " " + (n + 1), use, null)));
				beside.add((near + far) / 2);
			}
		}
		m.mass(site.box(m, gates, site.lastRow() + 2, rail0 - 1, rail1 + 2), look.hall, LOW, flat(0), storey(0, room("platforms", Use.PLAIN, null)));
	}

	/** What only this hall has: ribs of steel between the glass over it, or stars under its vault; and the desk in its middle under a clock. */
	private void crown(UndergroundSite site, RoomModel m, String name) {
		final boolean[] hall = site.box(m, back, gates + 1, z0 - 1, z1 + 2);
		if (look.glazed) {
			final int first = site.i(z0);
			m.reroof(hall, spring, (i, y, k, role) -> Math.floorMod(i - first, 7) == 6 || i < first || k == site.k(gates) || k == site.k(back) ? look.head.trim() : look.head.glass());
		} else {
			for (int z = z0 + 3; z < z1 - 2; z++) {
				for (int x = back + 4; x < gates - 3; x++) {
					if (Math.floorMod(x * 31 + z * 17 + x * z % 11 * 7, 61) == 0) {
						m.star(site.i(z), spring, site.k(x), "minecraft:end_rod", "facing=down");
					}
				}
			}
		}
		// the station's name over the gates, on a dark board
		final int c = middle();
		final int foot = LOW + 2;
		final int high = Math.min(6, ground - foot);
		for (int z = c - 15; z <= c + 15 && high >= 2; z++) {
			for (int y = foot; y <= foot + high; y++) {
				m.reface(site.i(z), y, site.k(gates), z == c - 15 || z == c + 15 || y == foot || y == foot + high ? look.cap : ATA + "steel_panel_dark");
			}
		}
		m.inscribe(name, site.i(c), foot + high / 2, site.k(gates - 1), Side.RIGHT);
		final int i = site.i(middle());
		final int k = site.k((back + GALLERY + wide() + gates) / 2);
		for (int di = -2; di <= 2; di++) {
			for (int dk = -2; dk <= 2; dk++) {
				if (Math.max(Math.abs(di), Math.abs(dk)) == 2 && !(dk == 2 && di == 0)) {
					m.stand(i + di, 1, k + dk, Role.WALL, look.head.trim(), Side.STREET, "");
				}
			}
		}
		for (int y = 1; y <= 4; y++) {
			m.stand(i, y, k, Role.WALL, y == 4 ? look.cap : look.head.trim(), Side.STREET, "");
		}
		for (final Side side : Side.values()) {
			m.stand(i + side.di, 4, k + side.dk, Role.FIXTURE, ATA + "station_analog_clock", side, "");
		}
	}

	private final List<Integer> beside = new ArrayList<>();
	private static final Use[] WAITING = {Use.WAITING, Use.CAFE, Use.TOILETS, Use.LOUNGE, Use.SHOP, Use.TOILETS};
	private static final java.util.Map<Use, String> NAMES = java.util.Map.of(Use.WAITING, "waiting room", Use.CAFE, "coffee bar", Use.TOILETS, "toilets", Use.LOUNGE, "lounge", Use.SHOP, "newsagent",
			Use.OFFICE, "offices", Use.TICKETS, "ticket office");

	/** The front's roof: over one tall storey in the street. */
	private int front() {
		return ground + 10;
	}

	/** A roof that is low at the hall's two ends and sweeps up to its middle, highest over the front. */
	private Form sweep() {
		final double half = (z1 - z0 + 3) / 2.0 / StationGeometry.BLOCKS_PER_METRE;
		final double c = UndergroundSite.m((z0 + z1 + 1) / 2.0);
		final double a0 = UndergroundSite.m(back);
		final double long_ = UndergroundSite.m(gates + 1) - a0;
		return (a, d, edge) -> {
			final double q = Math.min(1, Math.abs(d - c) / half);
			final double t = Math.min(1, (a - a0) / long_);
			return rise * (.5 + .5 * Math.cos(Math.PI * q)) * (1 - .45 * t);
		};
	}

	/** The rooms of one level along the front: the way in or a room in the middle, the others to both sides of it. */
	private RoomModel.Part[] parts(UndergroundSite site, RoomModel m, int level) {
		final List<RoomModel.Part> parts = new ArrayList<>();
		final int n = sides();
		final int c = middle();
		for (final int s : new int[]{-1, 1}) {
			final int from = s < 0 ? c - MIDDLE : c + MIDDLE;
			final int run = (s < 0 ? from - z0 + 1 : z1 - from + 1) / n;
			for (int r = 0; r < n; r++) {
				final int near = from + s * r * run;
				final int far = r == n - 1 ? s < 0 ? z0 - 2 : z1 + 2 : near + s * run;
				final Use use = USES[Math.floorMod(level * 5 + (s < 0 ? 0 : 2) + r, USES.length)];
				parts.add(room(use == Use.TICKETS ? "ticket office " + level + (s < 0 ? "l" : "r") + r : NAMES.get(use) + " " + level + (s < 0 ? "l" : "r") + r, use,
						site.box(m, face, back + 1, s < 0 ? far : near, s < 0 ? near : far)));
			}
		}
		parts.add(level == levels.length - 1 ? room("entrance hall", Use.PASSAGE, null) : level == 0 ? room("station office", Use.OFFICE, null) : room("lounge " + level, Use.LOUNGE, null));
		return parts.toArray(RoomModel.Part[]::new);
	}

	/** Half the width of the room in the middle of each level, and what the others are, level by level. */
	private static final int MIDDLE = 13;
	private static final Use[] USES = {Use.CAFE, Use.WAITING, Use.SHOP, Use.TOILETS, Use.OFFICE, Use.SHOP, Use.LOUNGE};

	/** Rooms to each side of the middle. */
	private int sides() {
		return Math.max(1, Math.min(2, (z1 - z0 + 1 - 2 * MIDDLE) / 2 / 18));
	}

	/** The middle of a room beside the middle one. */
	private int bay(int s, int r) {
		final int from = middle() + s * MIDDLE;
		final int run = (s < 0 ? from - z0 + 1 : z1 - from + 1) / sides();
		return from + s * (r * run + run / 2);
	}

	private RoomModel.Part[] service(UndergroundSite site, RoomModel m) {
		final List<RoomModel.Part> parts = new ArrayList<>();
		parts.add(room("service corridor", Use.PLAIN, site.box(m, face - 4, face + 1, z0 - 1, z1 + 2)));
		final int n = stores();
		final int run = (z1 - z0 + 1) / n;
		for (int r = 0; r < n; r++) {
			parts.add(room(STORES[r % STORES.length] + (r < STORES.length ? "" : " " + r), Use.PLAIN, r == n - 1 ? null : site.box(m, edge, face - 4, z0 - 1 + r * run, z0 - 1 + (r + 1) * run)));
		}
		return parts.toArray(RoomModel.Part[]::new);
	}

	private static final String[] STORES = {"ventilation plant", "baggage store", "switch room", "pump room", "workshop"};

	private int stores() {
		return Math.max(2, (z1 - z0 + 1) / 25);
	}

	/** Doors and arches, the galleries, the flights and lifts between them, the front and the light. */
	void fitOut(UndergroundSite site, RoomModel m, String name) {
		final int c = middle();
		galleries(site, m);
		for (int j = 1; j < levels.length; j++) {
			for (final int s : new int[]{-1, 1}) {
				flight(site, m, j, s);
			}
		}
		if (site.stepFree()) {
			for (final int s : z1 - z0 >= 80 ? new int[]{-1, 1} : new int[]{1}) {
				final int[] floors = levels.clone();
				m.shaftLift(UndergroundSite.m(back + GALLERY + 1), UndergroundSite.m(c + s * aside()), Side.LEFT, look.concourse.glass(), look.cap, look.cap, look.head.wall(), floors);
			}
		}
		doors(site, m);
		arches(site, m);
		for (int j = 0; j < levels.length - 1; j++) {
			for (int z = z0 + 5; z <= z1 - 5; z += 10) {
				m.post(site.i(z), site.k(back + GALLERY), 1, levels[j], look.column, look.cap);
			}
		}
		outside(site, m, name);
		crown(site, m, name);
		for (int x = gates + 5; x < tracks; x += 5) {
			m.lightLine(site.i(rail0) + 2, site.i(rail1) - 2, site.k(x), site.k(x), 4, 6, 4, look.light);
		}
	}

	/** Rows from the middle to a flight's foot, its head by the balcony. */
	private int foot(int level) {
		return balcony + levels[level] - levels[level - 1] + 3;
	}

	/** Cells from the middle to a lift: past the landing at the foot of the longest flight. */
	private int aside() {
		int far = 0;
		for (int j = 1; j < levels.length; j++) {
			far = Math.max(far, foot(j));
		}
		return far + 9;
	}

	/** Where one flight does, a stair goes beside the escalators; where several hang over each other it would be a wall. */
	private boolean stair() {
		return levels.length == 2;
	}

	private int wide() {
		return stair() ? WIDE : BANK;
	}

	private void galleries(UndergroundSite site, RoomModel m) {
		final int c = middle();
		final String floor = look.head.floor();
		final int from = back + 1;
		final int to = from + GALLERY;
		for (int j = 1; j < levels.length; j++) {
			m.gallery(site.box(m, from, to, z0, z1 + 1), levels[j], floor);
			m.gallery(site.box(m, to, to + wide(), c - balcony, c + balcony + 1), levels[j], floor);
			if (stair() && levels[1] <= 9) {
				m.gallery(site.box(m, to + 4, to + WIDE, c - balcony - 1, c + balcony + 2), levels[j], floor);
			}
			if (j < levels.length - 1) {
				// the landing at the foot of the flights from the level above
				final int foot = foot(j + 1);
				for (final int s : new int[]{-1, 1}) {
					m.gallery(site.box(m, to, to + wide(), s < 0 ? c - foot - 5 : c + foot, s < 0 ? c - foot + 1 : c + foot + 6), levels[j], floor);
				}
			}
		}
	}

	/** One of the two flights from a level's balcony down to the level below, running outwards along the galleries' edge. */
	private void flight(UndergroundSite site, RoomModel m, int level, int s) {
		final int low = levels[level - 1];
		final int high = levels[level];
		final int z = middle() + s * foot(level);
		final int x = back + 1 + GALLERY;
		final int n = stair() ? 2 : 3;
		final Side up = s < 0 ? Side.TRACKS : Side.STREET;
		m.escalators(site.i(z), site.k(s < 0 ? x : x + 2 * n - 1), up, low, high, n, look.soffit);
		if (stair()) {
			final int off = high - low > 9 ? 0 : 2;
			m.stairs(UndergroundSite.m(s < 0 ? x + 4 : x + WIDE - 1), UndergroundSite.m(z - s * off), up, low, high, WIDE - 4, look.stairs);
		}
	}

	private void doors(UndergroundSite site, RoomModel m) {
		final int c = middle();
		final double wall = UndergroundSite.m(back);
		for (int j = 0; j < levels.length; j++) {
			for (final int s : new int[]{-1, 1}) {
				for (int r = 0; r < sides(); r++) {
					final int z = bay(s, r);
					m.cutAcross(wall, UndergroundSite.m(z), door(3, levels[j] + 1, 3));
					for (final int w : new int[]{-1, 1}) {
						m.cutAcross(wall, UndergroundSite.m(z + w * 5), window(3, levels[j] + 2, 2).plain());
					}
				}
			}
			if (j == levels.length - 1) {
				for (int n = -1; n <= 1; n++) {
					m.cutAcross(wall, UndergroundSite.m(c + n * 8), look.glazed ? door(5, levels[j] + 1, 5) : arch(5, levels[j] + 1, 6, Head.ROUND));
				}
			} else {
				m.cutAcross(wall, UndergroundSite.m(c), door(3, levels[j] + 1, 3));
			}
		}
		m.cutAcross(UndergroundSite.m(face), UndergroundSite.m(c), door(2, 1, 3));
		final int n = stores();
		final int run = (z1 - z0 + 1) / n;
		for (int r = 0; r < n; r++) {
			m.cutAcross(UndergroundSite.m(face - 4), UndergroundSite.m(z0 + r * run + run / 2), door(2, 1, 3));
			for (int x = edge + 3; x < face - 7; x++) {
				for (int z = z0 + r * run + 3; z < z0 + (r + 1) * run - 3; z++) {
					for (int y = 1; y <= 2 && Math.floorMod(z, 6) < 4 && Math.floorMod(x, 4) == 0; y++) {
						m.stand(site.i(z), y, site.k(x), Role.FIXTURE, ATA + (y == 1 ? "steel_panel_dark" : "steel_panel_perforated"), Side.RIGHT, "");
					}
				}
			}
		}
		for (final int z : beside) {
			m.cutAcross(UndergroundSite.m(gates), UndergroundSite.m(z), door(3, 1, 3));
		}
	}

	/** The wall between the hall and the platforms: an arch in every bay, and the gates in the arches. */
	private void arches(UndergroundSite site, RoomModel m) {
		final int from = Math.max(z0, rail0) + 2;
		final int to = Math.min(z1, rail1) - 1;
		final int n = Math.max(1, (to - from - 7) / 13 + 1);
		final int step = n == 1 ? 0 : (to - from - 7) / (n - 1);
		final int first = (from + to - (n - 1) * step) / 2;
		for (int r = 0; r < n; r++) {
			final int z = first + r * step;
			m.cutAcross(UndergroundSite.m(gates), UndergroundSite.m(z), look.glazed ? door(7, 1, 5) : arch(7, 1, 6, Head.ROUND));
			if (site.gated()) {
				m.gatesAcross(site.i(z) - 4, site.i(z) + 4, site.k(gates), 0, 5, Side.RIGHT);
			}
		}
	}

	/** The front, the hall's windows over the street, the pavement before the doors. */
	private void outside(UndergroundSite site, RoomModel m, String name) {
		final int c = middle();
		final double faceAt = UndergroundSite.m(face);
		final double metre = 1 / StationGeometry.BLOCKS_PER_METRE;
		for (int n = -1; n <= 1; n++) {
			m.cutAcross(faceAt, UndergroundSite.m(c + n * 8), look.glazed ? portal(5, ground + 1, 6, Head.FLAT).plain() : portal(5, ground + 1, attic() - ground - 5, Head.ROUND).lights(2));
		}
		for (final int s : new int[]{-1, 1}) {
			final double a = UndergroundSite.m(s < 0 ? z0 : c + MIDDLE + 1);
			final double b = UndergroundSite.m(s < 0 ? c - MIDDLE : z1 + 1);
			m.rowWhereWholeAcross(faceAt, a, b, 7 * metre, look.glazed ? window(6, ground + 2, 6).plain() : window(3, ground + 2, 6, Head.ROUND));
		}
		windows(site, m, gates, ground + 2);
		windows(site, m, back, front() + 3);
		final int n = look.glazed ? (gates - back - 1) / 7 : Math.max(1, (gates - back - 1) / 16);
		final int step = (gates - back - 1) / n;
		for (int r = 0; r < n; r++) {
			final int x = back + 1 + (gates - back - 1 - n * step) / 2 + r * step + step / 2;
			for (final int z : new int[]{z0 - 1, z1 + 1}) {
				// but where a lift stands against the wall
				m.rowWhereWhole(UndergroundSite.m(x - 5), UndergroundSite.m(x + 6), UndergroundSite.m(z), UndergroundSite.m(11), look.glazed ? window(6, ground + 2, spring - ground - 3).plain() : window(9, ground + 4, spring - ground - 2, Head.ROUND).lights(2));
			}
		}
		// under the street the side walls carry on the ribs and the lines of the floors
		for (final int z : new int[]{z0 - 1, z1 + 1}) {
			for (int x = back + 1; x < gates; x++) {
				for (int y = 1; y <= ground; y++) {
					if (Math.floorMod(x - back, look.glazed ? 7 : step) == 0 || y == ground || Arrays.binarySearch(levels, y) > 0) {
						m.reface(site.i(z), y, site.k(x), look.head.trim());
					}
				}
			}
		}
		final boolean[] outline = site.box(m, face, back + 1, z0 - 1, z1 + 2);
		if (look.glazed) {
			m.band(outline, front() - 1, front(), look.head.trim());
			// a deep canopy over the doors
			m.porch(UndergroundSite.m(face - 9), faceAt, UndergroundSite.m(c - 22), UndergroundSite.m(c + 23), ground + 8, look.head.trim(), look.head.trim());
			for (int z = c - 20; z <= c + 20; z += 10) {
				for (int y = ground + 1; y < ground + 8; y++) {
					m.fix(site.i(z), y, site.k(face - 8), Role.WALL, y == ground + 1 || y == ground + 7 ? look.cap : look.column, Side.LEFT, "");
				}
			}
		} else {
			final String stairs = RoomModel.STAIRS.get(look.head.trim());
			m.cornice(site.box(m, back, gates + 1, z0 - 1, z1 + 2), spring, stairs);
			m.facing(Side.LEFT);
			m.piers(UndergroundSite.m(c - 12), UndergroundSite.m(c + 13), faceAt, 8 * metre, 5, 1, ground + 1, attic() - 4, look.head.trim(), look.head.trim());
			m.cornice(pavilion(site, m), attic(), stairs);
			m.cornice(outline, front(), stairs);
		}
		m.facing(Side.LEFT);
		m.lettering(name, faceAt, UndergroundSite.m(c), attic() - (look.glazed ? 1 : 2));
		m.pave(site.box(m, edge, face, site.firstColumn() - 3, site.lastColumn() + 3), ground, look.paving);
		for (final int s : new int[]{-1, 1}) {
			m.pylon(site.i(c + s * 25), ground, site.k(face - 8), Side.LEFT, name);
		}
	}

	/** The windows of one of the hall's long walls: a glass wall up to its roof, or a great arched window in every bay; ribs of the same rhythm below. */
	private void windows(UndergroundSite site, RoomModel m, int row, int sill) {
		final int c = middle();
		final int step = look.glazed ? 7 : 19;
		final int wide = look.glazed ? 6 : 9;
		for (int r = 0; r * step + wide / 2 + 2 < c - z0; r++) {
			for (final int s : r == 0 ? new int[]{1} : new int[]{-1, 1}) {
				final int z = c + s * r * step;
				final int foot = row == back && !look.glazed && Math.abs(z - c) < MIDDLE + 2 + wide / 2 ? attic() + 3 : sill;
				// under the lower end of the roof over the window
				final int head = look.glazed ? spring - 1 + (int) Math.min(rise(z - 3, row), rise(z + 3, row)) : spring - 2;
				if (z - wide / 2 > z0 && z + wide / 2 < z1 && head - foot >= 5) {
					m.cutAcross(UndergroundSite.m(row), UndergroundSite.m(z), look.glazed ? window(wide, foot, head - foot).plain() : window(wide, foot, head - foot, Head.ROUND).lights(2));
				}
				if (row == gates) {
					// ribs run down between the bays to the gates
					for (final int rib : look.glazed ? new int[]{z + 3} : new int[]{z + step / 2, z + step / 2 - 1}) {
						for (int y = LOW; y < sill && rib < z1; y++) {
							m.reface(site.i(rib), y, site.k(row), look.head.trim());
						}
					}
				}
			}
		}
		for (int j = 1; j < levels.length && row == gates; j++) {
			for (int z = z0; z <= z1; z++) {
				m.reface(site.i(z), levels[j], site.k(row), look.head.trim());
			}
		}
	}

	/** Blocks the roof rises over the walls at a column and a row. */
	private double rise(int z, int x) {
		return sweep().height(UndergroundSite.m(x + .5), UndergroundSite.m(z + .5), 0);
	}

	/** The top of the way in: of the front itself, or of a pavilion of stone that stands over it. */
	private int attic() {
		return look.glazed ? front() : Math.min(ground + 21, spring - 2);
	}

	private boolean[] pavilion(UndergroundSite site, RoomModel m) {
		return site.box(m, face, back + 1, middle() - MIDDLE - 1, middle() + MIDDLE + 1);
	}

	/** Heights and rows, for whoever wants to look at one. */
	@Override
	public String toString() {
		return "head z" + z0 + ".." + z1 + " tracks x" + tracks + " gates x" + gates + " back x" + back + " face x" + face + " edge x" + edge + " levels " + Arrays.toString(levels) + " spring y" + spring
				+ " rise " + rise;
	}
}
