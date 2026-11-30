package com.aureliatransit.architecture.station;

import java.util.List;

/**
 * The ready-made airports of Station Studio's Airport Generator and the airport wrench's screen: plain descriptions, so the parser,
 * the design rules and the checks treat them like typed text. The tests keep every one free of warnings and ignored words.
 */
public final class AirportPresets {

	/**
	 * @param key         stable id; the wrench's button label is {@code screen.aurelia_transit_architecture.airport_wrench.preset.<key>}
	 * @param label       the Studio's chip
	 * @param description the words
	 */
	public record Preset(String key, String label, String description) {
	}

	public static final List<Preset> ALL = List.of(
			new Preset("regional", "Regional airport", "airport, one 400 m runway, 4 gates, terminal, named Regional Airport"),
			new Preset("small", "Small airport", "small airport named Small Airfield"),
			new Preset("twin", "Two runways", "airport, 2 runways, 6 gates, named Twin Runway Airport"),
			new Preset("remote", "Airstrip", "airport, 1 runway, 2 gates, no terminal, named Remote Airstrip"),
			// a generic airport with its railway station under the terminal (Schiphol and Zurich have theirs there, with more tracks)
			new Preset("rail", "Airport with station", "airport, one 400 m runway, 4 gates, terminal, train station, named Airport Central"),
			// London Southend (EGMC): 05/23 of 1,856 m in life, planned at game scale (750 m) with a terminal beside the apron; the
			// runway is not turned to its compass heading. Its railway station stands beside the terminal at street level, not under
			// it, so this preset has none
			new Preset("southend", "London Southend", "airport, one 750 m runway 05/23, 5 gates, terminal, named London Southend"),
			// full-size layouts from the 40 busiest airports (docs/research/airport-runways-top40.md), at the longest planned runway.
			// Each is "-style": the spacing and lights follow the real one, the runways are not copies of it
			// Dubai (DXB): a close pair 384 m apart, CAT III lights at every end, blue taxiway edges only at the turns
			new Preset("dubai", "Dubai-style close pair",
					"airport, 2 runways 384 m apart, 800 m runway, 45 m wide, 10 gates, cat iii, no blue edge lights, named Desert Hub"),
			// Atlanta (ATL): a close pair 306 m apart, lit the US way with blue edges along the taxiways
			new Preset("atlanta", "Atlanta-style close pair", "airport, 2 runways 306 m apart, 800 m runway, 45 m wide, 10 gates, named Peachtree Field"),
			// Incheon (ICN): a pair 426 m apart, CAT III (ALSF-II) lighting at every end
			new Preset("incheon", "Incheon-style CAT III pair",
					"airport, 2 runways 426 m apart, 800 m runway, 45 m wide, 12 gates, cat iii, no blue edge lights, named Yellow Sea International"));

	private AirportPresets() {
	}
}
