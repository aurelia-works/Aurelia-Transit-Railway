package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.ArrayList;
import java.util.List;

/**
 * A station nobody has built whose railway runs over the street: tracks and platforms on a viaduct, of brick arches or of concrete
 * frames as its {@link StationLook} has it, and under its middle the booking hall. A passenger comes in from the street in front,
 * passes the gates to the right for the stairs or to the left for the lifts, and comes up in the middle of a platform. Shops stand in
 * the arches further out.
 *
 * <p>Laid out like {@link DesignedSite}: blocks from the middle ({@code x}) and from the viaduct's face to the street ({@code i}).
 */
final class ViaductSite extends StationSite {

	private static final int FORECOURT = 15;
	/** Blocks from one pier to the next. */
	private static final int BAY = 12;
	/** Half of a great station's hall across the tracks. */
	private static final int CROSS = 30;
	/** Room behind the viaduct for a footway. */
	private static final int BEHIND = 6;
	/** Blocks of counter in the ticket office. */
	private static final int OFFICE = 7;
	/** From the hall's end walls to the gates. */
	private static final int PAID = 7;

	private final StationSpec spec;
	private final StationLook look;
	private final TrackLayout rail;
	private final StationScale scale;
	/** Blocks across the viaduct, parapets included, and the street under it, whose paving takes the place of the ground's top layer. */
	private final int wide;
	private final int street;
	private final int hall;
	/** The middle and the ends of the platforms, from the middle of the hall. */
	private final int shift;
	private final int left;
	private final int right;

	private ViaductSite(StationSpec spec, TrackLayout rail, int wide) {
		super(m(-half(rail) - 1 + shift(spec, rail)), m(half(rail) + 1 + shift(spec, rail)), m(-FORECOURT - Forecourt.depth(spec)), m(wide + BEHIND), -spec.options().deckRise() - 2, StationLook.HIGHEST, 0, decks(rail, shift(spec, rail)));
		this.spec = spec;
		this.rail = rail;
		this.wide = wide;
		look = StationLook.of(spec);
		scale = size(spec, rail);
		street = -spec.options().deckRise() - 1;
		hall = hall(scale, rail);
		shift = shift(spec, rail);
		left = shift - half(rail);
		right = shift + half(rail);
	}

	private static int hall(StationScale scale, TrackLayout rail) {
		return Math.min(half(rail) - 18, scale == StationScale.GRAND ? 24 : scale == StationScale.CITY ? 19 : 15);
	}

	/**
	 * How far the middle of the platforms lies to the right of the hall's: a street seldom passes under the middle of a station. As far
	 * as leaves a bay of arches past the stairs and the lifts, and not at all where a second line's box is laid out from the hall.
	 */
	private static int shift(StationSpec spec, TrackLayout rail) {
		if (spec.options().lowerTracks() > 0) {
			return 0;
		}
		final int slack = half(rail) - hall(size(spec, rail), rail) - spec.options().deckRise() - 1 - 8 - 2 * BAY;
		return StationScheme.slide(spec, Math.max(0, Math.min(slack, half(rail) / 2)));
	}

	static boolean fits(StationSpec spec) {
		final StationOptions o = spec.options();
		if (!o.elevated() || spec.isAirport() || spec.real() != RealStation.NONE || spec.hub() || o.underground() || o.deepStation() || !o.drawn().isEmpty() || !o.shapes().isEmpty()) {
			return false;
		}
		final TrackLayout rail = railway(spec);
		return spec.platformLength() >= 60 && rail.platforms().stream().allMatch(band -> band.width() >= (band.island() ? 7 : 6));
	}

	/** Its tracks and platforms alone: the building stands under them and takes no room beside them. */
	private static TrackLayout railway(StationSpec spec) {
		return StationGeometry.railway(spec.hasBuilding() ? spec.toBuilder().building(BuildingStyle.NONE).build() : spec);
	}

	static ViaductSite of(StationSpec spec) {
		final TrackLayout rail = railway(spec);
		return new ViaductSite(spec, rail, across(rail) + 2);
	}

	/** The size the words give its building, or more where its trains bring more passengers than that. */
	private static StationScale size(StationSpec spec, TrackLayout rail) {
		final int platforms = rail.platforms().size();
		final StationScale least = platforms > 2 && spec.platformLength() >= 240 ? StationScale.GRAND : platforms > 1 ? StationScale.CITY : StationScale.COMPACT;
		return spec.buildingScale().compareTo(least) > 0 ? spec.buildingScale() : least;
	}

	private static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	private static int half(TrackLayout rail) {
		return (rail.platformLength() + 1) / 2;
	}

	/** Columns of the railway, its outer tracks' cess included. */
	private static int across(TrackLayout rail) {
		return rail.width();
	}

	/** A column along the platforms as blocks from the middle. */
	private static int along(TrackLayout rail, int v) {
		return half(rail) - 1 - v;
	}

	private static Deck[] decks(TrackLayout rail, int shift) {
		return rail.platforms().stream().map(band -> new Deck(m(shift + along(rail, band.vTo())), m(shift + along(rail, band.vFrom()) + 1), m(1 + band.uMin()), m(2 + band.uMax()), band.trackLeft(), band.trackRight()))
				.toArray(Deck[]::new);
	}

	@Override
	int rise() {
		return -street;
	}

	@Override
	TrackLayout layout() {
		final RoomModel m = empty();
		final int shift = m.i(m(1));
		final List<TrackLayout.Track> tracks = new ArrayList<>();
		for (final TrackLayout.Track track : rail.tracks()) {
			tracks.add(new TrackLayout.Track(track.number(), track.u() + shift, track.platformLeft(), track.platformRight()));
		}
		final List<TrackLayout.PlatformBand> bands = new ArrayList<>();
		for (final TrackLayout.PlatformBand band : rail.platforms()) {
			bands.add(new TrackLayout.PlatformBand(band.number(), band.uMin() + shift, band.uMax() + shift, band.trackLeft(), band.trackRight(), row(m, band.vFrom()), row(m, band.vTo()),
					rail.terminus() || band.deadEnd())); // at buffers on the deck, as at a through station's bays
		}
		return new TrackLayout(m.depth, m.width, 0, tracks, bands, 0, 0);
	}

	/**
	 * The row a second line's box crosses under the viaduct on, by its middle: left of the booking hall and its lifts, moved on until no
	 * pier stands on the stairs that come up from its platforms.
	 */
	int crossing(TrackLayout box) {
		final RoomModel m = empty();
		final int pier = look.arched() ? 3 : 2;
		final int from = -hall - 8 - box.width() / 2;
		int best = from;
		int least = Integer.MAX_VALUE;
		for (int x = from; x > from - BAY; x--) {
			int blocked = 0;
			for (final TrackLayout.PlatformBand band : box.platforms()) {
				final List<Integer> stairs = StationLayout.stairColumns(band);
				for (int u = stairs.get(0) - 1; u <= stairs.get(stairs.size() - 1) + 1; u++) {
					// the box's columns run the other way to the viaduct's rows; a pier beside the steps is only second best
					blocked += Math.floorMod(x + u - (box.width() - 1) / 2 + pier / 2, BAY) < pier ? stairs.contains(u) ? 100 : 1 : 0;
				}
			}
			if (blocked < least) {
				least = blocked;
				best = x;
			}
		}
		return m.width - 1 - m.k(m(best));
	}

	private int row(RoomModel m, int v) {
		return m.width - 1 - m.k(m(shift + along(rail, v)));
	}

	@Override
	double[] street() {
		return new double[]{0, m(-FORECOURT - Forecourt.depth(spec) + 3), street};
	}

	@Override
	boolean wires() {
		return spec.features().overheadLine();
	}

	@Override
	String choice() {
		return "platforms " + shift + look.choice(true);
	}

	@Override
	BuildingStyle look() {
		return spec.building();
	}

	@Override
	StationStyle style() {
		return spec.style();
	}

	@Override
	RoomModel.Kit kit() {
		return look.kit();
	}

	private static boolean[] box(RoomModel m, double x0, double x1, double i0, double i1) {
		return m.rect(m(x0), m(x1), m(i0), m(i1));
	}

	@Override
	void build(RoomModel m, String name) {
		m.stringer(look.skin().trim());
		final int out = scale == StationScale.COMPACT ? 6 : 9;
		if (out > 0) {
			// the entrance stands out from the viaduct and up past its parapet, so the station is seen along the street
			m.mass(box(m, -hall + 5, hall - 5, -out, 0), look.skin(), 5, look.entranceRoof(m(hall - 5), m(-out), m(0)), storey(street, room("entrance hall", Use.HALL, null)));
		}
		final int free = hall - PAID - 1;
		// the clerks' room against the back wall, its windows to the hall
		m.mass(box(m, -free, 1 - free + OFFICE, wide - 8, wide - 1), look.tunnel(), street + 5, flat(0), storey(street, room("ticket office", Use.OFFICE, null)));
		m.mass(box(m, -hall, hall, 0, wide), look.skin(), -2, flat(0), storey(street, room("booking hall", Use.HALL, null)));
		final List<boolean[]> shops = shops(m);
		m.paving(box(m, left - 4, right + 4, 1 - FORECOURT - Forecourt.depth(spec), wide + BEHIND), street, look.paving());
		Forecourt.build(m, spec, m.i(m(-FORECOURT)), Math.max(0, m.k(m(left - 4))), Math.min(m.width, m.k(m(right + 4))) - 1, m.k(0), street);
		if (spec.features().square()) {
			m.square(m(left - 4), m(right + 4), m(1 - FORECOURT), 0, 0, street, hall + 3);
		}
		platforms(m);
		ways(m);
		m.viaduct(m(wide), street, BAY, look.arched(), look.skin());
		if (look.arched()) {
			m.buttresses(m(wide), street, BAY, look.skin().wall(), look.stone());
		}
		fronts(m, name, out, shops);
		m.overGates(kit());
		roofs(m);
	}

	/** Rooms in the arches past the stairs and the lifts: what lives under a viaduct. */
	private List<boolean[]> shops(RoomModel m) {
		final List<boolean[]> out = new ArrayList<>();
		final String[][] names = {{"flower shop", "bicycle repair", "bakery"}, {"coffee shop", "locksmith", "bookshop"}};
		final Use[][] uses = {{Use.SHOP, Use.SHOP, Use.SHOP}, {Use.CAFE, Use.SHOP, Use.SHOP}};
		final int deep = Math.min(wide, 18);
		// a second line's stairs come up in the bays on the left
		for (final int s : spec.options().lowerTracks() > 0 ? new int[]{1} : new int[]{-1, 1}) {
			// whole bays, between the middles of two piers
			int bay = (hall + (s < 0 ? 8 : -street + 8)) / BAY + 1;
			for (int n = 0; n < 3 && (bay + 1) * BAY <= (s < 0 ? -left : right) - 4; n++, bay++) {
				final boolean[] shop = s < 0 ? box(m, -(bay + 1) * BAY + 1, -bay * BAY, 0, deep) : box(m, bay * BAY + 1, (bay + 1) * BAY, 0, deep);
				m.mass(shop, look.skin(), -2, flat(0), storey(street, room(names[s < 0 ? 0 : 1][n], uses[s < 0 ? 0 : 1][n], null)));
				out.add(shop);
				m.cut(m(s < 0 ? -bay * BAY - 6 : bay * BAY + 6), 0, new Cut(7, street + 1, -street - 4, 3, look.head(), true, 0));
			}
		}
		return out;
	}

	/** The gates across both ends of the hall, stairs up past the right ones and lifts past the left ones. */
	private void ways(RoomModel m) {
		m.gatesAcross(m(hall - PAID), m(0), m(wide), street, Math.max(4, 3 * rail.platforms().size()));
		final String all = TrackLayout.platformsText(rail.platforms().stream().flatMap(band -> rail.platformNumbers(band).stream()).toList());
		m.over(m(hall - PAID), m(wide / 2.0), street, Side.LEFT, 5, "UP:" + all);
		m.over(m(hall - PAID), m(wide / 2.0), street, Side.RIGHT, 5, "NONE:Way out");
		if (spec.stepFree()) {
			m.gatesAcross(m(-hall + PAID), m(0), m(wide), street, 4);
			m.over(m(-hall + PAID), m(wide / 2.0), street, Side.RIGHT, 5, "NONE:Lifts");
			m.over(m(-hall + PAID), m(wide / 2.0), street, Side.LEFT, 5, "NONE:Way out");
		}
		int n = 0;
		for (final TrackLayout.PlatformBand band : rail.platforms()) {
			n++;
			final double[] slot = DesignedSite.slot(band, 1);
			final int cells = (int) slot[3];
			m.over(m.shaft("platform stair " + n, m(hall - 1), m(slot[0] + 1 + cells / 2), Side.RIGHT, street, 0, cells, look.tunnel(), look.steps(), spec.escalators()), street, Side.LEFT, 3,
					"UP:" + TrackLayout.platformsText(rail.platformNumbers(band)));
			if (spec.stepFree()) {
				m.lift(m(-hall + (look.skin().lining() == null ? 0 : 1)), m(Math.max(band.uMin() + 3, Math.min(slot[2] - 1, band.uMax() - 2))), Side.RIGHT, look.lift(), look.stone(), look.cap(), street, 0);
			}
		}
	}

	private void fronts(RoomModel m, String name, int out, List<boolean[]> shops) {
		final int high = -street - 4;
		// doors only between the gates; past them the hall has windows
		final int free = hall - PAID - 2;
		for (final int s : new int[]{-1, 1}) {
			for (final double d : new double[]{0, m(wide)}) {
				m.cut(m(s * (hall - 4)), d, window(2, street + 3, 3));
			}
		}
		if (out > 0) {
			look.entrance(m, name, m(hall - 5), m(-out), street);
			m.cut(0, m(0), arch(2 * hall - 16, street + 1, high, look.head()));
		} else {
			m.row(m(-free), m(free), 0, m(8), new Cut(5, street + 1, high, 3, look.head(), true, 0));
			m.porch(m(-hall + 1), m(hall - 1), m(-4), 0, street + high + 2, look.cap(), look.stone());
			look.named(m, name, 0, m(-4), street + high + 2);
		}
		m.rowWhereWhole(m(OFFICE + 1 - free), m(free + 1), m(wide), m(8), new Cut(5, street + 1, high, 3, look.head(), true, 0));
		m.ticketWindows(m(OFFICE / 2 - free), m(wide - 8), 4, street, Side.TRACKS);
		m.cutAcross(m(OFFICE - free), m(wide - 4), door(2, street + 1, 3));
		for (final int s : new int[]{-1, 1}) {
			// clear of the clerks' room, which takes the width of a small hall
			for (int i = 7; i < wide - (s < 0 || hall < 19 ? 11 : 5); i += 9) {
				if (scale != StationScale.COMPACT) {
					m.pillar(m(s * (hall - 11) - (s > 0 ? 2 : 0)), m(i), 2, street, look.skin().wall(), look.stone());
				}
			}
		}
	}

	private void roofs(RoomModel m) {
		if (spec.roof() == RoofType.HALL) {
			final double[] feet = {m(0), m(wide)};
			final double start = m(left + 2);
			final double end = m(right - 2);
			if (scale != StationScale.GRAND || !look.crossed() || Math.min(-left, right) < 3 * CROSS) {
				look.shed(m, spec, false, feet, start, end, m(0), m(wide), 7);
				return;
			}
			// two sheds against the hall across them, whose posts stand near the platforms' edges
			look.shed(m, spec, false, feet, start, m(-CROSS), m(0), m(wide), 7);
			look.shed(m, spec, false, feet, m(CROSS), end, m(0), m(wide), 7);
			final List<Double> rows = new ArrayList<>(List.of(m(0)));
			for (final TrackLayout.PlatformBand band : rail.platforms()) {
				rows.add(m(1 + band.uMin() + 3));
				rows.add(m(1 + band.uMax() - 3));
			}
			rows.add(m(wide - 1));
			look.crossHall(m, m(CROSS), m(0), m(wide), rows.stream().mapToDouble(Double::doubleValue).toArray());
			return;
		}
		for (final TrackLayout.PlatformBand band : rail.platforms()) {
			if (StationGeometry.roof(spec, band.number()) == RoofType.CANOPY) {
				final int share = band.length() * (scale == StationScale.COMPACT ? 2 : 3) / 8;
				final int middle = shift + along(rail, (band.vFrom() + band.vTo()) / 2);
				look.canopy(m, spec, m(Math.min(middle - share, -hall - 5)), m(Math.max(middle + share, hall - street + 8)), m(1 + band.uMin()), m(2 + band.uMax()), true);
			}
		}
	}
}
