package org.mtr.aurelia.road.road.junction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.road.RoadPlanParams;
import org.mtr.aurelia.road.road.RoadPlanner;
import org.mtr.aurelia.road.road.RoadProfile;
import org.mtr.aurelia.road.road.RoadProfiles;
import org.mtr.aurelia.road.road.graph.RoadGraph;

/**
 * One-way junction arms and slip roads (2026-12-01), in their own class so they outlive JunctionTemplatesTest: they
 * guard traffic direction and the saved armFlows key, so a reloaded junction never sends traffic the wrong way.
 */
class OneWayArmsTest {
    private static final RoadPlanParams.DrivingSide[] SIDES = RoadPlanParams.DrivingSide.values();

    /**
     * Slip roads (2026-12-01): a T whose stem is a one-way arm only takes traffic in, or only lets it out, on both driving
     * sides, MTR lays every lane, and a slip road joined to the arm the wrong way round is refused. The arm's flow
     * survives a save and a reload, so a reloaded junction doesn't send traffic the wrong way; a junction with two-way arms
     * saves no flows, as before.
     */
    @Test
    void oneWayArmsCarryTrafficOnlyTheLegalWay() throws Exception {
        for (RoadPlanParams.DrivingSide side : SIDES) {
            for (RoadPlanParams.Junction.Flow flow : List.of(RoadPlanParams.Junction.Flow.IN, RoadPlanParams.Junction.Flow.OUT)) {
                List<RoadPlanParams.Junction.Flow> flows = List.of(RoadPlanParams.Junction.Flow.BOTH, RoadPlanParams.Junction.Flow.BOTH, flow);
                for (int size : JunctionTemplates.CORNER_RADII) {
                    String what = flow + " " + size + " " + side;
                    JunctionTemplate t = JunctionTemplates.of(JunctionTemplates.T_JUNCTION, size, List.of("city-17", "city-17", "slip-13"), flows, side)
                            .orElseThrow(() -> new AssertionError(what));
                    assertEquals(List.of(), t.unlaidLinks(), what);
                    assertEquals(flows, t.armFlows(), what);
                    assertEquals(4, t.movements().size(), what + ": along the major road both ways, and the stem to or from each side");
                    for (JunctionTemplate.Movement movement : t.movements()) {
                        assertTrue(movement.fromArm() != 2 || flow == RoadPlanParams.Junction.Flow.IN, what + ": traffic out of an in-only arm");
                        assertTrue(movement.toArm() != 2 || flow == RoadPlanParams.Junction.Flow.OUT, what + ": traffic into an out-only arm");
                    }
                    // Two-way layouts on a one-way arm, and the other way round, have no piece.
                    assertEquals(Optional.empty(), JunctionTemplates.of(JunctionTemplates.T_JUNCTION, size, profiles(JunctionTemplates.T_JUNCTION, RoadProfiles.CITY_17), flows, side));
                    assertEquals(Optional.empty(), JunctionTemplates.of(JunctionTemplates.T_JUNCTION, size, List.of("city-17", "city-17", "slip-13"), side));
                }
                JunctionTemplate t = JunctionTemplates.of(JunctionTemplates.T_JUNCTION, 10, List.of("city-17", "city-17", "slip-13"), flows, side).orElseThrow();
                for (int index = 0; index < 2; index++) {
                    // A slip road heading north whose end (index 1) or start (index 0) is at the stem's port.
                    RoadPlanParams slip = index == 1
                            ? RoadPlanParams.straight("slip-13", RoadPlanParams.End.at(0, 64, 40, Heading.N), RoadPlanParams.End.at(0, 64, 20, Heading.N))
                            : RoadPlanParams.straight("slip-13", RoadPlanParams.End.at(0, 64, 20, Heading.S), RoadPlanParams.End.at(0, 64, 40, Heading.S));
                    Map<UUID, RoadPlanParams> roads = new LinkedHashMap<>();
                    roads.put(UUID.randomUUID(), slip.withDrivingSide(side));
                    JunctionSnap.Result result = JunctionSnap.snap(t, RoadGraph.of(roads), 0, 64, 20, 2);
                    boolean legal = (index == 1) == (flow == RoadPlanParams.Junction.Flow.IN);
                    String what = flow + " slip " + (index == 1 ? "end" : "start") + " " + side;
                    if (!legal) {
                        assertEquals(new JunctionSnap.Refused(org.mtr.aurelia.road.road.RoadJoins.ONE_WAY_ARM_AGAINST), result, what);
                        continue;
                    }
                    RoadPlanParams placed = assertInstanceOf(JunctionSnap.Placed.class, result, what).params();
                    assertTrue(RoadPlanner.plan(placed, WorldLimits.OVERWORLD, roads).isPlanned(), what);
                    assertEquals(flows, placed.junction().orElseThrow().armFlows(), what);
                    assertEquals(placed, RoadPlanParams.decode(placed.encode()), what);
                    assertEquals(placed, org.mtr.aurelia.road.road.RoadParamsJson.fromJson(org.mtr.aurelia.road.road.RoadParamsJson.toJson(placed)), what);
                }
            }
        }
        RoadPlanParams.Junction twoWay = new RoadPlanParams.Junction(JunctionTemplates.T_JUNCTION, 10, profiles(JunctionTemplates.T_JUNCTION, RoadProfiles.CITY_17),
                java.util.Collections.nCopies(3, RoadPlanParams.Junction.Flow.BOTH));
        assertEquals(List.of(), twoWay.armFlows());
        RoadPlanParams old = RoadPlanParams.straight("city-17", end(0, Heading.E), end(20, Heading.E));
        JunctionSnap.Placed placed = assertInstanceOf(JunctionSnap.Placed.class, JunctionSnap.snap(
                JunctionTemplates.of(JunctionTemplates.T_JUNCTION, 10, twoWay.armProfiles(), RoadPlanParams.DrivingSide.LHT).orElseThrow(),
                RoadGraph.of(Map.of(UUID.randomUUID(), old)), 20, 64, 0, 0));
        assertTrue(!org.mtr.aurelia.road.road.RoadParamsJson.toJson(placed.params()).getAsJsonObject("junction").has("armFlows"));
    }

    /**
     * Slip roads meet city roads (2026-12-01): a T on a City street takes a slip road on its stem, and the hidden MTR
     * track at the stem runs only the legal way, on both driving sides: away from the junction onto a slip road whose
     * start is there, towards it from one whose end is there. A slip road drawn onto the stem the wrong way round is
     * refused, and one drawn the right way joins.
     */
    @Test
    void slipRoadTrackAtACityTeeRunsOnlyTheLegalWay() {
        WorldLimits tracked = WorldLimits.OVERWORLD.withModBlocks(java.util.Set.of(org.mtr.aurelia.road.road.nodes.MtrNodes.BLOCK));
        for (RoadPlanParams.DrivingSide side : SIDES) {
            for (String major : List.of("city-17")) {
                for (boolean slipEnd : List.of(true, false)) {
                    String what = major + " slip " + (slipEnd ? "end" : "start") + " " + side;
                    JunctionTemplate t = JunctionTemplates.slipTee(10, major, "slip-13", slipEnd, side).orElseThrow(() -> new AssertionError(what));
                    RoadPlanParams slip = slipEnd
                            ? RoadPlanParams.straight("slip-13", RoadPlanParams.End.at(0, 64, 40, Heading.N), RoadPlanParams.End.at(0, 64, 20, Heading.N))
                            : RoadPlanParams.straight("slip-13", RoadPlanParams.End.at(0, 64, 20, Heading.S), RoadPlanParams.End.at(0, 64, 40, Heading.S));
                    Map<UUID, RoadPlanParams> roads = new LinkedHashMap<>();
                    roads.put(UUID.randomUUID(), slip.withDrivingSide(side));
                    JunctionSnap.Placed placed = assertInstanceOf(JunctionSnap.Placed.class,
                            JunctionSnap.snap(t, RoadGraph.of(roads), 0, 64, 20, JunctionTemplates.STEM), what);
                    org.mtr.aurelia.road.proto.PlanResult result = RoadPlanner.plan(placed.params().withNodeAids(RoadPlanParams.NodeAids.TRACK), tracked, roads);
                    assertTrue(result.isPlanned(), what);
                    RoadPlanParams.End stem = placed.junction().arm(JunctionTemplates.STEM);
                    int atStem = 0;
                    for (org.mtr.aurelia.road.undo.SideEffect effect : result.sideEffects()) {
                        if (!(effect instanceof org.mtr.aurelia.road.undo.SideEffect.TrackRail rail)) {
                            continue;
                        }
                        boolean fromStem = rail.ax() == stem.x() && rail.az() == stem.z();
                        boolean toStem = rail.bx() == stem.x() && rail.bz() == stem.z();
                        if (!fromStem && !toStem) {
                            continue;
                        }
                        atStem++;
                        assertEquals(0, rail.speedFromB(), what + ": junction track runs one way");
                        assertTrue(slipEnd ? fromStem : toStem, what + ": track runs " + (slipEnd ? "into" : "out of") + " the slip road the wrong way");
                    }
                    assertEquals(2, atStem, what + ": the slip road turns to or from both sides of the major road");
                    UUID junctionId = UUID.randomUUID();
                    Map<UUID, RoadPlanParams> junctionOnly = Map.of(junctionId, placed.params());
                    RoadPlanParams.End port = new RoadPlanParams.End(stem.x(), stem.y(), stem.z(), stem.heading(), Optional.of(junctionId),
                            java.util.OptionalInt.of(org.mtr.aurelia.road.road.RoadJoins.ARM_PORTS + JunctionTemplates.STEM));
                    // Away from the junction: the stem is the road's start. Towards it: the stem is its end.
                    RoadPlanParams away = RoadPlanParams.straight("slip-13", port, RoadPlanParams.End.at(stem.x() + 20 * dx(stem), stem.y(), stem.z() + 20 * dz(stem), stem.heading()))
                            .withDrivingSide(side);
                    RoadPlanParams towards = RoadPlanParams.straight("slip-13", RoadPlanParams.End.at(stem.x() + 20 * dx(stem), stem.y(), stem.z() + 20 * dz(stem), stem.heading().opposite()),
                            new RoadPlanParams.End(stem.x(), stem.y(), stem.z(), stem.heading().opposite(), port.snapRoadId(), port.snapPortIndex())).withDrivingSide(side);
                    RoadPlanParams legal = slipEnd ? towards : away;
                    RoadPlanParams wrong = slipEnd ? away : towards;
                    assertEquals(Optional.of(org.mtr.aurelia.road.road.RoadJoins.ONE_WAY_ARM_AGAINST), RoadPlanner.plan(wrong, WorldLimits.OVERWORLD, junctionOnly).code(), what);
                    assertTrue(RoadPlanner.plan(legal, WorldLimits.OVERWORLD, junctionOnly).isPlanned(), what + ": " + RoadPlanner.plan(legal, WorldLimits.OVERWORLD, junctionOnly).code());
                }
            }
        }
    }

    private static int dx(RoadPlanParams.End port) {
        return (int) StrictMath.round(port.heading().cos());
    }

    private static int dz(RoadPlanParams.End port) {
        return (int) StrictMath.round(port.heading().sin());
    }

    private static RoadPlanParams.End end(int x, Heading heading) {
        return RoadPlanParams.End.at(x, 64, 0, heading);
    }

    private static List<String> profiles(String templateId, RoadProfile profile) {
        return java.util.Collections.nCopies(JunctionTemplates.armCount(templateId), profile.id());
    }
}
