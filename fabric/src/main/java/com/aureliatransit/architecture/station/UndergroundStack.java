package com.aureliatransit.architecture.station;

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
import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.List;

/**
 * A station whose two platforms lie one over the other: their tunnels run along one side of an open box as deep as the station, and
 * the escalators climb through the box in turns, from landing to landing, to a hall over it in the street. A line just under the
 * street, where there is one, crosses the top of the box like a bridge, with flights of its own up into the same hall.
 *
 * <p>Drawn from Westminster: a box of 80 by 26 by 39 m beside two tunnels, one over the other, with bare concrete walls propped
 * by steel (the box's figures are the engineers'). Here the box is as long as its flights ask for; the rest is an estimate.
 *
 * <p>In the blocks of {@link UndergroundSite}. Along the platforms lie, from the left: the landings ({@code x0}), the flights, the
 * landings on the right ({@code right}), the lift, and the other line's box from {@code cross} on. Across them, from the platforms'
 * wall: a gallery at the upper platform, two lanes of flights with a row of columns between, the lift's side.
 */
final class UndergroundStack {

	/** Cells of the box across the platforms, of the gallery along them, and of a landing. */
	private static final int WIDE = 30;
	private static final int GALLERY = 7;
	private static final int LANDING = 8;
	/** The most one flight climbs before it rests. */
	private static final int CLIMB = 24;
	/** Rows of the rooms along the hall's front and behind it. */
	private static final int FRONT = 13;
	private static final int BACK = 11;
	/** The highest thing a site may build. */
	private static final int HIGHEST = 93;
	private static final int BAY = 8;
	private static final String ATA = "aurelia_transit_architecture:";
	private static final String CONCRETE = ATA + "metro_pale_concrete";

	private final UndergroundLook look;
	private final int ground;
	private final int upper;
	/** The other line's box, across the platforms; null without one. */
	private final TrackLayout other;
	/** The box: its first and last clear column and row. */
	final int z0;
	final int z1;
	final int x0;
	final int x1;
	/** The first row of the landings on the right, and of the other line's box, its wall. */
	private final int right;
	final int cross;
	/** The hall's front in the street and its back, and its last row. */
	final int face;
	final int rear;
	final int last;
	/** The levels the flights over the upper platform's gallery rest at, the gallery first and the street last. */
	private final int[] levels;
	private final int spring;
	private final int rise;

	/** @param wall the wall between the platforms and the box */
	UndergroundStack(UndergroundLook look, int ground, int wall, TrackLayout other) {
		this.look = look;
		this.ground = ground;
		this.upper = StationGeometry.STACK_RISE;
		this.other = other;
		final int n = (ground - upper + CLIMB - 1) / CLIMB;
		levels = new int[n + 1];
		int most = 0;
		for (int j = 0; j <= n; j++) {
			levels[j] = upper + (ground - upper) * j / n;
			most = Math.max(most, j == 0 ? 0 : levels[j] - levels[j - 1]);
		}
		z0 = wall + 1;
		z1 = z0 + WIDE - 1;
		final int long_ = LANDING + most + 3 + LANDING + (other == null ? 12 : other.width() - 1);
		x0 = -long_ / 2;
		right = x0 + LANDING + most + 3;
		cross = right + LANDING;
		x1 = x0 + long_ - 1;
		face = z0 - FRONT;
		rear = z1 + BACK + 1;
		last = x1 + 6;
		final int spare = HIGHEST - ground;
		spring = ground + Math.min(10, spare / 2);
		rise = Math.min(8, HIGHEST - 1 - spring);
	}

	/** Whether a street is deep enough for the platforms, and another line under it, to lie one over the other. */
	static boolean fits(StationOptions options) {
		return options.streetDepth() >= least(options.subSurface());
	}

	/** The least depth of the street, over another line's box or not. */
	static int least(boolean subSurface) {
		return StationGeometry.STACK_RISE + (subSurface ? 22 : 14);
	}

	int top() {
		return spring + rise + 2;
	}

	/** The rails of the other line. */
	private int street() {
		return ground + 1 - SubSurface.DEPTH;
	}

	/** Where the other line's own rows begin across the platforms: its platforms' middle is the box's. */
	int crossFrom() {
		return (z0 + z1 + 1) / 2 - (other.platforms().get(0).vFrom() + other.platforms().get(0).vTo() + 1) / 2;
	}

	/** The first cell of a lane of flights: the first beside the gallery, the second past the columns. */
	private int lane(int n) {
		return z0 + GALLERY + 2 + n * 9;
	}

	/** Lanes and ways turn by turn: the first flight over the gallery climbs to the left, in the second lane. */
	private static boolean left(int flight) {
		return flight % 2 == 1;
	}

	private static double m(double blocks) {
		return UndergroundSite.m(blocks);
	}

	// ---- Rooms

	/** The hall and what stands round it, the other line's box, then the box itself; the first built owns the walls between them. */
	void rooms(UndergroundSite site, RoomModel m) {
		final Skin skin = look.head;
		final double half = m(z1 - z0 + 3) / 2;
		final double c = m((z0 + z1 + 1) / 2.0);
		final Form vault = (a, d, edge) -> rise * Math.sqrt(Math.max(0, 1 - (d - c) * (d - c) / half / half));
		m.mass(site.box(m, x0 - 1, last + 1, z0 - 1, z1 + 2), skin.roof(skin.glass(), skin.roofStairs(), skin.roofSlab()), spring, pitched(false, vault), storey(ground, room("ticket hall", Use.HALL, null)));
		m.mass(site.box(m, x0 - 1, last + 1, face, z0), skin, spring - 1, flat(1), storey(ground, room("ticket office", Use.TICKETS, site.box(m, x0 - 1, x0 + side(), face, z0)),
				room("newsagent", Use.SHOP, site.box(m, last - side(), last + 1, face, z0)), room("entrance hall", Use.PASSAGE, null)));
		m.mass(site.box(m, x0 - 1, last + 1, z1 + 1, rear + 1), skin, spring - 1, flat(1), storey(ground, room("coffee bar", Use.CAFE, site.box(m, x0 - 1, bay(1), z1 + 1, rear + 1)),
				room("waiting room", Use.WAITING, site.box(m, bay(1), bay(2), z1 + 1, rear + 1)), room("toilets", Use.TOILETS, site.box(m, bay(2), bay(3), z1 + 1, rear + 1)), room("staff room", Use.OFFICE, null)));
		if (other != null) {
			crossing(site, m);
		}
		// under the back rooms, off the foot of the box: what keeps it dry, cool and lit
		m.mass(site.box(m, x0 - 1, x1 + 2, z1 + 1, z1 + 10), look.concourse.ceiling(null), 6, flat(0), storey(0, room("pump room", Use.PLAIN, site.box(m, x0 - 1, bay(1), z1 + 1, z1 + 10)),
				room("ventilation plant", Use.PLAIN, site.box(m, bay(1), bay(2), z1 + 1, z1 + 10)), room("switch room", Use.PLAIN, null)));
		m.dig("escalator hall", Use.HALL, 0, look.concourse, site.box(m, x0, x1 + 1, z0, z1 + 1), (i, k) -> 0, (i, k) -> ground, (i, y, k, role) -> concrete(site, i, y, k, role));
	}

	/** Cells of the ticket office and of the shop beside the way in. */
	private int side() {
		return Math.min((last - x0) / 4, (last - x0) / 2 - 16);
	}

	/** Height of the doors between the street, the way in and the hall. */
	private int high() {
		return Math.min(6, spring - ground - 4);
	}

	/** Where the rooms behind the hall divide. */
	private int bay(int n) {
		return x0 + (last - x0) * n / 4;
	}

	/** Bare walls between ribs, and the steel that ties them round the box. */
	private String concrete(UndergroundSite site, int i, int y, int k, Role role) {
		if (role == Role.FLOOR) {
			return look.concourse.floor();
		}
		final boolean along = i == site.i(z0 - 1) || i == site.i(z1 + 1);
		final int n = along ? k - site.k(x0) : i - site.i(z0);
		return role == Role.WALL && Math.floorMod(n, BAY) == 0 ? look.ring : role == Role.WALL && y > upper + 8 && Math.floorMod(y - upper, 14) == 0 ? look.cap : CONCRETE;
	}

	/** The other line's box: its platforms and tracks under a roof one block thick, on a floor that is the escalator hall's ceiling. */
	private void crossing(UndergroundSite site, RoomModel m) {
		final int y = street();
		final boolean[] bed = new boolean[m.depth * m.width];
		for (final TrackLayout.Track t : other.tracks()) {
			for (int b = t.u() - 2; b <= t.u() + 2; b++) {
				for (int i = 0; i < m.depth && site.k(cross + b) < m.width; i++) {
					bed[i * m.width + site.k(cross + b)] = true;
				}
			}
		}
		for (final TrackLayout.PlatformBand p : other.platforms()) {
			for (int b = p.uMin(); b <= p.uMax(); b++) {
				for (int i = 0; i < m.depth; i++) {
					bed[i * m.width + site.k(cross + b)] = i < site.i(crossFrom() + p.vFrom()) || i > site.i(crossFrom() + p.vTo());
				}
			}
		}
		final int from = crossFrom();
		m.dig("sub-surface platforms", Use.PLAIN, y, look.hall, site.box(m, cross + 1, cross + other.width() - 1, from + other.vMin() + 1, from + other.vMax()), (i, k) -> bed[i * m.width + k] ? y - 1 : y,
				(i, k) -> ground - 1, (i, py, k, role) -> role == Role.TRACK_BED ? UndergroundLook.BED : role != Role.WALL ? look.lining : py == y + 3 ? look.band : py > y + 3 ? look.lining : look.wall);
	}

	// ---- Ways

	/** Doors, galleries, flights, lifts, the front and the light. */
	void fitOut(UndergroundSite site, RoomModel m, String name) {
		// the gallery along the upper platform and round the head of the first flight, and the landings the flights rest at
		m.gallery(site.box(m, x0, x1 + 1, z0, z0 + GALLERY), upper, look.concourse.floor());
		m.gallery(site.box(m, right, x1 + 1, z0, z1 + 1), upper, look.concourse.floor());
		for (int j = 1; j < levels.length - 1; j++) {
			final int next = right - levels[j + 1] + levels[j] - 3;
			final int from = right - levels[j] + levels[j - 1] - 3;
			m.gallery(left(j) ? site.box(m, x0, next, z0 + GALLERY + 1, lane(1)) : site.box(m, right, right + 5, z0 + GALLERY + 1, lane(1) + 8), levels[j], look.concourse.floor());
			m.gallery(site.box(m, x0, left(j) ? from : x0, lane(1), lane(1) + 8), levels[j], look.concourse.floor());
		}
		// the hall's floor is open over the flights
		final int top = levels.length - 1;
		for (int n = 0; n < 2; n++) {
			final boolean flight = n == (left(top) ? 1 : 0);
			m.trackway("ticket hall", site.i(lane(n) - (n == 0 ? 1 : 0)), site.i(lane(n) + 5 + n), site.k(x0 + LANDING + (flight && left(top) ? 3 : 0)), site.k(right - (flight && !left(top) ? 4 : 1)), ground, ground);
		}
		final int foot = right - upper - 3;
		m.escalators(site.i(lane(0) + 5), site.k(foot), Side.RIGHT, 0, upper, 2, look.soffit);
		m.stairs(m(foot), m(lane(0) + 1), Side.RIGHT, 0, upper, 3, look.stairs);
		for (int j = 1; j < levels.length; j++) {
			final int climb = levels[j] - levels[j - 1];
			if (left(j)) {
				m.escalators(site.i(lane(1)), site.k(right - 1), Side.LEFT, levels[j - 1], levels[j], 3, look.soffit);
			} else {
				m.escalators(site.i(lane(0) + 5), site.k(right - climb - 3), Side.RIGHT, levels[j - 1], levels[j], 3, look.soffit);
			}
		}
		if (site.stepFree()) {
			final int[] stops = other == null ? new int[]{0, upper, ground} : new int[]{0, upper, street(), ground};
			m.shaftLift(m(cross), m(z1 - 3), Side.RIGHT, look.concourse.glass(), look.cap, look.cap, CONCRETE, stops);
		}
		if (other != null) {
			interchange(site, m);
		}
		openings(site, m);
		hall(site, m);
		front(site, m, name);
		steel(site, m);
	}

	/** From each of the other line's platforms: a stair towards the street, an escalator the other way, and a lift. */
	private void interchange(UndergroundSite site, RoomModel m) {
		final int y = street();
		final int near = cross + 1;
		final int far = cross + other.width() - 2;
		m.stairs(m(near + 2), m(z0 + 9), Side.STREET, y, ground, 3, look.stairs);
		m.stairs(m(far), m(z0 + 9), Side.STREET, y, ground, 3, look.stairs);
		m.escalators(site.i(z0 + 11), site.k(near), Side.TRACKS, y, ground, 1, look.soffit);
		m.escalators(site.i(z0 + 11), site.k(far - 1), Side.TRACKS, y, ground, 1, look.soffit);
		if (site.stepFree()) {
			m.shaftLift(m(far + 1), m(z1 - 2), Side.LEFT, look.concourse.glass(), look.cap, look.cap, CONCRETE, y, ground);
		}
	}

	/** From the box to both platforms, and to the rooms at its foot. */
	private void openings(UndergroundSite site, RoomModel m) {
		for (final int level : new int[]{0, upper}) {
			for (int x = x0 + 5; x < x1 - 3; x += 10) {
				if (x - 3 >= site.firstRow() && x + 3 <= site.lastRow()) { // the box may be longer than its platforms
					m.cut(m(x), m(z0 - 1), door(5, level + 1, 4));
				}
			}
		}
		for (int n = 0; n < 3; n++) {
			m.cut(m(n == 2 ? bay(n) + 4 : (bay(n) + bay(n + 1)) / 2), m(z1 + 1), door(2, 1, 3)); // the last one clear of the lift
		}
	}

	/** The gates in the arches between the way in and the hall, and the doors of the rooms round them. */
	private void hall(UndergroundSite site, RoomModel m) {
		final int c = (x0 + last + 1) / 2;
		for (int n = -1; n <= 1; n++) {
			m.cut(m(c + n * 11), m(z0 - 1), door(7, ground + 1, Math.min(5, high())));
			if (site.gated()) {
				m.gates(m(c + n * 11 - 4), m(c + n * 11 + 4), m(z0 - 1), ground, 5);
			}
		}
		m.cutAcross(m(x0 + side() - 1), m(z0 - 5), door(3, ground + 1, 3));
		m.cutAcross(m(last - side()), m(z0 - 5), door(3, ground + 1, 3));
		for (int n = 0; n < 4; n++) {
			m.cut(m((bay(n) + bay(n + 1)) / 2), m(z1 + 1), door(3, ground + 1, 3));
		}
	}

	/** The front: an arcade to the way in, the rooms' windows beside it, the name over the doors and glass in the vault's ends. */
	private void front(UndergroundSite site, RoomModel m, String name) {
		final int c = (x0 + last + 1) / 2;
		final double at = m(face);
		for (int n = -1; n <= 1; n++) {
			m.cut(m(c + n * BAY), at, portal(5, ground + 1, high(), Head.FLAT).plain());
		}
		m.rowWhereWhole(m(x0 + 1), m(c - 12), at, m(BAY), window(5, ground + 2, high() - 1).plain());
		m.rowWhereWhole(m(c + 13), m(last - 1), at, m(BAY), window(5, ground + 2, high() - 1).plain());
		for (int n = 0; n < 4; n++) {
			m.rowWhereWhole(m(bay(n) + 1), m(bay(n + 1) - 1), m(rear), m(BAY), window(5, ground + 3, high() - 2).plain());
		}
		final boolean[] outline = site.box(m, x0 - 1, last + 1, face, z0);
		m.band(outline, spring - 1, spring - 1, look.head.trim());
		m.porch(m(c - 14), m(c + 15), m(face - 5), at, ground + high() + 2, look.head.trim(), look.head.trim());
		for (final int x : new int[]{c - 12, c - 4, c + 4, c + 12}) {
			for (int y = ground + 1; y < ground + high() + 2; y++) {
				m.fix(site.i(face - 4), y, site.k(x), Role.WALL, y == ground + 1 || y == ground + high() + 1 ? look.cap : look.column, Side.STREET, "");
			}
		}
		m.facing(Side.STREET);
		m.lettering(name, m(c), at, spring - 1);
		for (final int x : new int[]{x0 - 1, last}) {
			m.cutAcross(m(x), m((z0 + z1 + 1) / 2.0), window(21, ground + 3, spring - ground).plain());
		}
		final int first = site.k(x0);
		m.reroof(site.box(m, x0 - 1, last + 1, z0 - 1, z1 + 2), spring, (i, y, k, role) -> Math.floorMod(k - first, BAY) == BAY - 1 || k < first || k == site.k(last) ? look.head.trim() : look.head.glass());
		m.pave(site.box(m, x0 - 5, last + 5, face - 9, face), ground, look.paving);
		m.pylon(site.i(face - 6), ground, site.k(c + 17), Side.STREET, name);
	}

	/** What carries it: columns between the flights and along the gallery, and steel from wall to wall where no flight passes. */
	private void steel(UndergroundSite site, RoomModel m) {
		for (int x = x0 + LANDING - 2; x <= x1 - 2; x += 14) {
			m.posts(site.i(lane(0) + 6), site.k(x), 2, 0, x < cross - 2 || other == null ? ground : street() - 2, CONCRETE, look.cap);
		}
		for (int x = x0 + 10; x <= x1 - 2; x += 10) {
			m.posts(site.i(z0 + GALLERY), site.k(x), 1, 0, x < cross - 1 || other == null ? ground : street() - 2, look.column, look.cap);
		}
		for (int y = upper + 14; y < ground - 6; y += 14) {
			for (int x = x0 + LANDING + 4; x < x1 - 2; x += BAY) {
				m.strut(site.i(z0), site.i(z1), y, site.k(x), look.soffit);
			}
		}
	}

	/** Lights in the box's walls between the ribs, in the ceilings of the galleries and under the hall's roof. */
	void lights(UndergroundSite site, RoomModel m) {
		for (int y = 4; y < ground - 2; y += 7) {
			for (int x = x0 + BAY / 2; x <= x1; x += BAY) {
				m.reface(site.i(z0 - 1), y, site.k(x), look.light);
				m.reface(site.i(z1 + 1), y, site.k(x), look.light);
			}
			for (int z = z0 + BAY / 2; z <= z1; z += BAY) {
				m.reface(site.i(z), y, site.k(x0 - 1), look.light);
				m.reface(site.i(z), y, site.k(x1 + 1), look.light);
			}
		}
		if (other != null) {
			for (final TrackLayout.PlatformBand p : other.platforms()) {
				final int x = cross + (p.uMin() + p.uMax()) / 2;
				m.lightLine(site.i(crossFrom() + p.vFrom()) + 1, site.i(crossFrom() + p.vTo()) - 1, site.k(x), site.k(x), street() + 4, 6, 4, look.light);
			}
			m.unlit("sub-surface platforms");
		}
		m.unlit("escalator hall");
	}

	/** Marks the other line's platforms, and says where its trains must pass. */
	void platforms(UndergroundSite site, RoomModel m) {
		for (final TrackLayout.PlatformBand p : other == null ? List.<TrackLayout.PlatformBand>of() : other.platforms()) {
			m.platform(site.i(crossFrom() + p.vFrom()), site.i(crossFrom() + p.vTo()), site.k(cross + p.uMin()), site.k(cross + p.uMax()), street());
		}
	}

	void prove(UndergroundSite site, RoomModel m) {
		for (final TrackLayout.PlatformBand p : other == null ? List.<TrackLayout.PlatformBand>of() : other.platforms()) {
			m.proveReached(m(cross + (p.uMin() + p.uMax()) / 2), m((z0 + z1) / 2.0), street(), "sub-surface platform " + p.number());
		}
	}

	/** Keeps the other line's trains' way clear. */
	void clear(UndergroundSite site, RoomModel m) {
		for (final TrackLayout.Track t : other == null ? List.<TrackLayout.Track>of() : other.tracks()) {
			m.clearance(site.i(crossFrom() + other.vMin() + 1), site.i(crossFrom() + other.vMax()) - 1, site.k(cross + t.u() - 1), site.k(cross + t.u() + 1), street(), street() + StationGeometry.ENVELOPE_HEIGHT - 1);
		}
	}
}
