package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.gable;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.ridge;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Roof;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.ArrayList;
import java.util.List;

/**
 * A station nobody has built: designed from its words by the rules the measured ones ({@link StationSite}) taught. Its passengers'
 * way comes first (street, booking hall, gates, the way over or under the tracks, the platforms), then the rooms beside that way in
 * the order they are used, then walls, roofs and windows that fit those rooms. How it looks is a {@link StationLook}.
 *
 * <p>Everything here is laid out in blocks from the middle of the front ({@code x}, to the right) and from the street wall
 * ({@code i}, towards the tracks); {@link #m} turns them into the metres a {@link RoomModel} is drawn in.
 */
final class DesignedSite extends StationSite {

	/** How passengers get to the platforms the building does not stand beside. */
	private enum Crossing {
		/** None is needed, or it is a terminus: every platform starts at the concourse. */
		NONE,
		/** Stairs in the open on platform 1 to a footbridge past the building's end, as at a village station. */
		BESIDE,
		/** Stairs in a hall of their own beside the booking hall, up to a footbridge. */
		STAIR_HALL,
		/** Two flights along the back of the booking hall up to a gallery, and a footbridge from it. */
		GALLERY,
		/** Two flights down along the back of the booking hall to a subway. */
		SUBWAY
	}

	private static final int BAY = StationScheme.BAY;
	private static final int FORECOURT = 15;
	/** Blocks a small island station's stair hall is wide: a flight, its landing and its foot between lined walls. */
	private static final int STAIR_ROOM = 18;
	/** The footbridge's floor and roof, and the subway's floor and the roof over it. */
	private static final int UP = 7;
	private static final int BRIDGE_TOP = 13;
	private static final int DOWN = -8;
	/** The widest arch a train shed is given, as wide as the greatest real ones (St Pancras and Hamburg span 73 metres). */
	private static final double SPAN = 112;
	/** The widest arch that ends on the street, nearer to King's Cross's two of 32 metres than to one great one. */
	private static final double TWIN = 80;
	/** How long a waiting room on a platform is. */
	private static final int ROOM = 14;

	/** What a design is drawn from; all lengths in blocks. */
	private record Plan(StationSpec spec, StationLook look, TrackLayout rail, StationScale scale, StationScheme scheme, Crossing crossing, int hall, int deep,
			int hallTop, int wingTop, int bridge, int bridgeAt, int x0, int x1, int back, int front) {

		/** Where the rooms on a side of the hall begin, from the middle: past the stair hall, where there is one. */
		int from(int s) {
			return hall + (s > 0 && crossing == Crossing.STAIR_HALL ? STAIR_ROOM : 0);
		}

		/** Where the building ends on a side, from the middle. */
		int edge(int s) {
			return from(s) + scheme.wing(s).wide() + scheme.wing(s).end();
		}

		/** How far the hall stands out from the street wall. */
		int stand() {
			return scheme.kind().low() ? 0 : scheme.stand() > 0 ? scheme.stand() : look.proud(scale);
		}

		/** Whether passengers go up to a concourse over the tracks before the gates. */
		boolean over() {
			return scheme.kind() == StationScheme.Kind.OVER;
		}

		/** Rows of square before the street wall: as many before the part that comes out furthest. */
		int square() {
			return FORECOURT + Math.max(0, scheme.out() - 3);
		}

		/** Whether the rooms on a side are under the hall's own roof. */
		boolean joined(int s) {
			return scheme.kind().low() && from(s) == hall;
		}

		/** The right end of a head station's railway, whose cells count from there. */
		int rails() {
			return (rail.width() + 1) / 2 + scheme.shift();
		}

		boolean head() {
			return spec.terminus();
		}

		/** The building is right against platform 1. */
		boolean beside() {
			return !head() && !rail.platforms().get(0).trackLeft();
		}

		/** Where column 0 of the railway lies, from the street wall. */
		int railway() {
			return deep + (beside() ? 0 : 2);
		}

		/** Where a head station's tracks end, from the street wall. */
		int buffers() {
			return deep + back;
		}

		/** Column of the station, 0 at its left end, from the middle of the front. */
		int along(int v) {
			return (rail.platformLength() + 1) / 2 - 1 - v + scheme.shift();
		}

		boolean grand() {
			return scale == StationScale.GRAND;
		}
	}

	private final Plan p;
	private final StationLook look;

	private DesignedSite(Plan p) {
		super(m(p.x0()), m(p.x1()), m(-p.square() - Forecourt.depth(p.spec())), m(p.front()), p.crossing() == Crossing.SUBWAY || !linked(p).isEmpty() ? DOWN - 1 : 0, StationLook.HIGHEST, p.head() ? m(p.buffers()) : 0, decks(p));
		this.p = p;
		this.look = p.look();
	}

	/** Blocks as metres. */
	private static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	/** Whether a station can be designed this way: on the ground, with a building, its railway through or ending at it. */
	static boolean fits(StationSpec spec) {
		final StationOptions o = spec.options();
		if (spec.isAirport() || spec.real() != RealStation.NONE || !spec.hasBuilding() || StationGeometry.hubThrough(spec) > 1 || spec.tram() || o.raised() || o.elevated() || o.underground()
				|| o.deepStation() || o.lowerTracks() > 0 || !o.drawn().isEmpty() || !o.shapes().isEmpty()) {
			return false;
		}
		if (spec.listed() && spec.platforms().stream().anyMatch(PlatformSpec::bay)) {
			return false;
		}
		final int least = spec.platforms().isEmpty() ? spec.platformWidth() : spec.platforms().stream().mapToInt(q -> q.widthIn(spec.platformWidth())).min().orElse(0);
		if (spec.hub()) {
			// room for a hall and a room each side of it between the tracks running past, and for a way from it to the last platforms
			return least >= 9 && spec.platformLength() >= shortest(spec) && between(StationGeometry.railway(spec)) >= 8 + BAY;
		}
		// a stair up from a platform needs a cell more across
		return least >= (level(spec) ? 4 : 5) && spec.platformLength() >= shortest(spec);
	}

	/** Whether nobody climbs to a platform: a terminus, or a single track's one platform beside the building. */
	private static boolean level(StationSpec spec) {
		return spec.terminus() || spec.trackCount() == 1;
	}

	/** The shortest platforms that have room along them for the stairs this station needs. */
	static int shortest(StationSpec spec) {
		if (spec.terminus() || spec.hub() || spec.trackCount() == 1 && !spec.mezzanine()) {
			return 20;
		}
		// platforms shorter than the building have their lift past their ends
		return spec.mezzanine() || spec.buildingScale() == StationScale.GRAND ? 48 : spec.buildingScale() == StationScale.COMPACT && spec.platformLayout() == PlatformLayout.ISLAND ? 30 : 40;
	}

	static DesignedSite of(StationSpec spec) {
		return new DesignedSite(plan(spec));
	}

	private static Plan plan(StationSpec spec) {
		final TrackLayout rail = StationGeometry.railway(spec);
		final StationLook look = StationLook.of(spec);
		// a mezzanine is a gallery in a hall of two storeys
		final StationScale scale = spec.hub() ? hubScale(spec) : spec.mezzanine() && spec.buildingScale() == StationScale.COMPACT ? StationScale.CITY : spec.buildingScale();
		final boolean grand = scale == StationScale.GRAND;
		final boolean city = scale == StationScale.CITY;
		final TrackLayout.PlatformBand first = rail.platforms().get(0);
		final boolean beside = !first.trackLeft();
		final int wide = rail.tracks().get(rail.tracks().size() - 1).u() + StationGeometry.ENVELOPE_HALF_WIDTH + 1;
		final int railWidth = Math.max(wide, rail.platforms().get(rail.platforms().size() - 1).uMax() + 1) - (spec.terminus() ? 0 : rail.buildingWidth());
		if (spec.terminus()) {
			// a hub's building stands between the two tracks that run on past it
			final int half = spec.hub() ? between(rail) : Math.max(grand ? 48 : city ? 30 : 22, (railWidth + 1) / 2 + 2);
			final StationScheme.Kind kind = StationScheme.kind(spec, StationLook.building(spec), scale, false, true, 2 * half);
			if (kind == StationScheme.Kind.SCREEN) {
				return screen(spec, look, rail, scale);
			}
			int hall = grand ? Math.min(24, half / 2) : spec.hub() ? Math.min(13, half - BAY) : city ? 13 : 9;
			final StationScheme scheme = switch (kind) {
				case END -> {
					// the hall in the corner, the range before the other tracks; what is no whole bay goes to the hall
					final int bays = (2 * half - 2 * hall) / BAY;
					hall += (2 * half - 2 * hall - bays * BAY + 1) / 2;
					yield StationScheme.end(StationScheme.side(spec), bays, scale, 0, StationScheme.side(spec) * bays * BAY / 2);
				}
				case FORWARD -> {
					final int close = grand && half - hall >= 5 * BAY ? 2 * BAY + 2 : 0;
					int bays = (2 * half - 2 * hall - 2 * close) / BAY;
					bays -= grand ? bays % 2 : 0; // as long on one side as on the other
					hall += (2 * half - 2 * hall - 2 * close - bays * BAY + 1) / 2;
					final int shorter = grand ? bays / 2 : Math.max(2, bays / 3);
					yield StationScheme.forward(StationScheme.side(spec), bays - shorter, shorter, close, grand ? 10 : 8, StationScheme.side(spec) * (bays - 2 * shorter) * BAY / 2);
				}
				case COURT -> {
					final int bays = Math.max(1, (half - hall - (grand ? 13 : 10)) / BAY);
					yield StationScheme.court(bays, half - hall - bays * BAY, grand ? 14 : 10);
				}
				case HOUSE -> {
					final int bays = (2 * half - 2 * hall - 11) / BAY;
					final int house = 2 * half - 2 * hall - bays * BAY;
					yield StationScheme.house(StationScheme.side(spec), bays, house, 4, StationScheme.side(spec) * (house - bays * BAY) / 2);
				}
				case LONG -> {
					final int bays = (2 * half - 2 * hall) / BAY;
					hall += (2 * half - 2 * hall - bays * BAY + 1) / 2;
					final int tickets = Math.max(1, bays / 3);
					yield StationScheme.row(StationScheme.side(spec), bays - tickets, tickets, StationScheme.side(spec) * (bays - 2 * tickets) * BAY / 2);
				}
				case SCREEN, OVER, CENTRED -> {
					final int end = grand && half - hall >= 5 * BAY ? 2 * BAY + 2 : 0;
					// whole bays between the hall and the end pavilions; what is left over goes to the pavilions or the hall
					final int wing = (half - hall - end) / BAY * BAY;
					hall += half - hall - end - wing;
					yield StationScheme.centred(wing / BAY, wing / BAY, end);
				}
			};
			final int side = Math.max(half, (railWidth + 1) / 2 + 2) + Math.abs(scheme.shift()) + 2;
			final int deep = (grand ? 28 : city ? 18 : 13) + (kind == StationScheme.Kind.END && scale != StationScale.COMPACT ? 2 : 0);
			final int back = grand ? 20 : city ? 15 : 12;
			final int length = headLength(spec);
			return new Plan(spec, look, rail, scale, scheme, Crossing.NONE, hall, deep, look.hallTop(scale, scheme.kind(), false), look.wingTop(scale), 0, 0,
					-side - (kind == StationScheme.Kind.CENTRED ? 2 : 4), side + (kind == StationScheme.Kind.CENTRED ? 2 : 4), back, deep + back + length);
		}
		final boolean over = spec.footbridge() || !spec.underpass() && look.overTracks();
		final Crossing crossing = rail.platforms().size() == 1 && beside ? Crossing.NONE : !grand && !city ? beside ? Crossing.BESIDE : Crossing.STAIR_HALL
				: over ? Crossing.GALLERY : Crossing.SUBWAY;
		final int room = rail.platformLength() - 4;
		// a mezzanine is a footbridge as wide as a concourse
		final int bridge = spec.mezzanine() ? grand ? 8 : 6 : grand ? 6 : city ? 5 : 3;
		final boolean inHall = crossing == Crossing.GALLERY || crossing == Crossing.SUBWAY;
		final int hall = grand ? inHall ? 21 : 18 : city ? inHall ? 17 : 12 : 8;
		final int half = (rail.platformLength() + 1) / 2;
		// with stairs in the hall there is still room before the gates to arrive, buy a ticket and turn round
		final int deep = grand ? inHall ? 34 : 30 : city ? inHall ? 24 : 20 : 13;
		final StationScheme.Kind kind = StationScheme.kind(spec, StationLook.building(spec), scale, crossing == Crossing.GALLERY, crossing != Crossing.STAIR_HALL, Math.min(room, StationScale.GRAND_SPAN));
		if (kind == StationScheme.Kind.OVER) {
			final int bays = Math.max(2, Math.min(grand ? 6 : 4, (Math.min(room, StationScale.GRAND_SPAN) - 2 * hall) / 2 / BAY));
			final StationScheme scheme = StationScheme.over(bays);
			final int edge = Math.max(half, hall + bays * BAY) + 3;
			final int depth = grand ? 30 : 26;
			return new Plan(spec, look, rail, scale, scheme, crossing, hall, depth, look.hallTop(scale, kind, true), look.wingTop(scale), grand ? 14 : 11, 0, -edge, edge, 0,
					depth + (beside ? 0 : 2) + railWidth + 2);
		}
		final int extra = crossing == Crossing.BESIDE ? 6 + 2 * bridge : crossing == Crossing.STAIR_HALL ? STAIR_ROOM + 1 : 0;
		final int most = Math.min(room, StationScale.GRAND_SPAN) - 2 * hall - extra;
		// the footbridge comes down past the right end of a small building, so what is long goes to the left there
		final int side = crossing == Crossing.BESIDE || crossing == Crossing.STAIR_HALL ? -1 : StationScheme.side(spec);
		// how far the platforms may lie to one side before a flight from the hall no longer comes down on them
		// and a second way under their far ends, where the words ask for both, keeps the room it needs
		final int ends = crossing == Crossing.GALLERY && spec.footbridge() && spec.underpass() ? 6 + PASSAGE + 14 : 22;
		final int slack = Math.max(0, half - bridge - (crossing == Crossing.BESIDE ? hall + 2 * bridge + 28 : crossing == Crossing.STAIR_HALL ? 28 : ends));
		final StationScheme scheme = switch (kind) {
			case END -> {
				final int close = city && most >= 5 * BAY + 13 ? 13 : 0;
				final int bays = Math.max(2, Math.min(city ? 8 : 5, (most - close) / BAY));
				yield StationScheme.end(side, bays, scale, close, side * Math.min(slack, (bays * BAY + close) / 2));
			}
			case FORWARD -> {
				final int close = grand && most >= 10 * BAY + 28 ? 2 * BAY + 2 : 0;
				final int bays = Math.max(4, Math.min(grand ? 18 : 9, (most - 2 * close) / BAY));
				final int shorter = grand ? bays / 2 : Math.max(2, bays / 3);
				yield StationScheme.forward(side, bays - shorter, shorter, close, grand ? 10 : 8, side * Math.min(slack, (bays - 2 * shorter) * BAY / 2));
			}
			case COURT -> StationScheme.court(grand ? 4 : 2, grand ? 16 : 13, grand ? 14 : 10);
			case HOUSE -> {
				final int bays = Math.max(1, Math.min(3, (most - 11) / BAY));
				yield StationScheme.house(side, fitting(crossing, bays, hall, bridge, half), 11, 4, 0);
			}
			case LONG -> {
				final int bays = Math.max(2, Math.min(5, most / BAY));
				final int tickets = Math.max(1, bays * 2 / 5);
				if (crossing == Crossing.STAIR_HALL) {
					// the stairs lie behind the gates, and so does what lies past them: that is where one waits
					yield StationScheme.row(1, fitting(crossing, bays - tickets, hall, bridge, half), tickets, Math.min(slack, (bays - 2 * tickets) * BAY / 2));
				}
				yield StationScheme.row(side, bays - tickets, fitting(crossing, tickets, hall, bridge, half), side * Math.min(slack, (bays - 2 * tickets) * BAY / 2));
			}
			case SCREEN, OVER, CENTRED -> {
				final int end = grand && room >= 2 * hall + 10 * BAY ? 2 * BAY + 2 : 0;
				int bays = grand ? 9 : city ? 5 : 3;
				while (bays > 2 && 2 * (hall + end + bays * BAY) + extra > Math.min(room, StationScale.GRAND_SPAN)) {
					bays--;
				}
				yield StationScheme.centred(bays, fitting(crossing, bays - (grand || city || bays < 3 ? 0 : 1), hall, bridge, half), end);
			}
		};
		final int right = hall + scheme.right().wide() + scheme.right().end();
		final int at = crossing == Crossing.BESIDE ? right + 6 + bridge : crossing == Crossing.STAIR_HALL ? hall + 5 : 0;
		final int reach = Math.max(right + extra, crossing == Crossing.BESIDE ? at + bridge + 14 : 0);
		return new Plan(spec, look, rail, scale, scheme, crossing, hall, deep, look.hallTop(scale, kind, crossing == Crossing.GALLERY), look.wingTop(scale), bridge, at,
				-Math.max(half - scheme.shift(), hall + scheme.left().wide() + scheme.left().end() + 3), Math.max(half + scheme.shift(), reach + 3), 0, deep + (beside ? 0 : 2) + railWidth + 2);
	}

	/** How wide the rooms beside a hall that ends on the street are. */
	private static final int RANGE = 14;

	/** A terminus whose train shed ends on the street: its hall has no more room to either side than the tracks. */
	private static Plan screen(StationSpec spec, StationLook look, TrackLayout rail, StationScale scale) {
		final boolean grand = scale == StationScale.GRAND;
		final int hall = (rail.width() + 1) / 2 + 1;
		final StationScheme scheme = StationScheme.screen(RANGE, 0);
		final int deep = (grand ? 7 : 5) * BAY + 1;
		final int side = hall + RANGE + 6;
		return new Plan(spec, look, rail, scale, scheme, Crossing.NONE, hall, deep, look.hallTop(scale, scheme.kind(), false), look.wingTop(scale), 0, 0, -side, side, 1,
				deep + 1 + headLength(spec));
	}

	/** Blocks from the buffers to the end of a terminus's railway, where a platform's whole length fits past the part its last rails take. */
	private static int headLength(StationSpec spec) {
		int length = StationGeometry.builtLength(spec.platformLength());
		while (length - 2 - StationGeometry.overrun(length + 3) + 1 < StationGeometry.builtLength(spec.platformLength())) {
			length++;
		}
		return length;
	}

	/** The bays a small building has room for on its right, before stairs beside it would no longer come up inside the length of a short platform. */
	private static int fitting(Crossing crossing, int bays, int hall, int bridge, int half) {
		int right = bays;
		while (crossing == Crossing.BESIDE && right > 0 && hall + right * BAY + 6 + 2 * bridge + 1 > half) {
			right--;
		}
		return right;
	}

	/** Blocks from the middle of a hub's front to where its building ends, a walk short of the clearance of the track running past. */
	private static int between(TrackLayout rail) {
		return (rail.width() + 1) / 2 - (rail.tracks().get(0).u() + StationGeometry.ENVELOPE_HALF_WIDTH + 1) - 3;
	}

	/** The size of a hub's building: what the words ask for, or the greatest that has room between its through tracks. */
	static StationScale hubScale(StationSpec spec) {
		final int half = between(StationGeometry.railway(spec));
		final StationScale most = half >= 40 ? StationScale.GRAND : StationScale.CITY;
		// lines meet here, so it is never the size of a village's; what it lacks across it has in height
		final StationScale least = spec.buildingScale() == StationScale.COMPACT ? StationScale.CITY : spec.buildingScale();
		return least.compareTo(most) > 0 ? most : least;
	}

	/** How far the ground before the building goes on a side, from the middle. */
	private int apron(int s) {
		return p.spec().hub() ? between(p.rail()) + 1 : p.edge(s) + 3;
	}

	private static Deck[] decks(Plan p) {
		final List<Deck> decks = new ArrayList<>();
		final int shift = p.head() ? 0 : p.rail().buildingWidth();
		final int half = p.rails();
		for (final TrackLayout.PlatformBand band : p.rail().platforms()) {
			if (p.head()) {
				decks.add(new Deck(m(half - 1 - band.uMax()), m(half - band.uMin()), m(p.buffers()), m(p.front()), band.trackRight(), band.trackLeft()));
			} else {
				decks.add(new Deck(m(p.along(band.vTo())), m(p.along(band.vFrom()) + 1), m(p.railway() + band.uMin() - shift), m(p.railway() + band.uMax() - shift + 1), band.trackLeft(),
						band.trackRight()));
			}
		}
		return decks.toArray(new Deck[0]);
	}

	/** Columns of the railway of a head station. */
	private static int railWidth(Plan p) {
		return p.rail().width();
	}

	@Override
	TrackLayout layout() {
		final RoomModel m = empty();
		final TrackLayout rail = p.rail();
		final List<TrackLayout.PlatformBand> bands = new ArrayList<>();
		final List<TrackLayout.Track> tracks = new ArrayList<>();
		if (p.head()) {
			final int zone = m.depth - m.i(m(p.buffers()));
			final int shift = m.width - 1 - m.k(m(p.rails() - 1));
			for (final TrackLayout.Track track : rail.tracks()) {
				tracks.add(new TrackLayout.Track(track.number(), track.u() + shift, track.platformLeft(), track.platformRight()));
			}
			final int to = zone - 2 - StationGeometry.overrun(zone);
			for (final TrackLayout.PlatformBand band : rail.platforms()) {
				bands.add(new TrackLayout.PlatformBand(band.number(), band.uMin() + shift, band.uMax() + shift, band.trackLeft(), band.trackRight(), Math.max(0, to + 1 - band.length()), to));
			}
			return new TrackLayout(m.width, zone, 0, tracks, bands, 0, m.i(m(p.buffers())), StationGeometry.hubThrough(p.spec()));
		}
		final int shift = m.i(m(p.railway())) - rail.buildingWidth();
		for (final TrackLayout.Track track : rail.tracks()) {
			tracks.add(new TrackLayout.Track(track.number(), track.u() + shift, track.platformLeft(), track.platformRight()));
		}
		for (final TrackLayout.PlatformBand band : rail.platforms()) {
			bands.add(new TrackLayout.PlatformBand(band.number(), band.uMin() + shift, band.uMax() + shift, band.trackLeft(), band.trackRight(),
					m.width - 1 - m.k(m(p.along(band.vFrom()))), m.width - 1 - m.k(m(p.along(band.vTo())))));
		}
		return new TrackLayout(m.depth, m.width, 0, tracks, bands, 0, 0);
	}

	@Override
	double[] street() {
		return new double[]{0, m(-p.square() - Forecourt.depth(p.spec()) + 3), 0};
	}

	@Override
	boolean wires() {
		return p.spec().features().overheadLine();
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

	// The building

	private boolean[] box(RoomModel m, double x0, double x1, double i0, double i1) {
		return m.rect(m(x0), m(x1), m(i0), m(i1));
	}

	/** The same box on the left ({@code s} -1) or the right of the middle. */
	private boolean[] wing(RoomModel m, int s, double from, double to, double i0, double i1) {
		return s < 0 ? box(m, -to, -from, i0, i1) : box(m, from, to, i0, i1);
	}

	@Override
	void build(RoomModel m, String name) {
		m.stringer(look.skin().trim());
		final int[] towers = look.towers(p.scale(), p.scheme(), p.hall());
		final List<boolean[]> towerOutlines = new ArrayList<>();
		for (final int s : towers) {
			// a corner of the hall open to its own height, lit from the top
			final boolean[] tower = tower(m, s);
			towerOutlines.add(tower);
			m.mass(tower, look.skin(), look.towerTop(p.scale(), p.hallTop()), look.spire(m(look.towerWide(p.scale()) / 2.0)), storey(0, room((s < 0 ? "left" : "right") + " tower", Use.PLAIN, null)));
		}
		final boolean low = p.scheme().kind().low();
		// a low hall lies in the range beside it, between the other rooms
		final boolean[] hall = box(m, -(p.joined(-1) ? p.from(-1) + p.scheme().left().wide() : p.hall()), p.joined(1) ? p.from(1) + p.scheme().right().wide() : p.hall(), -p.stand(), p.deep());
		final List<RoomModel.Part> parts = new ArrayList<>();
		for (final int s : new int[]{-1, 1}) {
			if (p.joined(s)) {
				parts.addAll(List.of(parts(m, s, 0)));
			}
		}
		parts.add(room("booking hall", Use.HALL, null));
		final boolean screen = p.scheme().kind() == StationScheme.Kind.SCREEN;
		m.mass(hall, look.skin(), p.hallTop(), low ? look.longRoof(p.scheme().kind(), m(p.deep())) : screen ? look.vaults(shedFeet(), p.hallTop()) : look.hallRoof(p.scale(), m(p.hall()), m(-p.stand()), m(p.deep()), towers),
				storey(0, parts.toArray(RoomModel.Part[]::new)));
		if (!low && !screen) {
			m.nave("booking hall", 0, m(-p.hall()), m(p.hall()), look.head(), look.shaft());
		}
		final int stairHall = p.crossing() == Crossing.STAIR_HALL ? STAIR_ROOM : 0;
		final boolean[] stairs = stairHall > 0 ? box(m, p.hall() - 1, p.hall() + stairHall, 0, p.deep()) : null;
		if (stairs != null) {
			m.mass(stairs, look.skin(), BRIDGE_TOP + 1, look.towerRoof(m(stairHall / 2.0)), storey(0, room("stair hall", Use.PASSAGE, null)));
		}
		final List<boolean[]> wings = new ArrayList<>();
		for (final int s : new int[]{-1, 1}) {
			wings.addAll(rooms(m, s));
		}
		final int left = -apron(-1);
		final int right = apron(1);
		m.paving(box(m, left, right, 1 - p.square() - Forecourt.depth(p.spec()), p.spec().hub() ? 1 : p.deep()), 0, look.paving());
		Forecourt.build(m, p.spec(), m.i(m(-p.square())), Math.max(0, m.k(m(left))), Math.min(m.width, m.k(m(right))) - 1, m.k(0), 0);
		if (p.spec().features().square()) {
			m.square(m(left), m(right), m(1 - p.square()), 0, 0, 0, p.spec().hub() ? right + 1 : p.hall() + stairHall + 3); // nothing hides the front between two tracks
		}
		if (screen) {
			final double[] feet = shedFeet();
			for (int n = 1; n + 1 < feet.length; n++) {
				for (int i = 8; i < p.buffers() - 12; i += 10) {
					m.pillar(feet[n], m(i), 2, 0, look.skin().wall(), look.skin().trim());
				}
			}
			for (int n = 0; n + 1 < feet.length; n++) {
				// daylight along the crown of every vault
				final double wide = feet[n + 1] - feet[n];
				m.skylight(m.rect(feet[n] + wide * .3, feet[n + 1] - wide * .3, m(4), m(p.deep() - 3)), p.hallTop() + 2, "minecraft:glass");
			}
			m.paving(box(m, left, right, p.buffers() - 1, p.buffers()), 0, look.paving());
			openings(m, p.hallTop());
		} else if (p.head()) {
			concourse(m);
		}
		if (p.spec().hub()) {
			// a low wall between the square and the tracks running past it, closed against the building's corners
			for (final int s : new int[]{-1, 1}) {
				final int edge = p.edge(s);
				final int apron = apron(s);
				final double from = m(s < 0 ? -apron - 1 : apron);
				m.flank(from, from + m(1), m(1 - p.square() - Forecourt.depth(p.spec())), m(2), 2, s < 0 ? Side.RIGHT : Side.LEFT, look.skin());
				m.flank(m(s < 0 ? -apron - 1 : edge - 2), m(s < 0 ? 2 - edge : apron + 1), m(1), m(2), 2, Side.STREET, look.skin());
				// and the end of the last platform, where it reaches out past the concourse
				m.flank(m(s < 0 ? -apron - 1 : edge - 2), m(s < 0 ? 2 - edge : apron + 1), m(p.buffers() - 1), m(p.buffers()), 2, Side.STREET, look.skin());
			}
		}
		platforms(m);
		if (p.crossing() == Crossing.SUBWAY) {
			subway(m);
		}
		if (!linked(p).isEmpty()) {
			passage(m);
		}
		final boolean shed = p.spec().roof() == RoofType.HALL;
		if (p.head()) {
			// a terminus is walled in along its outer tracks, up to the roof where it has one
			final int rail = p.rails();
			final int top = shed ? spring() - 2 : 4;
			final double last = m(p.front() - .5); // a whole block less stopped short of the platforms' ends at some lengths
			m.flank(m(rail - railWidth(p) - 1), m(rail - railWidth(p)), m(p.deep()), last, top, Side.LEFT, look.skin());
			m.flank(m(rail), m(rail + 1), m(p.deep()), last, top, Side.RIGHT, look.skin());
		} else if (shed) {
			m.flank(m(shedFrom()), m(shedTo()), m(near()), m(near() + 1), spring() - 2, Side.STREET, look.skin());
			m.flank(m(shedFrom()), m(shedTo()), m(p.front() - 2), m(p.front() - 1), spring() - 2, Side.TRACKS, look.skin());
		} else if (p.spec().features().fence()) {
			final double line = m(p.beside() ? p.deep() : p.deep() + 1);
			m.fence(m(p.x0()), m(p.x1()), line, 0, "aurelia_transit_architecture:station_fence", look.paving());
		}
		switch (p.crossing()) {
			case GALLERY -> {
				if (p.over()) {
					moving(m);
				} else {
					gallery(m);
				}
				bridge(m, p.deep() - 1);
			}
			case STAIR_HALL -> {
				stairHall(m);
				bridge(m, p.deep() - 1);
			}
			case BESIDE -> bridge(m, p.deep());
			default -> {
			}
		}
		waitingRooms(m);
		doors(m);
		look.front(m, name, new StationLook.Front(p.scale(), p.scheme(), p.hall(), p.deep(), p.hallTop(), p.wingTop(), hall, wings, stairHall, p.stand(), towers,
				towerOutlines, p.crossing() == Crossing.GALLERY, screen ? shedFeet() : new double[0]));
		if (stairs != null) {
			look.block(m, stairs);
		}
		gateLine(m);
		m.overGates(kit());
		signs(m);
		if (look.daylit(p.scale())) {
			m.skylight(box(m, -p.hall() + 4, p.hall() - 4, 3, p.deep() - 3), p.hallTop(), "minecraft:glass");
		}
		roofs(m);
	}

	/** Where a train shed's vaults start: over its side walls, and clear over a footbridge inside it. */
	private int spring() {
		return p.crossing() == Crossing.NONE || p.crossing() == Crossing.SUBWAY ? 11 : 15;
	}

	/** A through station's train shed is as long as its platforms, however far the building reaches past them. */
	private int shedFrom() {
		return Math.max(p.x0() + 1, 1 - (p.rail().platformLength() + 1) / 2 + p.scheme().shift());
	}

	private int shedTo() {
		return Math.min(p.x1() - 1, (p.rail().platformLength() + 1) / 2 - 1 + p.scheme().shift());
	}

	/** The row a train shed's near wall stands on: the building's own back wall. */
	private int near() {
		return p.deep() - 1;
	}

	private boolean[] tower(RoomModel m, int s) {
		final int wide = look.towerWide(p.scale());
		return wing(m, s, p.hall() - wide, p.hall(), -p.stand() - 2, -p.stand() - 2 + wide);
	}

	/** One side of the hall: its rooms, and the pavilion at its end. Returns its outlines. */
	private List<boolean[]> rooms(RoomModel m, int s) {
		final List<boolean[]> outlines = new ArrayList<>();
		final String side = s < 0 ? "left " : "right ";
		final StationScheme.Wing wing = p.scheme().wing(s);
		final int from = p.from(s);
		final int to = from + wing.wide();
		final int front = p.grand() ? 8 : 0;
		final int rear = p.grand() ? look.wingTop(StationScale.CITY) : p.wingTop();
		if (wing.bays() > 0 && !p.joined(s)) {
			if (p.grand()) {
				// a public gallery along the front, the rooms behind it under a lower roof that lets light in over them
				final boolean[] arcade = wing(m, s, from - 1, to, 0, front + 1);
				m.mass(arcade, look.skin(), p.wingTop(), look.wingRoof(p.scale(), m(front + 1), 0), storey(0, room(side + "gallery", Use.PASSAGE, null)));
				outlines.add(arcade);
			}
			final boolean[] range = wing(m, s, from - 1, to, front, p.deep());
			m.mass(range, look.skin(), rear, p.grand() ? look.rearRoof() : look.wingRoof(p.scale(), m(p.deep()), 0), storey(0, parts(m, s, front)));
			outlines.add(range);
		}
		if (p.scheme().kind() == StationScheme.Kind.SCREEN) {
			final boolean[] range = wing(m, s, from - 1, from + wing.end(), 0, p.deep());
			m.mass(range, look.skin(), p.wingTop(), look.wingRoof(StationScale.CITY, m(p.deep()), 0), storey(0, StationScheme.range(s, bays()).stream()
					.map(lot -> room(side + lot.name(), lot.use(), wing(m, s, from - 1, from + wing.end(), lot.at() == 0 ? -1 : lot.at() * BAY, lot.at() + lot.bays() == bays() ? p.deep() + 1 : (lot.at() + lot.bays()) * BAY)))
					.toArray(RoomModel.Part[]::new)));
			outlines.add(range);
			return outlines;
		}
		if (wing.end() > 0) {
			final boolean[] pavilion = wing(m, s, to - 1, to + wing.end(), wing.front(), p.deep());
			m.mass(pavilion, look.skin(), p.wingTop() + 3, p.scheme().kind() == StationScheme.Kind.HOUSE ? look.houseRoof(m(s * (to + wing.end() / 2.0 - .5)), m(wing.end() / 2.0 + .5)) : look.endRoof(m(wing.end())), storey(0, room(side + wing.room(), wing.use(), null)));
			outlines.add(pavilion);
		}
		return outlines;
	}

	/** Bays of rooms from the street to the platforms in the ranges beside a hall that ends on the street. */
	private int bays() {
		return p.deep() / BAY;
	}

	/** The rooms of a wing whose street wall is the row {@code front}. */
	private RoomModel.Part[] parts(RoomModel m, int s, int front) {
		final int from = p.from(s);
		final int half = middle(front);
		return p.scheme().wing(s).lots().stream().map(lot -> {
			final int near = lot.at() == 0 ? from + (p.joined(s) ? 0 : -1) : from + lot.at() * BAY;
			final int far = from + (lot.at() + lot.bays()) * BAY;
			return room((s < 0 ? "left " : "right ") + lot.name(), lot.use(),
					wing(m, s, near, far, lot.zone() == StationScheme.Zone.PLATFORM ? half : front - 1, lot.zone() == StationScheme.Zone.STREET ? half : p.deep() + 1));
		}).toArray(RoomModel.Part[]::new);
	}

	/** The row between the rooms on the street and those on the platforms, behind a street wall at {@code front}. */
	private int middle(int front) {
		return (front + p.deep()) / 2;
	}

	@Override
	String choice() {
		return p.scheme() + " towers " + java.util.Arrays.toString(look.towers(p.scale(), p.scheme(), p.hall())) + look.choice(!p.scheme().kind().low() && p.scheme().kind() != StationScheme.Kind.SCREEN);
	}

	/** The middle cell of a wing's bay, the mirror of the other side's. */
	private static double middle(int s, int from, int bay) {
		return m(s < 0 ? -from - (bay + 1) * BAY + 3 : from + bay * BAY + 2);
	}

	/** Every room's door, from where its passengers come: the hall before the gates, the hall behind them, the gallery, the street. */
	private void doors(RoomModel m) {
		if (p.scheme().kind() == StationScheme.Kind.SCREEN) {
			for (final int s : new int[]{-1, 1}) {
				rangeDoors(m, s);
			}
			return;
		}
		final int front = p.grand() ? 8 : 0;
		for (final int s : new int[]{-1, 1}) {
			final int from = p.from(s);
			final int bays = p.scheme().wing(s).bays();
			final StationScheme.Wing wing = p.scheme().wing(s);
			if (bays == 0) {
				if (wing.end() > 0) {
					// the house: tickets through a window in the hall's wall, and a door
					m.cutAcross(m(s * from), m(front + 4), door(3, 1, 3));
					m.over(m(s * from), m(front + 4), 0, s < 0 ? Side.RIGHT : Side.LEFT, 3, "NONE:Tickets");
					m.ticketWindows(m(s * from), m(windows(front, p.deep())), 3, 0, s < 0 ? Side.LEFT : Side.RIGHT);
				}
				continue;
			}
			final boolean tower = java.util.Arrays.stream(look.towers(p.scale(), p.scheme(), p.hall())).anyMatch(t -> t == s);
			if (p.grand()) {
				// past the foot of a tower, where there is one
				m.cutAcross(m(s * from), m(tower ? front - 3 : front / 2.0 + .5), arch(tower ? 3 : 4, 1, tower ? 4 : 6, tower ? Head.FLAT : look.head()));
			}
			final int middle = middle(front);
			StationScheme.Lot before = null;
			for (final StationScheme.Lot lot : wing.lots()) {
				final int at = lot.at();
				final double wall = m(s * (from + at * BAY));
				final boolean waits = lot.use() == Use.WAITING;
				final boolean street = lot.zone() == StationScheme.Zone.STREET;
				final boolean shop = lot.use() == Use.SHOP || lot.use() == Use.CAFE;
				final boolean next = before != null && before.zone() == lot.zone() && before.at() + before.bays() == at;
				final Side here = s < 0 ? Side.RIGHT : Side.LEFT;
				if (at == 0 && !(street && shop)) {
					// tickets are sold before the gates, trains are waited for behind them
					final double row = m(waits && !p.over() ? p.deep() - 4 : front + (tower ? 5 : 4));
					m.cutAcross(wall, row, door(3, 1, 3));
					m.over(wall, row, 0, here, 3, sign(lot));
					if (lot.use() == Use.TICKETS && (!p.grand() || street || lot.bays() < 3)) {
						m.ticketWindows(wall, m(windows(front, street ? middle + (tower ? 1 : 0) : p.deep())), street && tower ? 2 : 3, 0, s < 0 ? Side.LEFT : Side.RIGHT);
					}
				} else if (lot.use() == Use.TOILETS && next && before.use() == Use.WAITING || lot.use() == Use.OFFICE) {
					final double row = m(lot.use() == Use.OFFICE && !next ? middle - 4 : p.deep() - 4);
					m.cutAcross(wall, row, door(2, 1, 3));
					if (lot.use() == Use.TOILETS) {
						m.over(wall, row, 0, here, 3, sign(lot));
					}
				} else if (!waits) {
					// off the gallery of a great station, off the street at a smaller one
					m.cut(middle(s, from, at), m(front), door(3, 1, 4));
					if (!shop) {
						m.over(middle(s, from, at), m(front), 0, Side.STREET, 3, sign(lot));
					}
				}
				// unless the footbridge's stair comes down against the wall there
				if (waits && p.beside() && !p.over() && onPlatform(s * (from + (at + 1) * BAY)) && !(s > 0 && p.crossing() == Crossing.BESIDE && p.bridgeAt() - p.bridge() - 12 < from + at * BAY + 5)
						|| waits && p.head() && at > 0) {
					m.cut(middle(s, from, at), m(p.deep()), door(3, 1, 4));
					m.over(middle(s, from, at), m(p.deep()), 0, Side.TRACKS, 3, sign(lot));
				} else if (waits && at > 0) {
					// past the end of a short platform one waits off the room before it
					m.cutAcross(wall, m(p.deep() - 4), door(2, 1, 3));
					m.over(wall, m(p.deep() - 4), 0, here, 3, sign(lot));
				}
				if (shop) {
					final double near = s * (from + at * BAY);
					final double far = s * (from + (at + lot.bays()) * BAY);
					look.shopfront(m, m(Math.min(near, far)), m(Math.max(near, far)), m(front), at + (s < 0 ? 0 : 1), !p.grand());
				}
				if (p.grand() && lot.use() == Use.TICKETS) {
					m.cut(middle(s, from, at + 1), m(front), door(3, 1, 4));
					m.over(middle(s, from, at + 1), m(front), 0, Side.STREET, 3, sign(lot));
				}
				before = lot;
			}
			if (wing.end() > 0 && p.grand()) {
				m.cutAcross(m(s * (from + bays * BAY)), m(front / 2.0 + .5), door(4, 1, 5));
			}
		}
		if (p.beside() && !p.over() || p.head()) {
			final int half = p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.SUBWAY ? p.bridge() - 1 : p.hall() - 4;
			if (p.head()) {
				m.row(m(-half), m(half), m(p.deep()), m(7), opening(Math.min(8, p.hallTop() - 3)));
			} else {
				final TrackLayout.PlatformBand band = p.rail().platforms().get(0);
				m.rowWhereWhole(m(Math.max(-half, p.along(band.vTo()))), m(Math.min(half, p.along(band.vFrom()) + 1)), m(p.deep()), m(5), door(3, 1, 4)); // a short platform's stair stands before some
			}
		}
	}

	/** What stands over a room's door. */
	private static String sign(StationScheme.Lot lot) {
		return "NONE:" + (lot.use() == Use.TICKETS ? "Tickets" : lot.name().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + lot.name().substring(1));
	}

	private static final String OUT = "NONE:Way out";

	/** The way to some of the platforms, for a sign: {@code UP:Platforms 1â€“4}. */
	private String to(String arrow, List<TrackLayout.PlatformBand> bands) {
		return arrow + ":" + TrackLayout.platformsText(bands.stream().flatMap(band -> p.rail().platformNumbers(band).stream()).toList());
	}

	/** The signs a passenger follows from the street to the trains and back: over the gates, the ways to the platforms and the door to the street. */
	private void signs(RoomModel m) {
		final List<TrackLayout.PlatformBand> bands = p.rail().platforms();
		m.over(0, m(-p.stand()), 0, Side.TRACKS, 5, OUT);
		if (p.head()) {
			if (p.scheme().kind() == StationScheme.Kind.SCREEN) {
				return;
			}
			m.over(0, m(p.deep()), 0, Side.STREET, 5, to("UP", bands));
			m.over(0, m(p.deep()), 0, Side.TRACKS, 5, OUT);
			return;
		}
		final double gates = m(gateRow());
		m.over(0, gates, p.over() ? UP : 0, Side.STREET, 5, to("UP", bands));
		m.over(0, gates, p.over() ? UP : 0, Side.TRACKS, 5, OUT);
		if (p.over()) {
			return;
		}
		if (p.beside()) {
			m.over(0, m(p.deep()), 0, Side.STREET, 3, to("UP", bands.subList(0, 1)));
			m.over(0, m(p.deep()), 0, Side.TRACKS, 3, OUT);
		}
		if (p.crossing() == Crossing.GALLERY) {
			m.over(0, m(p.deep()), UP, Side.STREET, 5, to("UP", bands.subList(p.beside() ? 1 : 0, bands.size())));
			m.over(0, m(p.deep()), UP, Side.TRACKS, 5, OUT);
		}
	}

	/** The doors of the rooms beside a hall that ends on the street, all of them off the hall; shops and cafÃ©s have a glass front to it. */
	private void rangeDoors(RoomModel m, int s) {
		final double wall = m(s * p.hall());
		final Side here = s < 0 ? Side.RIGHT : Side.LEFT;
		for (final StationScheme.Lot lot : StationScheme.range(s, bays())) {
			final boolean last = lot.at() + lot.bays() == bays(); // past the gates, which end against the wall before it
			final double row = m((last ? bays() : lot.at() + 1) * BAY - 3);
			final boolean shop = lot.use() == Use.SHOP || lot.use() == Use.CAFE;
			m.cutAcross(wall, row, shop ? portal(last ? 3 : 5, 1, 4, Head.FLAT) : door(lot.use() == Use.TICKETS || lot.use() == Use.WAITING ? 3 : 2, 1, 3));
			if (lot.use() != Use.OFFICE) {
				m.over(wall, row, 0, here, 3, sign(lot));
			}
			if (lot.use() == Use.TICKETS) {
				m.ticketWindows(wall, m((lot.at() + 1) * BAY + 3), 3, 0, s < 0 ? Side.LEFT : Side.RIGHT);
			}
		}
	}

	/** The row tickets are sold through the hall's wall at: past the office's door, and before the gates where they stand in the hall. */
	private double windows(int front, int back) {
		return p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.SUBWAY || back < p.deep() ? Math.min(front + 8, back - 3) : p.deep() / 2.0 + 2;
	}

	/** Whether the platform along the building reaches a place; a door past its end would be a way round the gates. */
	private boolean onPlatform(double x) {
		final TrackLayout.PlatformBand band = p.rail().platforms().get(0);
		return x - 3 >= p.along(band.vTo()) && x + 3 <= p.along(band.vFrom()) + 1;
	}

	/** A way from the hall to a terminus's concourse; under a low ceiling an arch would come down to people's heads. */
	private Cut opening(int high) {
		return arch(5, 1, high, high < 6 ? Head.FLAT : look.head());
	}

	/** Gates across the hall, or across a terminus's concourse where its platforms begin. */
	private void gateLine(RoomModel m) {
		if (p.head()) {
			final boolean screen = p.scheme().kind() == StationScheme.Kind.SCREEN;
			m.gates(m(-(screen ? p.hall() : p.edge(-1))), m(screen ? p.hall() : p.edge(1)), m(p.buffers() - 7), 0, Math.max(4, 3 * p.rail().platforms().size()));
			return;
		}
		m.gates(m(-p.hall()), m(p.hall()), m(gateRow()), p.over() ? UP : 0, p.grand() ? 10 : p.scale() == StationScale.CITY ? 6 : 4);
	}

	/** The row the gates of a through station stand in. */
	private int gateRow() {
		return p.over() ? p.deep() - 6 : p.deep() - 2 - (p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.SUBWAY ? rows() + 4 : 4);
	}

	// Ways over and under

	/** Cells across one of the hall's flights, an escalator beside the steps counted in, and rows of the gallery they lead to. */
	private int flight() {
		return !p.grand() ? 3 : p.spec().escalators() ? 5 : 4;
	}

	private int rows() {
		return flight() + 4;
	}

	/** The gallery along the back of the hall, a flight up to it from each side, and a lift. */
	private void gallery(RoomModel m) {
		final int g = p.bridge();
		final int back = p.deep() - 2;
		m.gallery(box(m, -g, g, back - rows(), back), UP, look.skin().floor());
		final boolean moving = p.spec().escalators();
		// a great hall has steps and an escalator each way, a smaller one an escalator up and steps down
		final int steps = moving ? flight() - 2 : flight();
		if (steps > 1) {
			m.stairs(m(g + 6), m(back - flight()), Side.LEFT, 0, UP, steps, look.steps());
		}
		if (moving) {
			m.escalator(m(g + 8), m(back - 2), Side.LEFT, 0, UP, true);
		}
		m.stairs(m(-g - 7), m(back - 1), Side.RIGHT, 0, UP, steps > 1 ? steps : flight(), look.steps());
		if (moving && steps > 1) {
			m.escalator(m(-g - 9), m(back - 1 - steps), Side.RIGHT, 0, UP, false);
		}
		if (p.spec().stepFree()) {
			m.lift(m(g), m(back - rows() + 2), Side.LEFT, look.lift(), look.stone(), look.cap(), 0, UP);
		}
		m.cut(0, m(p.deep()), door(2 * g - 4, UP + 1, 4));
	}

	/** Rows from the street wall to where the way up over the tracks begins, and from there to the landing at its head. */
	private static final int FOOT = 6;
	private static final int CLIMB = 7;

	/** Steps between two pairs of escalators straight ahead of the doors, up to the floor the concourse over the tracks goes on from, and a lift beside them. */
	private void moving(RoomModel m) {
		final int back = p.deep() - 2;
		m.gallery(box(m, -p.hall() + 1, p.hall() - 1, FOOT + CLIMB, back), UP, look.skin().floor());
		final boolean belts = p.spec().escalators() || p.grand();
		m.stairs(m(-2), m(FOOT), Side.TRACKS, 0, UP, 4, look.steps());
		if (belts) {
			m.escalator(m(-5), m(FOOT - 2), Side.TRACKS, 0, UP, false);
			m.escalator(m(3), m(FOOT - 2), Side.TRACKS, 0, UP, true);
		}
		if (p.spec().stepFree()) {
			m.lift(m(p.hall() - 5), m(FOOT + CLIMB + 4), Side.LEFT, look.lift(), look.stone(), look.cap(), 0, UP);
		}
		m.cut(0, m(p.deep()), door(2 * p.bridge() - 4, UP + 1, 4));
	}

	/** One flight in the stair hall of a small island station, along its back wall, and a lift beside it. */
	private void stairHall(RoomModel m) {
		final int from = p.hall();
		final int back = p.deep() - 2;
		m.cutAcross(m(from), m(back - 2), door(3, 1, 3));
		m.over(m(from), m(back - 2), 0, Side.LEFT, 3, to("UP", p.rail().platforms()));
		m.over(m(from), m(back - 2), 0, Side.RIGHT, 3, OUT);
		m.gallery(box(m, from, p.bridgeAt() + p.bridge(), back - 4, back), UP, look.skin().floor());
		m.stairs(m(p.bridgeAt() + p.bridge() + 6), m(back - 3), Side.LEFT, 0, UP, 3, look.steps());
		if (p.spec().stepFree()) {
			m.lift(m(p.bridgeAt() - 2), m(back - 5), Side.TRACKS, look.lift(), look.stone(), look.cap(), 0, UP);
		}
		m.cut(m(p.bridgeAt()), m(p.deep()), door(4, UP + 1, 4));
	}

	/** How far a way across goes: past the back of a last platform so narrow that a lift takes all of it but its edge. */
	private static int farSide(List<TrackLayout.PlatformBand> bands, int shift) {
		final TrackLayout.PlatformBand last = bands.get(bands.size() - 1);
		return last.uMax() + 1 + shift + (last.width() < 6 ? 1 : 0);
	}

	/** The covered footbridge from a wall or from platform 1 over every platform, with a flight and a lift down to each. */
	private void bridge(RoomModel m, int from) {
		final int at = p.bridgeAt();
		final int half = p.bridge();
		final List<TrackLayout.PlatformBand> bands = p.rail().platforms();
		final int shift = p.railway() - p.rail().buildingWidth();
		final int to = farSide(bands, shift);
		final StationLook.Bridge made = look.bridge();
		final boolean[] outline = box(m, at - half, at + half, from, to);
		m.mass(outline, made.skin(), made.top(), made.roof(), storey(UP, p.over() ? room("concourse", Use.HALL, null) : room("footbridge", Use.PASSAGE, null)));
		if (p.over()) {
			m.skylight(box(m, at - half + 3, at + half - 3, from + 3, to - 3), made.top(), "minecraft:glass");
		}
		for (int n = 0; n < bands.size(); n++) {
			if (n == 0 && p.beside() && p.crossing() != Crossing.BESIDE && !p.over()) {
				continue;
			}
			final TrackLayout.PlatformBand band = bands.get(n);
			final double[] slot = slot(band, shift);
			// a side platform has a flight on one side of the bridge and its lift on the other
			final boolean both = both(band);
			final boolean right = flightRight(band);
			if (right) {
				flight(m, made, n, at + half, 1, slot);
			}
			if (both || !right) {
				flight(m, made, n, at - half, -1, slot);
			}
			if (p.spec().stepFree()) {
				// in the middle of a wide bridge, against the side with no stairs on a narrow one
				final double near = Math.min(slot[2] - 1, to - 4); // its button stands a cell further on
				if (both) {
					m.lift(m(at + 1), m(near), Side.RIGHT, look.lift(), look.stone(), look.cap(), 0, UP);
				} else if (right) {
					m.lift(m(at - half), m(near), Side.RIGHT, look.lift(), look.stone(), look.cap(), 0, UP);
				} else {
					m.lift(m(at + half - 1), m(slot[2]), Side.LEFT, look.lift(), look.stone(), look.cap(), 0, UP);
				}
			}
		}
		// windows between the platforms, where no stair or lift stands against the wall
		int done = p.beside() && p.crossing() != Crossing.BESIDE && !p.over() ? p.deep() : from;
		for (final TrackLayout.PlatformBand band : bands) {
			final double[] slot = slot(band, shift);
			for (final int side : new int[]{at - half, at + half}) {
				if (slot[0] - 3 - done >= 4) {
					m.rowAcross(m(side), m(done + 1), m(slot[0] - 3), m(made.pitch()), made.window(UP));
				}
			}
			done = (int) slot[1] + 3;
		}
		if (p.spec().roof() != RoofType.HALL) {
			// at its ends, unless a lift stands against one
			for (final int end : p.crossing() == Crossing.BESIDE ? new int[]{from, to} : new int[]{to}) {
				m.rowWhereWhole(m(at - half + 1), m(at + half - 1), m(end), m(2 * half), made.window(UP));
			}
		}
	}

	private boolean bridged() {
		return p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.STAIR_HALL || p.crossing() == Crossing.BESIDE;
	}

	/** Whether a platform has a flight on both sides of the footbridge: an island where the words want it, but not beside a compact building, whose stair hall stands where the second would go. */
	private boolean both(TrackLayout.PlatformBand band) {
		return band.island() && p.spec().stairsBothWays() && p.scale() != StationScale.COMPACT;
	}

	/** Whether a platform goes on far enough past the footbridge for a flight on its right. */
	private boolean flightRight(TrackLayout.PlatformBand band) {
		return p.bridgeAt() + p.bridge() + 16 < p.along(band.vFrom());
	}

	/** Where a flight stands on a platform, from the street wall: its near and far side, its middle, how many cells wide it is. */
	static double[] slot(TrackLayout.PlatformBand band, int shift) {
		final int wide = band.width();
		final int low = band.uMin() + shift;
		if (band.island()) {
			final int cells = Math.max(2, Math.min(5, wide - 8));
			final int outer = cells + 2;
			final int i0 = low + (wide - outer) / 2;
			return new double[]{i0, i0 + outer, i0 + outer / 2, cells};
		}
		// against the back of a side platform
		final int cells = Math.max(2, Math.min(4, wide - 5));
		final int i0 = band.trackRight() ? low : low + wide - cells - 2;
		return new double[]{i0, i0 + cells + 2, i0 + (cells + 2) / 2, cells};
	}

	/** An enclosed flight from the bridge's side at {@code x} down along a platform, under a roof that falls with it. */
	private void flight(RoomModel m, StationLook.Bridge made, int n, int x, int s, double[] slot) {
		final int foot = x + s * 12;
		final int cells = (int) slot[3];
		final double from = m(x);
		m.mass(box(m, Math.min(x - s, foot), Math.max(x - s, foot), slot[0], slot[1]), made.skin(), 5,
				pitched(false, (a, d, edge) -> Math.max(0, Math.min(made.top() - 5, made.top() - 2 - s * (a - from) * StationGeometry.BLOCKS_PER_METRE))),
				storey(0, room("platform stair " + (n + 1) + (s < 0 ? " left" : " right"), Use.PLAIN, null)));
		m.gallery(box(m, Math.min(x, x + s * 2), Math.max(x, x + s * 2), slot[0], slot[1]), UP, made.skin().floor());
		final Side up = s > 0 ? Side.LEFT : Side.RIGHT;
		final int start = x + s * 9 - (s > 0 ? 1 : 0);
		final double left = s > 0 ? slot[0] + 1 : slot[1] - 2;
		final int belt = p.spec().escalators() && cells >= RoomModel.MOVING ? 2 : 0;
		m.stairs(m(start), m(left), up, 0, UP, cells - belt, look.steps());
		if (belt > 0) {
			m.escalator(m(start + 2 * s), m(left + s * (cells - belt)), up, 0, UP, s > 0);
		}
		m.cutAcross(m(x), m(slot[2]), door(cells, UP + 1, 3));
		m.cutAcross(m(foot), m(slot[2]), door(cells, 1, 3));
		m.cutAcross(m(x), m(slot[2]), door(2, 1, 3)); // the store under the landing
		final List<TrackLayout.PlatformBand> bands = p.rail().platforms();
		final boolean first = n == 0 && p.beside() && !p.over(); // from platform 1 the way out is through the building
		m.over(m(x), m(slot[2]), UP, s > 0 ? Side.LEFT : Side.RIGHT, 3, first ? "DOWN:Way out" : to("DOWN", bands.subList(n, n + 1)));
		m.over(m(foot), m(slot[2]), 0, s > 0 ? Side.RIGHT : Side.LEFT, 3, first ? to("UP", bands.subList(1, bands.size())) : "UP:Way out");
		// glass that follows the steps down on both sides
		for (int t = 1; t <= 9; t++) {
			if (t % 4 != 3) {
				final int step = t < 3 ? UP : UP + 2 - t;
				for (final double wall : new double[]{slot[0], slot[1] - 1}) {
					final boolean shed = p.spec().roof() == RoofType.HALL;
					if (wall >= p.front() - 3 && shed || wall <= p.deep() + 1 && (shed || (s > 0 ? x + t : x - t - 1) < p.edge(1))) {
						continue; // the train shed's own wall or the building stands behind it
					}
					m.cut(m(s > 0 ? x + t : x - t - 1), m(wall), new Cut(1, step + 2, 2, 0, Head.FLAT, false, 0));
				}
			}
		}
	}

	/**
	 * A subway under the tracks: two flights down along the back of the hall, one up to each platform on both its sides, and lifts
	 * at the hall's end and at each platform.
	 */
	private void subway(RoomModel m) {
		final int g = p.bridge();
		final int middle = p.deep() - 2 - (flight() + 1) / 2;
		final int start = middle - flight() / 2 - 1;
		final List<TrackLayout.PlatformBand> bands = p.rail().platforms();
		final int shift = p.railway() - p.rail().buildingWidth();
		final int to = farSide(bands, shift);
		final RoomModel.Skin skin = look.tunnel();
		m.mass(box(m, -g, g, start, to), skin, -2, flat(0), storey(DOWN, room("subway", Use.PASSAGE, null)));
		if (p.spec().stepFree()) {
			m.lift(0, m(start), Side.TRACKS, look.lift(), look.stone(), look.cap(), DOWN, 0);
			// its doors open behind the heads of the stairs, and the way there is past its sides
			m.keepClear(box(m, -5, 6, start - 4, start + 1), 0);
		}
		for (int n = -1; n < bands.size(); n++) {
			if (n == 0 && p.beside()) {
				continue;
			}
			final double[] slot = n < 0 ? new double[]{0, 0, 0, flight()} : slot(bands.get(n), shift);
			final int cells = (int) slot[3];
			final double row = m(n < 0 ? middle : slot[0] + 1 + cells / 2);
			final String name = n < 0 ? "hall stair" : "platform stair " + (n + 1);
			final String words = n < 0 ? "UP:Way out" : to("UP", bands.subList(n, n + 1));
			m.over(m.shaft(name + " right", m(g - 1), row, Side.RIGHT, DOWN, 0, cells, skin, look.steps(), p.spec().escalators()), DOWN, Side.LEFT, 3, words);
			if (n >= 0 && p.spec().stepFree() && (!p.grand() || !bands.get(n).island())) {
				// where a lift in the middle would stand in the way, it takes the second flight's place
				m.lift(m(-g), m(Math.min(slot[2] - 1, to - 4)), Side.RIGHT, look.lift(), look.stone(), look.cap(), DOWN, 0);
				continue;
			}
			m.over(m.shaft(name + " left", m(-g), row, Side.LEFT, DOWN, 0, cells, skin, look.steps(), p.spec().escalators()), DOWN, Side.RIGHT, 3, words);
			if (n >= 0 && p.spec().stepFree()) {
				m.lift(m(1), m(Math.min(slot[2] - 1, to - 4)), Side.RIGHT, look.lift(), look.stone(), look.cap(), DOWN, 0);
			}
		}
	}

	/** Cells along a platform from the middle of a passage under its end to where its stair has come up. */
	private static final int PASSAGE = 18;

	/** The middle of the passage under the platforms' far ends, away from the stairs of the footbridge. */
	private static int passageAt(Plan p) {
		return p.rail().platforms().stream().mapToInt(band -> p.along(band.vTo())).max().orElse(0) + 6;
	}

	/** The platforms a passage under their ends joins where a footbridge has an underpass as well; none where the stairs of both have no room, or fewer than two are free of the building. */
	private static List<TrackLayout.PlatformBand> linked(Plan p) {
		if (p.head() || !p.spec().footbridge() || !p.spec().underpass() || passageAt(p) + PASSAGE > p.bridgeAt() - p.bridge() - 14) {
			return List.of();
		}
		final List<TrackLayout.PlatformBand> bands = p.rail().platforms();
		final List<TrackLayout.PlatformBand> free = p.beside() && passageAt(p) + PASSAGE > -p.edge(-1) ? bands.subList(1, bands.size()) : bands;
		return free.size() < 2 ? List.of() : free;
	}

	/** Whether a station that asks for both ways across its tracks has room for both. */
	static boolean crossesTwice(StationSpec spec) {
		return !linked(plan(spec)).isEmpty();
	}

	/** A second way from platform to platform, under their far ends, with a flight up to each. */
	private void passage(RoomModel m) {
		final int at = passageAt(p);
		final int shift = p.railway() - p.rail().buildingWidth();
		final List<TrackLayout.PlatformBand> bands = linked(p);
		final RoomModel.Skin skin = look.tunnel();
		m.mass(box(m, at - 3, at + 3, (int) slot(bands.get(0), shift)[0] - 1, farSide(bands, shift)), skin, -2, flat(0), storey(DOWN, room("underpass", Use.PASSAGE, null)));
		for (final TrackLayout.PlatformBand band : bands) {
			final double[] slot = slot(band, shift);
			final int cells = (int) slot[3];
			m.shaft("underpass stair " + band.number(), m(at + 2), m(slot[0] + 1 + cells / 2), Side.RIGHT, DOWN, 0, cells, skin, look.steps());
		}
	}

	// A terminus

	/** The concourse across the ends of the tracks: a high top-lit hall the platforms open from. */
	private void concourse(RoomModel m) {
		final int left = -p.edge(-1);
		final int right = p.edge(1);
		final int top = p.grand() ? 14 : p.scale() == StationScale.CITY ? 11 : 9;
		final boolean[] outline = box(m, left, right, p.deep() - 1, p.buffers() - 1);
		m.mass(outline, look.skin(), top, flat(1), storey(0, room("concourse", Use.HALL, null)));
		m.skylight(box(m, left + 6, right - 6, p.deep() + 4, p.buffers() - 5), top, "minecraft:glass");
		m.paving(box(m, left, right, p.buffers() - 1, p.buffers()), 0, look.paving());
		openings(m, top);
		look.concourse(m, outline);
	}

	/** The ways from the hall at a terminus's buffers on to its platforms, each under its number. */
	private void openings(RoomModel m, int top) {
		final boolean screen = p.scheme().kind() == StationScheme.Kind.SCREEN;
		final int left = -(screen ? p.hall() : p.edge(-1));
		final int right = screen ? p.hall() : p.edge(1);
		final int rail = p.rails();
		for (final TrackLayout.PlatformBand band : p.rail().platforms()) {
			// the part of the platform that is behind the concourse; the last ones of a hub reach out past it, and those beside a shed stand against its wall
			final int from = Math.max(rail - band.uMax() - 1, left + 2);
			final int to = Math.min(rail - band.uMin(), right - 2);
			final int wide = Math.min(9, to - from - 2) / 2 * 2 + 1;
			m.cut(m((from + to) / 2.0), m(p.buffers() - 1), arch(wide, 1, Math.min(top - 3, 7), look.head()));
			m.over(m((from + to) / 2.0), m(p.buffers() - 1), 0, Side.STREET, 5, to("UP", List.of(band)));
		}
	}

	/** A glazed waiting room on every island wide enough to pass it on both sides, and on a long one a buffet: past the foot of the stairs, or a little way down from the buffers. */
	private void waitingRooms(RoomModel m) {
		final int shift = p.railway() - p.rail().buildingWidth();
		final int half = p.rails();
		final RoomModel.Skin plain = look.bridge().skin();
		final RoomModel.Skin skin = new RoomModel.Skin(plain.wall(), plain.trim(), plain.plinth(), null, look.skin().floor(), null, null, plain.roof(), plain.roofStairs(), plain.roofSlab(), plain.glass());
		for (final TrackLayout.PlatformBand band : p.rail().platforms()) {
			final int wide = Math.min(7, band.width() - 7);
			if (!band.island() || wide < 5) {
				continue;
			}
			final int near = band.uMin() + (band.width() - wide) / 2;
			final int stairs = p.bridge() + 22;
			final int[] starts = p.head() ? new int[]{p.buffers() + 22, p.buffers() + 58} : new int[]{p.bridgeAt() + stairs, p.bridgeAt() - stairs - ROOM};
			for (int n = 0; n < 2; n++) {
				final int from = starts[n];
				if (n == 1 && !linked(p).isEmpty() && from < passageAt(p) + PASSAGE + 4) {
					continue;
				}
				if (p.head() ? from + ROOM > p.buffers() + band.length() * 3 / 4 : from + ROOM > p.along(band.vFrom()) - 6 || from < p.along(band.vTo()) + 6) {
					continue;
				}
				final int a0 = p.head() ? half - near - wide : from;
				final int d0 = p.head() ? from : near + shift;
				final int a1 = a0 + (p.head() ? wide : ROOM);
				final int d1 = d0 + (p.head() ? ROOM : wide);
				final boolean buffet = n == 1;
				m.mass(box(m, a0, a1, d0, d1), skin, 4, flat(0), storey(0, room((buffet ? "buffet " : "waiting room ") + band.number(), buffet ? Use.CAFE : Use.WAITING, null)));
				// doors in the middle of both long sides, glass beside them and in the ends
				for (final int side : new int[]{0, wide - 1}) {
					for (final int at : new int[]{-4, 0, 4}) {
						final Cut cut = at == 0 ? door(2, 1, 3) : new Cut(3, 2, 2, 0, Head.FLAT, false, 0);
						if (p.head()) {
							m.cutAcross(m(a0 + side), m(from + ROOM / 2 + at), cut);
						} else {
							m.cut(m(from + ROOM / 2 + at), m(d0 + side), cut);
						}
					}
				}
				for (final int end : new int[]{0, ROOM - 1}) {
					final Cut cut = new Cut(Math.min(3, wide - 2), 2, 2, 0, Head.FLAT, false, 0);
					if (p.head()) {
						m.cut(m(a0 + wide / 2), m(from + end), cut);
					} else {
						m.cutAcross(m(from + end), m(d0 + wide / 2), cut);
					}
				}
			}
		}
	}

	// Roofs over the platforms

	private void roofs(RoomModel m) {
		final TrackLayout rail = p.rail();
		if (p.spec().roof() == RoofType.HALL) {
			final double[] feet = shedFeet();
			look.shed(m, p.spec(), p.head(), feet, p.head() ? feet[0] : m(shedFrom()), p.head() ? feet[feet.length - 1] : m(shedTo()), m(p.head() ? p.buffers() : near()), m(p.front() - 1), spring());
			return;
		}
		final int shift = p.railway() - rail.buildingWidth();
		for (final TrackLayout.PlatformBand band : rail.platforms()) {
			if (StationGeometry.roof(p.spec(), band.number()) != RoofType.CANOPY) {
				continue;
			}
			if (p.head()) {
				final int half = p.rails();
				look.canopy(m, p.spec(), m(half - 1 - band.uMax()), m(half - band.uMin()), m(p.buffers()), m(p.buffers() + band.length() * 3 / 4), false);
				continue;
			}
			// a town's canopies cover the building and the stairs, a great station's most of the platform
			final int length = band.length();
			final int share = p.scale() == StationScale.COMPACT ? length * 2 / 5 : p.grand() ? length * 4 / 5 : length * 3 / 5;
			// past the foot of a stair that comes down on this side too, so its end has posts of its own
			final int foot = bridged() && (both(band) || !flightRight(band)) ? p.bridgeAt() - p.bridge() - 14 : 0;
			final int from = Math.max(p.along(band.vTo()) + 2, Math.min(p.scale() == StationScale.COMPACT ? Math.min(foot, -p.hall() - 8) : foot, -share / 2));
			final int to = Math.min(p.along(band.vFrom()) - 2, Math.max(p.bridgeAt() + p.bridge() + 14, share / 2));
			look.canopy(m, p.spec(), m(from), m(to), m(band.uMin() + shift), m(band.uMax() + 1 + shift), true);
		}
	}

	/** Where a train shed's vaults come down: at the station's sides and on platforms between, no vault wider than a real one. */
	private double[] shedFeet() {
		final List<Double> feet = new ArrayList<>();
		final int shift = p.railway() - p.rail().buildingWidth();
		final int half = p.rails();
		final double first = p.head() ? half - railWidth(p) - 1 : near();
		final double last = p.head() ? half + 1 : p.front() - 1;
		feet.add(first);
		final List<Double> middles = new ArrayList<>();
		for (final TrackLayout.PlatformBand band : p.rail().platforms()) {
			// on an island's middle, or against the back of a platform beside another
			if (band.island() || band != p.rail().platforms().get(0) && band != p.rail().platforms().get(p.rail().platforms().size() - 1)) {
				final double middle = band.island() ? (band.uMin() + band.uMax() + 1) / 2.0 : band.trackLeft() ? band.uMax() : band.uMin();
				middles.add(p.head() ? half - middle : middle + shift);
			}
		}
		middles.sort(null);
		// a row of vaults or pitched roofs has one to every one or two platforms, a level roof columns on each
		final int spans = (int) Math.ceil((last - first) / (p.scheme().kind() == StationScheme.Kind.SCREEN && p.spec().shed() != ShedShape.MULTI_ARCH ? TWIN : p.spec().shed() == ShedShape.MULTI_ARCH || p.spec().shed() == ShedShape.GABLED ? 36.0 : p.spec().shed() == ShedShape.FLAT ? 30.0 : SPAN));
		for (int n = 1; n < spans; n++) {
			final double want = first + n * (last - first) / spans;
			final double near = middles.stream().min(java.util.Comparator.comparingDouble(x -> Math.abs(x - want))).orElse(last); // side platforms alone give nothing to stand on
			if (near > feet.get(feet.size() - 1) + 20 && near < last - 20) {
				feet.add(near);
			}
		}
		feet.add(last);
		return feet.stream().mapToDouble(DesignedSite::m).toArray();
	}
}
