package com.aureliatransit.architecture.station;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The newer choices a station takes (Enviro's play-test, 10-20), kept together so the spec does not grow a field each.
 *
 * @param gates         which fare gates the gate lines get
 * @param entranceWidth how many blocks wide the station building's street doorway is; 0 for the building's own width
 * @param swaps         blocks the player swapped for others ("use stone bricks instead of sandstone"), planned id to the id
 *                      built in its place, applied to the whole plan last, in order of asking
 * @param underground   the station is a box dug under the street, entered by stairs from it (Enviro, 10-20)
 * @param tile          the block an underground station's walls are tiled with; empty for the operator's or style's own
 * @param type          which underground station it is ({@link UndergroundType}); only read when {@code underground}
 * @param depth         blocks from rail level up to the street of a deep type; 0 for the type's own ({@link UndergroundType#defaultDepth})
 * @param sheet         the real station a city word names ("St Pancras", "Frankfurt Hbf", "Amsterdam Centraal"): its sheet in
 *                      {@link Landmarks} is built as if the station were named so; empty for none (the station's own name still wins)
 * @param airport       the airport the words describe ({@link AirportSpec#NONE} for a railway station): the spec then plans an airport
 * @param openFareLine  "open fare line": the check-in poles stand without lanes, so anyone walks past them (an open station);
 *                      off, a lane between the poles stays shut until the passenger taps in (Jah 11-09)
 * @param drawn         tracks drawn by hand (kept in station files and descriptions) ({@link DrawnTrack}), laid as MTR rails out from the track ends
 * @param shapes        platforms and buildings drawn by hand (kept in station files and descriptions) ({@link DrawnShape}), planned by {@link PlanFreehand}
 * @param busStation    "bus station": numbered bus bays with shelters and departure boards in front of the station's entrance
 * @param lookSheet     the {@code sheet} is only the look of a station of the player's own ("paris style"): its building's shape
 *                      is built whatever the station is called, where it fits (Jah, 11-24: more than four building shapes)
 * @param deckRise      "median": an island in a highway's median, raised this many blocks over the cross street on a deck,
 *                      with a fare hall under it at street level and stairs up (SEPTA Spring Garden, Jah 11-30); 0 for none
 * @param subSurface    "sub-surface level": a second, shallow cut-and-cover box just under the street for another line, crossing
 *                      the station under its ticket hall, its stairs up into the hall (Westminster's District and Circle, Jah 12-07);
 *                      planned by {@link SubSurface}
 * @param elevated      "elevated": the whole station stands {@code deckRise} blocks up on a deck carried by piers, its fare hall
 *                      under the deck on the ground, stairs and a lift up to every platform (Frankford, Berlin's Stadtbahn level;
 *                      Jah 12-13); planned by {@link PlanMedian}
 * @param lowerTracks   "lower level": the tracks of a second line in a cut-and-cover box under the station, crossing it under its
 *                      middle (Berlin Hbf's north-south platforms under its Stadtbahn level, Jah 12-13); 0 for none; planned by
 *                      {@link SubSurface}
 */
public record StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
		UndergroundType type, int depth, AirportSpec airport, boolean openFareLine, List<DrawnTrack> drawn, List<DrawnShape> shapes,
		boolean busStation, boolean lookSheet, int deckRise, boolean subSurface, boolean elevated, int lowerTracks) {

	public static final int MIN_ENTRANCE = 3;
	public static final int MAX_ENTRANCE = 9;
	public static final int MAX_SWAPS = 32;
	public static final int MIN_DEPTH = 12;
	public static final int MAX_DEPTH = 80;
	/** A median station's deck: high enough for the cross street's lorries, low enough for two flights. */
	public static final int MIN_DECK_RISE = 8;
	public static final int MAX_DECK_RISE = 16;
	public static final int DEFAULT_DECK_RISE = 10;
	/** A lower level's tracks: two at least, and no wider than a box the station above can carry. */
	public static final int MIN_LOWER_TRACKS = 2;
	public static final int MAX_LOWER_TRACKS = 10;
	public static final StationOptions DEFAULTS = new StationOptions(GateStyle.MTR, 0, Map.of(), false, "", "", UndergroundType.SHALLOW, 0, AirportSpec.NONE, false, List.of(), List.of(), false, false, 0, false, false, 0);

	public StationOptions {
		Objects.requireNonNull(gates, "gates");
		if (entranceWidth != 0 && (entranceWidth < MIN_ENTRANCE || entranceWidth > MAX_ENTRANCE)) {
			throw new IllegalArgumentException("entranceWidth " + entranceWidth + " outside " + MIN_ENTRANCE + ".." + MAX_ENTRANCE);
		}
		if (swaps.size() > MAX_SWAPS) {
			throw new IllegalArgumentException("more than " + MAX_SWAPS + " block swaps");
		}
		swaps = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(swaps));
		Objects.requireNonNull(tile, "tile");
		Objects.requireNonNull(sheet, "sheet");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(airport, "airport");
		if (depth != 0 && (depth < MIN_DEPTH || depth > MAX_DEPTH)) {
			throw new IllegalArgumentException("depth " + depth + " outside " + MIN_DEPTH + ".." + MAX_DEPTH);
		}
		drawn = drawn == null ? List.of() : List.copyOf(drawn);
		shapes = shapes == null ? List.of() : List.copyOf(shapes);
		if (lowerTracks != 0 && (lowerTracks < MIN_LOWER_TRACKS || lowerTracks > MAX_LOWER_TRACKS)) {
			throw new IllegalArgumentException("lowerTracks " + lowerTracks + " outside " + MIN_LOWER_TRACKS + ".." + MAX_LOWER_TRACKS);
		}
		if (deckRise != 0 && (deckRise < MIN_DECK_RISE || deckRise > MAX_DECK_RISE)) {
			throw new IllegalArgumentException("deckRise " + deckRise + " outside " + MIN_DECK_RISE + ".." + MAX_DECK_RISE);
		}
		if (elevated && deckRise == 0) {
			throw new IllegalArgumentException("an elevated station needs a deck rise");
		}
	}

	/** As before sub-surface levels: none. */
	public StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
			UndergroundType type, int depth, AirportSpec airport, boolean openFareLine, List<DrawnTrack> drawn, List<DrawnShape> shapes,
			boolean busStation, boolean lookSheet, int deckRise) {
		this(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, false, false, 0);
	}

	/** As before median stations: not one. */
	public StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
			UndergroundType type, int depth, AirportSpec airport, boolean openFareLine, List<DrawnTrack> drawn, List<DrawnShape> shapes,
			boolean busStation, boolean lookSheet) {
		this(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, 0);
	}

	/** As before look sheets: a sheet is the real station's. */
	public StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
			UndergroundType type, int depth, AirportSpec airport, boolean openFareLine, List<DrawnTrack> drawn, List<DrawnShape> shapes,
			boolean busStation) {
		this(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, false);
	}

	/** As before drawn tracks: none drawn. */
	public StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
			UndergroundType type, int depth, AirportSpec airport, boolean openFareLine) {
		this(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, List.of(), List.of(), false, false);
	}

	/** As before the fare line option and drawn tracks. */
	public StationOptions(GateStyle gates, int entranceWidth, Map<String, String> swaps, boolean underground, String tile, String sheet,
			UndergroundType type, int depth, AirportSpec airport) {
		this(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, false, List.of(), List.of(), false, false);
	}

	public StationOptions withAirport(AirportSpec value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, value, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options with a bus station in front of the entrance ({@code value}) or without one. */
	public StationOptions withBusStation(boolean value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, value, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options with the check-in poles left without lanes ({@code value}) or with them. */
	public StationOptions withOpenFareLine(boolean value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, value, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options with the sheet of the real station whose look the words name ({@code value}) as the building's shape. */
	public StationOptions withLookSheet(String value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, value, type, depth, airport, openFareLine, drawn, shapes, busStation, true, deckRise, subSurface, elevated, lowerTracks);
	}

	public StationOptions withSheet(String value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, value, type, depth, airport, openFareLine, drawn, shapes, busStation, false, deckRise, subSurface, elevated, lowerTracks);
	}

	public StationOptions withGates(GateStyle value) {
		return new StationOptions(value, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	public StationOptions withEntranceWidth(int value) {
		return new StationOptions(gates, value, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	public StationOptions withUnderground(boolean value) {
		return new StationOptions(gates, entranceWidth, swaps, value, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	public StationOptions withTile(String value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, value, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options as an underground station of {@code value}'s kind. */
	public StationOptions withType(UndergroundType value) {
		return new StationOptions(gates, entranceWidth, swaps, true, tile, sheet, value, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options with the street {@code value} blocks above rail level (0 for the type's own). */
	public StationOptions withDepth(int value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, value, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options as a median station on a deck {@code value} blocks over the street ({@code 0}: not one). */
	public StationOptions withDeckRise(int value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, value, subSurface, elevated, lowerTracks);
	}

	/** True for an island in a highway's median on a deck over the cross street, planned by {@link PlanMedian}. */
	public boolean median() {
		return deckRise > 0 && !elevated;
	}

	/** These options as an elevated station, its deck {@code rise} blocks over the ground. */
	public StationOptions withElevated(int rise) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, rise, subSurface, true, lowerTracks);
	}

	/** True for a station on a deck over the street (a median station or an elevated one), its fare hall under the deck. */
	public boolean raised() {
		return deckRise > 0;
	}

	/** These options with a sub-surface level ({@code value}) or without one. */
	public StationOptions withSubSurface(boolean value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, value, elevated, lowerTracks);
	}

	/** These options with a lower level of {@code tracks} tracks, or none (0). */
	public StationOptions withLowerTracks(int tracks) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, tracks);
	}

	/** True for a deep underground station (bored tube or cut-and-cover), planned by {@link PlanDeep}. */
	public boolean deepStation() {
		return underground && type.deep();
	}

	/** True for a deep tube whose second platform is raised over the first ({@link UndergroundType#DEEP_STACKED}). */
	public boolean stacked() {
		return underground && type == UndergroundType.DEEP_STACKED;
	}

	/** Blocks from rail level up to the street of a deep station: the asked depth, else the type's. */
	public int streetDepth() {
		return depth > 0 ? depth : type.defaultDepth();
	}

	/** These options with one more swap ({@code from} built as {@code to}); a later swap of the same block replaces it. */
	public StationOptions withSwap(String from, String to) {
		final Map<String, String> more = new LinkedHashMap<>(swaps);
		more.remove(from);
		more.put(from, to);
		return new StationOptions(gates, entranceWidth, more, underground, tile, sheet, type, depth, airport, openFareLine, drawn, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** The block built for planned {@code blockId}: its swap, or itself. */
	public String swapped(String blockId) {
		return swaps.getOrDefault(blockId, blockId);
	}


	/** These options with the tracks drawn by hand. */
	public StationOptions withDrawn(List<DrawnTrack> value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, value, shapes, busStation, lookSheet, deckRise, subSurface, elevated, lowerTracks);
	}

	/** These options with the platforms and buildings drawn by hand. */
	public StationOptions withShapes(List<DrawnShape> value) {
		return new StationOptions(gates, entranceWidth, swaps, underground, tile, sheet, type, depth, airport, openFareLine, drawn, value, busStation, false, deckRise, subSurface, elevated, lowerTracks);
	}

	/** The fare gates of a gate line. */
	public enum GateStyle {
		/**
		 * MTR's own ticket barriers (Enviro: "just use default MTR gates"): one-way, so each bank has entry lanes (the left
		 * ones and the wide one, seen from the ticket hall) and exit lanes; a glass panel closes each end of a bank.
		 */
		MTR,
		/** ATA's two-way fare gates with their end cabinets and wide gate. */
		ATA
	}
}
