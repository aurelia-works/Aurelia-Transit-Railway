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

	/** Blocks of a window bay along the front, and of the wall between two. */
	private static final int BAY = 6;
	private static final int FORECOURT = 15;
	/** Blocks a small island station's stair hall is wide: a flight, its landing and its foot between lined walls. */
	private static final int STAIR_ROOM = 18;
	/** The footbridge's floor and roof, and the subway's floor and the roof over it. */
	private static final int UP = 7;
	private static final int BRIDGE_TOP = 13;
	private static final int DOWN = -8;
	/** The widest arch a train shed is given, as wide as the greatest real ones (St Pancras and Hamburg span 73 metres). */
	private static final double SPAN = 112;
	/** How long a waiting room on a platform is. */
	private static final int ROOM = 14;

	/** What a design is drawn from; all lengths in blocks. */
	private record Plan(StationSpec spec, StationLook look, TrackLayout rail, StationScale scale, Crossing crossing, int hall, int deep, int left, int right, int end,
			int hallTop, int wingTop, int bridge, int bridgeAt, int x0, int x1, int back, int front) {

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
			return (rail.platformLength() + 1) / 2 - 1 - v;
		}

		boolean grand() {
			return scale == StationScale.GRAND;
		}
	}

	private final Plan p;
	private final StationLook look;

	private DesignedSite(Plan p) {
		super(m(p.x0()), m(p.x1()), m(-FORECOURT - Forecourt.depth(p.spec())), m(p.front()), p.crossing() == Crossing.SUBWAY || !linked(p).isEmpty() ? DOWN - 1 : 0, StationLook.HIGHEST, p.head() ? m(p.buffers()) : 0, decks(p));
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
			final int hall = grand ? Math.min(24, half / 2) : city ? 13 : spec.hub() ? 8 : 9;
			final int end = grand && half - hall >= 5 * BAY ? 2 * BAY + 2 : 0;
			// whole bays between the hall and the end pavilions; what is left over goes to the pavilions or the hall
			final int wing = (half - hall - end) / BAY * BAY;
			final int spare = half - hall - end - wing;
			final int side = Math.max(half, (railWidth + 1) / 2 + 2);
			final int deep = grand ? 28 : city ? 18 : 13;
			final int back = grand ? 20 : city ? 15 : 12;
			int length = StationGeometry.builtLength(spec.platformLength());
			while (length + 2 > 0 && length - 2 - StationGeometry.overrun(length + 3) + 1 - 0 < StationGeometry.builtLength(spec.platformLength())) {
				length++;
			}
			return new Plan(spec, look, rail, scale, Crossing.NONE, hall + spare, deep, wing, wing, end, look.hallTop(scale, hall + spare, false), look.wingTop(scale), 0, 0,
					-side - 4, side + 4, back, deep + back + length);
		}
		final boolean over = spec.footbridge() || !spec.underpass() && look.overTracks();
		final Crossing crossing = rail.platforms().size() == 1 && beside ? Crossing.NONE : !grand && !city ? beside ? Crossing.BESIDE : Crossing.STAIR_HALL
				: over ? Crossing.GALLERY : Crossing.SUBWAY;
		final int room = rail.platformLength() - 4;
		// a mezzanine is a footbridge as wide as a concourse
		final int bridge = spec.mezzanine() ? grand ? 8 : 6 : grand ? 6 : city ? 5 : 3;
		final boolean inHall = crossing == Crossing.GALLERY || crossing == Crossing.SUBWAY;
		final int hall = grand ? inHall ? 21 : 18 : city ? inHall ? 17 : 12 : 8;
		int end = grand && room >= 2 * hall + 10 * BAY ? 2 * BAY + 2 : 0;
		int bays = grand ? 9 : city ? 5 : 3;
		final int extra = crossing == Crossing.BESIDE ? 6 + 2 * bridge : crossing == Crossing.STAIR_HALL ? STAIR_ROOM + 1 : 0;
		while (bays > 2 && 2 * (hall + end + bays * BAY) + extra > Math.min(room, StationScale.GRAND_SPAN)) {
			bays--;
		}
		final int left = bays * BAY;
		final int half = (rail.platformLength() + 1) / 2;
		int right = left - (grand || city || bays < 3 ? 0 : BAY);
		// stairs beside the building come up inside the length of short platforms, before a room does
		while (crossing == Crossing.BESIDE && right > 0 && hall + right + 6 + 2 * bridge + 1 > half) {
			right -= BAY;
		}
		final int deep = grand ? 30 : city ? 20 : 13;
		final int at = crossing == Crossing.BESIDE ? hall + right + 6 + bridge : crossing == Crossing.STAIR_HALL ? hall + 5 : 0;
		final int reach = Math.max(hall + right + end + extra, crossing == Crossing.BESIDE ? at + bridge + 14 : 0);
		return new Plan(spec, look, rail, scale, crossing, hall, deep, left, right, end, look.hallTop(scale, hall, crossing == Crossing.GALLERY), look.wingTop(scale), bridge, at,
				-Math.max(half, hall + left + end + 3), Math.max(half, reach + 3), 0, deep + (beside ? 0 : 2) + railWidth + 2);
	}

	/** Blocks from the middle of a hub's front to where its building ends, a walk short of the clearance of the track running past. */
	private static int between(TrackLayout rail) {
		return (rail.width() + 1) / 2 - (rail.tracks().get(0).u() + StationGeometry.ENVELOPE_HALF_WIDTH + 1) - 3;
	}

	/** The size of a hub's building: what the words ask for, or the greatest that has room between its through tracks. */
	static StationScale hubScale(StationSpec spec) {
		final int half = between(StationGeometry.railway(spec));
		final StationScale most = half >= 40 ? StationScale.GRAND : half >= 13 + 2 * BAY ? StationScale.CITY : StationScale.COMPACT;
		return spec.buildingScale().compareTo(most) > 0 ? most : spec.buildingScale();
	}

	/** Half the width of the ground before the building. */
	private int apron(int edge) {
		return p.spec().hub() ? between(p.rail()) + 1 : edge + 3;
	}

	private static Deck[] decks(Plan p) {
		final List<Deck> decks = new ArrayList<>();
		final int shift = p.head() ? 0 : p.rail().buildingWidth();
		final int half = (railWidth(p) + 1) / 2;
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
			final int shift = m.width - 1 - m.k(m((railWidth(p) + 1) / 2 - 1));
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
		return new double[]{0, m(-FORECOURT - Forecourt.depth(p.spec()) + 3), 0};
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
		final int[] towers = look.towers(p.scale(), p.hall());
		final List<boolean[]> towerOutlines = new ArrayList<>();
		for (final int s : towers) {
			// a corner of the hall open to its own height, lit from the top
			final boolean[] tower = tower(m, s);
			towerOutlines.add(tower);
			m.mass(tower, look.skin(), look.towerTop(p.scale(), p.hallTop()), look.spire(m(look.towerWide(p.scale()) / 2.0)), storey(0, room((s < 0 ? "left" : "right") + " tower", Use.PLAIN, null)));
		}
		final boolean[] hall = box(m, -p.hall(), p.hall(), -look.proud(p.scale()), p.deep());
		m.mass(hall, look.skin(), p.hallTop(), look.hallRoof(p.scale(), m(p.hall()), m(-look.proud(p.scale())), m(p.deep())), storey(0, room("booking hall", Use.HALL, null)));
		final int stairHall = p.crossing() == Crossing.STAIR_HALL ? STAIR_ROOM : 0;
		final boolean[] stairs = stairHall > 0 ? box(m, p.hall() - 1, p.hall() + stairHall, 0, p.deep()) : null;
		if (stairs != null) {
			m.mass(stairs, look.skin(), BRIDGE_TOP + 1, look.towerRoof(m(stairHall / 2.0)), storey(0, room("stair hall", Use.PASSAGE, null)));
		}
		final List<boolean[]> wings = new ArrayList<>();
		for (final int s : new int[]{-1, 1}) {
			wings.addAll(rooms(m, s, p.hall() + (s > 0 ? stairHall : 0), s < 0 ? p.left() : p.right()));
		}
		final int edge = p.hall() + Math.max(p.left(), p.right() + stairHall) + p.end();
		final int apron = apron(edge);
		m.paving(box(m, -apron, apron, 1 - FORECOURT - Forecourt.depth(p.spec()), p.spec().hub() ? 1 : p.deep()), 0, look.paving());
		Forecourt.build(m, p.spec(), m.i(m(-FORECOURT)), Math.max(0, m.k(m(-apron))), Math.min(m.width, m.k(m(apron))) - 1, m.k(0), 0);
		if (p.spec().features().square()) {
			m.square(m(-apron), m(apron), m(1 - FORECOURT), 0, 0, 0, p.hall() + stairHall + 3);
		}
		if (p.head()) {
			concourse(m);
		}
		if (p.spec().hub()) {
			// a low wall between the square and the tracks running past it, closed against the building's corners
			for (final int s : new int[]{-1, 1}) {
				final double from = m(s < 0 ? -apron - 1 : apron);
				m.flank(from, from + m(1), m(1 - FORECOURT - Forecourt.depth(p.spec())), m(2), 2, s < 0 ? Side.RIGHT : Side.LEFT, look.skin());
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
			final int rail = (railWidth(p) + 1) / 2;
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
				gallery(m);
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
		look.front(m, name, new StationLook.Front(p.scale(), p.hall(), p.deep(), p.hallTop(), p.wingTop(), hall, wings, p.left(), p.right(), stairHall, p.end(), towers,
				towerOutlines, p.crossing() == Crossing.GALLERY));
		if (stairs != null) {
			look.block(m, stairs);
		}
		gateLine(m);
		m.overGates(kit());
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
		return Math.max(p.x0() + 1, 1 - (p.rail().platformLength() + 1) / 2);
	}

	private int shedTo() {
		return Math.min(p.x1() - 1, (p.rail().platformLength() + 1) / 2 - 1);
	}

	/** The row a train shed's near wall stands on: the building's own back wall. */
	private int near() {
		return p.deep() - 1;
	}

	private boolean[] tower(RoomModel m, int s) {
		final int wide = look.towerWide(p.scale());
		return wing(m, s, p.hall() - wide, p.hall(), look.towerFrom(p.scale()), look.towerFrom(p.scale()) + wide);
	}

	/** One wing: its rooms in the order passengers need them going out from the hall. Returns its outlines. */
	private List<boolean[]> rooms(RoomModel m, int s, int from, int wide) {
		final List<boolean[]> outlines = new ArrayList<>();
		final String side = s < 0 ? "left " : "right ";
		final int bays = wide / BAY;
		final int to = from + wide;
		final boolean last = p.end() == 0;
		final int front = p.grand() ? 8 : 0;
		final int rear = p.grand() ? look.wingTop(StationScale.CITY) : p.wingTop();
		if (bays > 0) {
			if (p.grand()) {
				// a public gallery along the front, the rooms behind it under a lower roof that lets light in over them
				final boolean[] arcade = wing(m, s, from - 1, to, 0, front + 1);
				m.mass(arcade, look.skin(), p.wingTop(), look.wingRoof(p.scale(), m(front + 1), 0), storey(0, room(side + "gallery", Use.PASSAGE, null)));
				outlines.add(arcade);
			}
			final boolean[] range = wing(m, s, from - 1, to, front, p.deep());
			final List<Lot> programme = programme(s, bays);
			final RoomModel.Part[] parts = new RoomModel.Part[programme.size()];
			int at = 0;
			for (int n = 0; n < parts.length; n++) {
				final Lot lot = programme.get(n);
				at += lot.bays();
				parts[n] = room(side + lot.name(), lot.use(), n == parts.length - 1 ? null : wing(m, s, 0, from + at * BAY, front - 1, p.deep() + 1));
			}
			m.mass(range, look.skin(), rear, p.grand() ? look.rearRoof() : look.wingRoof(p.scale(), m(p.deep()), 0), storey(0, parts));
			outlines.add(range);
		}
		if (!last) {
			final boolean[] pavilion = wing(m, s, to - 1, to + p.end(), -1, p.deep());
			m.mass(pavilion, look.skin(), p.wingTop() + 3, look.endRoof(m(p.end())), storey(0, room(side + (s < 0 ? "restaurant" : "bookshop"), s < 0 ? Use.CAFE : Use.SHOP, null)));
			outlines.add(pavilion);
		}
		return outlines;
	}

	/** A room of a wing and how many window bays it takes. */
	private record Lot(String name, Use use, int bays) {
	}

	/** What a wing holds, nearest the hall first: tickets on one side, waiting on the other, then what a longer wing has room for. */
	private List<Lot> programme(int s, int bays) {
		return java.util.Arrays.stream(lots(s, bays)).filter(lot -> lot.bays() > 0).toList();
	}

	private static Lot[] lots(int s, int bays) {
		if (s < 0) {
			return bays <= 2 ? new Lot[]{new Lot("ticket office", Use.TICKETS, bays)}
					: bays <= 3 ? new Lot[]{new Lot("ticket office", Use.TICKETS, 2), new Lot("staff room", Use.OFFICE, bays - 2)}
					: bays <= 5 ? new Lot[]{new Lot("ticket office", Use.TICKETS, 2), new Lot("staff room", Use.OFFICE, 1), new Lot("coffee shop", Use.CAFE, bays - 3)}
					: new Lot[]{new Lot("travel centre", Use.TICKETS, 3), new Lot("staff room", Use.OFFICE, 1), new Lot("coffee shop", Use.CAFE, 2), new Lot("food shop", Use.SHOP, bays - 6)};
		}
		return bays <= 1 ? new Lot[]{new Lot("waiting room", Use.WAITING, bays)}
				: bays <= 3 ? new Lot[]{new Lot("waiting room", Use.WAITING, bays - 1), new Lot("toilets", Use.TOILETS, 1)}
				: bays <= 5 ? new Lot[]{new Lot("waiting room", Use.WAITING, 2), new Lot("toilets", Use.TOILETS, 1), new Lot("newsagent", Use.SHOP, bays - 3)}
				: new Lot[]{new Lot("waiting room", Use.WAITING, 3), new Lot("toilets", Use.TOILETS, 1), new Lot("newsagent", Use.SHOP, 2), new Lot("chemist", Use.SHOP, bays - 6)};
	}

	@Override
	String choice() {
		return "towers " + java.util.Arrays.toString(look.towers(p.scale(), p.hall())) + look.choice();
	}

	/** The middle cell of a wing's bay, the mirror of the other side's. */
	private static double middle(int s, int from, int bay) {
		return m(s < 0 ? -from - (bay + 1) * BAY + 3 : from + bay * BAY + 2);
	}

	/** Every room's door, from where its passengers come: the hall before the gates, the hall behind them, the gallery, the street. */
	private void doors(RoomModel m) {
		final int stairHall = p.crossing() == Crossing.STAIR_HALL ? STAIR_ROOM : 0;
		final int front = p.grand() ? 8 : 0;
		for (final int s : new int[]{-1, 1}) {
			final int from = p.hall() + (s > 0 ? stairHall : 0);
			final int bays = (s < 0 ? p.left() : p.right()) / BAY;
			if (bays == 0) {
				continue;
			}
			final boolean tower = java.util.Arrays.stream(look.towers(p.scale(), p.hall())).anyMatch(t -> t == s);
			if (p.grand()) {
				// past the foot of a tower, where there is one
				m.cutAcross(m(s * from), m(tower ? front - 3 : front / 2.0 + .5), arch(tower ? 3 : 4, 1, tower ? 4 : 6, tower ? Head.FLAT : look.head()));
			}
			int at = 0;
			String before = "";
			for (final Lot lot : programme(s, bays)) {
				final double wall = m(s * (from + at * BAY));
				final boolean waits = lot.use() == Use.WAITING;
				if (at == 0) {
					// tickets are sold before the gates, trains are waited for behind them
					m.cutAcross(wall, m(waits ? p.deep() - 4 : front + (tower ? 5 : 4)), door(3, 1, 3));
					if (lot.use() == Use.TICKETS && !p.grand()) {
						m.ticketWindows(wall, m(p.deep() / 2.0 + 2), 3, 0, s < 0 ? Side.LEFT : Side.RIGHT);
					}
				} else if (lot.use() == Use.TOILETS && before.equals("waiting room") || lot.use() == Use.OFFICE) {
					m.cutAcross(wall, m(p.deep() - 4), door(2, 1, 3));
				} else {
					// off the gallery of a great station, off the street at a smaller one
					m.cut(middle(s, from, at), m(front), door(3, 1, 4));
				}
				// unless the footbridge's stair comes down against the wall there
				if (waits && p.beside() && onPlatform(s * (from + (at + 1) * BAY)) && !(s > 0 && p.crossing() == Crossing.BESIDE && p.bridgeAt() - p.bridge() - 12 < from + at * BAY + 5)) {
					m.cut(middle(s, from, at), m(p.deep()), door(3, 1, 4));
				}
				if (lot.use() == Use.SHOP || lot.use() == Use.CAFE) {
					final double near = s * (from + at * BAY);
					final double far = s * (from + (at + lot.bays()) * BAY);
					look.shopfront(m, m(Math.min(near, far)), m(Math.max(near, far)), m(front), at + (s < 0 ? 0 : 1), !p.grand());
				}
				if (p.grand() && lot.use() == Use.TICKETS) {
					m.cut(middle(s, from, at + 1), m(front), door(3, 1, 4));
				}
				before = lot.name();
				at += lot.bays();
			}
			if (p.end() > 0) {
				m.cutAcross(m(s * (from + bays * BAY)), m(front / 2.0 + .5), door(4, 1, 5));
			}
		}
		if (p.beside() || p.head()) {
			final int half = p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.SUBWAY ? p.bridge() - 1 : p.hall() - 4;
			if (p.head()) {
				m.row(m(-half), m(half), m(p.deep()), m(7), opening(Math.min(8, p.hallTop() - 3)));
			} else {
				final TrackLayout.PlatformBand band = p.rail().platforms().get(0);
				m.rowWhereWhole(m(Math.max(-half, p.along(band.vTo()))), m(Math.min(half, p.along(band.vFrom()) + 1)), m(p.deep()), m(5), door(3, 1, 4)); // a short platform's stair stands before some
			}
		}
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
			final int half = p.hall() + p.left() + p.end();
			m.gates(m(-half), m(half), m(p.buffers() - 7), 0, Math.max(4, 3 * p.rail().platforms().size()));
			return;
		}
		m.gates(m(-p.hall()), m(p.hall()), m(p.deep() - 2 - (p.crossing() == Crossing.GALLERY || p.crossing() == Crossing.SUBWAY ? rows() + 4 : 4)), 0, p.grand() ? 10 : p.scale() == StationScale.CITY ? 6 : 4);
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

	/** One flight in the stair hall of a small island station, along its back wall, and a lift beside it. */
	private void stairHall(RoomModel m) {
		final int from = p.hall();
		final int back = p.deep() - 2;
		m.cutAcross(m(from), m(back - 2), door(3, 1, 3));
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
		m.mass(box(m, at - half, at + half, from, to), made.skin(), made.top(), made.roof(), storey(UP, room("footbridge", Use.PASSAGE, null)));
		for (int n = 0; n < bands.size(); n++) {
			if (n == 0 && p.beside() && p.crossing() != Crossing.BESIDE) {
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
		int done = p.beside() && p.crossing() != Crossing.BESIDE ? p.deep() : from;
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
		// glass that follows the steps down on both sides
		for (int t = 1; t <= 9; t++) {
			if (t % 4 != 3) {
				final int step = t < 3 ? UP : UP + 2 - t;
				for (final double wall : new double[]{slot[0], slot[1] - 1}) {
					final boolean shed = p.spec().roof() == RoofType.HALL;
					if (wall >= p.front() - 3 && shed || wall <= p.deep() + 1 && (shed || (s > 0 ? x + t : x - t - 1) < p.hall() + p.right() + p.end())) {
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
		}
		for (int n = -1; n < bands.size(); n++) {
			if (n == 0 && p.beside()) {
				continue;
			}
			final double[] slot = n < 0 ? new double[]{0, 0, 0, flight()} : slot(bands.get(n), shift);
			final int cells = (int) slot[3];
			final double row = m(n < 0 ? middle : slot[0] + 1 + cells / 2);
			final String name = n < 0 ? "hall stair" : "platform stair " + (n + 1);
			m.shaft(name + " right", m(g - 1), row, Side.RIGHT, DOWN, 0, cells, skin, look.steps(), p.spec().escalators());
			if (n >= 0 && p.spec().stepFree() && (!p.grand() || !bands.get(n).island())) {
				// where a lift in the middle would stand in the way, it takes the second flight's place
				m.lift(m(-g), m(Math.min(slot[2] - 1, to - 4)), Side.RIGHT, look.lift(), look.stone(), look.cap(), DOWN, 0);
				continue;
			}
			m.shaft(name + " left", m(-g), row, Side.LEFT, DOWN, 0, cells, skin, look.steps(), p.spec().escalators());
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
		final List<TrackLayout.PlatformBand> free = p.beside() && passageAt(p) + PASSAGE > -p.hall() - p.left() - p.end() ? bands.subList(1, bands.size()) : bands;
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
		final int half = p.hall() + p.left() + p.end();
		final int top = p.grand() ? 14 : p.scale() == StationScale.CITY ? 11 : 9;
		final boolean[] outline = box(m, -half, half, p.deep() - 1, p.buffers() - 1);
		m.mass(outline, look.skin(), top, flat(1), storey(0, room("concourse", Use.HALL, null)));
		m.skylight(box(m, -half + 6, half - 6, p.deep() + 4, p.buffers() - 5), top, "minecraft:glass");
		m.paving(box(m, -half, half, p.buffers() - 1, p.buffers()), 0, look.paving());
		final int rail = (railWidth(p) + 1) / 2;
		for (final TrackLayout.PlatformBand band : p.rail().platforms()) {
			// the part of the platform that is behind the concourse; the last ones of a hub reach out past it
			final int from = Math.max(rail - band.uMax() - 1, 2 - half);
			final int to = Math.min(rail - band.uMin(), half - 2);
			final int wide = Math.min(9, to - from - 2) / 2 * 2 + 1;
			m.cut(m((from + to) / 2.0), m(p.buffers() - 1), arch(wide, 1, Math.min(top - 3, 7), look.head()));
		}
		look.concourse(m, outline);
	}

	/** A glazed waiting room on every island wide enough to pass it on both sides, and on a long one a buffet: past the foot of the stairs, or a little way down from the buffers. */
	private void waitingRooms(RoomModel m) {
		final int shift = p.railway() - p.rail().buildingWidth();
		final int half = (railWidth(p) + 1) / 2;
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
				final int half = (railWidth(p) + 1) / 2;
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
		final int half = (railWidth(p) + 1) / 2;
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
		final int spans = (int) Math.ceil((last - first) / (p.spec().shed() == ShedShape.MULTI_ARCH || p.spec().shed() == ShedShape.GABLED ? 36.0 : p.spec().shed() == ShedShape.FLAT ? 30.0 : SPAN));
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
