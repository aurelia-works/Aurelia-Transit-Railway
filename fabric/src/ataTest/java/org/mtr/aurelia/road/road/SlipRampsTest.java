package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.proto.PlanResult;
import org.mtr.aurelia.road.road.RoadPlanParams.DrivingSide;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.RoadPlanParams.Ramp;
import org.mtr.aurelia.road.road.nodes.MtrNodes;
import org.mtr.aurelia.road.road.solve.LaneNode;
import org.mtr.aurelia.road.undo.SideEffect;

/**
 * Slip road ramps on a highway's side (2026-12-01): traffic only runs the legal way on and off them, on both driving
 * sides, and a slip road joined to a ramp the wrong way round is refused. A highway saved before ramps reads back the same.
 */
class SlipRampsTest {
    private static final WorldLimits TRACKED = WorldLimits.OVERWORLD.withModBlocks(Set.of(MtrNodes.BLOCK));
    private static final int LENGTH = 500;

    private static RoadPlanParams highway(String profile, DrivingSide side) {
        RoadPlanParams road = RoadPlanParams.straight(profile, End.at(0, 64, 0, Heading.E), End.at(LENGTH, 64, 0, Heading.E)).withDrivingSide(side)
                .withPalette(org.mtr.aurelia.road.road.palette.BuiltInPalettes.STRATOS_UK_ID); // has the rail median dual-51 needs
        double middle = LENGTH / 2.0;
        return road.withRamps(List.of(new Ramp(middle - 30, Ramp.Kind.EXIT, true), new Ramp(middle + 30, Ramp.Kind.ENTRY, true),
                new Ramp(middle + 30, Ramp.Kind.EXIT, false), new Ramp(middle - 30, Ramp.Kind.ENTRY, false)));
    }

    @Test
    void rampTrackRunsOnlyTheLegalWay() {
        for (DrivingSide side : DrivingSide.values()) {
            for (String profile : List.of("dual-33", "dual-51")) {
                RoadPlanParams road = highway(profile, side);
                PlanResult result = RoadPlanner.plan(road.withNodeAids(RoadPlanParams.NodeAids.TRACK), TRACKED);
                assertTrue(result.isPlanned(), profile + " " + side + ": " + result.code());
                List<Ramps.Placed> ramps = Ramps.placed(road).orElseThrow();
                assertEquals(4, ramps.size());
                for (Ramps.Placed ramp : ramps) {
                    String what = profile + " " + side + " " + ramp.ramp();
                    LaneNode port = ramp.port();
                    LaneNode lane = ramp.lane();
                    boolean exit = ramp.ramp().kind() == Ramp.Kind.EXIT;
                    int atPort = 0;
                    int atLane = 0;
                    for (SideEffect effect : result.sideEffects()) {
                        if (!(effect instanceof SideEffect.TrackRail rail)) {
                            continue;
                        }
                        boolean aPort = rail.ax() == port.x() && rail.az() == port.z();
                        boolean bPort = rail.bx() == port.x() && rail.bz() == port.z();
                        boolean aLane = rail.ax() == lane.x() && rail.az() == lane.z();
                        boolean bLane = rail.bx() == lane.x() && rail.bz() == lane.z();
                        atLane += aLane || bLane ? 1 : 0;
                        if (!aPort && !bPort) {
                            continue;
                        }
                        atPort++;
                        assertEquals(0, rail.speedFromB(), what + ": a ramp's track runs one way");
                        assertTrue(exit ? aLane && bPort : aPort && bLane, what + ": the ramp's track runs " + (exit ? "off" : "onto") + " the highway");
                    }
                    assertEquals(1, atPort, what);
                    assertEquals(3, atLane, what + ": the outside lane is split where the ramp leaves or joins it");
                    // The outside lane runs the carriageway's way: its traffic reaches the ramp's node from upstream.
                    assertEquals(exit ? Integer.signum(ramp.along() - ramp.laneAlong()) : Integer.signum(ramp.laneAlong() - ramp.along()),
                            ramp.ramp().withReference() ? 1 : -1, what);
                }
            }
        }
    }

    @Test
    void slipRoadsJoinRampsOnlyTheLegalWay() {
        for (DrivingSide side : DrivingSide.values()) {
            RoadPlanParams road = highway("dual-33", side);
            UUID id = UUID.randomUUID();
            Map<UUID, RoadPlanParams> placed = new LinkedHashMap<>();
            placed.put(id, road);
            for (Ramps.Placed ramp : Ramps.placed(road).orElseThrow()) {
                String what = side + " " + ramp.ramp();
                LaneNode port = ramp.port();
                Heading travel = ramp.travel();
                int dx = (int) StrictMath.round(travel.cos());
                int dz = (int) StrictMath.round(travel.sin());
                OptionalInt index = OptionalInt.of(Ramps.FIRST_PORT + ramp.index());
                End atPort = new End(port.x(), port.y(), port.z(), travel, Optional.of(id), index);
                End atPortBack = new End(port.x(), port.y(), port.z(), travel.opposite(), Optional.of(id), index);
                // Away from the highway with its traffic (an exit's slip road), and towards it (an entry's).
                RoadPlanParams away = RoadPlanParams.straight("slip-13", atPort, End.at(port.x() + 20 * dx, port.y(), port.z() + 20 * dz, travel))
                        .withDrivingSide(side);
                RoadPlanParams towards = RoadPlanParams.straight("slip-13", End.at(port.x() - 20 * dx, port.y(), port.z() - 20 * dz, travel), atPort)
                        .withDrivingSide(side);
                RoadPlanParams legal = ramp.ramp().kind() == Ramp.Kind.EXIT ? away : towards;
                PlanResult ok = RoadPlanner.plan(legal, WorldLimits.OVERWORLD, placed);
                assertTrue(ok.isPlanned(), what + ": " + ok.code());
                // The same ramp joined against its traffic: the slip road's other end on the port.
                RoadPlanParams wrong = ramp.ramp().kind() == Ramp.Kind.EXIT
                        ? RoadPlanParams.straight("slip-13", End.at(port.x() + 20 * dx, port.y(), port.z() + 20 * dz, travel.opposite()), atPortBack)
                        : RoadPlanParams.straight("slip-13", atPortBack, End.at(port.x() - 20 * dx, port.y(), port.z() - 20 * dz, travel.opposite()));
                assertEquals(Optional.of(RoadJoins.ONE_WAY_AGAINST), RoadPlanner.plan(wrong.withDrivingSide(side), WorldLimits.OVERWORLD, placed).code(), what);
            }
        }
    }

    @Test
    void rampsSaveAndOldHighwaysReadTheSame() throws Exception {
        RoadPlanParams road = highway("dual-33", DrivingSide.RHT);
        assertEquals(road, RoadPlanParams.decode(road.encode()));
        assertEquals(road, RoadParamsJson.fromJson(RoadParamsJson.toJson(road)));
        RoadPlanParams old = RoadPlanParams.straight("dual-33", End.at(0, 64, 0, Heading.E), End.at(LENGTH, 64, 0, Heading.E));
        assertFalse(RoadParamsJson.toJson(old).has("ramps"));
        assertEquals(old, RoadPlanParams.decode(old.encode()));
        // Too short for the tapers: refused with a reason, not drawn without its ramps.
        RoadPlanParams shortRoad = RoadPlanParams.straight("dual-33", End.at(0, 64, 0, Heading.E), End.at(200, 64, 0, Heading.E))
                .withRamps(List.of(new Ramp(100, Ramp.Kind.EXIT, true)));
        assertEquals(Optional.of(Ramps.RAMP_NOT_HERE), RoadPlanner.plan(shortRoad, WorldLimits.OVERWORLD).code());
        // A highway with ramps doesn't switch side: its slip roads would face the other side's traffic.
        UUID id = UUID.randomUUID();
        assertEquals(Optional.empty(), SideSwitch.converted(id, Map.of(id, road), DrivingSide.LHT));
    }
}
