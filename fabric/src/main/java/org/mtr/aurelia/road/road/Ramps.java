/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.mtr.aurelia.road.geom.BlockStep;
import org.mtr.aurelia.road.geom.BlockXZ;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.road.raster.Column;
import org.mtr.aurelia.road.road.solve.LaneNode;
import org.mtr.aurelia.road.road.solve.LaneOffsets;
import org.mtr.aurelia.road.road.solve.PieceSolver;
import org.mtr.aurelia.road.undo.SideEffect;

/**
 * Slip road ramps on the side of a highway (2026-12-01; {@link RoadPlanParams#ramps}). A ramp belongs to one
 * carriageway and sits beside its outside lane, past the hard shoulder:
 * <ul>
 *   <li><b>Exit:</b> a diverge. A lane leaves the outside lane {@link #taperLength} blocks before the gore and runs out
 *       to the ramp's port, where a slip road's start joins it.</li>
 *   <li><b>Entry:</b> a merge. A slip road's end joins the ramp's port, and its lane runs into the outside lane
 *       {@link #taperLength} blocks after it.</li>
 * </ul>
 * The taper length is FDOT FDM 211.2.4's merging taper, L = W·S for design speeds of 45 mph and up, with W one 12 ft
 * lane and S the layout group's track speed in mph, at 1 block = 1 m (80 km/h: 600 ft, 183 blocks). FDM 211.13 allows
 * taper-type ramp terminals, so there is no separate parallel lane. The ground between the highway's edge and the slip
 * road is paved as a wedge that widens to the slip road's width at the gore. The highway's own centre barrier, lights
 * and paint are left as they are.
 *
 * <p>Ramps need a straight, level road along the grid in one piece, as a station stop does. A ramp's port is port
 * {@link #FIRST_PORT} + its index among the road's ramps ({@code snapPortIndex}).
 */
public final class Ramps {
    /** The port index of a road's first ramp: after its start and end (0 and 1). */
    public static final int FIRST_PORT = 2;
    /** A ramp or its taper stays this far from the road's ends, in blocks. */
    public static final int END_MARGIN = 4;
    /** The layout a ramp's port takes: a slip road. */
    public static final RoadProfile RAMP_PROFILE = RoadProfiles.SLIP_13;
    /** A highway's ramps don't fit it: not a straight, level road along the grid, too short, or a ramp off its length. */
    public static final String RAMP_NOT_HERE = "RAMP_NOT_HERE";

    private static final double LANE_FEET = 12; // W: one 12 ft lane
    private static final double KM_PER_MILE = 1.609344;
    private static final double METRES_PER_FOOT = 0.3048;

    private Ramps() {
    }

    /** One ramp worked out on its road: its port, the outside lane's node where it leaves or joins, and which way traffic runs. */
    public record Placed(RoadPlanParams.Ramp ramp, int index, LaneNode port, LaneNode lane, Heading travel, int side, int along, int laneAlong) {
        /** The ramp's port as a road port: a slip road's start leaves an exit's; a slip road's end arrives at an entry's. */
        public RoadJoins.Port asPort() {
            Heading outgoing = this.ramp.kind() == RoadPlanParams.Ramp.Kind.EXIT ? this.travel : this.travel.opposite();
            return new RoadJoins.Port(FIRST_PORT + this.index, this.port.x(), this.port.y(), this.port.z(), outgoing, RAMP_PROFILE.id(), 0);
        }

        /** Whether a road's end (not its start) is what joins this ramp's port: an entry's. */
        public boolean takesEnd() {
            return this.ramp.kind() == RoadPlanParams.Ramp.Kind.ENTRY;
        }
    }

    /** The taper length for {@code profile}'s layout group, in blocks (FDM 211.2.4: L = W·S, S in mph). */
    public static int taperLength(RoadProfile profile) {
        long mph = StrictMath.round(profile.group().trackSpeed() / KM_PER_MILE);
        return (int) StrictMath.round(LANE_FEET * mph * METRES_PER_FOOT);
    }

    /** The ramps of {@code params} worked out, or empty when any of them doesn't fit (see {@link #RAMP_NOT_HERE}). */
    public static Optional<List<Placed>> placed(RoadPlanParams params) {
        if (params.ramps().isEmpty()) {
            return Optional.of(List.of());
        }
        Optional<RoadProfile> found = RoadProfiles.byId(params.profileId());
        if (found.isEmpty() || !params.isRoad() || params.ends().size() != 2) {
            return Optional.empty();
        }
        RoadProfile profile = found.get();
        RoadPlanParams.End start = params.ends().get(0);
        RoadPlanParams.End end = params.ends().get(1);
        Heading heading = start.heading();
        if (heading != end.heading() || !heading.isCardinal() || start.y() != end.y()) {
            return Optional.empty();
        }
        BlockStep u = unit(heading);
        int length = (end.x() - start.x()) * u.dx() + (end.z() - start.z()) * u.dz();
        if (length <= 0 || end.x() - start.x() != u.dx() * length || end.z() - start.z() != u.dz() * length) {
            return Optional.empty(); // not one straight along its heading
        }
        int taper = taperLength(profile);
        int portLateral = (profile.width() + RAMP_PROFILE.width()) / 2; // the slip road's centre line, its edge on the highway's
        List<Placed> placed = new ArrayList<>();
        for (int i = 0; i < params.ramps().size(); i++) {
            RoadPlanParams.Ramp ramp = params.ramps().get(i);
            Lane.Direction wanted = ramp.withReference() ? Lane.Direction.WITH_REFERENCE : Lane.Direction.AGAINST_REFERENCE;
            Optional<Lane> outside = profile.lanes().stream().filter(lane -> lane.direction().on(params.drivingSide()) == wanted)
                    .max((a, b) -> Double.compare(StrictMath.abs(a.offset()), StrictMath.abs(b.offset())));
            if (outside.isEmpty() || outside.get().offset() == 0) {
                return Optional.empty();
            }
            int side = outside.get().offset() > 0 ? 1 : -1;
            Heading travel = ramp.withReference() ? heading : heading.opposite();
            int forward = ramp.withReference() ? 1 : -1; // along the road, the way this carriageway's traffic runs
            int along = (int) StrictMath.rint(ramp.at());
            int laneAlong = along + forward * (ramp.kind() == RoadPlanParams.Ramp.Kind.EXIT ? -taper : taper);
            if (StrictMath.min(along, laneAlong) < END_MARGIN || StrictMath.max(along, laneAlong) > length - END_MARGIN) {
                return Optional.empty();
            }
            BlockStep laneOffset = LaneOffsets.of(heading, outside.get().offset());
            BlockStep portOffset = LaneOffsets.of(heading, side * portLateral);
            LaneNode lane = new LaneNode(outside.get().index() + 1, start.x() + u.dx() * laneAlong + laneOffset.dx(), start.y(),
                    start.z() + u.dz() * laneAlong + laneOffset.dz(), travel);
            LaneNode port = new LaneNode(1, start.x() + u.dx() * along + portOffset.dx(), start.y(), start.z() + u.dz() * along + portOffset.dz(), travel);
            LaneNode from = ramp.kind() == RoadPlanParams.Ramp.Kind.EXIT ? lane : port;
            LaneNode to = ramp.kind() == RoadPlanParams.Ramp.Kind.EXIT ? port : lane;
            if (PieceSolver.laneLink(new BlockStep(to.x() - from.x(), to.z() - from.z()), travel, travel).isEmpty()) {
                return Optional.empty();
            }
            placed.add(new Placed(ramp, i, port, lane, travel, side, along, laneAlong));
        }
        return Optional.of(List.copyOf(placed));
    }

    /** The ports of {@code params}' ramps, in ramp order, or none when they don't fit. */
    public static List<RoadJoins.Port> ports(RoadPlanParams params) {
        return placed(params).orElse(List.of()).stream().map(Placed::asPort).toList();
    }

    /** The nodes ramps add to a road: on each outside lane where a ramp leaves or joins it, and at each port. */
    public static List<LaneNode> nodes(List<Placed> ramps) {
        List<LaneNode> nodes = new ArrayList<>();
        for (Placed ramp : ramps) {
            nodes.add(ramp.lane());
            nodes.add(ramp.port());
        }
        return nodes;
    }

    /**
     * The road's lane rails {@code rails} with its ramps: each outside lane's rail split at the node where a ramp leaves
     * or joins it, and a one-way rail between that node and the ramp's port, the way the carriageway's traffic runs.
     */
    public static List<SideEffect> track(List<SideEffect> rails, List<Placed> ramps, int speed) {
        List<SideEffect> out = new ArrayList<>(rails);
        for (Placed ramp : ramps) {
            LaneNode node = ramp.lane();
            for (int i = 0; i < out.size(); i++) {
                if (!(out.get(i) instanceof SideEffect.TrackRail rail) || rail.ay() != node.nodeY() || !between(rail, node)) {
                    continue;
                }
                out.set(i, new SideEffect.TrackRail(rail.ax(), rail.ay(), rail.az(), rail.aFacing(), node.x(), node.nodeY(), node.z(), node.mtrFacing(),
                        rail.speedFromA(), rail.speedFromB(), rail.shape(), rail.radius(), rail.use()));
                out.add(i + 1, new SideEffect.TrackRail(node.x(), node.nodeY(), node.z(), node.mtrFacing(), rail.bx(), rail.by(), rail.bz(), rail.bFacing(),
                        rail.speedFromA(), rail.speedFromB(), rail.shape(), rail.radius(), rail.use()));
                break;
            }
            LaneNode from = ramp.ramp().kind() == RoadPlanParams.Ramp.Kind.EXIT ? node : ramp.port();
            LaneNode to = ramp.ramp().kind() == RoadPlanParams.Ramp.Kind.EXIT ? ramp.port() : node;
            out.add(new SideEffect.TrackRail(from.x(), from.nodeY(), from.z(), from.mtrFacing(), to.x(), to.nodeY(), to.z(), to.mtrFacing(), speed, 0,
                    SideEffect.TrackRail.Shape.QUADRATIC, 0, SideEffect.TrackRail.Use.LANE));
        }
        return out;
    }

    /** Whether {@code node} is strictly inside the straight rail {@code rail} along the grid. */
    private static boolean between(SideEffect.TrackRail rail, LaneNode node) {
        if (rail.ax() == rail.bx() && rail.ax() == node.x()) {
            return StrictMath.min(rail.az(), rail.bz()) < node.z() && node.z() < StrictMath.max(rail.az(), rail.bz());
        }
        if (rail.az() == rail.bz() && rail.az() == node.z()) {
            return StrictMath.min(rail.ax(), rail.bx()) < node.x() && node.x() < StrictMath.max(rail.ax(), rail.bx());
        }
        return false;
    }

    /**
     * The paved wedge of each ramp, beside the highway: from the highway's outer row out to the slip road's far edge at
     * the gore, narrowing to nothing at the taper's other end. Its outermost row is a gutter.
     */
    public static Map<BlockXZ, Column> wedges(RoadPlanParams params, RoadProfile profile, List<Placed> ramps) {
        Map<BlockXZ, Column> columns = new LinkedHashMap<>();
        if (ramps.isEmpty()) {
            return columns;
        }
        RoadPlanParams.End start = params.ends().get(0);
        Heading heading = start.heading();
        BlockStep u = unit(heading);
        int edge = profile.width() / 2; // the highway's outer row (its gutter), from the centre line
        int full = RAMP_PROFILE.width();
        for (Placed ramp : ramps) {
            int from = StrictMath.min(ramp.along(), ramp.laneAlong());
            int to = StrictMath.max(ramp.along(), ramp.laneAlong());
            int span = to - from;
            for (int t = from; t <= to; t++) {
                double open = (double) StrictMath.abs(t - ramp.laneAlong()) / span; // 0 where the lane leaves, 1 at the gore
                int rows = (int) StrictMath.round(open * full);
                for (int r = 0; r < rows; r++) {
                    BlockStep off = LaneOffsets.of(heading, ramp.side() * (edge + r));
                    BlockXZ at = new BlockXZ(start.x() + u.dx() * t + off.dx(), start.z() + u.dz() * t + off.dz());
                    columns.put(at, new Column(r == rows - 1 && rows > 1 ? Band.GUTTER : Band.LANE, false, false));
                }
            }
        }
        return columns;
    }

    private static BlockStep unit(Heading heading) {
        return new BlockStep((int) StrictMath.round(heading.cos()), (int) StrictMath.round(heading.sin()));
    }
}
