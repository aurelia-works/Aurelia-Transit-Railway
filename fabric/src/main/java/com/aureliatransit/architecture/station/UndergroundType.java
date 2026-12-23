package com.aureliatransit.architecture.station;

/**
 * The kind of underground station a spec asks for (1.7.0). Each is built as a station of its own by
 * {@link UndergroundSite}; the last two are the boxes put under another station or a terminal ({@link SubSurface}, {@link AirportStation}).
 */
public enum UndergroundType {
	/** A box just under the street, stairs from the platforms straight up to it (Berlin's Rosenthaler Platz, about 7 m down). */
	SHALLOW("shallow U-Bahn box", 13),
	/**
	 * A bored tube station (Angel, Westminster): twin round bores with the platforms facing each other through a pillar with
	 * cross-passages, and one long escalator shaft up to a ticket hall at the surface. Angel is 27 m down.
	 */
	DEEP_TUBE("deep tube", 40),
	/**
	 * A cut-and-cover box station (Canary Wharf, Vijzelgracht): one deep rectangular box, a mezzanine at each end, long
	 * escalator banks and a glass canopy at each street entrance. Canary Wharf is 24 m down.
	 */
	CUT_AND_COVER("cut-and-cover box", 36),
	/**
	 * A bored tube whose two platforms are at different heights (Westminster's deep Jubilee platforms, one above the other in a
	 * 39 m box): {@link StationGeometry#STACK_RISE} between them, a bank of escalators and a three-stop lift joining the levels.
	 */
	DEEP_STACKED("stacked deep tube", 58),
	/** A shallow box under another station's platforms or ticket hall, whose street is that station's own floor. */
	UNDER_STATION("shallow U-Bahn box", 0),
	/** A cut-and-cover box under a terminal, whose escalators come up into its hall. */
	UNDER_TERMINAL("cut-and-cover box", 36);

	private final String label;
	private final int defaultDepth;

	UndergroundType(String label, int defaultDepth) {
		this.label = label;
		this.defaultDepth = defaultDepth;
	}

	public String label() {
		return label;
	}

	/** Blocks from rail level up to the street for this type when no depth is asked (0 for a box under a station, which has its own). */
	public int defaultDepth() {
		return defaultDepth;
	}

	/** True for the bored types: twin bores, a pillar between them and one escalator shaft. */
	public boolean tube() {
		return this == DEEP_TUBE || this == DEEP_STACKED;
	}

	/** True for the types that go deep: bored tube and cut-and-cover. */
	public boolean deep() {
		return this != SHALLOW && this != UNDER_STATION;
	}

	/** True for a box that is part of another station rather than one of its own. */
	public boolean within() {
		return this == UNDER_STATION || this == UNDER_TERMINAL;
	}
}
