package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.ArrayList;
import java.util.List;

/**
 * An underground station designed from its words, whatever its depth, tracks and length. Its passengers' way comes first: from the
 * street down to a ticket hall, through the gates, down to the platforms, by escalator and by lift. The rooms on that way are dug
 * and lined, the rooms beside it hold what a station needs, and the earth between them stays earth.
 *
 * <p>Which rooms they are follows from the depth and the kind of station asked for ({@link Kind}). Measured, and used to set the
 * rules: Canary Wharf's box is 280 by 32 by 24 m, its ticket hall one tall room over the whole of it (Building magazine); at
 * Vijzelgracht a 47 m escalator falls through the open box to an island 26 m down (Wikipedia); Angel's escalators rise 27 m to
 * one hall in the street; Rosenthaler Platz lies about 7 m down with an 8 m island. Everything else is an estimate.
 *
 * <p>Laid out in blocks: {@code x} along the platforms from their middle, {@code z} across them with the railway's own columns,
 * heights from the rails. The street's floor is {@link #ground}.
 */
final class UndergroundSite extends StationSite {

	/** What lies between the street and the platforms. */
	enum Kind {
		/** Just under the street: a small hall over each end of the platforms, stairs to both pavements. */
		VESTIBULES,
		/** One tall ticket hall over the whole box, the platforms under its floor. */
		GREAT_HALL,
		/** Ticket halls under the street at the ends of the box, long escalators through its open middle. */
		NAVE,
		/** Two bored platform tunnels with a concourse between them, an inclined shaft, a station house in the street. */
		TUBE,
		/** A terminus: a great hall behind the buffer stops, from the level of the trains to a roof over the street. */
		HEAD,
		/** Two bored platform tunnels, one over the other, beside an open box the escalators climb through. */
		STACK
	}

	private static final String ATA = "aurelia_transit_architecture:";
	/** Blocks between the gates and the foot of the stairs to the street. */
	private static final int UNPAID = 10;
	/** Rows past the platforms: the equipment rooms and the running tunnels beside them. */
	private static final int THROAT = 12;
	/** Half the width of a pavilion over a flight to the street, and the rows it runs before and past the flight's head. */
	private static final int PAVILION = 9;
	private static final int BEFORE = 12;
	private static final int PAST = 7;
	/** Cells beside a flight from which a passenger walks there rather than squeezes. */
	private static final int LEDGE = 4;

	/** A platform's cells, ends included; {@code low} and {@code high} say on which sides trains stop. */
	private record Band(int z0, int z1, boolean low, boolean high, int x0, int x1, int level) {
		Band(int z0, int z1, boolean low, boolean high, int x0, int x1) {
			this(z0, z1, low, high, x0, x1, 0);
		}

		int wide() {
			return z1 - z0 + 1;
		}

		double middle() {
			return (z0 + z1 + 1) / 2.0;
		}

		boolean island() {
			return low && high;
		}
	}

	/**
	 * What a design is drawn from, in blocks.
	 *
	 * @param rail0  the first clear column of the box across the tracks, {@code rail1} the last
	 * @param hall0  the first clear column of the concourses, {@code hall1} the last
	 * @param level  the concourses' floor
	 * @param gate   the row of the gates, out from the middle
	 * @param end    the last clear row of the concourses
	 * @param ends   the ends that have a way in: -1, 1
	 */
	private record Plan(StationSpec spec, UndergroundLook look, Kind kind, int depth, List<Band> bands, List<Integer> tracks, int from, int to, int rail0, int rail1, int hall0, int hall1,
			int level, int gate, int end, int[] ends, int x0, int x1, int z0, int z1) {

		int ground() {
			return depth - 1;
		}

		int middle() {
			return (hall0 + hall1 + 1) / 2;
		}

		/** Rows from the gates to the head of the platforms' flights at an end. */
		int landing(int s) {
			return kind != Kind.GREAT_HALL && spec.stepFree() && s == ends[ends.length - 1] ? 15 : 5;
		}

		/** The first step of a platform's outermost flight at an end, out from the middle. */
		int foot(int s) {
			return gate - landing(s) - (level + 3);
		}
	}

	private final Plan p;
	private final UndergroundLook look;
	private final int ground;
	/** The great hall of a terminus, else null. */
	private final UndergroundHead head;
	/** The box beside two platforms one over the other, else null. */
	private final UndergroundStack stack;
	private String name = "";

	private UndergroundSite(Plan p, UndergroundHead head, UndergroundStack stack) {
		super(m(p.x0()), m(p.x1()), m(p.z0()), m(p.z1()), -1, head != null ? head.top() : stack != null ? stack.top() : p.ground() + 24, 0);
		this.p = p;
		this.head = head;
		this.stack = stack;
		this.look = p.look();
		this.ground = p.ground();
	}

	static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	/** Whether these words ask for a station of its own under the ground, as against a box under another station's hall. */
	static boolean fits(StationSpec spec) {
		final StationOptions o = spec.options();
		return o.underground() && !o.type().within() && !spec.isAirport() && spec.real() == RealStation.NONE && !o.raised() && o.lowerTracks() == 0 && o.drawn().isEmpty() && o.shapes().isEmpty()
				&& !spec.mezzanine() && (o.stacked() ? UndergroundStack.fits(o) : !o.subSurface());
	}

	static UndergroundSite of(StationSpec spec) {
		final Plan p = plan(spec);
		return new UndergroundSite(p, p.kind() == Kind.HEAD ? hall(p) : null, p.kind() == Kind.STACK ? stack(spec, p.look()) : null);
	}

	private static UndergroundHead hall(Plan p) {
		return new UndergroundHead(p.look(), p.ground(), p.rail0(), p.rail1(), p.from());
	}

	private static Plan plan(StationSpec spec) {
		final UndergroundLook look = UndergroundLook.of(spec);
		final int depth = spec.options().streetDepth();
		return spec.options().stacked() ? stacked(spec, look, depth) : spec.options().type().tube() ? tube(spec, look, depth) : box(spec, look, depth);
	}

	/** Cells of a bored station's platforms across. */
	private static int tubeWide(StationSpec spec) {
		return Math.max(6, spec.platformWidth());
	}

	private static UndergroundStack stack(StationSpec spec, UndergroundLook look) {
		return new UndergroundStack(look, spec.options().streetDepth() - 1, 3 + tubeWide(spec), spec.options().subSurface() ? StationGeometry.layout(SubSurface.box(spec)) : null);
	}

	private static Plan stacked(StationSpec spec, UndergroundLook look, int depth) {
		final int w = tubeWide(spec);
		final int to = StationGeometry.builtLength(spec.platformLength()) / 2;
		final int from = to - spec.platformLength();
		final UndergroundStack s = stack(spec, look);
		final TrackLayout other = spec.options().subSurface() ? StationGeometry.layout(SubSurface.box(spec)) : null;
		final int z0 = Math.min(s.face - 14, other == null ? 0 : s.crossFrom() + other.vMin() - 2);
		final int z1 = Math.max(s.rear + 6, other == null ? 0 : s.crossFrom() + other.vMax() + 3);
		return new Plan(spec, look, Kind.STACK, depth, List.of(new Band(3, 2 + w, true, false, from, to), new Band(3, 2 + w, true, false, from, to, StationGeometry.STACK_RISE)), List.of(1, 1), from, to,
				-1, 2 + w, s.z0, s.z1, 0, 0, 0, new int[]{1}, Math.min(from - THROAT - 1, s.x0 - 7), Math.max(to + THROAT + 1, s.last + 6) + 1, z0, z1);
	}

	/** Where another line's box lies under the street over this station, in the plan's columns: the row of its first platform, and the row its tracks count down from; null without one. */
	int[] crossing() {
		return stack == null || !p.spec().options().subSurface() ? null : new int[]{i(stack.crossFrom()), empty().width - 1 - k(stack.cross)};
	}

	@Override
	List<Line> lines() {
		if (stack == null) {
			return super.lines();
		}
		final TrackLayout all = layout();
		final List<Line> lines = new ArrayList<>();
		for (int n = 0; n < 2; n++) {
			final TrackLayout.PlatformBand b = all.platforms().get(n);
			lines.add(new Line(new TrackLayout(all.width(), all.platformLength(), 0, List.of(new TrackLayout.Track(1, all.tracks().get(n).u(), false, true)),
					List.of(new TrackLayout.PlatformBand(1, b.uMin(), b.uMax(), true, false, b.vFrom(), b.vTo()))), n, false, 0, b.level(), 0));
		}
		final SubSurface sub = SubSurface.of(p.spec());
		if (sub != null) {
			lines.add(new Line(sub.layout(), 2, true, sub.du(), sub.dy(), sub.dv()));
		}
		return lines;
	}

	private static Plan box(StationSpec spec, UndergroundLook look, int depth) {
		final TrackLayout rail = StationGeometry.railway(spec);
		final int half = StationGeometry.builtLength(spec.platformLength()) / 2;
		final List<Band> bands = new ArrayList<>();
		final List<Integer> tracks = new ArrayList<>();
		int low = Integer.MAX_VALUE;
		int high = 0;
		int from = 0;
		int to = 0;
		for (final TrackLayout.PlatformBand b : rail.platforms()) {
			bands.add(new Band(b.uMin(), b.uMax(), b.trackLeft(), b.trackRight(), half - b.vTo(), half - b.vFrom()));
			low = Math.min(low, b.uMin());
			high = Math.max(high, b.uMax());
			from = Math.min(from, half - b.vTo());
			to = Math.max(to, half - b.vFrom());
		}
		for (final TrackLayout.Track t : rail.tracks()) {
			tracks.add(t.u());
			// a cess beside an outer track
			low = Math.min(low, t.u() - 2);
			high = Math.max(high, t.u() + 2);
		}
		final int ground = depth - 1;
		if (spec.undergroundTerminus()) {
			final UndergroundHead hall = new UndergroundHead(look, ground, low, high, from);
			return new Plan(spec, look, Kind.HEAD, depth, bands, tracks, from, to, low, high, hall.z0, hall.z1, 0, hall.gates, hall.face, new int[]{1}, hall.edge + 3, to + THROAT + 2,
					Math.min(low, hall.z0) - 6, Math.max(high, hall.z1) + 7);
		}
		final int wide = high - low + 1;
		final int long_ = to - from + 1;
		final boolean shallow = depth < 18;
		final int reach = Math.min(to, -from);
		final int up = ground - 10;
		// the escalators fall through the open box where one platform leaves them room to, and the way down is long
		final boolean nave = !shallow && bands.size() == 1 && depth >= 30 && long_ < 250 && reach - 5 - 15 - (up + 3) >= 6;
		final Kind kind = shallow ? Kind.VESTIBULES : nave ? Kind.NAVE : Kind.GREAT_HALL;
		final int level = shallow ? 6 : nave ? up : Math.max(9, ground - 28);
		final int rise = ground - level;
		final int gate;
		final int end;
		int[] ends = {-1, 1};
		if (kind == Kind.GREAT_HALL) {
			final int tail = UNPAID + rise + 5;
			gate = Math.max(level + 17, reach - tail);
			end = gate + tail;
		} else {
			final int tail = kind == Kind.NAVE ? UNPAID + rise + 5 : UNPAID;
			final int least = (spec.stepFree() ? 15 : 5) + level + 3;
			if (kind == Kind.VESTIBULES && reach - tail < least + 4) {
				ends = new int[]{1};
			}
			gate = Math.max(reach - tail, least + (ends.length == 1 ? -reach / 2 : 4));
			end = gate + tail;
		}
		final int span = Math.max(wide, kind == Kind.VESTIBULES ? 16 : Math.max(30, Math.min(48, long_ / 6)));
		// a hall wider than its box leaves no ledge beside a flight that climbs along the box's own wall
		final int before = (span - wide) / 2;
		final int after = span - wide - before;
		final int hall0 = low - (before < LEDGE && bands.get(0).z0() == low ? 0 : before);
		final int hall1 = high + (after < LEDGE && bands.get(bands.size() - 1).z1() == high ? 0 : after);
		final int out = Math.max(end + 11, Math.max(to, -from) + THROAT + 1);
		final int beside = kind == Kind.VESTIBULES ? Math.max(14, RoomModel.run(rise) + 6) : 5;
		return new Plan(spec, look, kind, depth, bands, tracks, from, to, low, high, hall0, hall1, level, gate, end, ends, -out, out + 1, hall0 - beside, hall1 + 1 + beside);
	}

	private static Plan tube(StationSpec spec, UndergroundLook look, int depth) {
		final int w = tubeWide(spec);
		final int half = StationGeometry.builtLength(spec.platformLength()) / 2;
		final int to = half;
		final int from = half - spec.platformLength();
		final int c0 = 4 + w;
		final int c1 = c0 + 11;
		final List<Band> bands = List.of(new Band(3, 2 + w, true, false, from, to), new Band(c1 + 2, c1 + 1 + w, false, true, from, to));
		final List<Integer> tracks = List.of(1, c1 + 3 + w);
		final int rise = depth - 1;
		// the way in is as long as the shaft is deep; it lies along the middle of the platforms
		final int foot = (rise + 3 + 26) / 2 - 8;
		final int head = foot - rise - 3;
		final int x0 = Math.min(from - THROAT - 1, head - 33);
		final int x1 = Math.max(to + THROAT + 1, foot + 10) + 1;
		return new Plan(spec, look, Kind.TUBE, depth, bands, tracks, from, to, -1, c1 + 5 + w, c0, c1, 0, foot, head, new int[]{-1}, x0, x1, -8, c1 + 5 + w + 6);
	}

	@Override
	TrackLayout layout() {
		final RoomModel m = empty();
		final List<TrackLayout.Track> tracks = new ArrayList<>();
		for (final int z : p.tracks()) {
			tracks.add(new TrackLayout.Track(tracks.size() + 1, i(z), p.bands().stream().anyMatch(b -> b.high() && b.z1() + StationGeometry.EDGE_OFFSET == z),
					p.bands().stream().anyMatch(b -> b.low() && b.z0() - StationGeometry.EDGE_OFFSET == z), stack == null ? 0 : p.bands().get(tracks.size()).level()));
		}
		final List<TrackLayout.PlatformBand> bands = new ArrayList<>();
		for (final Band b : p.bands()) {
			bands.add(new TrackLayout.PlatformBand(bands.size() + 1, i(b.z0()), i(b.z1()), b.low(), b.high(), m.width - 1 - k(b.x1()), m.width - 1 - k(b.x0()), head != null, b.level()));
		}
		return new TrackLayout(m.depth, m.width, 0, tracks, bands, 0, 0);
	}

	// Cells

	int i(int z) {
		return z - p.z0() + 3;
	}

	int k(int x) {
		return x - p.x0() + 3;
	}

	/** The cells from one corner up to, but not including, the other. */
	boolean[] box(RoomModel m, double x0, double x1, double z0, double z1) {
		return m.rect(m(Math.min(x0, x1)), m(Math.max(x0, x1)), m(z0), m(z1));
	}

	/** The same box at one end of the station or mirrored to the other, rows counted out from the middle, both included. */
	private boolean[] end(RoomModel m, int s, int from, int to, double z0, double z1) {
		return s > 0 ? box(m, from, to + 1, z0, z1) : box(m, -to, 1 - from, z0, z1);
	}

	/** The last row of the platforms away from a terminus's hall, and the site's first column. */
	int lastRow() {
		return p.to();
	}

	int firstRow() {
		return p.from();
	}

	int firstColumn() {
		return p.z0();
	}

	int lastColumn() {
		return p.z1();
	}

	boolean stepFree() {
		return p.spec().stepFree();
	}

	boolean gated() {
		return !p.spec().options().openFareLine();
	}

	private static Side out(int s) {
		return s > 0 ? Side.RIGHT : Side.LEFT;
	}

	@Override
	double[] street() {
		if (head != null) {
			return new double[]{m(head.face - 6), m(p.z0() - 2), ground};
		}
		if (stack != null) {
			return new double[]{m((stack.x0 + stack.last + 1) / 2.0), m(stack.face - 8), ground};
		}
		return p.kind() == Kind.TUBE ? new double[]{m(p.end() - 27), m(p.z0() - 2), ground}
				: new double[]{m(p.ends()[0] * (p.kind() == Kind.VESTIBULES ? p.end() - 4 : p.end())), m(p.z0() - 2), ground};
	}

	@Override
	int rise() {
		return -ground;
	}

	@Override
	boolean wires() {
		return false;
	}

	@Override
	BuildingStyle look() {
		return p.spec().building();
	}

	@Override
	StationStyle style() {
		return p.spec().style();
	}

	@Override
	RoomModel.Kit kit() {
		return look.kit();
	}

	@Override
	RoomModel model(StationSpec spec) {
		final RoomModel m = empty();
		m.features(spec.features());
		build(m, spec.name());
		m.invert(UndergroundLook.BED);
		final TrackLayout layout = layout();
		for (final TrackLayout.Track track : layout.tracks()) {
			m.clearance(track.u() - 1, track.u() + 1, head == null ? 0 : k(head.tracks + 1), m.width - 1, track.level(), track.level() + StationGeometry.ENVELOPE_HEIGHT - 1);
		}
		if (stack != null) {
			stack.clear(this, m);
		}
		m.furnish(kit());
		final double[] street = street();
		m.guard(street[0], street[1], ground, ATA + "handrail");
		m.prove(street[0], street[1], ground);
		for (final Band b : p.bands()) {
			m.proveReached(m((b.x0() + b.x1()) / 2.0), m(b.middle()), b.level(), "platform at z" + b.z0() + " y" + b.level());
		}
		if (stack != null) {
			stack.prove(this, m);
		}
		return m;
	}

	@Override
	void build(RoomModel m, String name) {
		this.name = name;
		if (p.kind() == Kind.TUBE) {
			tube(m);
		} else if (stack != null) {
			stack.rooms(this, m);
			for (final Band b : p.bands()) {
				bore(m, b);
			}
			throats(m);
			platformsAt(m);
			stack.platforms(this, m);
			stack.fitOut(this, m, name);
			lights(m);
			stack.lights(this, m);
		} else if (head != null) {
			head.rooms(this, m);
			throats(m);
			platformsAt(m);
			fence(m);
			head.fitOut(this, m, name);
			columns(m);
			lights(m);
		} else {
			box(m);
		}
		names(m);
	}

	// ---- A box dug from the street

	private void box(RoomModel m) {
		final Kind kind = p.kind();
		for (final int s : p.ends()) {
			if (kind != Kind.VESTIBULES) {
				pavilion(m, s);
			}
		}
		if (kind == Kind.GREAT_HALL) {
			for (final int s : new int[]{-1, 1}) {
				pods(m, s, p.level() + 6);
			}
			m.mass(box(m, -p.end() - 1, p.end() + 2, p.hall0() - 1, p.hall1() + 2), look.concourse, ground - 1, flat(0), storey(p.level(), room("ticket hall", Use.HALL, null)));
		} else {
			for (final int s : p.ends()) {
				final int inner = kind == Kind.NAVE ? p.gate() - p.landing(s) - 1 : p.foot(s) + 2;
				if (kind == Kind.NAVE) {
					pods(m, s, ground - 1);
				}
				m.mass(end(m, s, inner, p.end() + 1, p.hall0() - 1, p.hall1() + 2), look.concourse, kind == Kind.VESTIBULES ? ground - 1 : ground - 1, flat(0),
						storey(p.level(), room(side(s) + " ticket hall", Use.HALL, null)));
			}
		}
		final int top = kind == Kind.VESTIBULES ? 6 : kind == Kind.NAVE ? ground - 1 : p.level();
		final Skin skin = kind == Kind.VESTIBULES ? look.hall.ceiling(null) : look.hall;
		m.mass(box(m, p.from() - 1, p.to() + 2, p.rail0() - 1, p.rail1() + 2), skin, top, flat(0), storey(0, room("platforms", Use.PLAIN, null)));
		if (kind == Kind.NAVE) {
			// ribs up the tall walls, tied at the height of the ticket halls
			for (final int z : new int[]{p.rail0() - 1, p.rail1() + 1}) {
				for (int x = p.from(); x <= p.to(); x++) {
					for (int y = 5; y < top; y++) {
						if (Math.floorMod(x, 8) == 0 || y == p.level()) {
							m.reface(i(z), y, k(x), look.ring);
						}
					}
				}
			}
		}
		throats(m);
		platformsAt(m);
		for (final int s : p.ends()) {
			way(m, s);
		}
		if (kind == Kind.GREAT_HALL) {
			wells(m);
		}
		fronts(m);
		lifts(m);
		for (final int s : p.ends()) {
			gates(m, s);
			if (kind != Kind.VESTIBULES) {
				plaza(m, s);
			}
		}
		if (kind != Kind.VESTIBULES) {
			// one pavement joins the ways in
			m.pave(box(m, -p.end() - PAST - 4, p.end() + PAST + 5, p.z0() - 3, p.z0()), ground, look.paving);
		}
		columns(m);
		lights(m);
	}

	/** A fence behind the buffer stops from platform to platform, on the concourse's edge. */
	private void fence(RoomModel m) {
		for (int z = p.rail0(); z <= p.rail1(); z++) {
			final int at = z;
			if (p.bands().stream().noneMatch(b -> at >= b.z0() && at <= b.z1())) {
				m.fix(i(z), 1, k(head.tracks), Role.RAILING, PlanPlatforms.OVERRUN_FENCE, Side.RIGHT, "");
			}
		}
	}

	private static String side(int s) {
		return s < 0 ? "west" : "east";
	}

	/** Past both ends of the platforms: a tunnel for every track, and between them a room for the station's plant, entered from the platform. */
	private void throats(RoomModel m) {
		if (stack != null) {
			for (final Band b : p.bands()) {
				throats(m, b);
			}
			return;
		}
		for (final int s : mouths()) {
			final int from = s > 0 ? p.to() + 2 : -p.from() + 2;
			int n = 0;
			for (final Band b : p.bands()) {
				if (b.wide() >= 6) {
					final boolean[] plant = end(m, s, from - 1, from + 8, b.z0() + (b.low() ? 1 : 0), b.z1() + 1 - (b.high() ? 1 : 0));
					m.mass(plant, look.hall.ceiling(null).wall(ATA + "metro_ribbed_concrete"), 5, flat(0), storey(0, room(side(s) + " plant room " + ++n, Use.PLAIN, null)));
				}
			}
			for (int t = 0; t < p.tracks().size(); t++) {
				// two tracks beside each other share a tunnel
				final int low = p.tracks().get(t);
				while (t + 1 < p.tracks().size() && p.tracks().get(t + 1) - p.tracks().get(t) < 7) {
					t++;
				}
				final int high = p.tracks().get(t);
				m.dig("tunnel " + side(s) + " " + low, Use.PLAIN, 0, look.hall, end(m, s, from, 200, low - 2, high + 3), (i, k) -> -1, (i, k) -> i == i(low - 2) || i == i(high + 2) ? 5 : 6,
						(i, y, k, role) -> role == Role.TRACK_BED ? UndergroundLook.BED : Math.floorMod(k, 6) == 0 ? look.ring : look.lining);
				m.unlit("tunnel " + side(s) + " " + low);
			}
		}
		// the way through the end walls, and no floor between the platforms
		int at = p.rail0();
		final int first = head == null ? p.from() : head.tracks + 1;
		for (final Band b : p.bands()) {
			if (p.kind() != Kind.TUBE) {
				m.trackway("platforms", i(at), i(b.z0()) - 1, k(first), k(p.to()), 0, 0);
			}
			at = b.z1() + 1;
		}
		m.trackway("platforms", i(Math.max(at, p.kind() == Kind.TUBE ? p.rail1() : at)), i(p.rail1()), k(first), k(p.to()), 0, 0);
		for (final int z : p.tracks()) {
			for (final int s : mouths()) {
				final int x = s < 0 ? p.from() - 1 : p.to() + 1;
				m.trackway("platforms", i(z) - 1, i(z) + 1, k(x), k(x), 0, 5);
				m.trackway("platforms", i(z) - 2, i(z) + 2, k(x), k(x), 0, 4);
			}
		}
	}

	/** Past both ends of one of two platforms over each other: its tunnel, and the plant room on its own level. */
	private void throats(RoomModel m, Band b) {
		final int y = b.level();
		for (final int s : mouths()) {
			final int from = s > 0 ? p.to() + 2 : -p.from() + 2;
			m.mass(end(m, s, from - 1, from + 8, b.z0() + 1, b.z1() + 1), look.hall.ceiling(null).wall(ATA + "metro_ribbed_concrete"), y + 5, flat(0),
					storey(y, room(side(s) + " plant room" + (y > 0 ? " over it" : ""), Use.PLAIN, null)));
			final int z = b.z0() - StationGeometry.EDGE_OFFSET;
			final String tunnel = "tunnel " + side(s) + " y" + y;
			m.dig(tunnel, Use.PLAIN, y, look.hall, end(m, s, from, 200, z - 2, z + 3), (i, k) -> y - 1, (i, k) -> y + (i == i(z - 2) || i == i(z + 2) ? 5 : 6),
					(i, h, k, role) -> role == Role.TRACK_BED ? UndergroundLook.BED : Math.floorMod(k, 6) == 0 ? look.ring : look.lining);
			m.unlit(tunnel);
			final int x = s < 0 ? p.from() - 1 : p.to() + 1;
			m.trackway(platforms(b), i(z) - 1, i(z) + 1, k(x), k(x), y, y + 5);
			m.trackway(platforms(b), i(z) - 2, i(z) + 2, k(x), k(x), y, y + 4);
		}
	}

	private static String platforms(Band b) {
		return b.level() == 0 ? "platforms" : "upper platforms";
	}

	/** The ends of the platforms the tracks run on from. */
	private int[] mouths() {
		return head == null ? new int[]{-1, 1} : new int[]{1};
	}

	private void platformsAt(RoomModel m) {
		for (final Band b : p.bands()) {
			m.platform(i(b.z0()), i(b.z1()), k(head == null ? b.x0() : head.tracks + 1), k(b.x1()), b.level());
			if (b.wide() < 6) {
				continue;
			}
			for (final int s : mouths()) {
				final int wall = s > 0 ? p.to() + 1 : p.from() - 1;
				m.cutAcross(m(wall), m((b.z0() + b.z1() + 1) / 2), door(2 + b.wide() % 2, b.level() + 1, 3));
				plant(m, s > 0 ? p.to() + 3 : p.from() - 10, b);
			}
		}
	}

	/** Rows of cabinets with an aisle between, in a room past a platform's end. */
	private void plant(RoomModel m, int x0, Band b) {
		for (int x = x0; x < x0 + 8; x++) {
			for (final int z : new int[]{b.z0() + (b.low() ? 2 : 1), b.z1() - (b.high() ? 2 : 1)}) {
				for (int y = 1; y <= 2 && Math.floorMod(x, 4) != 3; y++) {
					m.stand(i(z), b.level() + y, k(x), Role.FIXTURE, ATA + (y == 1 ? "steel_panel_dark" : "steel_panel_perforated"), Side.STREET, "");
				}
			}
		}
	}

	/** How a flight from a platform is made up: escalators, and beside them a stair where it is short and the platform wide. */
	private record Flight(int escalators, int stair) {
		int wide() {
			return 2 * escalators + stair;
		}
	}

	private Flight flight(Band b, int rise) {
		final int room = b.wide() - (b.island() ? 6 : 3);
		// a stair is three cells wide at least, two to walk on beside its rail; a narrow platform close under the street has nothing else
		if (rise <= 7) {
			return room >= 4 ? new Flight(1, 3) : new Flight(0, 4);
		}
		return new Flight(2, rise <= 9 && room >= 7 ? 3 : 0);
	}

	/** A flight up from a platform, its first step at row {@code foot} out from the middle, climbing outwards to a concourse. */
	private void climb(RoomModel m, Band b, int s, int foot, int to) {
		final Flight f = flight(b, to);
		final int z = b.island() ? b.z0() + (b.wide() - f.wide()) / 2 : b.low() ? b.z1() + 1 - f.wide() : b.z0();
		flight(m, s, foot, z, 0, to, f);
	}

	/** A flight across {@code z} and up: its stair on the side of the greater z. */
	private void flight(RoomModel m, int s, int foot, int z, int from, int to, Flight f) {
		final int k = k(s * foot);
		if (f.escalators() > 0) {
			m.escalators(s > 0 ? i(z + 2 * f.escalators() - 1) : i(z), k, out(s), from, to, f.escalators(), look.soffit);
		}
		if (f.stair() > 0) {
			final int first = z + 2 * f.escalators();
			m.stairs(m(s * (foot + 2)), m(s > 0 ? first + f.stair() - 1 : first), out(s), from, to, f.stair(), look.stairs);
		}
		// what hangs in the open rests on posts
		for (int n = 12; n < to - from; n += 12) {
			for (final int c : new int[]{z, z + 2 * f.escalators() - 1}) {
				m.prop(i(c), from + n - 2, k + s * (n + 1), look.column);
			}
		}
	}

	/** At one end of a box: the platforms' flights, the openings to them, and the way up to the street. */
	private void way(RoomModel m, int s) {
		final int foot = p.kind() == Kind.GREAT_HALL ? p.gate() - 5 - (p.level() + 3) : p.foot(s);
		if (p.kind() == Kind.NAVE) {
			// the ticket hall looks out over the platforms between its flights
			final int wall = s * (p.gate() - p.landing(s) - 1);
			final int low = Math.max(p.hall0(), p.rail0()) + (p.bands().get(0).z0() == p.rail0() ? 0 : 1); // a flight may climb along the wall
			final int high = Math.min(p.hall1(), p.rail1()) - (p.bands().get(p.bands().size() - 1).z1() == p.rail1() ? 0 : 1);
			m.cutAcross(m(wall), m(low + (high - low + 1) / 2), door(high - low + 1, p.level() + 1, ground - p.level() - 4));
		}
		for (final Band b : p.bands()) {
			climb(m, b, s, foot, p.level());
		}
		if (p.kind() == Kind.VESTIBULES) {
			pavements(m, s);
			for (final int side : new int[]{-1, 1}) {
				exit(m, s, side);
			}
			return;
		}
		final int up = p.end() - 4 - (ground - p.level() + 2);
		flight(m, s, up, p.middle() - 3, p.level(), ground, new Flight(3, 0));
	}

	/** More flights along the platforms under a great hall, where they are long. */
	private void wells(RoomModel m) {
		final int run = p.level() + 3;
		for (final int s : p.ends()) {
			for (int foot = p.gate() - 5 - run - 50; foot >= 12; foot -= 50) {
				for (final Band b : p.bands()) {
					climb(m, b, s, foot, p.level());
				}
			}
		}
	}

	private void lifts(RoomModel m) {
		if (!p.spec().stepFree()) {
			return;
		}
		final Skin c = look.concourse;
		final int s = p.ends()[p.ends().length - 1];
		for (final Band b : p.bands()) {
			// two cells of car and its shell, in the middle of an island and against a side platform's wall
			final int z = b.island() ? (b.z0() + b.z1()) / 2 : b.low() ? b.z1() - 2 : b.z0() + 1;
			final int x = p.kind() == Kind.GREAT_HALL ? 1 : p.gate() - p.landing(s) + 8;
			m.shaftLift(m(x), m(z), Side.RIGHT, c.glass(), look.cap, look.cap, ATA + "metro_pale_concrete", 0, p.level());
		}
		if (p.kind() == Kind.VESTIBULES) {
			m.shaftLift(m(p.end() - 3), m(p.hall0() + 4), Side.LEFT, c.glass(), look.cap, look.cap, ATA + "metro_pale_concrete", p.level(), ground);
		} else {
			// beside the escalators, its door the way they face
			m.lane(end(m, s, p.end() - 8 - (ground - p.level()) - 4, p.end() - 8, p.middle() + 6, p.middle() + 8), p.level());
			m.shaftLift(m(s * (p.end() - 7)), m(p.middle() + (s > 0 ? 7 : 6)), s > 0 ? Side.LEFT : Side.RIGHT, c.glass(), look.cap, look.cap, ATA + "metro_pale_concrete", p.level(), ground);
		}
	}

	private void gates(RoomModel m, int s) {
		if (p.spec().options().openFareLine()) {
			return;
		}
		m.gatesAcross(i(p.hall0()), i(p.hall1()), k(s * p.gate()), p.level(), Math.max(5, Math.min(13, (p.hall1() - p.hall0()) / 3)), out(-s));
	}

	/** Rooms along both sides of the way up to the street: tickets and a kiosk at one end, staff and a coffee bar at the other. */
	private void pods(RoomModel m, int s, int top) {
		final int from = p.end() - (ground - p.level()) - 11; // the first doors lie before the foot of the escalators, not beside them
		for (final int z : new int[]{-1, 1}) {
			final int edge = z < 0 ? p.middle() - 5 : p.middle() + 9;
			final int deep = z < 0 ? edge - p.hall0() : p.hall1() + 1 - edge;
			if (deep < 5) {
				continue;
			}
			final double z0 = z < 0 ? p.hall0() - 1 : edge - 1;
			final double z1 = z < 0 ? edge + 1 : p.hall1() + 2;
			final int n = Math.max(1, Math.min(3, (p.end() + 1 - from) / 12));
			final int long_ = (p.end() + 1 - from) / n;
			for (int r = 0; r < n; r++) {
				final int a = from + r * long_;
				final int b = r == n - 1 ? p.end() + 1 : a + long_;
				final boolean tickets = s < 0 && z < 0 && r == 0;
				final Use use = tickets ? Use.OFFICE : USES[Math.floorMod((s < 0 ? 0 : 3) + (z < 0 ? 0 : 1) * 2 + r, USES.length)];
				m.mass(end(m, s, a, b, z0, z1), look.concourse, top, flat(0), storey(p.level(), room(side(s) + " " + (tickets ? "ticket office" : NAMES.get(use)) + " " + (z < 0 ? "left" : "right") + (r > 0 ? " " + r : ""), use, null)));
				pods.add(new double[]{m(s * (a + 2.5)), m(z < 0 ? edge : edge - 1), b - a, tickets ? 1 : 0, z, s});
			}
		}
	}

	/** The rooms' fronts: a door for each, glass beside it, and ticket windows where tickets are sold. */
	private void fronts(RoomModel m) {
		for (final double[] pod : pods) {
			m.cut(pod[0], pod[1], door(2, p.level() + 1, 3));
			if (pod[3] > 0) {
				m.ticketWindows(pod[0] + m(pod[5] * 4), pod[1], 3, p.level(), pod[4] < 0 ? Side.STREET : Side.TRACKS);
			}
		}
	}

	/** Each room beside a way up: the middle of its front, how long that is, whether tickets are sold there, which side it is on. */
	private final List<double[]> pods = new ArrayList<>();

	private static final Use[] USES = {Use.CAFE, Use.SHOP, Use.OFFICE, Use.CAFE, Use.TOILETS, Use.SHOP};
	private static final java.util.Map<Use, String> NAMES = java.util.Map.of(Use.SHOP, "newsagent", Use.OFFICE, "staff room", Use.CAFE, "coffee bar", Use.TOILETS, "toilets");

	// ---- In the street

	/** The house over a flight to the street and the lift beside it. */
	private void pavilion(RoomModel m, int s) {
		final int head = p.end() - 3;
		final int c = p.middle();
		final boolean shell = look.entrance == UndergroundLook.Entrance.SHELL;
		final int from = k(s * (head - before() + 1));
		final double run = before() + PAST - 2;
		final double high = p.kind() == Kind.GREAT_HALL ? 11 : 8;
		// a glass shell on steel ribs, low over the foot of the escalators and highest at the street; or a glass box under a thin roof
		m.dig(side(s) + " entrance", Use.PLAIN, ground, look.street, end(m, s, head - before() + 1, head + PAST - 1, c - PAVILION + 1, c + PAVILION), (i, k) -> ground, (i, k) -> {
			if (!shell) {
				return ground + 7;
			}
			final double q = (i - i(c)) / (PAVILION + .4);
			final double t = .35 + .65 * Math.sin(Math.min(1, Math.abs(k - from) / run) * Math.PI / 2);
			return ground + 1 + (int) Math.round(Math.max(3, high * t * Math.sqrt(1 - q * q)));
		}, (i, y, k, role) -> {
			final boolean rib = Math.floorMod(k - from, 4) == 0;
			if (role == Role.FLOOR) {
				return look.street.floor();
			}
			if (role == Role.BUILDING_ROOF) {
				return !shell ? look.street.roof() : rib ? look.street.wall() : look.street.glass();
			}
			return y <= ground + 1 || !shell && (rib && Math.abs(i - i(c)) == PAVILION || y == ground + 6) ? look.street.wall() : look.street.glass();
		});
		m.unlit(side(s) + " entrance");
		if (!shell) {
			for (int z = c - PAVILION + 3; z <= c + PAVILION - 3; z += 4) {
				m.lightLine(i(z), i(z), Math.min(from, k(s * (head + PAST - 2))) + 2, Math.max(from, k(s * (head + PAST - 2))) - 2, ground + 4, 5, 2, look.light);
			}
			m.porch(m(s > 0 ? head + PAST : -head - PAST - 3), m(s > 0 ? head + PAST + 4 : 1 - head - PAST), m(c - PAVILION), m(c + PAVILION + 1), ground + 7, look.street.roof(), look.street.trim());
		}
	}

	/** Rows of a pavilion before the head of its flight: more where the escalators are a sight of their own. */
	private int before() {
		return p.kind() == Kind.GREAT_HALL ? 20 : BEFORE;
	}

	/** Its doors and glass, and the pavement round it. */
	private void plaza(RoomModel m, int s) {
		final int head = p.end() - 3;
		final int c = p.middle();
		final double face = m(s * (head + PAST));
		m.cutAcross(face, m(c), portal(9, ground + 1, 5, Head.FLAT).plain());
		m.pave(end(m, s, head - before() - 3, head + PAST + 4, p.z0() - 3, c + PAVILION + 5), ground, look.paving);
		m.pylon(i(c - PAVILION + 1), ground, k(s * (head + PAST + 2)), out(s), name);
	}

	/** A stair from a vestibule under the box's side to the pavement along the street, in a stairwell with a parapet. */
	private void exit(RoomModel m, int s, int side) {
		final int x = s * (p.end() - 6);
		final int wall = side < 0 ? p.hall0() - 1 : p.hall1() + 1;
		final int rise = ground - p.level();
		final int foot = wall + side * 3;
		final int head = foot + side * RoomModel.run(rise);
		final int iw = i(wall);
		final String what = side(s) + " stair " + (side < 0 ? "left" : "right");
		m.dig(what, Use.PLAIN, p.level(), look.concourse, side < 0 ? box(m, x - 2, x + 3, head + 1, wall) : box(m, x - 2, x + 3, wall + 1, head),
				(i, k) -> p.level() + Math.max(0, RoomModel.climbed(Math.abs(i - iw) - 3, rise)), (i, k) -> Math.abs(i - iw) <= 2 ? ground - 1 : ground, (i, y, k, role) -> look.concourse.wall());
		m.cut(m(x), m(wall), door(5, p.level() + 1, 3));
		m.stairs(m(side < 0 ? x + 2 : x - 2), m(foot), side < 0 ? Side.STREET : Side.TRACKS, p.level(), ground, 5, look.stairs);
		parapet(m, s, side);
	}

	/** The pavements along the street over a shallow box, with a parapet round each stairwell and a sign beside it. */
	private void pavements(RoomModel m, int s) {
		final int x = s * (p.end() - 6);
		for (final int side : new int[]{-1, 1}) {
			final int wall = side < 0 ? p.hall0() - 1 : p.hall1() + 1;
			final double z0 = side < 0 ? p.z0() - 3 : wall - 1;
			final double z1 = side < 0 ? wall + 2 : p.z1() + 3;
			m.pave(box(m, x - 9, x + 10, z0, z1), ground, look.paving);
		}
		if (p.spec().stepFree() && s == p.ends()[p.ends().length - 1]) {
			// the street lift's own pavement, out from the kerb
			m.pave(box(m, p.end() - 12, p.end() + 4, p.hall0(), p.hall0() + 9), ground, look.paving);
		}
	}

	/** A parapet round a stairwell in the street, open where the stair comes up, and the station's sign beside that. */
	private void parapet(RoomModel m, int s, int side) {
		final int x = s * (p.end() - 6);
		final int wall = side < 0 ? p.hall0() - 1 : p.hall1() + 1;
		final int to = wall + side * (3 + RoomModel.run(ground - p.level()));
		int from = wall + side * 3;
		while (side * from < side * to && m.piece(i(from + side), ground, k(x)) != null) {
			from += side; // a deep stair's foot lies under the pavement
		}
		for (int z = from; side * z <= side * to; z += side) {
			for (int at = x - 3; at <= x + 3; at++) {
				if (z == from || Math.abs(at - x) == 3) {
					m.fix(i(z), ground + 1, k(at), Role.WALL, look.parapet, Side.STREET, "");
				}
			}
		}
		for (final int at : new int[]{x - 3, x + 3}) {
			m.fix(i(to), ground + 2, k(at), Role.WALL, look.parapet, Side.STREET, "");
			m.fix(i(to), ground + 3, k(at), Role.FIXTURE, ATA + "platform_lamp", Side.STREET, "");
		}
		m.pylon(i(to + side), ground, k(x + 4), side < 0 ? Side.STREET : Side.TRACKS, name);
		shelter(m, x, Math.min(from, to), Math.max(from, to), side);
	}

	private static final int SHELTER = 6;

	/** A roof on posts over a stairwell in the street, glazed round its foot, with the station's name over the way down: what one looks for from across the road. */
	private void shelter(RoomModel m, int x, int z0, int z1, int side) {
		final boolean steel = look.glazed;
		final String post = steel ? ATA + "steel_column_square" : look.head.trim();
		final String roof = steel ? ATA + "steel_panel_dark" : look.head.roof();
		final int mouth = side < 0 ? z0 : z1;
		for (int z = z0; z <= z1; z++) {
			for (int at = x - 3; at <= x + 3; at++) {
				final boolean flank = Math.abs(at - x) == 3;
				final boolean corner = flank && (z == z0 || z == z1 || Math.floorMod(z - z0, 6) == 0);
				for (int y = ground + 2; y < ground + SHELTER && (corner || (flank || z != mouth && (z == z0 || z == z1)) && y < ground + 4); y++) {
					m.fix(i(z), y, k(at), corner ? Role.WALL : Role.WINDOW, corner ? post : ATA + "clear_float_glass", Side.STREET, "");
				}
			}
		}
		for (int z = z0 - 1; z <= z1 + 1; z++) {
			for (int at = x - 4; at <= x + 4; at++) {
				final boolean rim = z == z0 - 1 || z == z1 + 1 || Math.abs(at - x) == 4;
				m.fix(i(z), ground + SHELTER, k(at), Role.BUILDING_ROOF, rim ? steel ? look.band : post : roof, Side.STREET, "");
				if (!steel && !rim) {
					m.fix(i(z), ground + SHELTER + 1, k(at), Role.BUILDING_ROOF, look.head.roofSlab(), Side.STREET, "type=bottom");
				}
			}
		}
	}

	// ---- Bored tunnels

	private void tube(RoomModel m) {
		final int c0 = p.hall0();
		final int c1 = p.hall1();
		final int foot = p.gate();
		final int head = p.end();
		house(m);
		for (final Band b : p.bands()) {
			bore(m, b);
		}
		// the concourse between them, from past the lift to past the foot of the escalators
		final int from = head - 12;
		final int to = foot + 8;
		m.dig("lower concourse", Use.HALL, 0, look.concourse, box(m, from, to + 1, c0, c1 + 1), (i, k) -> 0, (i, k) -> 6, this::lined);
		// the shaft over it
		m.dig("escalator shaft", Use.PLAIN, 0, look.hall, box(m, head, foot - 4, c0, c0 + 6), (i, k) -> Math.max(6, step(foot, k) - 1),
				(i, k) -> step(foot, k) + (i == i(c0) || i == i(c0 + 5) ? 5 : 6), this::lined);
		throats(m);
		platformsAt(m);
		m.escalators(i(c0), k(foot), Side.LEFT, 0, ground, 3, look.soffit);
		for (final Band b : p.bands()) {
			final double wall = m(b.low() ? b.z1() + 1 : b.z0() - 1);
			// past the foot of the escalators, and under them where they are high enough
			for (int x = foot + 5; x > Math.max(from, p.from()) + 3; x -= x > foot ? b.low() ? 17 : 10 : 10) {
				if (x + 3 <= p.to()) { // the shaft may reach past a short platform
					m.cut(m(x), wall, arch(4, 1, 4, Head.ROUND));
				}
			}
		}
		if (p.spec().stepFree()) {
			m.shaftLift(m(head - 7), m(c0 + 9), Side.LEFT, look.concourse.glass(), look.cap, look.cap, ATA + "metro_pale_concrete", 0, ground);
		}
		doors(m);
		lights(m);
		for (int k = k(foot - 6); k > k(head) + 4; k -= 3) {
			final int y = step(foot, k);
			for (final int z : new int[]{c0, c0 + 5}) {
				m.reface(i(z) + (z == c0 ? -1 : 1), y + 4, k, look.light);
			}
		}
		m.unlit("escalator shaft");
	}

	/** The height of the escalators' step over a column, climbing from their foot. */
	private int step(int foot, int k) {
		return Math.max(0, Math.min(ground, k(foot) - k - 1));
	}

	private String lined(int i, int y, int k, Role role) {
		return role == Role.FLOOR ? look.concourse.floor() : Math.floorMod(k, 6) == 0 ? look.ring : role == Role.WALL && y <= 4 ? look.wall : look.lining;
	}

	/** A round tunnel over a platform and its track. */
	private void bore(RoomModel m, Band b) {
		final int z0 = b.low() ? p.rail0() : b.z0();
		final int z1 = b.low() ? b.z1() : p.rail1();
		final double c = (z0 + z1) / 2.0;
		final double r = (z1 - z0 + 1) / 2.0 + .3;
		final int track0 = i(b.low() ? z0 : b.z1() + 1);
		final int track1 = i(b.low() ? b.z0() - 1 : z1);
		final int floor = b.level();
		m.dig(platforms(b), Use.PLAIN, floor, look.hall, box(m, p.from(), p.to() + 1, z0, z1 + 1), (i, k) -> i < track0 || i > track1 ? floor : floor - 1, (i, k) -> {
			final double q = (i - i(0) - c) / r;
			return floor + 5 + (int) Math.round(3.4 * Math.sqrt(1 - q * q));
		}, (i, y, k, role) -> role == Role.TRACK_BED ? UndergroundLook.BED : role == Role.WALL && y == floor + 3 ? look.band : Math.floorMod(k, 6) == 0 && y > floor + 4 ? look.ring : role == Role.WALL && y <= floor + 4 ? look.wall : look.lining);
	}

	/** Blocks of a bay of the station house's front. */
	private static final int BAY = 8;
	private static final int BAYS = 5;

	/** The station house over the head of the shaft: a ticket hall from the front to the escalators, rooms before and behind it. */
	private void house(RoomModel m) {
		final int c0 = p.hall0();
		final int c1 = p.hall1();
		final int x0 = p.end() - 32;
		final int x1 = x0 + BAYS * BAY + 1;
		final int z0 = p.z0() + 3;
		final int z1 = p.z1() - 2;
		final int gate = x0 + 2 * BAY + 1;
		m.mass(box(m, x0, x1, z0, z1), look.street, ground + 12, flat(1), storey(ground, room("travel office", Use.TICKETS, box(m, x0, gate, c1 + 3, z1)),
				room("staff room", Use.OFFICE, box(m, x0, gate + BAY, c1 + 3, z1)), room("toilets", Use.TOILETS, box(m, x0, x1, c1 + 3, z1)),
				room("newsagent", Use.SHOP, box(m, gate, gate + BAY, z0, c0)), room("coffee bar", Use.CAFE, box(m, gate, x1, z0, c0)), room("ticket hall", Use.HALL, null)));
	}

	private void doors(RoomModel m) {
		final int c0 = p.hall0();
		final int c1 = p.hall1();
		final int x0 = p.end() - 32;
		final int x1 = x0 + BAYS * BAY + 1;
		final int z0 = p.z0() + 3;
		final int z1 = p.z1() - 2;
		final int gate = x0 + 2 * BAY + 1;
		final double pitch = BAY / StationGeometry.BLOCKS_PER_METRE;
		// an arch in every bay: two of them the way in, one each a shop's door, the rest its window
		for (int bay = 0; bay < BAYS; bay++) {
			final int x = x0 + bay * BAY + 4;
			m.cut(m(x), m(z0), bay < 4 ? portal(5, ground + 1, 8, Head.ROUND) : window(5, ground + 2, 7, Head.ROUND).lights(2));
		}
		m.cut(m(x0 + 5), m(c1 + 3), door(3, ground + 1, 3));
		m.ticketWindows(m(x0 + 11), m(c1 + 3), 3, ground, Side.TRACKS);
		m.cut(m(gate + 5), m(c1 + 3), door(2, ground + 1, 3));
		m.cut(m(gate + BAY + 5), m(c1 + 3), door(2, ground + 1, 3));
		m.row(m(x0 + 1), m(x1 - 1), m(z1 - 1), pitch, window(3, ground + 3, 6, Head.ROUND));
		for (final int x : new int[]{x0, x1 - 1}) {
			m.rowWhereWholeAcross(m(x), m(z0 + 1), m(z1 - 1), pitch, window(3, ground + 3, 6, Head.ROUND));
		}
		if (!p.spec().options().openFareLine()) {
			m.gatesAcross(i(c0), i(c1 + 2), k(gate + 1), ground, 7, Side.RIGHT);
		}
		final boolean[] outline = box(m, x0, x1, z0, z1);
		m.band(outline, ground + 10, ground + 10, look.street.trim());
		m.cornice(outline, ground + 12, "minecraft:quartz_stairs");
		m.facing(Side.STREET);
		m.lettering(name, m((x0 + x1) / 2.0), m(z0), ground + 11);
		m.pave(box(m, x0 - 4, x1 + 4, p.z0() - 3, z1 + 3), ground, look.paving);
		m.pylon(i(p.z0()), ground, k(x0 + 4 * BAY + 1), Side.STREET, name);
	}

	// ---- What is the same in every kind

	private void columns(RoomModel m) {
		if (p.kind() == Kind.NAVE) {
			return;
		}
		for (final Band b : p.bands()) {
			if (b.wide() < 8) {
				continue;
			}
			final int[] rows = b.wide() >= 14 ? new int[]{b.z0() + 3, b.z1() - 4} : new int[]{(b.z0() + b.z1()) / 2};
			for (int x = b.x0() + 6; x < b.x1() - 4; x += StationGeometry.COLUMN_SPACING) {
				for (final int z : rows) {
					m.post(i(z), k(x), b.wide() % 2 == 0 ? 2 : 1, 0, look.column, look.cap);
				}
			}
		}
		if (p.kind() == Kind.GREAT_HALL) {
			final int quarter = (p.hall1() - p.hall0() + 1) / 4;
			for (int x = -p.end() + 8; x <= p.end() - 9; x += 14) {
				for (final int z : new int[]{p.middle() - quarter - 1, p.middle() + quarter - 1}) {
					m.post(i(z), k(x), 2, p.level(), look.column, look.cap);
				}
			}
		}
	}

	/** Lines of light over both edges of every platform. */
	private void lights(RoomModel m) {
		for (final Band b : p.bands()) {
			for (final int z : b.low() && b.high() ? new int[]{b.z0() + 1, b.z1() - 1} : new int[]{b.low() ? b.z0() + 2 : b.z1() - 2}) {
				m.lightLine(i(z), i(z), k(b.x0()) + 1, k(b.x1()) - 1, b.level() + 4, 6, 4, look.light);
			}
			m.unlit(platforms(b));
		}
	}

	/** The station's name on the walls across the tracks. */
	private void names(RoomModel m) {
		final int step = Math.max(24, name.length() + 12);
		for (int x = p.from() + step / 2; x < p.to() - step / 2 + 1; x += step) {
			for (int t = 0; t < p.tracks().size(); t++) {
				final int z = p.tracks().get(t);
				if (z - 2 == p.rail0()) {
					m.inscribe(name, i(z - 2), 3 + (stack == null ? 0 : p.bands().get(t).level()), k(x), Side.STREET);
				}
				if (z + 2 == p.rail1()) {
					m.inscribe(name, i(z + 2), 3, k(x), Side.TRACKS);
				}
			}
		}
	}
}
