package com.aureliatransit.architecture.station;

/**
 * A deep tube station's sub-surface level ("sub-surface level", Jah 12-07): a second line in a shallow cut-and-cover box just under
 * the street, as at Westminster, where the District and Circle run in a box under Bridge Street over the 39 m box of the deep
 * Jubilee platforms. The box is the shallow underground station of {@link PlanUnderground}: two tracks, a side platform each, its
 * street slab {@link #DEPTH} over the rails. It is planned on its own and turned to cross the deep station under its ticket hall, the
 * way {@link AirportStation} puts a box under a terminal: its middle stairs come up through the hall's floor on the paid side of the
 * gate line, so changing lines never passes a gate, and its far stairs come up to the street past the hall as a second way in.
 * <p>
 * In the deep station's frame the box's own {@code +v} (along its tracks) is {@code +u} and its own {@code +u} is {@code -v}: a
 * quarter turn, never a mirror, so every block's facing turns with it and its states (left and right halves, edges) still hold.
 * <p>
 * The honest subset: the tracks end at the box's end walls, the tunnels on to the next stations are the player's to dig, and the box
 * crosses square, not on Westminster's diagonal.
 *
 * @param spec the box station's own spec, named after the deep station
 * @param du   the deep station's {@code u} of the box's {@code v = 0}
 * @param dy   rows the box moves up: its street ({@link #DEPTH}) lands on the deep station's street
 * @param dv   the deep station's {@code v} of the box's {@code u = 0}
 */
public record SubSurface(StationSpec spec, int du, int dy, int dv) {

	/** Blocks from the box's rails up to the street: the shallow box's own ({@link StationGeometry#UPPER_WALK_Y}). */
	public static final int DEPTH = StationGeometry.UPPER_WALK_Y;
	/** Platform length: a District line S7 train is 117 m. */
	static final int LENGTH = 120;
	/** Columns the box takes across, walls included: two tracks between two side platforms {@link #PLATFORM_WIDTH} wide. */
	static final int WIDTH = 17;
	static final int PLATFORM_WIDTH = 4;
	/** Rows the deep station's ticket hall grows by on its paid side to sit over the box: the box and a row either side. */
	public static final int ROWS = WIDTH + 2;
	/** Rows kept between the box's wall nearest the escalator shaft and the shaft's head. */
	static final int SHAFT_GAP = 3;

	/** Rows a lower level's box keeps clear of a ground-level station's footbridge and its lifts. */
	static final int BRIDGE_CLEAR = 6;

	/** A lower level's platform length: the box runs across the station above, out past its sides. */
	static final int LOWER_LENGTH = 200;

	/**
	 * The box under this deep station's ticket hall, or under the middle of any other station with a lower level ({@link
	 * StationOptions#lowerTracks}); null when the words asked for neither.
	 */
	public static SubSurface of(StationSpec deep) {
		if (deep.options().lowerTracks() > 0 && !deep.options().deepStation()) {
			return lower(deep);
		}
		if (!deep.options().subSurface()) {
			return null;
		}
		final StationSpec spec = box(deep);
		if (StationSite.covers(deep)) {
			final int[] at = UndergroundSite.of(deep).crossing();
			return new SubSurface(spec, at[0], deep.options().streetDepth() - DEPTH, at[1]);
		}
		final TrackLayout box = StationGeometry.layout(spec);
		final TrackLayout main = StationGeometry.layout(deep);
		// the middle stairs (the box's main footbridge) under the escalator shaft's line, so they come up in the middle of the hall
		final int pillar = main.platforms().get(0).uMax() + 1;
		final int du = pillar - StationLayout.of(spec, box).bridgeV();
		// the box's wall nearest the shaft a few rows short of the shaft's head (PlanDeep#shaftTopV)
		final int dv = -(deep.options().streetDepth() + 3) - SHAFT_GAP - 1;
		return new SubSurface(spec, du, deep.options().streetDepth() - DEPTH, dv);
	}

	/** The box station of a deep station's sub-surface level, by itself: its platforms wide enough for flights of their own where the station is one design. */
	static StationSpec box(StationSpec deep) {
		final String words = "2 track underground station, side platforms, " + LENGTH + " long, green tiles, tfl signs" + (deep.stepFree() ? ", step-free" : "");
		// narrower than a station of its own: its stairs come up between its platforms and the hall
		return StationDescriptionParser.parse(words).spec().toBuilder().name(deep.name()).platformWidth(StationSite.covers(deep) ? 6 : PLATFORM_WIDTH).build().under();
	}

	/**
	 * A lower level: a cut-and-cover box of the second line's tracks, its middle under the middle of the station above, crossing it.
	 * Its street is the station's ground: under an elevated or median station's deck, beside a station at ground level. The
	 * station above keeps its own cells, so the box's stairs come up where the ground is free (under a deck, past the platforms'
	 * sides) and its street pavilions stand only outside the station's footprint.
	 */
	private static SubSurface lower(StationSpec host) {
		final int tracks = host.options().lowerTracks();
		final String words = tracks + " track underground station, " + (tracks % 2 == 0 ? "island platforms" : "island and side platforms") + ", "
				+ LOWER_LENGTH + " long" + (host.stepFree() ? ", step-free" : "");
		final StationSpec spec = StationDescriptionParser.parse(words).spec().toBuilder().name(host.name()).build().under();
		final TrackLayout box = StationGeometry.layout(spec);
		final TrackLayout main = StationGeometry.layout(host);
		final int du = (main.width() - 1) / 2 - (box.vMin() + box.vMax()) / 2;
		// under a viaduct it crosses beside the booking hall; under any other deck it crosses the middle; beside a station at ground level the middle is the street entrance and footbridge, so
		// it crosses a quarter of the way along, where its stairs come up on open ground past the platforms' sides
		final int across = ViaductSite.fits(host) ? ViaductSite.of(host).crossing(box) : host.options().raised() ? (main.vMin() + main.vMax()) / 2
				: Math.max(main.vMin() + box.width() / 2, Math.min(main.vMin() + (main.vMax() - main.vMin()) / 4,
						StationLayout.of(host, main).bridgeV() - box.width() / 2 - BRIDGE_CLEAR));
		final int dv = across + (box.width() - 1) / 2;
		// the box's street floor on the ground's top: under a deck the street the hall stands on, else the row under the rails
		final int ground = ViaductSite.fits(host) ? -ViaductSite.of(host).rise() : host.options().raised() ? -host.options().deckRise() : -1;
		return new SubSurface(spec, du, ground - StationGeometry.UPPER_FLOOR_Y, dv);
	}

	/** The box's railway geometry in its own frame. */
	public TrackLayout layout() {
		return StationGeometry.layout(spec);
	}

	/** The deep station's {@code u} of the box's cell ({@code bu}, {@code bv}). */
	public int u(int bu, int bv) {
		return bv + du;
	}

	/** The deep station's {@code v} of the box's cell ({@code bu}, {@code bv}). */
	public int v(int bu, int bv) {
		return dv - bu;
	}

	/** A box's direction in the deep station's frame. */
	public static LocalDir turn(LocalDir dir) {
		return switch (dir) {
			case PLUS_V -> LocalDir.PLUS_U;
			case MINUS_V -> LocalDir.MINUS_U;
			case PLUS_U -> LocalDir.MINUS_V;
			case MINUS_U -> LocalDir.PLUS_V;
		};
	}

	/** A box in the box's frame, in the deep station's. */
	public Box moved(Box box) {
		return new Box(box.vMin() + du, box.yMin() + dy, dv - box.uMax(), box.vMax() + du, box.yMax() + dy, dv - box.uMin());
	}

	/** The cells the box takes, walls, slab and support layer included, in the deep station's frame. */
	public Box footprint() {
		final TrackLayout box = layout();
		return moved(new Box(0, -1, box.vMin(), box.width() - 1, StationGeometry.UPPER_WALK_Y + 3, box.vMax()));
	}
}
