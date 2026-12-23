package com.aureliatransit.architecture.station;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A real station built from its measurements at 1.5 blocks to the metre. Its platforms and tracks come from the same metres as
 * its buildings, so the railway fits the building rather than the building the railway. Each site says in its own comment what
 * was measured (OpenStreetMap outlines), what was scaled off photographs and what is an estimate.
 */
abstract class StationSite {

	/** A platform: metres along the front and from the street, and which of its two sides trains stop at (the nearer, the further; for a head station the left, the right). */
	record Deck(double a0, double a1, double d0, double d1, boolean near, boolean far) {
	}

	private final double a0;
	private final double a1;
	private final double d0;
	private final double d1;
	private final int low;
	private final int high;
	/** Metres from the street to the buffer stops of a head station; 0 for a through station. */
	private final double buffers;
	private final List<Deck> decks;

	StationSite(double a0, double a1, double d0, double d1, int low, int high, double buffers, Deck... decks) {
		this.a0 = a0;
		this.a1 = a1;
		this.d0 = d0;
		this.d1 = d1;
		this.low = low;
		this.high = high;
		this.buffers = buffers;
		this.decks = List.of(decks);
	}

	/** Buildings, ways up and roofs; the platforms are marked already. */
	abstract void build(RoomModel m, String name);

	/** Where a passenger comes from the street, for the walk that proves every room is reached: {@code a, d, floor}. */
	abstract double[] street();

	abstract RoomModel.Kit kit();

	/** The lowest row anything of it stands on. */
	int low() {
		return low;
	}

	/** The highest row anything of it reaches. */
	int high() {
		return high;
	}

	/** What the seed decides of its buildings, by name; empty for nothing. */
	String choice() {
		return "";
	}

	/** Blocks the rails lie over the street. */
	int rise() {
		return 0;
	}

	/** Whether its trains run under wires. */
	boolean wires() {
		return true;
	}

	boolean head() {
		return buffers > 0;
	}

	/** Whether its tracks end at buffers on the left of its building, as seen from its street, and lead away along its front: then every platform's {@code a1} is its end at the buffers. */
	boolean flank() {
		return false;
	}

	private RoomModel.Way way() {
		return head() ? RoomModel.Way.HEAD : flank() ? RoomModel.Way.TURNED : RoomModel.Way.THROUGH;
	}

	/** Puts its buildings into a plan. */
	void build(PlanState plan) {
		model(plan.spec).build(plan, way());
	}

	/** Whether a station is planned as one whole site: a real one from its measurements, any other its design fits. */
	static boolean covers(StationSpec spec) {
		return spec.real().measured() || DesignedSite.fits(spec) || ViaductSite.fits(spec) || UndergroundSite.fits(spec);
	}

	static StationSite of(StationSpec spec) {
		return spec.real().measured() ? of(spec.real(), spec.trackCount() / 2, spec.platformLength()) : spec.options().underground() ? UndergroundSite.of(spec)
				: spec.options().elevated() ? ViaductSite.of(spec) : DesignedSite.of(spec);
	}

	/** A real station; only those that {@link RealStation#resizes} take other islands and platforms ({@code length} in blocks) than their own. */
	private static StationSite of(RealStation station, int islands, int length) {
		return switch (station) {
			case UTRECHT_CENTRAAL -> new SiteUtrecht(islands, length / StationGeometry.BLOCKS_PER_METRE);
			case HAMBURG_HBF -> new SiteHamburg(islands, length / StationGeometry.BLOCKS_PER_METRE);
			case WOKING -> new SiteWoking();
			case AMSTERDAM_CENTRAAL -> new SiteAmsterdam();
			case MILANO_CENTRALE -> new SiteMilan();
			case FRANKFURT_HBF -> new SiteFrankfurt();
			case ZURICH_HB -> new SiteZurich();
			case PARIS_NORD -> new SiteParis();
			case MUMBAI_CSMT -> new SiteMumbai();
			case ST_PANCRAS -> new SiteStPancras();
			case SURBITON -> new SiteSurbiton();
			default -> throw new IllegalArgumentException(station + " has no measured site");
		};
	}

	RoomModel empty() {
		return new RoomModel(a0, a1, d0, d1, low, high);
	}

	TrackLayout layout() {
		final RoomModel m = new RoomModel(a0, a1, d0, d1, 0, 0);
		final List<TrackLayout.PlatformBand> bands = new ArrayList<>();
		final List<TrackLayout.Track> tracks = new ArrayList<>();
		final List<Deck> order = new ArrayList<>(decks);
		order.sort(head() ? Comparator.comparingDouble(Deck::a0).reversed() : flank() ? Comparator.comparingDouble(Deck::d0).reversed() : Comparator.comparingDouble(Deck::d0));
		final int zone = head() ? m.depth - m.i(buffers) : m.width;
		for (final Deck deck : order) {
			final Box box = way().box(m.i(deck.d0()), m.i(deck.d1()) - 1, m.k(deck.a0()), m.k(deck.a1()) - 1, 0, 0, m);
			final int uMin = box.uMin();
			final int uMax = box.uMax();
			final int vFrom = box.vMin();
			// trains stop an overrun short of the buffer stops, as at every other terminus; the floor beside it is carried on
			final int vTo = head() ? zone - 2 - StationGeometry.overrun(zone) : flank() ? box.vMax() - 1 - StationGeometry.overrun(zone) : box.vMax();
			// a head station is seen from its street, so its left is the plan's high side, as a turned one's far side is its low one
			final boolean lower = head() || flank() ? deck.far() : deck.near();
			final boolean upper = head() || flank() ? deck.near() : deck.far();
			final TrackLayout.Track last = tracks.isEmpty() ? null : tracks.get(tracks.size() - 1);
			if (lower && last != null && last.u() == uMin - StationGeometry.EDGE_OFFSET) {
				// one track with a platform on both sides
				tracks.set(tracks.size() - 1, new TrackLayout.Track(last.number(), last.u(), true, true));
			} else if (lower) {
				tracks.add(new TrackLayout.Track(tracks.size() + 1, uMin - StationGeometry.EDGE_OFFSET, false, true));
			}
			bands.add(new TrackLayout.PlatformBand(bands.size() + 1, uMin, uMax, lower, upper, vFrom, vTo, flank()));
			if (upper) {
				tracks.add(new TrackLayout.Track(tracks.size() + 1, uMax + StationGeometry.EDGE_OFFSET, true, false));
			}
		}
		return new TrackLayout(head() ? m.width : m.depth, zone, 0, tracks, bands, 0, head() ? m.i(buffers) : 0);
	}

	/** Where a passenger comes from the street, in the plan's columns, and a point towards the station: {@code u, floor, v, u, v}. */
	int[] entrance() {
		final RoomModel m = new RoomModel(a0, a1, d0, d1, 0, 0);
		final double[] street = street();
		final int i = m.i(street[1]);
		final int k = m.k(street[0]);
		return new int[]{way().u(i, k, m), (int) street[2], way().v(i, k, m), way().u(i + 10, k, m), way().v(i + 10, k, m)};
	}

	/**
	 * A railway of its own within the station, planned by the same passes as any other: its layout, how many platforms come before
	 * its first, and where its frame lies in the plan's: a cell {@code u, y, v} of it moved, or turned a quarter first where it runs {@code across}.
	 */
	record Line(TrackLayout layout, int after, boolean across, int du, int dy, int dv) {
	}

	/** The station's railways where it has several over each other; empty for one, the whole layout. */
	List<Line> lines() {
		return List.of();
	}

	/** The building stone and platform kit a site shares with the generator's looks. */
	abstract BuildingStyle look();

	abstract StationStyle style();

	/** Islands a real station is built over at most, where it {@link RealStation#resizes}. */
	private static final int MAX_ISLANDS = 10;

	/** The spec a real station is planned from: what the words may still choose is its name, facing, gates and block swaps. */
	static StationSpec.Builder spec(RealStation station) {
		return spec(station, null, null);
	}

	/** The same with the tracks and the length asked for ({@code null} for its own), where the station {@link RealStation#resizes}. */
	static StationSpec.Builder spec(RealStation station, Integer tracks, Integer length) {
		final int islands = tracks == null ? station.islands() : Math.max(1, Math.min(MAX_ISLANDS, (tracks + 1) / 2));
		final int blocks = length == null ? station.fullLength() : Math.max(RealStation.SHORTEST, Math.min(station.fullLength(), length));
		final StationSite site = of(station, islands, blocks);
		final TrackLayout layout = site.layout();
		final List<PlatformSpec> platforms = new ArrayList<>();
		int longest = StationSpec.MIN_LENGTH;
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			platforms.add(new PlatformSpec(band.island() ? PlatformSpec.Kind.ISLAND : PlatformSpec.Kind.SIDE,
					Math.max(StationSpec.MIN_WIDTH, Math.min(StationSpec.MAX_WIDTH, band.width())), 0, PlatformSpec.Roof.STATION));
			longest = Math.max(longest, band.length());
		}
		return StationSpec.builder().real(station).platforms(platforms).trackCount(layout.tracks().size()).platformWidth(StationSpec.DEFAULT_SIDE_WIDTH)
				.platformLength(station.resizes() ? blocks : Math.min(StationSpec.MAX_LENGTH, longest - 1)).terminus(site.head()).building(site.look()).style(site.style()).roof(RoofType.CANOPY).trackBed(TrackBed.GRAVEL)
				.operator(station.operator()).stepFree(true);
	}

	/** The whole model, proved: buildings round the marked platforms, clearances kept, rooms fitted out and railed. */
	RoomModel model(StationSpec spec) {
		final RoomModel m = empty();
		m.features(spec.features());
		m.openFares(spec.options().openFareLine());
		build(m, spec.name());
		final TrackLayout layout = layout();
		for (final TrackLayout.Track track : layout.tracks()) {
			if (head()) {
				final int k = m.width - 1 - track.u();
				m.clearance(layout.bay(track) ? m.i(buffers) : 0, m.depth - 1, k - 1, k + 1, 0, StationGeometry.ENVELOPE_HEIGHT - 1);
			} else {
				final int i = flank() ? m.depth - 1 - track.u() : track.u();
				m.clearance(i - 1, i + 1, 0, flank() ? layout.trackEnd(track) + 1 : m.width - 1, 0, StationGeometry.ENVELOPE_HEIGHT - 1);
			}
		}
		middles(m, spec);
		m.furnish(kit());
		final double[] street = street();
		m.guard(street[0], street[1], (int) street[2], "aurelia_transit_architecture:handrail");
		m.prove(street[0], street[1], (int) street[2]);
		for (final Deck deck : decks) {
			m.proveReached((deck.a0() + deck.a1()) / 2, head() ? buffers + 3 : (deck.d0() + deck.d1()) / 2, "platform at a" + deck.a0() + " d" + deck.d0());
		}
		return m;
	}

	/** The narrowest platform with seats along its middle, in cells, how far those stay from its ends, and from one set to the next. */
	private static final int SEATED = 9;
	private static final int ENDS = 12;
	private static final int BETWEEN = 24;
	/** How long a moving walkway is, in cells; a short platform has one down to half of it. */
	private static final int WALKWAY = 16;
	/** The narrowest platform with a moving walkway along each side of its middle. */
	private static final int SIDES = 11;

	/** Seats back to back along the middle of every platform wide enough to walk past them, clear of whatever stands on it; moving walkways first where they are asked for. */
	private void middles(RoomModel m, StationSpec spec) {
		final int start = StationSeed.benchStart(spec.seed(), StationPlanner.PLATFORM_COLOURS.size());
		final RoomModel.Kit kit = kit();
		final double cell = 1 / StationGeometry.BLOCKS_PER_METRE;
		for (final Deck deck : decks) {
			final double across = head() ? deck.a1() - deck.a0() : deck.d1() - deck.d0();
			if (Math.round(across / cell) < SEATED) {
				continue;
			}
			final double from = head() ? Math.max(deck.d0(), buffers) : deck.a0();
			final double to = head() ? deck.d1() : deck.a1();
			int n = 0;
			for (int length = WALKWAY; spec.travelators() && n == 0 && length >= WALKWAY / 2; length -= WALKWAY / 4) {
				for (double l = from + ENDS / 2 * cell; l <= to - (ENDS / 2 + length) * cell; l += cell) {
					final double a = head() ? (deck.a0() + deck.a1()) / 2 : l;
					final double d = head() ? l : (deck.d0() + deck.d1()) / 2;
					if (m.walkway(head() ? a - cell : a, head() ? d : d - cell, !head(), length) || Math.round(across / cell) >= SIDES && m.walkways(a, d, !head(), length)) {
						l += (length + (++n % 2 == 0 ? BETWEEN / 2 : 3)) * cell; // seats after every second
					}
				}
			}
			// in steps as long as the choice of a start, so another start is another row of seats
			int stands = 0;
			for (double l = from + (ENDS + start - 4) * cell; l <= to - ENDS * cell; l += StationSeed.BENCH_SPREAD * cell) {
				final double a = head() ? (deck.a0() + deck.a1()) / 2 : l;
				final double d = head() ? l : (deck.d0() + deck.d1()) / 2;
				// seats by turns with something to read or to buy
				final boolean stood = stands % 4 == 1 ? m.pillar(a, d, !head(), kit.counter())
						: stands % 4 == 3 && m.stall(a, d, !head(), kit, "aurelia_transit_architecture:shop_shelf_" + (stands % 8 == 3 ? "news" : "snacks"))
						|| m.screen(a, d, !head(), kit.counter(), kit.bench());
				if (stood) {
					stands++;
					l += StationSeed.BENCH_SPREAD * cell;
				}
			}
		}
	}

	/** Marks the platforms' floors; a site calls it once its buildings stand, before it cuts doors and stairs through them. */
	void platforms(RoomModel m) {
		for (final Deck deck : decks) {
			if (head()) {
				// the plan lays a platform from its buffers on; between the concourse and there it is the concourse's floor
				m.paving(m.rect(deck.a0(), deck.a1(), deck.d0(), buffers), 0, "aurelia_transit_architecture:metro_granite_floor");
			}
			m.platform(m.i(head() ? buffers : deck.d0()), m.i(deck.d1()) - 1, m.k(deck.a0()), m.k(deck.a1()) - 1);
		}
	}
}
