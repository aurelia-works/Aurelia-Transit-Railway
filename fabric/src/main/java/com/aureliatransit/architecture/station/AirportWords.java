package com.aureliatransit.architecture.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the words of an airport description ("small airport with 2 runways, 750 m runway, 6 gates and a terminal") into an
 * {@link AirportSpec}. {@link StationDescriptionParser} hands its tokens here as soon as one of them names an airport, so a
 * description without those words is read exactly as before. Metres become blocks at {@link AirportSpec#BLOCKS_PER_METRE}; what
 * the plan cannot hold yet is clamped with a warning, never silently.
 */
final class AirportWords {

	/** Words that make a description an airport. */
	private static final Set<String> TRIGGERS = Set.of("airport", "airports", "airfield", "aerodrome", "airstrip");
	private static final Set<String> RUNWAY = Set.of("runway", "runways");
	private static final Set<String> GATE = Set.of("gate", "gates");
	private static final Set<String> TERMINAL = Set.of("terminal", "terminals");
	private static final Set<String> ALWAYS = Set.of("taxiway", "taxiways", "apron", "aprons", "stand", "stands");
	private static final Set<String> MARKINGS = Set.of("marking", "markings");
	private static final Set<String> LIGHTS = Set.of("light", "lights");
	private static final Set<String> TOWER = Set.of("tower", "towers");
	private static final Set<String> FORECOURT = Set.of("forecourt", "forecourts");
	private static final Set<String> TURN_PADS = Set.of("pad", "pads");
	private static final Set<String> SIGNS = Set.of("sign", "signs");
	private static final Set<String> LANES = Set.of("lane", "lanes");
	private static final Set<String> BUILDINGS = Set.of("building", "buildings");
	private static final Set<String> FENCES = Set.of("fence", "fences");
	private static final Set<String> APPROACH = Set.of("approach");
	private static final Set<String> RANK = Set.of("rank");
	private static final Set<String> LAND_TRANSIT = Set.of("transit");
	private static final Set<String> BAYS = Set.of("bay", "bays");
	private static final Set<String> SMALL = Set.of("small", "tiny", "regional", "minor", "local");
	private static final Set<String> LARGE = Set.of("large", "big", "major", "international", "huge");
	private static final Set<String> NO = Set.of("no", "without", "remote");
	private static final Set<String> PAIR = Set.of("pair", "pairs");
	private static final Set<String> CENTRELINE = Set.of("centreline", "centerline", "centrelines", "centerlines");
	private static final Map<String, Integer> CATEGORY = Map.ofEntries(Map.entry("1", AirportSpec.CAT_I), Map.entry("i", AirportSpec.CAT_I),
			Map.entry("2", AirportSpec.CAT_III), Map.entry("ii", AirportSpec.CAT_III), Map.entry("3", AirportSpec.CAT_III),
			Map.entry("iii", AirportSpec.CAT_III), Map.entry("iiia", AirportSpec.CAT_III), Map.entry("iiib", AirportSpec.CAT_III));
	/** Words a "no" may stand before its noun across: "without a train station", "no terminal building". */
	private static final Set<String> ARTICLES = Set.of("a", "an", "the", "any");
	/** Words of a railway station's own layout: with them, "airport" names the station, not an airport to build. */
	private static final Set<String> TRACK_WORDS = Set.of("track", "tracks", "platform", "platforms");
	/** Words for a railway station under the terminal ("airport with a train station", "transit", "rail link"). */
	private static final Set<String> RAIL = Set.of("train", "trains", "rail", "railway", "metro", "subway", "transit");
	private static final Set<String> RAIL_NOUN = Set.of("station", "link", "stop", "connection");
	/** The airport word straight before "station" or "express" (or a rail word and "station"), with no comma between: a station's name. */
	private static final Pattern STATION_NAME = Pattern.compile(
			"\\b(airports?|airfield|aerodrome|airstrip)\\s+(station|express|(trains?|rail|railway|metro|subway|transit)\\s+station)\\b");
	private static final Map<String, Integer> NUMBERS = Map.ofEntries(Map.entry("one", 1), Map.entry("single", 1), Map.entry("two", 2),
			Map.entry("twin", 2), Map.entry("dual", 2), Map.entry("parallel", 2), Map.entry("three", 3), Map.entry("four", 4), Map.entry("five", 5),
			Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8), Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("eleven", 11),
			Map.entry("twelve", 12));

	private static final int SMALL_LENGTH = 240;
	private static final int SMALL_WIDTH = 15;
	private static final int SMALL_GATES = 2;
	private static final int LARGE_LENGTH = 900;
	private static final int LARGE_WIDTH = 31;
	private static final int LARGE_GATES = 8;

	private AirportWords() {
	}

	/** A recognised phrase and the token where it started. */
	record Note(int at, String text) {
	}

	/** What the words came to: the airport, one line per phrase understood, per default taken, per clamp, and which tokens were used. */
	record Reading(AirportSpec spec, List<Note> understood, List<String> defaulted, List<String> warnings, boolean[] used) {
	}

	/**
	 * True when the words ask for an airport: a runway, or "airport" (or "airfield" ...) that does not name a
	 * railway station. "Schiphol airport station, 6 tracks" and "airport express station" are railway stations: the airport word followed
	 * straight by "station" or "express" (or a rail word and "station": "airport rail station") in {@code text}, with no comma between,
	 * makes it part of the station's name, and so does a track or platform word ("6 track station at the airport"), unless a rail word
	 * after the airport word says those are the platforms of its own station ("airport with a train station with 2 platforms").
	 * "airport, train station" stays an airport with a station under it.
	 */
	static boolean mentioned(String text, String[] tokens) {
		int airport = -1;
		boolean tracks = false;
		boolean railAfter = false;
		for (int i = 0; i < tokens.length; i++) {
			final String token = tokens[i];
			if (RUNWAY.contains(token)) {
				return true;
			}
			if (TRACK_WORDS.contains(token)) {
				tracks = true;
			}
			if (TRIGGERS.contains(token) && airport < 0) {
				airport = i;
			}
			if (RAIL.contains(token) && airport >= 0) {
				railAfter = true;
			}
		}
		if (airport < 0 || STATION_NAME.matcher(text.toLowerCase(Locale.ROOT)).find()) {
			return false;
		}
		return !tracks || railAfter;
	}

	static Reading read(String[] tokens) {
		return new Read(tokens).run();
	}

	private static final class Read {

		private final String[] tokens;
		private final boolean[] used;
		private final List<Note> understood = new ArrayList<>();
		private final List<String> defaulted = new ArrayList<>();
		private final List<String> warnings = new ArrayList<>();
		private Integer runways;
		private Integer length;
		private Integer width;
		private Integer gates;
		private Boolean terminal;
		private boolean rail;
		private Integer heading;
		private Boolean runwayMarkings;
		private Boolean taxiwayLights;
		private Boolean apronMarkings;
		private Boolean controlTower;
		private Boolean forecourt;
		private Boolean taxiwaySigns;
		private Boolean turnPads;
		private Boolean apronLanes;
		private Boolean supportBuildings;
		private Boolean perimeter;
		private Boolean approachLights;
		private Boolean landTransit;
		private Boolean raisedLights;
		private Integer pairSpacing;
		private Boolean centrelineLights;
		private Boolean touchdownLights;
		private Boolean blueEdgeLights;
		private Integer category;
		private int size;
		private boolean always;

		Read(String[] tokens) {
			this.tokens = tokens;
			this.used = new boolean[tokens.length];
		}

		private String at(int i) {
			return i >= 0 && i < tokens.length ? tokens[i] : "";
		}

		private void use(int from, int to) {
			for (int i = from; i <= to && i < used.length; i++) {
				if (i >= 0) {
					used[i] = true;
				}
			}
		}

		private static Integer digits(String token) {
			return !token.isEmpty() && token.length() <= 6 && token.chars().allMatch(Character::isDigit) ? Integer.valueOf(Integer.parseInt(token)) : null;
		}

		private static Integer number(String token) {
			final Integer n = digits(token);
			return n != null ? n : NUMBERS.get(token);
		}

		/** Blocks per unit word, or 0 when the token is not a unit. */
		private static double unit(String token) {
			return switch (token) {
				case "m", "metre", "metres", "meter", "meters" -> AirportSpec.BLOCKS_PER_METRE;
				case "km", "kilometre", "kilometres", "kilometer", "kilometers" -> AirportSpec.BLOCKS_PER_METRE * 1000;
				case "block", "blocks" -> 1;
				default -> 0;
			};
		}

		Reading run() {
			for (int i = 0; i < tokens.length; i++) {
				if (used[i]) {
					continue;
				}
				final String token = tokens[i];
				if (TRIGGERS.contains(token)) {
					use(i, i);
					note(i, "an airport: runway, taxiway, apron with gates");
				} else if (SMALL.contains(token) && airportNear(i)) {
					size = -1;
					use(i, i);
				} else if (LARGE.contains(token) && airportNear(i)) {
					size = 1;
					use(i, i);
				} else if (RUNWAY.contains(token)) {
					runwayWord(i);
				} else if (GATE.contains(token)) {
					gateWord(i);
				} else if (TERMINAL.contains(token)) {
					terminalWord(i);
				} else if (LAND_TRANSIT.contains(token) && at(i - 1).equals("landside")) {
					landTransit = feature(i - 1, i, landTransit, AirportFeatures.Feature.LAND_TRANSIT, "the landside transit");
				} else if (RAIL.contains(token)) {
					railWord(i);
				} else if (ALWAYS.contains(token)) {
					use(i, i);
					always = true;
				} else if (MARKINGS.contains(token)) {
					markingsWord(i);
				} else if (LIGHTS.contains(token)) {
					lightsWord(i);
				} else if (TOWER.contains(token)) {
					towerWord(i);
				} else if (FORECOURT.contains(token)) {
					forecourt = feature(i, i, forecourt, AirportFeatures.Feature.FORECOURT, "the landside forecourt");
				} else if (TURN_PADS.contains(token) && at(i - 1).equals("turn")) {
					turnPads = feature(i - 1, i, turnPads, AirportFeatures.Feature.TURN_PADS, "the turn pads");
				} else if (SIGNS.contains(token) && at(i - 1).equals("taxiway")) {
					taxiwaySigns = feature(i - 1, i, taxiwaySigns, AirportFeatures.Feature.TAXIWAY_SIGNS, "the taxiway signs");
				} else if (LANES.contains(token) && at(i - 1).equals("apron")) {
					apronLanes = feature(i - 1, i, apronLanes, AirportFeatures.Feature.APRON_LANES, "the apron lanes");
				} else if (BUILDINGS.contains(token) && at(i - 1).equals("support")) {
					supportBuildings = feature(i - 1, i, supportBuildings, AirportFeatures.Feature.SUPPORT_BUILDINGS, "the support buildings");
				} else if (FENCES.contains(token) && at(i - 1).equals("perimeter")) {
					perimeter = feature(i - 1, i, perimeter, AirportFeatures.Feature.PERIMETER, "the perimeter fence");
				} else if (APPROACH.contains(token) && LIGHTS.contains(at(i + 1))) {
					approachLights = feature(i, i + 1, approachLights, AirportFeatures.Feature.APPROACH_LIGHTS, "the approach lights");
				} else if (RANK.contains(token) && at(i - 1).equals("taxi")) {
					landTransit = feature(i - 1, i, landTransit, AirportFeatures.Feature.LAND_TRANSIT, "the landside transit");
				} else if (BAYS.contains(token) && (at(i - 1).equals("bus") || at(i - 1).equals("buses"))) {
					landTransit = feature(i - 1, i, landTransit, AirportFeatures.Feature.LAND_TRANSIT, "the landside transit");
				} else if (PAIR.contains(token) && (at(i - 1).equals("close") || at(i - 1).equals("wide"))) {
					pairWord(i);
				} else if (token.equals("cat") && CATEGORY.containsKey(at(i + 1))) {
					categoryWord(i);
				} else if (number(token) != null) {
					numberWord(i);
				}
			}
			if (always) {
				note(0, "taxiway and apron: always built");
			}
			return new Reading(resolve(), understood, defaulted, warnings, used);
		}

		private boolean airportNear(int i) {
			for (int j = Math.max(0, i - 1); j <= Math.min(tokens.length - 1, i + 2); j++) {
				if (TRIGGERS.contains(tokens[j]) || RUNWAY.contains(tokens[j])) {
					return true;
				}
			}
			return false;
		}

		private void note(int at, String text) {
			understood.add(new Note(at, text));
		}

		/** "2 runways", "3000 m runway", "runway 480 long", "runway length 500", "runway 30 wide". */
		private void runwayWord(int i) {
			final String next = at(i + 1);
			int j = i + 1;
			boolean lengthWord = false;
			boolean widthWord = false;
			if (next.equals("length") || next.equals("long")) {
				lengthWord = true;
				j++;
			} else if (next.equals("width") || next.equals("wide")) {
				widthWord = true;
				j++;
			}
			if (!lengthWord && !widthWord && designator(i + 1)) {
				return;
			}
			final Integer n = digits(at(j));
			// "runways 400 m apart": the number is the spacing, read on its own token
			final boolean apart = n != null && at((unit(at(j + 1)) > 0 ? j + 2 : j + 1)).equals("apart");
			if (apart) {
				use(i, i);
				return;
			}
			if (n != null) {
				final double factor = unit(at(j + 1));
				int end = factor > 0 ? j + 1 : j;
				final String tail = at(end + 1);
				final boolean wide = widthWord || tail.equals("wide") || tail.equals("width");
				if (tail.equals("wide") || tail.equals("width") || tail.equals("long")) {
					end++;
				}
				setSize(wide, n, factor > 0 ? factor : 1, i, end);
				return;
			}
			use(i, lengthWord || widthWord ? i + 1 : i);
			if (runways == null) {
				runways = 1;
				note(i, "a runway");
			}
		}

		/**
		 * A runway's numbers after "runway": "05/23" (two two-digit numbers 18 apart) or "05" (a leading zero). A bare "23" stays a
		 * length, as before. True when the words named the numbers.
		 */
		private boolean designator(int j) {
			final String first = at(j);
			final Integer a = first.length() == 2 ? digits(first) : null;
			if (a == null || a < 1 || a > 36) {
				return false;
			}
			final String second = at(j + 1);
			final Integer b = second.length() == 2 ? digits(second) : null;
			final boolean pair = b != null && Math.abs(a - b) == 18;
			if (!pair && first.charAt(0) != '0') {
				return false;
			}
			final int low = pair ? Math.min(a, b) : a > 18 ? a - 18 : a;
			use(j - 1, pair ? j + 1 : j);
			if (heading == null) {
				heading = low;
				note(j - 1, String.format(java.util.Locale.ROOT, "runway %02d/%02d", low, low + 18));
			} else if (heading != low) {
				warn("runway numbers given twice; using " + String.format(java.util.Locale.ROOT, "%02d/%02d", heading, heading + 18));
			}
			if (runways == null) {
				runways = 1;
			}
			return true;
		}

		private void gateWord(int i) {
			final Integer n = number(at(i + 1));
			if (n != null) {
				setGates(n, i, i + 1);
				return;
			}
			use(i, i);
			if (gates == null) {
				note(i, "gates at the terminal");
			}
		}

		/** The token that says "no" before token {@code i}, past an article ("without a terminal"), or -1. */
		private int no(int i) {
			int j = i - 1;
			while (ARTICLES.contains(at(j))) {
				j--;
			}
			return NO.contains(at(j)) ? j : -1;
		}

		private void terminalWord(int i) {
			final int no = no(i);
			final boolean none = no >= 0;
			use(none ? no : i, i);
			if (terminal == null) {
				terminal = !none;
				note(none ? no : i, none ? "no terminal: the stands are remote, out on the apron" : "a terminal building");
			}
		}

		/** "train station", "rail link", "metro", "transit": a railway station under the terminal; "no train station" says none. */
		private void railWord(int i) {
			final int no = no(i);
			final boolean none = no >= 0;
			final int end = RAIL_NOUN.contains(at(i + 1)) ? i + 1 : i;
			use(none ? no : i, end);
			if (!none && !rail) {
				rail = true;
				note(i, "a railway station under the terminal");
			}
		}

		/**
		 * "runway markings" or "no runway markings": the runway's paint. The switches are words so a description saved before
		 * them still means every feature on ({@link AirportFeatures}).
		 */
		private void markingsWord(int i) {
			final String noun = at(i - 1);
			if (noun.equals("runway") || noun.equals("runways")) {
				runwayMarkings = feature(i - 1, i, runwayMarkings, AirportFeatures.Feature.RUNWAY_MARKINGS, "the runway's markings");
			} else if (noun.equals("apron") || noun.equals("aprons")) {
				apronMarkings = feature(i - 1, i, apronMarkings, AirportFeatures.Feature.APRON_MARKINGS, "the apron's markings");
			}
		}

		/** "taxiway lights" or "no taxiway lights": the blue edge and green centreline lights; "no raised lights": flush edge lights. */
		private void lightsWord(int i) {
			final String noun = at(i - 1);
			if (noun.equals("taxiway") || noun.equals("taxiways")) {
				taxiwayLights = feature(i - 1, i, taxiwayLights, AirportFeatures.Feature.TAXIWAY_LIGHTS, "the taxiway lights");
			}
			if (noun.equals("raised")) {
				raisedLights = feature(i - 1, i, raisedLights, AirportFeatures.Feature.RAISED_LIGHTS, "the raised edge lights");
			}
			if (CENTRELINE.contains(noun) && !at(i - 2).equals("taxiway")) {
				final int from = at(i - 2).equals("runway") ? i - 2 : i - 1;
				centrelineLights = feature(from, i, centrelineLights, AirportFeatures.Feature.CENTRELINE_LIGHTS, "the runway centreline lights");
			}
			if (noun.equals("touchdown") || (noun.equals("zone") && at(i - 2).equals("touchdown"))) {
				touchdownLights = feature(noun.equals("zone") ? i - 2 : i - 1, i, touchdownLights, AirportFeatures.Feature.TOUCHDOWN_LIGHTS,
						"the touchdown zone lights");
			}
			if (noun.equals("edge") && at(i - 2).equals("blue")) {
				blueEdgeLights = feature(i - 2, i, blueEdgeLights, AirportFeatures.Feature.BLUE_EDGE_LIGHTS,
						"blue taxiway edge lights on the straights too");
			}
		}

		/** "close pair" or "wide pair": two runways, their centrelines 320 m or 800 m apart. */
		private void pairWord(int i) {
			use(i - 1, i);
			final boolean wide = at(i - 1).equals("wide");
			setPairSpacing(wide ? AirportSpec.WIDE_PAIR_SPACING : AirportSpec.CLOSE_PAIR_SPACING, i - 1,
					(wide ? "a wide pair of runways, " : "a close pair of runways, ") + (wide ? AirportSpec.WIDE_PAIR_SPACING : AirportSpec.CLOSE_PAIR_SPACING)
							+ " m apart" + (wide ? " (real ones are 1.3-2.1 km apart, more than the plan holds)" : ""));
			if (runways == null) {
				runways = 2;
			}
		}

		/** Two runways' spacing, once; the first phrase wins. */
		private void setPairSpacing(int metres, int at, String note) {
			if (pairSpacing == null) {
				pairSpacing = metres;
				note(at, note);
			} else if (pairSpacing != metres) {
				warn("runway spacing given twice; using " + pairSpacing + " m");
			}
		}

		/** "CAT I", "CAT II/III", "cat 3": the approach lighting's category. */
		private void categoryWord(int i) {
			int end = i + 1;
			int value = CATEGORY.get(at(i + 1));
			// "cat ii/iii" reads as "cat ii iii": the second number belongs to the same phrase
			if (CATEGORY.containsKey(at(i + 2))) {
				end = i + 2;
				value = Math.max(value, CATEGORY.get(at(i + 2)));
			}
			use(i, end);
			if (category == null) {
				category = value;
				note(i, value == AirportSpec.CAT_I ? "CAT I approach lights: centre row and crossbar"
						: "CAT II/III approach lights: centre row, crossbar and red side barrettes");
			} else if (category != value) {
				warn("approach category given twice; using " + (category == AirportSpec.CAT_I ? "CAT I" : "CAT II/III"));
			}
		}

		/** "control tower" or "no control tower": the tower on the apron. */
		private void towerWord(int i) {
			final int start = at(i - 1).equals("control") ? i - 1 : i;
			controlTower = feature(start, i, controlTower, AirportFeatures.Feature.CONTROL_TOWER, "the control tower");
		}

		/**
		 * One feature phrase from {@code from} to {@code to}: its "no"/"without" before {@code from} switches it off, and the
		 * first phrase wins so a description that says it twice is not changed by the second.
		 */
		private Boolean feature(int from, int to, Boolean current, AirportFeatures.Feature which, String what) {
			final int no = no(from);
			final boolean none = no >= 0;
			use(none ? no : from, to);
			if (current == null) {
				note(none ? no : from, none ? "no " + what : what);
				return !none;
			}
			if (current == none) {
				warn(which.noun() + " given twice; using " + (current ? "on" : "off"));
			}
			return current;
		}

		/** A number with its unit and noun: "2 runways", "6 gates", "3000 m runway", "480 long", "30 wide". */
		private void numberWord(int i) {
			final int n = number(tokens[i]);
			final double factor = unit(at(i + 1));
			int j = factor > 0 ? i + 2 : i + 1;
			final String noun = at(j);
			if (RUNWAY.contains(noun)) {
				if (factor == 0 && !at(j + 1).equals("long") && !at(j + 1).equals("wide")) {
					if (runways != null && runways != n) {
						warn("runway count given twice; using " + runways);
					} else if (runways == null) {
						runways = n;
						note(i, n == 1 ? "a runway" : n + " runways");
					}
					use(i, j);
				} else {
					setSize(false, n, factor == 0 ? 1 : factor, i, j);
				}
				// "1856 m runway 05/23": the numbers after the noun
				designator(j + 1);
			} else if (noun.equals("apart")) {
				final int metres = (int) Math.round(factor == 0 || factor == AirportSpec.BLOCKS_PER_METRE ? n : factor == 1 ? n / AirportSpec.BLOCKS_PER_METRE : n * 1000.0);
				final int clamped = Math.max(AirportSpec.MIN_PAIR_SPACING, Math.min(AirportSpec.MAX_PAIR_SPACING, metres));
				use(i, j);
				if (clamped != metres) {
					warn("runways " + metres + " m apart is outside " + AirportSpec.MIN_PAIR_SPACING + ".." + AirportSpec.MAX_PAIR_SPACING + " m; using " + clamped);
				}
				setPairSpacing(clamped, i, "runways " + clamped + " m apart");
				if (runways == null) {
					runways = 2;
				}
			} else if (GATE.contains(noun) && factor == 0) {
				setGates(n, i, j);
			} else if (TERMINAL.contains(noun) && factor == 0) {
				use(i, j);
				if (terminal == null) {
					terminal = true;
					note(i, "a terminal building");
				}
			} else if ((noun.equals("long") || noun.equals("wide") || noun.equals("width")) && airportAround()) {
				int end = j;
				if (RUNWAY.contains(at(j + 1))) {
					end++;
				}
				setSize(!noun.equals("long"), n, factor == 0 ? 1 : factor, i, end);
			}
		}

		private boolean airportAround() {
			for (final String token : tokens) {
				if (TRIGGERS.contains(token) || RUNWAY.contains(token)) {
					return true;
				}
			}
			return false;
		}

		private void setSize(boolean wide, int n, double factor, int from, int to) {
			use(from, to);
			final int blocks = (int) Math.round(n * factor);
			final String shown = factor == 1 ? blocks + " blocks" : n + (factor == AirportSpec.BLOCKS_PER_METRE ? " m" : " km") + " = " + blocks + " blocks";
			if (wide) {
				if (width == null) {
					width = blocks;
					note(from, "runway " + shown + " wide");
				} else {
					warn("runway width given twice; using " + width);
				}
			} else if (length == null) {
				length = blocks;
				note(from, "runway " + shown + " long");
			} else {
				warn("runway length given twice; using " + length);
			}
		}

		private void setGates(int n, int from, int to) {
			use(from, to);
			if (gates == null) {
				gates = n;
				note(from, n == 1 ? "1 gate" : n + " gates");
			} else if (gates != n) {
				warn("gate count given twice; using " + gates);
			}
		}

		private void warn(String text) {
			if (!warnings.contains(text)) {
				warnings.add(text);
			}
		}

		private AirportSpec resolve() {
			final int baseLength = size < 0 ? SMALL_LENGTH : size > 0 ? LARGE_LENGTH : AirportSpec.DEFAULT_RUNWAY_LENGTH;
			final int baseWidth = size < 0 ? SMALL_WIDTH : size > 0 ? LARGE_WIDTH : AirportSpec.DEFAULT_RUNWAY_WIDTH;
			final int baseGates = size < 0 ? SMALL_GATES : size > 0 ? LARGE_GATES : AirportSpec.DEFAULT_GATES;
			final String sizeName = size < 0 ? "small airport" : size > 0 ? "large airport" : "";
			if (size != 0) {
				note(0, sizeName + ": runway " + baseLength + " long, " + baseWidth + " wide, " + baseGates + " gates unless said");
			}
			int r = 1;
			if (runways != null) {
				r = runways;
				if (r < 1 || r > AirportSpec.MAX_RUNWAYS) {
					r = Math.max(1, Math.min(AirportSpec.MAX_RUNWAYS, r));
					warn(runways + " runways is outside 1.." + AirportSpec.MAX_RUNWAYS + "; using " + r);
				}
			} else {
				defaulted.add("1 runway (default)");
			}
			int wid = baseWidth;
			if (width != null) {
				wid = width;
				if (wid < AirportSpec.MIN_RUNWAY_WIDTH || wid > AirportSpec.MAX_RUNWAY_WIDTH) {
					wid = Math.max(AirportSpec.MIN_RUNWAY_WIDTH, Math.min(AirportSpec.MAX_RUNWAY_WIDTH, wid));
					warn("a runway " + width + " blocks wide is outside " + AirportSpec.MIN_RUNWAY_WIDTH + ".." + AirportSpec.MAX_RUNWAY_WIDTH + "; using " + wid);
				}
			} else {
				defaulted.add("runway " + wid + " blocks wide (default" + (size != 0 ? " for a " + sizeName : "") + ")");
			}
			int len = baseLength;
			if (length != null) {
				len = length;
				final int least = AirportSpec.minLength(wid);
				if (len < least || len > AirportSpec.MAX_PLANNED_RUNWAY_LENGTH) {
					len = Math.max(least, Math.min(AirportSpec.MAX_PLANNED_RUNWAY_LENGTH, len));
					warn("a runway " + length + " blocks long is outside " + least + ".." + AirportSpec.MAX_PLANNED_RUNWAY_LENGTH
							+ " here (the plan holds every block in memory, so the longest runways of real airports do not fit); using " + len);
				}
			} else {
				len = Math.max(len, AirportSpec.minLength(wid));
				defaulted.add("runway " + len + " blocks long (default" + (size != 0 ? " for a " + sizeName : "") + ")");
			}
			final int fit = Math.min(AirportSpec.MAX_GATES, AirportSpec.maxGates(len, wid));
			int g = baseGates;
			if (gates != null) {
				g = gates;
				if (g < AirportSpec.MIN_GATES || g > fit) {
					g = Math.max(AirportSpec.MIN_GATES, Math.min(fit, g));
					warn(gates + " gates do not fit along a runway " + len + " blocks long (1.." + fit + "); using " + g);
				}
			} else {
				g = Math.min(g, fit);
				defaulted.add(g + " gates (default" + (size != 0 ? " for a " + sizeName : "") + (g < baseGates ? ", all that fit" : "") + ")");
			}
			final boolean t = terminal == null || terminal;
			if (terminal == null) {
				defaulted.add("a terminal building (default)");
			}
			final boolean paint = runwayMarkings == null || runwayMarkings;
			final boolean lights = taxiwayLights == null || taxiwayLights;
			final boolean apronPaint = apronMarkings == null || apronMarkings;
			final boolean tower = controlTower == null || controlTower;
			final boolean fore = forecourt == null || forecourt;
			final boolean signs = taxiwaySigns == null || taxiwaySigns;
			final boolean pads = turnPads == null || turnPads;
			final boolean lanes = apronLanes == null || apronLanes;
			final boolean support = supportBuildings == null || supportBuildings;
			final boolean fence = perimeter == null || perimeter;
			final boolean approach = approachLights == null || approachLights;
			final boolean transit = landTransit == null || landTransit;
			final boolean raised = raisedLights == null || raisedLights;
			int spacing = pairSpacing == null ? 0 : pairSpacing;
			if (spacing != 0 && r < 2) {
				warn("a runway spacing needs two runways; left out");
				spacing = 0;
			}
			AirportSpec spec = new AirportSpec(r, len, wid, g, t, false, heading == null ? AirportSpec.DEFAULT_HEADING : heading,
					paint, lights, apronPaint, tower, fore, signs, pads, lanes, support, fence, approach, transit, raised, spacing,
					centrelineLights == null || centrelineLights, touchdownLights == null || touchdownLights,
					blueEdgeLights == null || blueEdgeLights, category == null ? 0 : category);
			if (rail) {
				if (!t) {
					warn("a railway station needs the terminal over it; left out");
				} else if (!AirportStation.fits(spec)) {
					warn("a railway station fits only under a terminal at least " + AirportStation.MIN_TERMINAL_DEPTH
							+ " deep (a runway " + AirportGeometry.REAL_WIDTH + " or more wide); left out");
				} else {
					spec = spec.withRail(true);
				}
			}
			return spec;
		}
	}
}
