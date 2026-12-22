package com.aureliatransit.architecture.station;

import java.util.Locale;

/**
 * A real station the generator copies: its layout, dimensions, materials and operator from published facts (the sources
 * are listed in docs/REAL_STATIONS.md), not a look "after" it. Where a fact is unknown or does not fit the game's limits
 * the generator builds the nearest thing and says so. Each is built whole from its measurements, building and railway both
 * ({@link StationSite}).
 *
 * @param phrase       the words that ask for it ("utrecht centraal")
 * @param operator     who runs it, for the name signs
 */
public enum RealStation {
	NONE("", Operator.NONE),
	/**
	 * Utrecht Centraal (Benthem Crouwel, 2016): one closed hall over all the tracks, between the raised Stationsplein (east)
	 * and the Jaarbeursplein (west). Roof about 235 x 85 m and 18 m high, steel, with three waves (the highest over the
	 * trains); glass walls hung from it; gate lines across the hall; stairs, escalators and lifts down to 8 island platforms
	 * (16 tracks); separate canopies on the platforms outside the hall.
	 */
	UTRECHT_CENTRAAL("utrecht centraal", Operator.NS),
	/**
	 * Hamburg Hauptbahnhof (Reinhardt and Süßenguth, 1906): a through station in a cutting under a steel and glass train shed
	 * 150 m long, 114 m wide and up to 37 m high, its middle span 73 m with a lower aisle each side; 5 island platforms (S-Bahn
	 * tracks 3-4, long-distance and regional 5-8 and 11-14; 9-10 run through without platforms); entered from bridges at
	 * street level at both ends of the shed, the Wandelhalle in the north with its entrance halls and two 45 m clock towers.
	 */
	HAMBURG_HBF("hamburg hauptbahnhof", Operator.DB),
	/** Woking (Southern Railway, 1938): see {@link SiteWoking}. */
	WOKING("woking station", Operator.NONE),
	/** Amsterdam Centraal (Cuypers, 1889): see {@link SiteAmsterdam}. */
	AMSTERDAM_CENTRAAL("amsterdam centraal", Operator.NS),
	/** Milano Centrale (Stacchini, 1931): see {@link SiteMilan}. */
	MILANO_CENTRALE("milano centrale", Operator.NONE),
	/** Frankfurt (Main) Hauptbahnhof (Eggert, 1888): see {@link SiteFrankfurt}. */
	FRANKFURT_HBF("frankfurt hauptbahnhof", Operator.DB),
	/** Zürich Hauptbahnhof (Wanner, 1871): see {@link SiteZurich}. */
	ZURICH_HB("zurich hauptbahnhof", Operator.NONE),
	/** Paris Gare du Nord (Hittorff, 1864): see {@link SiteParis}. */
	PARIS_NORD("paris nord", Operator.NONE),
	/** Mumbai CSMT (Stevens, 1888): see {@link SiteMumbai}. */
	MUMBAI_CSMT("mumbai csmt", Operator.NONE),
	/** London St Pancras (Barlow, 1868, and Scott, 1873): see {@link SiteStPancras}. */
	ST_PANCRAS("pancras international", Operator.NONE),
	/** Surbiton (Southern Railway, 1937): see {@link SiteSurbiton}. */
	SURBITON("surbiton railway", Operator.NONE);

	private final String phrase;
	private final Operator operator;

	RealStation(String phrase, Operator operator) {
		this.phrase = phrase;
		this.operator = operator;
	}

	/** True for a real station built whole from its measurements ({@link StationSite}). */
	public boolean measured() {
		return this != NONE;
	}

	public String phrase() {
		return phrase;
	}

	/** The station's own name, for its name signs: "Utrecht Centraal". */
	public String label() {
		final StringBuilder label = new StringBuilder();
		for (final String word : (this == WOKING ? "woking" : this == SURBITON ? "surbiton" : this == ST_PANCRAS ? "st pancras international" : phrase).split(" ")) {
			if (!word.isEmpty()) {
				label.append(label.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
			}
		}
		return label.toString();
	}

	public Operator operator() {
		return operator;
	}

	/** The shortest platforms a real station that {@link #resizes} is built over, in blocks. */
	static final int SHORTEST = 88;

	/** True for a real station that is also built over other numbers of islands, or shorter platforms, than its own. */
	public boolean resizes() {
		return this == UTRECHT_CENTRAAL || this == HAMBURG_HBF;
	}

	/** Its own island platforms, where it {@link #resizes}. */
	int islands() {
		return this == UTRECHT_CENTRAAL ? SiteUtrecht.REAL_ISLANDS : this == HAMBURG_HBF ? SiteHamburg.REAL_ISLANDS : 0;
	}

	/** Its own platforms' length in blocks, where it {@link #resizes}. */
	int fullLength() {
		return (int) (StationGeometry.BLOCKS_PER_METRE * (this == UTRECHT_CENTRAAL ? SiteUtrecht.REAL_LONG : this == HAMBURG_HBF ? SiteHamburg.REAL_LONG : 0));
	}

	/**
	 * The real station a city said with "station", "central" or "cs" may mean ("utrecht station", Jah 10-22), or null. Only
	 * Utrecht: "hamburg station" stays the city's look, as Hamburg Hbf brings a shed and a building of its own.
	 */
	public static RealStation loosely(String city, String next) {
		return city.equals("utrecht") && (next.equals("station") || next.equals("central") || next.equals("cs")) ? UTRECHT_CENTRAAL : null;
	}

	/** The real station a phrase names, or null. */
	public static RealStation of(String phrase) {
		final String p = phrase == null ? "" : phrase.toLowerCase(Locale.ROOT).strip();
		for (final RealStation station : values()) {
			if (station != NONE && (station.phrase.equals(p) || station == HAMBURG_HBF && p.equals("hamburg hbf"))) {
				return station;
			}
		}
		return null;
	}
}
