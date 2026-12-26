package org.mtr.aurelia.depot;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.route.RouteControl;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.data.RouteControlOptions;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Depot Health said "the track is joined now" while a route override sent the trains to a platform without track to it.
 * Needs the mixins, so it runs inside Fabric Loader.
 */
class TrackGapOverrideTest {

	private static final String[] DIMENSIONS = {"minecraft/overworld"};

	@AfterEach
	void clear() {
		RouteControlOptions.clearServer();
	}

	@Test
	void theBreakIsLookedForAtThePlatformTheOverrideChose(@TempDir Path folder) {
		final Simulator simulator = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		final Position start = new Position(0, 64, 0);
		final Position sidingEnd = new Position(20, 64, 0);
		final Position joinedStart = new Position(40, 64, 0);
		final Position joinedEnd = new Position(60, 64, 0);
		final Position lonelyStart = new Position(100, 64, 50);
		final Position lonelyEnd = new Position(120, 64, 50);
		simulator.rails.add(Rail.newSidingRail(start, Angle.E, sidingEnd, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
		simulator.rails.add(Rail.newRail(sidingEnd, Angle.E, joinedStart, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, false, TransportMode.TRAIN));
		simulator.rails.add(Rail.newPlatformRail(joinedStart, Angle.E, joinedEnd, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
		simulator.rails.add(Rail.newPlatformRail(lonelyStart, Angle.E, lonelyEnd, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
		final Platform joined = new Platform(joinedStart, joinedEnd, TransportMode.TRAIN, simulator);
		final Platform lonely = new Platform(lonelyStart, lonelyEnd, TransportMode.TRAIN, simulator);
		simulator.platforms.add(joined);
		simulator.platforms.add(lonely);
		simulator.sidings.add(new Siding(start, sidingEnd, 20, TransportMode.TRAIN, simulator));
		final Route route = new Route(TransportMode.TRAIN, simulator);
		route.getRoutePlatforms().add(new RoutePlatformData(joined.getId()));
		simulator.routes.add(route);
		final Depot depot = new Depot(TransportMode.TRAIN, simulator);
		depot.setCorners(new Position(-2, 0, -2), new Position(22, 100, 2));
		depot.getRouteIds().add(route.getId());
		depot.setRepeatInfinitely(true);
		simulator.depots.add(depot);

		simulator.sync();
		assertEquals(TrackGap.Kind.OPEN, TrackGapSync.look(simulator, depot.getId()).gap().kind());

		final RouteControlOptions options = new RouteControlOptions();
		options.set(route.getId(), new RouteControl(List.of(), Map.of(0, lonely.getId()), false));
		RouteControlOptions.publishServer(options);
		simulator.sync();
		assertEquals(TrackGap.Kind.NOT_JOINED, TrackGapSync.look(simulator, depot.getId()).gap().kind());
	}
}
