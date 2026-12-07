package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.mtr.aurelia.road.geom.BlockStep;
import org.mtr.aurelia.road.geom.BlockXZ;
import org.mtr.aurelia.road.geom.Vec2;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.road.junction.JunctionFootprint;
import org.mtr.aurelia.road.road.junction.JunctionTemplate;
import org.mtr.aurelia.road.road.junction.JunctionTemplates;
import org.mtr.aurelia.road.road.junction.PlacedJunction;
import org.mtr.aurelia.road.road.line.LineKind;
import org.mtr.aurelia.road.road.line.LineTracer;
import org.mtr.aurelia.road.road.line.RoadGlyph;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteRole;
import org.mtr.aurelia.road.road.raster.Column;
import org.mtr.aurelia.road.road.raster.Crossing;
import org.mtr.aurelia.road.road.raster.LaneCurve;
import org.mtr.aurelia.road.road.raster.RoadPiece;

/**
 * Road markings that aren't lines along the road (road markings brief, 2026-12-06), each behind its own switch
 * ({@link Marking}), painted over Stratos asphalt as glyphs ({@link RoadGlyph}). Modelled on UK practice (TSRGD 2016) first,
 * with the US palette's own where they differ (MUTCD):
 * <ul>
 *   <li><b>Zebra crossings:</b> each crossing of the road ({@link RoadPlanParams#crossings}) striped across the
 *       carriageway, a stripe a block (UK 500–710 mm stripe and gap; a US continental crosswalk alike). UK only: the
 *       dropped kerbs take red tactile paving (a controlled crossing's) and a Belisha beacon stands on the footway behind
 *       each side's dropped kerb.</li>
 *   <li><b>Junction lines:</b> UK, the give-way line doubled (diagram 1003) and the give-way triangle (1023) behind it on
 *       every arm that gives way; US, a solid stop line and STOP on a T-junction's or crossroads' minor arms (a roundabout
 *       keeps its yield line).</li>
 *   <li><b>Box junctions</b> (UK, diagram 1043): the yellow criss-cross box where a T-junction's or crossroads' roads cross.</li>
 *   <li><b>Bus lanes:</b> red surfacing on a bus layout's bus lanes, with BUS LANE (UK) or BUS ONLY (US) at their start and
 *       every {@link #BUS_WORD_SPACING} blocks.</li>
 *   <li><b>Lettering:</b> SLOW on each lane before a crossing; turn arrows on a T-junction's arms.</li>
 * </ul>
 * Words and arrows go only where every block of them is plain asphalt along a lane that runs along the grid: they are
 * left out rather than broken on a bend, a diagonal or another marking.
 */
public final class RoadMarkings {
    /** The block every marking is painted over. */
    static final String SURFACE = "stratos:asphalt";
    /** The Belisha beacon's block. */
    public static final String BELISHA = "stratos:belisha_beacon";
    /** Blocks from a bus lane's start to its first word. */
    static final int BUS_WORD_FIRST = 4;
    /** Blocks between a bus lane's words (UK practice: repeated about every 40–50 m). */
    static final int BUS_WORD_SPACING = 40;
    /** Blocks of clear road between SLOW and the crossing ahead. */
    static final int SLOW_GAP = 3;
    /** How near a lane's direction must be to the grid for a word: about 8°. */
    private static final double GRID_ALIGNED = 0.99;

    private RoadMarkings() {
    }

    /** Whether the layout {@code profileId} has bus lanes: City street with bus lanes, its two outer lanes. */
    public static boolean hasBusLanes(String profileId) {
        return RoadProfiles.CITY_BUS_29.id().equals(profileId);
    }

    /** Whether {@code palette} paints on Stratos asphalt, which markings are drawn over. */
    static boolean paints(Palette palette) {
        return palette.family(PaletteRole.SURFACE).map(family -> blockId(family.full()).equals(SURFACE)).orElse(false);
    }

    /** Whether {@code palette} marks roads as the US does: a yellow centre line. */
    static boolean us(Palette palette) {
        return palette.centreLine().filter(colour -> colour == LineMarking.Colour.YELLOW).isPresent();
    }

    // ---- Roads ----------------------------------------------------------------------------------------------------

    /** Where a top block of the road is: its piece, its lane (−1 between lanes), how far along, and how far across. */
    private record Spot(BlockPlan.Block top, int lane, double along, double across, Vec2 tangent) {
    }

    /** {@code plan}, the road {@code params} and {@code raster} describe, with the markings its parameters switch on. */
    public static BlockPlan road(BlockPlan plan, RoadPlanParams params, RoadProfile profile, List<RoadPiece> raster, Palette palette) {
        if (params.markings() == 0 || !paints(palette) || raster.isEmpty()) {
            return plan;
        }
        Site site = new Site(plan);
        List<Lane> lanes = raster.get(0).profile().lanes();
        double[] widths = laneWidths(raster.get(0).profile());
        double length = 0;
        for (RoadPiece piece : raster) {
            length += piece.meanLength();
        }
        List<Spot> spots = spots(site, raster, lanes, widths);
        boolean us = us(palette);
        Set<Long> zebra = new HashSet<>();
        if (params.has(Marking.BUS_LANES) && hasBusLanes(profile.id())) {
            for (Spot spot : spots) {
                if (busLane(spot.lane(), lanes)) {
                    site.paint(spot.top(), new RoadGlyph.Paint(RoadGlyph.BUS_LANE_RED, 0, 0, false, layers(spot.top())));
                }
            }
        }
        if (params.has(Marking.ZEBRA_CROSSINGS) && !params.crossings().isEmpty()) {
            double lo = lanes.get(0).offset() - widths[0] / 2;
            double hi = lanes.get(lanes.size() - 1).offset() + widths[lanes.size() - 1] / 2;
            double phase = raster.get(0).profile().referenceOnBlockCentre() ? 0 : 0.5;
            for (Spot spot : spots) {
                if (spot.across() <= lo || spot.across() >= hi || params.crossings().stream().noneMatch(c -> c.covers(spot.along()))) {
                    continue;
                }
                zebra.add(key(spot.top().x(), spot.top().z()));
                site.paint(spot.top(), stripe(spot, phase));
            }
            if (!us) {
                site.beacons();
            }
        }
        if (params.has(Marking.BUS_LANES) && hasBusLanes(profile.id())) {
            RoadGlyph word = us ? RoadGlyph.BUS_ONLY : RoadGlyph.BUS_LANE;
            for (int j = 0; j < lanes.size(); j++) {
                if (!busLane(j, lanes)) {
                    continue;
                }
                for (double start = BUS_WORD_FIRST; start + word.along() <= length - BUS_WORD_FIRST; start += BUS_WORD_SPACING) {
                    word(site, spots, lanes, params.drivingSide(), j, word, start, length, zebra);
                }
            }
        }
        if (params.has(Marking.LETTERING)) {
            for (Crossing crossing : params.crossings()) {
                for (int j = 0; j < lanes.size(); j++) {
                    for (boolean with : new boolean[] {true, false}) {
                        if (!travelsWith(lanes.get(j), params.drivingSide()).equals(Optional.of(with))) {
                            continue;
                        }
                        double edge = with ? crossing.at() - crossing.width() / 2.0 : length - (crossing.at() + crossing.width() / 2.0);
                        double start = StrictMath.floor(edge - SLOW_GAP - RoadGlyph.SLOW.along());
                        if (start >= 0) {
                            word(site, spots, lanes, params.drivingSide(), j, RoadGlyph.SLOW, start, length, zebra);
                        }
                    }
                }
            }
        }
        return site.merged();
    }

    /** Whether lane {@code j} of {@code lanes} is a bus lane: the outermost on each side. */
    private static boolean busLane(int j, List<Lane> lanes) {
        return j >= 0 && lanes.size() > 2 && (j == 0 || j == lanes.size() - 1);
    }

    /** Whether lane {@code lane}'s traffic runs from the road's start ({@code true}), from its end, or both ways (empty). */
    private static Optional<Boolean> travelsWith(Lane lane, RoadPlanParams.DrivingSide side) {
        return switch (lane.direction().on(side)) {
            case WITH_REFERENCE, FORWARD -> Optional.of(true);
            case AGAINST_REFERENCE -> Optional.of(false);
            case BOTH -> Optional.empty();
        };
    }

    /** A zebra stripe through {@code spot}: along the road, through the stripe line nearest it, or plain asphalt if none fits. */
    private static Optional<RoadGlyph.Paint> stripe(Spot spot, double phase) {
        Vec2 t = spot.tangent();
        Vec2 right = t.rotateQuarterClockwise();
        double line = StrictMath.rint(spot.across() - phase) + phase;
        Vec2 centre = new Vec2(spot.top().x(), spot.top().z());
        Vec2 point = centre.plus(right.times(line - spot.across()));
        int chord = LineTracer.chord(point, t, new BlockXZ(spot.top().x(), spot.top().z()));
        return chord < 0 ? Optional.empty() : Optional.of(new RoadGlyph.Paint(RoadGlyph.ZEBRA, chord, 0, false, layers(spot.top())));
    }

    /**
     * Paints {@code glyph} in lane {@code j}, its nearest row {@code start} blocks from where the lane's traffic comes in
     * (the road's start or end), when every block of it is there, plain and along the grid; else nothing.
     */
    private static void word(Site site, List<Spot> spots, List<Lane> lanes, RoadPlanParams.DrivingSide side, int j, RoadGlyph glyph, double start,
            double length, Set<Long> zebra) {
        Optional<Boolean> travel = travelsWith(lanes.get(j), side);
        if (travel.isEmpty()) {
            return;
        }
        boolean with = travel.get();
        Map<Integer, Spot> cells = new HashMap<>();
        Vec2 heading = null;
        for (Spot spot : spots) {
            if (spot.lane() != j) {
                continue;
            }
            double from = with ? spot.along() : length - spot.along();
            long row = StrictMath.round(from - start);
            if (row < 0 || row >= glyph.along()) {
                continue;
            }
            double right = (spot.across() - lanes.get(j).offset()) * (with ? 1 : -1);
            long column = StrictMath.round(right + (glyph.across() - 1) / 2.0);
            if (column < 0 || column >= glyph.across() || zebra.contains(key(spot.top().x(), spot.top().z())) || !site.plain(spot.top())) {
                return; // a word half on another marking, or wider than its lane: none
            }
            Vec2 t = with ? spot.tangent() : spot.tangent().times(-1);
            if (StrictMath.max(StrictMath.abs(t.x()), StrictMath.abs(t.z())) < GRID_ALIGNED) {
                return;
            }
            heading = t;
            if (cells.put((int) (row * glyph.across() + column), spot) != null) {
                return;
            }
        }
        if (cells.size() != glyph.across() * glyph.along()) {
            return;
        }
        int facing = facing(heading);
        cells.forEach((cell, spot) -> site.paint(spot.top(), new RoadGlyph.Paint(glyph, cell, facing, site.red(spot.top()), layers(spot.top()))));
    }

    /** Every paintable top of the road (asphalt or a line), located on its pieces. */
    private static List<Spot> spots(Site site, List<RoadPiece> raster, List<Lane> lanes, double[] widths) {
        double[] starts = new double[raster.size()];
        double start = 0;
        for (int i = 0; i < raster.size(); i++) {
            starts[i] = start;
            start += raster.get(i).meanLength();
        }
        List<Spot> spots = new ArrayList<>();
        for (BlockPlan.Block top : site.tops.values()) {
            if (!paintable(top.state())) {
                continue;
            }
            for (int i = 0; i < raster.size(); i++) {
                RoadPiece piece = raster.get(i);
                Vec2 p = new Vec2(top.x() - piece.anchor().x(), top.z() - piece.anchor().z());
                int nearest = -1;
                LaneCurve.Local best = null;
                for (int j = 0; j < piece.lanes().size(); j++) {
                    LaneCurve.Local local = piece.lanes().get(j).local(p);
                    if (best == null || StrictMath.abs(local.d()) < StrictMath.abs(best.d())) {
                        best = local;
                        nearest = j;
                    }
                }
                LaneCurve curve = piece.lanes().get(nearest);
                if (best == null || best.s() < -0.5 || best.s() > curve.length() + 0.5) {
                    continue;
                }
                double along = curve.length() > 0 ? starts[i] + best.s() * piece.meanLength() / curve.length() : starts[i];
                int lane = StrictMath.abs(best.d()) < widths[nearest] / 2 ? nearest : -1;
                spots.add(new Spot(top, lane, along, lanes.get(nearest).offset() + best.d(), tangent(curve, best.s())));
                break;
            }
        }
        spots.sort(Comparator.comparingInt((Spot s) -> s.top().z()).thenComparingInt(s -> s.top().x()));
        return spots;
    }

    /** The unit direction of {@code curve} at {@code s}, from a short chord round it. */
    private static Vec2 tangent(LaneCurve curve, double s) {
        double length = curve.length();
        double h = StrictMath.min(0.05, length / 2);
        double at = StrictMath.max(0, StrictMath.min(length, s));
        Vec2 a = curve.point(StrictMath.max(0, at - h));
        Vec2 b = curve.point(StrictMath.min(length, at + h));
        Vec2 d = b.minus(a);
        return d.times(1 / d.length());
    }

    /** Each lane's width, in blocks, in the layout's lane order. */
    private static double[] laneWidths(RoadProfile profile) {
        List<Double> widths = new ArrayList<>();
        for (Section section : profile.sections()) {
            if (section.band() == Band.LANE) {
                widths.add((double) section.width());
            }
        }
        double[] out = new double[widths.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = widths.get(i);
        }
        return out;
    }

    // ---- Junctions ------------------------------------------------------------------------------------------------

    /** {@code plan}, the junction {@code at} places, with the markings its parameters switch on. */
    public static BlockPlan junction(BlockPlan plan, RoadPlanParams params, PlacedJunction at, Palette palette) {
        if (params.markings() == 0 || !paints(palette)) {
            return plan;
        }
        Site site = new Site(plan);
        JunctionTemplate template = at.template();
        boolean roundabout = template.templateId().equals(JunctionTemplates.ROUNDABOUT);
        boolean us = us(palette);
        Map<BlockStep, Column> columns = JunctionFootprint.columns(template);
        List<JunctionFootprint.Mouth> mouths = JunctionFootprint.mouths(template);
        Local local = new Local(site, at, columns);
        int[] behind = new int[mouths.size()]; // rows past each mouth's give-way line that its lines and words take
        if (params.has(Marking.JUNCTION_LINES)) {
            for (JunctionFootprint.Mouth mouth : mouths) {
                if (!mouth.minor()) {
                    continue;
                }
                if (!us) {
                    local.secondGiveWay(mouth);
                    behind[mouth.arm()] = local.glyph(mouth, RoadGlyph.GIVE_WAY, mouth.row() + 3) ? 6 : 1;
                } else if (!roundabout) {
                    local.stopLine(mouth);
                    behind[mouth.arm()] = local.glyph(mouth, RoadGlyph.STOP, mouth.row() + 2) ? 5 : 0;
                }
            }
        }
        if (params.has(Marking.BOX_JUNCTIONS) && !us && !roundabout) {
            local.box(mouths);
        }
        if (params.has(Marking.LETTERING) && template.templateId().equals(JunctionTemplates.T_JUNCTION)) {
            JunctionFootprint.Mouth stem = mouths.stream().filter(JunctionFootprint.Mouth::minor).findFirst().orElse(null);
            for (JunctionFootprint.Mouth mouth : mouths) {
                if (mouth.minor()) {
                    local.glyph(mouth, RoadGlyph.ARROW_LEFT_RIGHT, mouth.row() + behind[mouth.arm()] + 2);
                } else if (stem != null) {
                    // Seen arriving (heading −u), the stem lies to the right when it is on the side of (uz, −ux).
                    boolean right = mouth.uz() * stem.ux() - mouth.ux() * stem.uz() > 0;
                    local.glyph(mouth, right ? RoadGlyph.ARROW_AHEAD_RIGHT : RoadGlyph.ARROW_AHEAD_LEFT, mouth.row() + 1);
                }
            }
        }
        return site.merged();
    }

    /** A junction's markings, worked out in its template's frame and painted where it is placed in the world. */
    private static final class Local {
        final Site site;
        final PlacedJunction at;
        final Map<BlockStep, Column> columns;
        final Set<BlockStep> taken = new HashSet<>();

        Local(Site site, PlacedJunction at, Map<BlockStep, Column> columns) {
            this.site = site;
            this.at = at;
            this.columns = columns;
        }

        /** The block {@code distance} out along {@code mouth}'s arm and {@code side} across it (+ right, leaving). */
        static BlockStep cell(JunctionFootprint.Mouth mouth, int distance, int side) {
            return new BlockStep(mouth.ux() * distance - mouth.uz() * side, mouth.uz() * distance + mouth.ux() * side);
        }

        /** The placed top of the template's block {@code local}, or null. */
        BlockPlan.Block top(BlockStep local) {
            BlockStep world = this.at.world(local.dx(), local.dz());
            return this.site.tops.get(key(world.dx(), world.dz()));
        }

        /** Whether the template's block {@code local} is lane with nothing painted on it yet. */
        boolean plain(BlockStep local) {
            Column column = this.columns.get(local);
            BlockPlan.Block top = top(local);
            return column != null && column.band() == Band.LANE && !column.painted() && !this.taken.contains(local) && top != null && this.site.plain(top);
        }

        /** The entry lane's blocks across {@code mouth}'s arm, from the arm's middle out to its carriageway's edge. */
        static List<Integer> entrySides(JunctionFootprint.Mouth mouth) {
            List<Integer> sides = new ArrayList<>();
            int sign = mouth.lane() >= 0 ? 1 : -1;
            for (int across = 0; across < mouth.half(); across++) {
                sides.add(sign * across);
            }
            return sides;
        }

        /** UK: the give-way line again on the row behind it, as diagram 1003's double broken line. */
        void secondGiveWay(JunctionFootprint.Mouth mouth) {
            for (int side : entrySides(mouth)) {
                BlockPlan.Block line = top(cell(mouth, mouth.row(), side));
                BlockStep next = cell(mouth, mouth.row() + 1, side);
                if (line != null && LineKind.byId(blockId(line.state())).isPresent() && plain(next)) {
                    BlockPlan.Block top = top(next);
                    this.site.put(top, blockId(line.state()) + "[chord=" + property(line.state(), "chord") + ",layers=" + layers(top) + "]");
                    this.taken.add(next);
                }
            }
        }

        /** US: the give-way line made a solid stop line across the whole entry lane, on the same chord. */
        void stopLine(JunctionFootprint.Mouth mouth) {
            BlockPlan.Block first = top(cell(mouth, mouth.row(), 0));
            if (first == null || LineKind.byId(blockId(first.state())).isEmpty()) {
                return;
            }
            String chord = property(first.state(), "chord");
            for (int side : entrySides(mouth)) {
                BlockStep local = cell(mouth, mouth.row(), side);
                Column column = this.columns.get(local);
                BlockPlan.Block top = top(local);
                if (column != null && column.band() == Band.LANE && top != null && paintable(top.state())) {
                    this.site.put(top, "stratos:" + LineKind.WHITE_WIDE.id() + "[chord=" + chord + ",layers=" + layers(top) + "]");
                    this.taken.add(local);
                }
            }
        }

        /**
         * Paints {@code glyph} in {@code mouth}'s entry lane, read by traffic arriving at the junction, its farthest row
         * {@code first} blocks out: when every block of it is plain lane; returns whether it was.
         */
        boolean glyph(JunctionFootprint.Mouth mouth, RoadGlyph glyph, int first) {
            Map<Integer, BlockStep> cells = new LinkedHashMap<>();
            for (int row = 0; row < glyph.along(); row++) {
                int distance = first + glyph.along() - 1 - row; // row 0 is nearest the arriving traffic: farthest out
                for (int column = 0; column < glyph.across(); column++) {
                    // The reader's right is the arm's left (leaving): side falls as the column rises.
                    int side = mouth.lane() - (column - (glyph.across() - 1) / 2);
                    BlockStep local = cell(mouth, distance, side);
                    if (!plain(local)) {
                        return false;
                    }
                    cells.put(row * glyph.across() + column, local);
                }
            }
            int facing = StrictMath.floorMod(facing(new Vec2(-mouth.ux(), -mouth.uz())) + this.at.quarterTurns(), 4);
            cells.forEach((cell, local) -> {
                BlockPlan.Block top = top(local);
                this.site.paint(top, new RoadGlyph.Paint(glyph, cell, facing, false, layers(top)));
                this.taken.add(local);
            });
            return true;
        }

        /**
         * UK: the yellow box over the square where the major road and the minor arms' carriageways cross, edged where it
         * ends: on a T-junction or crossroads, as far along the major road as the widest minor arm is wide.
         */
        void box(List<JunctionFootprint.Mouth> mouths) {
            JunctionFootprint.Mouth major = mouths.stream().filter(m -> !m.minor()).findFirst().orElse(null);
            double minorHalf = mouths.stream().filter(JunctionFootprint.Mouth::minor).mapToDouble(JunctionFootprint.Mouth::half).max().orElse(0);
            if (major == null || minorHalf == 0) {
                return;
            }
            Set<BlockStep> box = new HashSet<>();
            for (BlockStep local : this.columns.keySet()) {
                double along = local.dx() * major.ux() + local.dz() * major.uz();
                double side = -local.dx() * major.uz() + local.dz() * major.ux();
                if (StrictMath.abs(along) < minorHalf && StrictMath.abs(side) < major.half() && plain(local)) {
                    box.add(local);
                }
            }
            for (BlockStep local : box) {
                int edges = (box.contains(new BlockStep(local.dx(), local.dz() - 1)) ? 0 : 1)
                        | (box.contains(new BlockStep(local.dx() + 1, local.dz())) ? 0 : 2)
                        | (box.contains(new BlockStep(local.dx(), local.dz() + 1)) ? 0 : 4)
                        | (box.contains(new BlockStep(local.dx() - 1, local.dz())) ? 0 : 8);
                int turns = this.at.quarterTurns();
                int turned = (edges << turns | edges >>> (4 - turns)) & 15; // north to east to south to west, as the junction turns
                BlockPlan.Block top = top(local);
                this.site.paint(top, new RoadGlyph.Paint(RoadGlyph.YELLOW_BOX, turned, 0, false, layers(top)));
                this.taken.add(local);
            }
        }
    }

    // ---- The plan -------------------------------------------------------------------------------------------------

    /** A plan as markings are painted on it: its top blocks, and what replaces or stands on them. */
    private static final class Site {
        final BlockPlan plan;
        final Map<Long, BlockPlan.Block> tops = new LinkedHashMap<>();
        final Map<Long, BlockPlan.Block> placed = new LinkedHashMap<>();

        Site(BlockPlan plan) {
            this.plan = plan;
            for (BlockPlan.Block block : plan.blocks()) {
                if (!block.state().startsWith("minecraft:air")) {
                    this.tops.merge(key(block.x(), block.z()), block, (a, b) -> a.y() >= b.y() ? a : b);
                }
            }
        }

        /** The state at {@code top}'s place now: as placed, else as planned. */
        String state(BlockPlan.Block top) {
            BlockPlan.Block now = this.placed.get(key3(top.x(), top.y(), top.z()));
            return now != null ? now.state() : top.state();
        }

        /** Whether {@code top} is plain asphalt now, or a red bus lane with nothing on it. */
        boolean plain(BlockPlan.Block top) {
            String state = state(top);
            return blockId(state).equals(SURFACE) || blockId(state).equals("stratos:" + RoadGlyph.BUS_LANE_RED.id());
        }

        /** Whether {@code top} is a red bus lane now, so a word on it keeps the red. */
        boolean red(BlockPlan.Block top) {
            return blockId(state(top)).equals("stratos:" + RoadGlyph.BUS_LANE_RED.id());
        }

        void paint(BlockPlan.Block top, RoadGlyph.Paint paint) {
            put(top, paint.state());
        }

        /** Paints {@code paint} on {@code top}, or plain asphalt where it is empty. */
        void paint(BlockPlan.Block top, Optional<RoadGlyph.Paint> paint) {
            put(top, paint.map(RoadGlyph.Paint::state).orElse(SURFACE + "[layers=" + layers(top) + "]"));
        }

        void put(BlockPlan.Block top, String state) {
            this.placed.put(key3(top.x(), top.y(), top.z()), new BlockPlan.Block(top.x(), top.y(), top.z(), state, null));
        }

        /**
         * UK zebra crossings: each dropped kerb red (a controlled crossing's tactile paving), and a Belisha beacon on the
         * footway behind the first dropped kerb of each side, sunk onto a footway's one top layer.
         */
        void beacons() {
            List<BlockPlan.Block> dropped = new ArrayList<>();
            for (BlockPlan.Block top : this.tops.values()) {
                if (blockId(top.state()).equals("stratos:dropped_kerb")) {
                    dropped.add(top);
                    put(top, top.state().replace("colour=buff", "colour=red"));
                }
            }
            Set<BlockPlan.Block> seen = new HashSet<>();
            dropped.sort(Comparator.comparingInt(BlockPlan.Block::z).thenComparingInt(BlockPlan.Block::x));
            for (BlockPlan.Block first : dropped) {
                if (!seen.add(first)) {
                    continue;
                }
                // The side's run of dropped kerbs, facing the same way: the first found (north-west most) gets the beacon.
                String facing = property(first.state(), "facing");
                List<BlockPlan.Block> run = new ArrayList<>(List.of(first));
                for (int i = 0; i < run.size(); i++) {
                    BlockPlan.Block at = run.get(i);
                    for (BlockPlan.Block other : dropped) {
                        if (!seen.contains(other) && property(other.state(), "facing").equals(facing)
                                && StrictMath.abs(other.x() - at.x()) + StrictMath.abs(other.z() - at.z()) == 1) {
                            seen.add(other);
                            run.add(other);
                        }
                    }
                }
                int fx = facing.equals("east") ? 1 : facing.equals("west") ? -1 : 0;
                int fz = facing.equals("south") ? 1 : facing.equals("north") ? -1 : 0;
                for (int back = 1; back <= 2; back++) {
                    BlockPlan.Block foot = this.tops.get(key(first.x() - fx * back, first.z() - fz * back));
                    if (foot != null && blockId(foot.state()).equals("stratos:footway_flags") && !this.placed.containsKey(key3(foot.x(), foot.y() + 1, foot.z()))) {
                        String sunk = ",sunk=" + property(foot.state(), "layers").equals("1");
                        this.placed.put(key3(foot.x(), foot.y() + 1, foot.z()),
                                new BlockPlan.Block(foot.x(), foot.y() + 1, foot.z(), BELISHA + "[half=lower" + sunk + "]", null));
                        this.placed.put(key3(foot.x(), foot.y() + 2, foot.z()),
                                new BlockPlan.Block(foot.x(), foot.y() + 2, foot.z(), BELISHA + "[half=upper" + sunk + "]", null));
                        break;
                    }
                }
            }
        }

        /** The plan with what was painted and placed. */
        BlockPlan merged() {
            if (this.placed.isEmpty()) {
                return this.plan;
            }
            BlockPlan.Builder builder = BlockPlan.builder(this.plan.dataVersion());
            for (BlockPlan.Block block : this.plan.blocks()) {
                if (!this.placed.containsKey(key3(block.x(), block.y(), block.z()))) {
                    builder.set(block.x(), block.y(), block.z(), block.state(), block.data());
                }
            }
            this.placed.values().forEach(block -> builder.set(block.x(), block.y(), block.z(), block.state(), block.data()));
            return builder.build();
        }
    }

    // ---- Helpers --------------------------------------------------------------------------------------------------

    /** Whether {@code state} is something markings paint over: Stratos asphalt, or a line on it. */
    private static boolean paintable(String state) {
        String id = blockId(state);
        return id.equals(SURFACE) || id.startsWith("stratos:") && LineKind.byId(id).isPresent();
    }

    /** The paint's index into {@link RoadGlyph#FACINGS} for traffic heading {@code t}: the cardinal nearest it. */
    private static int facing(Vec2 t) {
        if (StrictMath.abs(t.x()) >= StrictMath.abs(t.z())) {
            return t.x() >= 0 ? 3 : 1;
        }
        return t.z() >= 0 ? 0 : 2;
    }

    /** {@code top}'s layers (8 for a full block). */
    private static int layers(BlockPlan.Block top) {
        String layers = property(top.state(), "layers");
        try {
            return layers.isEmpty() ? 8 : StrictMath.max(1, StrictMath.min(8, Integer.parseInt(layers)));
        } catch (NumberFormatException e) {
            return 8;
        }
    }

    /** The value of {@code name} in {@code state}'s properties, or empty. */
    static String property(String state, String name) {
        int open = state.indexOf('[');
        if (open < 0) {
            return "";
        }
        for (String pair : state.substring(open + 1, state.length() - 1).split(",")) {
            int equals = pair.indexOf('=');
            if (equals > 0 && pair.substring(0, equals).trim().equals(name)) {
                return pair.substring(equals + 1).trim();
            }
        }
        return "";
    }

    static String blockId(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static long key3(int x, int y, int z) {
        return (((long) x & 0x3FFFFFF) << 38) | (((long) z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
