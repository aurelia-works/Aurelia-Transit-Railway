package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What every generated station owes the people in it, whatever its words are: real stations, invented ones nobody tuned the
 * generator for, and a handful drawn by chance. Each check stands for a defect that was seen in a picture before it was a test.
 */
class StationArchitectureTest {

	/** Real stations, then invented ones that were written down before the generator was changed for any of them, then two that once had a closed way. */
	private static final List<String> STATIONS = List.of(
			"st pancras international", "milano centrale", "mumbai csmt", "4 track hamburg hbf, 96 long",
			"two track brick station, side platforms, 120 long, small station building with footbridge, named Ashcombe",
			"four track clinker station, island platforms, 180 long, city station building with footbridge, escalators, named Colenfeld",
			"three track bangkok terminus, 120 long, city station building, train shed, named Bayfront",
			"six track art deco station, three island platforms, 200 long, grand station building with footbridge, train shed, named Luxor Road",
			"two track art deco elevated station, side platforms, 120 long, named Palisade",
			"three track milan station, 150 long, small station building, named Borgo Secco",
			"four track modern station, two island platforms, 96 long, station building with footbridge and underpass, bus station, parking, named Riverside",
			"two track stacked deep tube station, 50 blocks deep, 150 long, named Alder",
			"four track milan interchange hub, 160 long, named Porta Nuova",
			"six track modern hub, 180 long, canopies, city station building, named Kreuzfeld",
			"two track teddington terminus, 24 long, small station building, named Lynford",
			"1 track real paris station, 32 long, gable canopies, named Alpha Centraal", // doors past the platform's end were a way round the gates
			"two track japanese station, 35 long, station building, named Kawai",
			"three track concrete station, 32 long, 10 wide platforms, city station building with footbridge, stairs both ways, seed w27",
			"nine track victorian terminus, island platforms, 157 long, 10 wide platforms, no roof, small station building, seed s228", // a small house at the end of a wide railway: its tracks ran past it
			"seven track swiss station, side platforms, 167 long, 9 wide platforms, grand station building, seed s582"); // boards of a train shed over the hall's doors, held by nothing
	private static final int BY_CHANCE = 8;
	/** Blocks of two halves that do not stand without each other. */
	private static final Set<String> TWO_HIGH = Set.of("aurelia_transit_architecture:entrance_pylon", "aurelia_transit_architecture:passenger_info_kiosk", "aurelia_transit_architecture:ticket_vending_machine");

	private static final String[] STYLES = {"modern", "amsterdam", "antwerp", "hamburg", "berlin", "zurich", "victorian", "art deco", "tokyo", "bangkok", "paris", "concrete"};
	private static final String[] KINDS = {" station, small station building with footbridge", " station, city station building with underpass", " terminus, city station building", " elevated station"};
	private static final String[] MORE = {"", ", train shed", ", bus station", ", travelators", ", mezzanine", ", stairs both ways, escalators"};

	static Stream<String> stations() {
		final List<String> all = new ArrayList<>(STATIONS);
		final Random random = new Random(20261222);
		for (int n = 0; n < BY_CHANCE; n++) {
			all.add((2 + random.nextInt(6)) + " track " + STYLES[random.nextInt(STYLES.length)] + KINDS[n % KINDS.length] + ", " + (60 + 20 * random.nextInt(6)) + " long, "
					+ (6 + 2 * random.nextInt(4)) + " wide platforms" + MORE[random.nextInt(MORE.length)] + ", seed a" + n);
		}
		return all.stream();
	}

	@ParameterizedTest
	@MethodSource("stations")
	void everyWayIsOpenAndEveryRoofIsClosed(String words) {
		final StationSpec spec = StationDescriptionParser.parse(words).spec();
		if (StationSite.covers(spec)) {
			// a room nobody reaches, a door onto nothing, a flight without a floor at its head
			assertEquals(List.of(), StationSite.of(spec).model(spec).faults(), words);
		}
		final StationPlan plan = StationPlanner.plan(spec);
		assertEquals(List.of(), LayoutValidator.validate(plan), words);
		final StationAudit.Result audit = StationAudit.audit(plan);
		assertTrue(audit.buildable(), words);
		// the gates of a short station could be walked round, which the audit only warns of
		assertTrue(audit.checks().stream().noneMatch(c -> c.topic() == StationAudit.Topic.FARE_LINE && c.status() != StationAudit.Status.PASS), words);
		final long letters = plan.blocks().stream().filter(b -> b.blockId().equals(PlanFitOut.LETTER)).count();
		final long name = spec.name().toLowerCase(java.util.Locale.ROOT).chars().filter(c -> c >= 'a' && c <= 'z').count();
		// piers stood before half the letters of a small station's name
		assertEquals(0, name == 0 ? 0 : letters % name, "a name with letters missing: " + words);
		final Map<StationPlanner.Cell, PlannedBlock> cells = cells(plan);
		for (final PlannedBlock block : plan.blocks()) {
			if (TWO_HIGH.contains(block.blockId()) && !block.state().contains("half=upper")) {
				// a kiosk without its upper half falls down in the world, and the build stopped there
				final PlannedBlock over = cells.get(new StationPlanner.Cell(block.u(), block.y() + 1, block.v()));
				assertTrue(over != null && over.blockId().equals(block.blockId()) && over.state().contains("half=upper"), "half of " + block + ": " + words);
			}
			if (block.state().contains("arm=true") || block.state().contains("post=true")) {
				// against a whole block the game folds the bracket away, so the station built was not the station planned
				final LocalDir back = block.front().opposite();
				final PlannedBlock behind = cells.get(new StationPlanner.Cell(block.u() + ConcourseFit.du(back), block.y(), block.v() + ConcourseFit.dv(back)));
				assertTrue(behind != null && !behind.blockId().contains("panel") && !behind.blockId().contains("cladding"), "a bracket on " + behind + ": " + words);
			}
			if (block.role() == Role.STAIR && block.blockId().contains("stair")) {
				// beams hung across the stairs down to the undercrofts of St Pancras and Milan
				for (int y = 2; y <= 3; y++) {
					final PlannedBlock over = cells.get(new StationPlanner.Cell(block.u(), block.y() + y, block.v()));
					assertTrue(over == null || over.blockId().equals("minecraft:light") || over.role().passable() || over.role() == Role.RAILING || over.role() == Role.STAIR, "in the way over a step: " + over + ": " + words);
				}
			}
			if (block.role() == Role.ROOF && block.blockId().contains("canopy") && spec.roof() == RoofType.HALL) {
				// the sheets are a few pixels deep, so the sky showed through every step of a flat shed
				for (final LocalDir dir : LocalDir.values()) {
					final int u = block.u() + ConcourseFit.du(dir);
					final int v = block.v() + ConcourseFit.dv(dir);
					final PlannedBlock lower = cells.get(new StationPlanner.Cell(u, block.y() - 1, v));
					assertTrue(cells.containsKey(new StationPlanner.Cell(u, block.y(), v)) || lower == null || lower.role() != Role.ROOF
							|| cells.containsKey(new StationPlanner.Cell(block.u(), block.y() - 1, block.v())), "a slit in the roof beside " + block + ": " + words);
				}
			}
		}
	}

	/** The palace was put square across the ends of all its tracks; it stands to one side, and the suburban platforms run in past it. */
	@Test
	void mumbaisSuburbanPlatformsLieBesideItsPalace() {
		final StationPlan plan = StationPlanner.plan(StationDescriptionParser.parse("mumbai csmt").spec());
		final int side = plan.blocks().stream().filter(b -> b.role() == Role.WALL && b.y() > 12).mapToInt(PlannedBlock::u).min().orElseThrow();
		assertEquals(3, plan.layout().platforms().stream().filter(band -> band.uMax() < side).count(), "the palace begins at " + side);
	}

	/** A country station of two tracks stood under a great station's train shed that nobody had asked for. */
	@Test
	void aSmallStationHasCanopiesUnlessItAsksForAShed() {
		assertEquals(RoofType.CANOPY, StationDescriptionParser.parse("two track brick station, small station building").spec().roof());
		assertEquals(RoofType.HALL, StationDescriptionParser.parse("two track brick station, small station building, train shed").spec().roof());
		assertEquals(RoofType.HALL, StationDescriptionParser.parse("six track hamburg station").spec().roof());
	}

	/** Seats round the lift of a hall, and door markers before the way out of another, left a platform with stairs only. */
	@ParameterizedTest
	@ValueSource(strings = {"6 track modern station, island and side platforms, 155 long, 14 wide platforms, train shed, city station building, with underpass, open fare line, seed s51",
			"3 track berlin station, island platforms, 96 long, 8 wide platforms, butterfly canopies, city station building, step-free, seed s455"})
	void nothingStandsInTheWayToALift(String words) {
		final StationAudit.Result audit = StationAudit.audit(StationPlanner.plan(StationDescriptionParser.parse(words).spec()));
		assertEquals(List.of(), audit.checks().stream().filter(c -> c.topic() == StationAudit.Topic.ACCESS && c.status() != StationAudit.Status.PASS).toList(), words);
	}

	/** Bus stations, car parks and travelators were understood, planned as nothing and never mentioned. */
	@ParameterizedTest
	@ValueSource(strings = {"four track brick station, two island platforms, 100 long, 12 wide platforms, small station building with footbridge",
			"four track terminus, 100 long, city station building", "two track elevated station, island platform, 100 long, 12 wide platforms"})
	void whatIsAskedForIsBuiltOrRefusedInWords(String base) {
		final ParseResult plain = StationDescriptionParser.parse(base);
		final Map<StationPlanner.Cell, PlannedBlock> before = cells(StationPlanner.plan(plain.spec()));
		final List<String> silent = new ArrayList<>();
		for (final String option : List.of("bus station", "parking", "travelators", "mezzanine", "open fare line", "enclosed stairs", "escalators", "stairs both ways", "underpass", "entrance 9 wide")) {
			final ParseResult asked = StationDescriptionParser.parse(base + ", " + option);
			if (asked.warnings().size() <= plain.warnings().size() && asked.ignored().isEmpty() && !asked.spec().equals(plain.spec())
					&& cells(StationPlanner.plan(asked.spec())).equals(before)) {
				silent.add(option);
			}
		}
		assertEquals(List.of(), silent, base);
	}

	private static Map<StationPlanner.Cell, PlannedBlock> cells(StationPlan plan) {
		final Map<StationPlanner.Cell, PlannedBlock> cells = new HashMap<>();
		plan.blocks().forEach(block -> cells.put(new StationPlanner.Cell(block.u(), block.y(), block.v()), block));
		return cells;
	}
}
