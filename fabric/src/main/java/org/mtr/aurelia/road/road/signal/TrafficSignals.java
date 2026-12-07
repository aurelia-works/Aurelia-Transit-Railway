package org.mtr.aurelia.road.road.signal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.mtr.aurelia.road.geom.BlockStep;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.geom.Vec2;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.road.LineMarking;
import org.mtr.aurelia.road.road.RoadPlanParams;
import org.mtr.aurelia.road.road.RoadProfile;
import org.mtr.aurelia.road.road.RoadProfiles;
import org.mtr.aurelia.road.road.junction.JunctionFootprint;
import org.mtr.aurelia.road.road.junction.JunctionTemplate;
import org.mtr.aurelia.road.road.junction.JunctionTemplates;
import org.mtr.aurelia.road.road.junction.PlacedJunction;
import org.mtr.aurelia.road.road.palette.Family;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteRole;
import org.mtr.aurelia.road.road.signal.SignalTiming.Kind;
import org.mtr.aurelia.road.road.signal.SignalTiming.Region;
import org.mtr.aurelia.road.road.signal.SignalTiming.Role;

/**
 * Traffic signals on a road's crossings and at a junction (traffic lights brief), planned from the road's own blocks so a
 * road plans the same signals every time, and a rebuild, undo or redo puts them back as they were.
 * <ul>
 *   <li><b>A signalled crossing:</b> each side's dropped kerbs ({@code stratos:dropped_kerb}) get a pole on the footway
 *       just before them, for the traffic in the lane beside that kerb: a push-button box at 1 m facing the people waiting,
 *       a pedestrian head above it (UK: a puffin's near-side head over the button; US: facing across the road, for the
 *       people on the far side) and a three-aspect head at the top facing the traffic. UK dropped kerbs turn red, as the
 *       blister paving at a signalled crossing is (DfT, Guidance on the use of tactile paving surfaces, 2021).</li>
 *   <li><b>A signalled junction:</b> every arm without a crossing gets a pole at its near side one block in from its port
 *       with a head facing the traffic coming in; a side road's crossing is signalled as above, its heads for traffic
 *       coming in on the side road's group and its heads for traffic leaving the junction red only while people cross.</li>
 *   <li><b>One controller</b> ({@code stratos:signal_controller}, a roadside cabinet) runs a crossing, or a whole junction.
 *       Its block entity keeps where its heads are and which timing it runs ({@link SignalTiming}); the heads hold no
 *       state of their own but the aspect it sets. It stands on the footway behind its first pole, or under it where the
 *       footway is a block wide.</li>
 *   <li>Only with a palette whose dropped kerb is Stratos's own: a vanilla road has nothing to stand a crossing on.
 *       The region is the palette's: US where its centre lines are yellow, else UK.</li>
 * </ul>
 */
public final class TrafficSignals {
    public static final String POLE = "stratos:signal_pole";
    public static final String HEAD = "stratos:traffic_signal";
    public static final String PEDESTRIAN = "stratos:pedestrian_signal";
    public static final String BUTTON = "stratos:push_button";
    public static final String CONTROLLER = "stratos:signal_controller";
    static final String DROPPED_KERB = "stratos:dropped_kerb";
    /** How many blocks of pole stand under the vehicle head: the head's bottom about 2.5 m up (UK TSRGD minimum 2.4 m). */
    static final int HEAD_HEIGHT = 3;
    /** How far from a junction's port a crossing's kerbs may be, and still be that arm's. */
    private static final int ARM_REACH = 8;

    private TrafficSignals() {
    }

    /** The signals' region with {@code palette}, or none where it can't take signals. */
    public static Optional<Region> region(Palette palette) {
        Optional<Family> dropped = palette.family(PaletteRole.DROPPED_KERB);
        if (dropped.isEmpty() || !blockId(dropped.get().full()).equals(DROPPED_KERB) || palette.family(PaletteRole.FOOTWAY).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(palette.centreLine().filter(colour -> colour == LineMarking.Colour.YELLOW).isPresent() ? Region.US : Region.UK);
    }

    /** {@code plan} with signals at each of the road's crossings, while {@code params} is signalled; else unchanged. */
    public static BlockPlan road(BlockPlan plan, RoadPlanParams params, Palette palette) {
        Optional<Region> region = region(palette);
        if (!params.signals() || params.crossings().isEmpty() || region.isEmpty()) {
            return plan;
        }
        Site site = new Site(plan, palette, region.get(), params.drivingSide() == RoadPlanParams.DrivingSide.LHT);
        List<Cluster> clusters = site.clusters();
        List<List<Cluster>> crossings = pairs(clusters);
        for (List<Cluster> crossing : crossings) {
            Install install = new Install(Kind.CROSSING);
            for (Cluster cluster : crossing) {
                site.crossingPole(install, cluster, Role.MAIN);
            }
            site.finish(install);
        }
        return site.merged();
    }

    /** {@code plan}, the junction {@code at} places, with signals on every arm while {@code params} is signalled; else unchanged. */
    public static BlockPlan junction(BlockPlan plan, RoadPlanParams params, PlacedJunction at, Palette palette) {
        Optional<Region> region = region(palette);
        if (!params.signals() || region.isEmpty()) {
            return plan;
        }
        JunctionTemplate template = at.template();
        Site site = new Site(plan, palette, region.get(), params.drivingSide() == RoadPlanParams.DrivingSide.LHT);
        List<Cluster> clusters = site.clusters();
        boolean roundabout = template.templateId().equals(JunctionTemplates.ROUNDABOUT);
        Install install = new Install(Kind.JUNCTION);
        for (int i = 0; i < template.arms().size(); i++) {
            RoadPlanParams.End port = at.arm(i);
            Heading in = port.heading().opposite();
            int width = RoadProfiles.byId(template.arms().get(i).profileId()).map(RoadProfile::width).orElse(0);
            Role role = roundabout ? (i % 2 == 0 ? Role.MAIN : Role.SIDE) : JunctionFootprint.minor(template.templateId(), i) ? Role.SIDE : Role.MAIN;
            List<Cluster> own = new ArrayList<>();
            for (Cluster cluster : clusters) {
                if (cluster.near(port, in, width)) {
                    own.add(cluster);
                }
            }
            if (own.isEmpty()) {
                site.armPole(install, port, in, width, role);
            } else {
                for (Cluster cluster : own) {
                    Vec2 t = site.travel(cluster);
                    boolean coming = t.dot(in.tangent()) > 0;
                    site.crossingPole(install, cluster, coming ? role : Role.EXIT);
                }
            }
        }
        site.finish(install);
        return site.merged();
    }

    /**
     * Whether {@code a} and {@code b} are the same signal block but for what it shows ({@code aspect}, {@code wait}): the
     * controller changes those, and that doesn't make a road's signals the player's.
     */
    public static boolean sameSignal(String a, String b) {
        String id = blockId(a);
        if (!(id.equals(HEAD) || id.equals(PEDESTRIAN) || id.equals(BUTTON)) || !id.equals(blockId(b))) {
            return false;
        }
        return withoutShown(a).equals(withoutShown(b));
    }

    private static String withoutShown(String state) {
        return state.replaceAll("(aspect|wait)=[a-z_]+,?", "").replace(",]", "]");
    }

    /** The crossings among {@code clusters}: kerbs facing each other with their middles at most 3 blocks apart along the road. */
    private static List<List<Cluster>> pairs(List<Cluster> clusters) {
        List<List<Cluster>> pairs = new ArrayList<>();
        boolean[] used = new boolean[clusters.size()];
        for (int i = 0; i < clusters.size(); i++) {
            if (used[i]) {
                continue;
            }
            used[i] = true;
            Cluster a = clusters.get(i);
            List<Cluster> pair = new ArrayList<>(List.of(a));
            int best = -1;
            double bestGap = 3.0001;
            for (int j = i + 1; j < clusters.size(); j++) {
                Cluster b = clusters.get(j);
                if (used[j] || b.fx() != -a.fx() || b.fz() != -a.fz()) {
                    continue;
                }
                double gap = StrictMath.abs(a.along() - b.along());
                if (gap < bestGap) {
                    bestGap = gap;
                    best = j;
                }
            }
            if (best >= 0) {
                used[best] = true;
                pair.add(clusters.get(best));
            }
            pairs.add(pair);
        }
        return pairs;
    }

    /** One crossing side's dropped kerbs: their blocks and the way they face (towards the road). */
    record Cluster(List<BlockPlan.Block> blocks, int fx, int fz) {
        /** The middle of the kerbs along the road. */
        double along() {
            double sum = 0;
            for (BlockPlan.Block block : this.blocks) {
                sum += this.fx == 0 ? block.x() : block.z();
            }
            return sum / this.blocks.size();
        }

        /** Whether these kerbs are at {@code port}'s arm: within reach of its port, beside its carriageway. */
        boolean near(RoadPlanParams.End port, Heading in, int width) {
            Vec2 t = in.tangent();
            for (BlockPlan.Block block : this.blocks) {
                double rx = block.x() + 0.5 - (port.x() + 0.5);
                double rz = block.z() + 0.5 - (port.z() + 0.5);
                double along = rx * t.x() + rz * t.z();
                double across = StrictMath.abs(rx * t.z() - rz * t.x());
                if (along >= -1 && along <= ARM_REACH && across <= width / 2.0 + 1) {
                    return true;
                }
            }
            return false;
        }
    }

    /** The signals of one controller as they are placed: their heads, and where its first pole stands. */
    private static final class Install {
        final Kind kind;
        final List<int[]> heads = new ArrayList<>();
        BlockPlan.Block firstFoot;
        int awayX;
        int awayZ;

        Install(Kind kind) {
            this.kind = kind;
        }
    }

    /** The road's plan as signals are added to it: its top blocks, and what is placed or recoloured. */
    private static final class Site {
        final BlockPlan plan;
        final Region region;
        final boolean left;
        final String footway;
        final Map<Long, BlockPlan.Block> tops = new HashMap<>();
        final Map<Long, BlockPlan.Block> placed = new LinkedHashMap<>();

        Site(BlockPlan plan, Palette palette, Region region, boolean left) {
            this.plan = plan;
            this.region = region;
            this.left = left;
            this.footway = blockId(palette.family(PaletteRole.FOOTWAY).orElseThrow().full());
            for (BlockPlan.Block block : plan.blocks()) {
                if (!block.state().startsWith("minecraft:air")) {
                    this.tops.merge(key(block.x(), block.z()), block, (a, b) -> a.y() >= b.y() ? a : b);
                }
            }
        }

        /** Every crossing side's dropped kerbs: tops that are dropped kerbs, joined where they touch and face the same way. */
        List<Cluster> clusters() {
            Map<Long, BlockPlan.Block> kerbs = new LinkedHashMap<>();
            for (BlockPlan.Block top : this.tops.values()) {
                if (blockId(top.state()).equals(DROPPED_KERB)) {
                    kerbs.put(key(top.x(), top.z()), top);
                }
            }
            List<Cluster> clusters = new ArrayList<>();
            List<BlockPlan.Block> order = new ArrayList<>(kerbs.values());
            order.sort(Comparator.comparingInt(BlockPlan.Block::x).thenComparingInt(BlockPlan.Block::z));
            java.util.Set<Long> seen = new java.util.HashSet<>();
            for (BlockPlan.Block start : order) {
                if (!seen.add(key(start.x(), start.z()))) {
                    continue;
                }
                String facing = property(start.state(), "facing");
                List<BlockPlan.Block> blocks = new ArrayList<>();
                Deque<BlockPlan.Block> queue = new ArrayDeque<>(List.of(start));
                while (!queue.isEmpty()) {
                    BlockPlan.Block block = queue.poll();
                    blocks.add(block);
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            BlockPlan.Block next = kerbs.get(key(block.x() + dx, block.z() + dz));
                            if (next != null && facing.equals(property(next.state(), "facing")) && seen.add(key(next.x(), next.z()))) {
                                queue.add(next);
                            }
                        }
                    }
                }
                BlockStep f = step(facing);
                clusters.add(new Cluster(blocks, f.dx(), f.dz()));
            }
            return clusters;
        }

        /** The way traffic runs in the lane beside {@code cluster}'s kerb: with the kerb on its near side. */
        Vec2 travel(Cluster cluster) {
            return this.left ? new Vec2(cluster.fz(), -cluster.fx()) : new Vec2(-cluster.fz(), cluster.fx());
        }

        /** The pole for {@code cluster}'s crossing: on the footway just before its kerbs, for the traffic beside them. */
        void crossingPole(Install install, Cluster cluster, Role vehicle) {
            Vec2 t = travel(cluster);
            int tx = (int) t.x();
            int tz = (int) t.z();
            BlockPlan.Block upstream = cluster.blocks().stream().min(Comparator.comparingInt(b -> b.x() * tx + b.z() * tz)).orElseThrow();
            BlockPlan.Block downstream = cluster.blocks().stream().max(Comparator.comparingInt(b -> b.x() * tx + b.z() * tz)).orElseThrow();
            // Just before the kerbs; where that is off the plan (a junction's port), beside them, then just after them.
            int[][] bases = {{upstream.x() - tx, upstream.z() - tz}, {upstream.x(), upstream.z()}, {downstream.x() + tx, downstream.z() + tz}};
            for (int[] base : bases) {
                for (int k = 1; k <= 4; k++) {
                    BlockPlan.Block foot = footway(base[0] - cluster.fx() * k, base[1] - cluster.fz() * k);
                    if (foot != null) {
                        String toTraffic = facing(-tx, -tz);
                        String toPeople = facing(tx, tz);
                        String pedestrian = this.region == Region.UK ? toPeople : facing(cluster.fx(), cluster.fz());
                        stand(install, foot, toTraffic, vehicle, pedestrian, toPeople, -cluster.fx(), -cluster.fz());
                        if (this.region == Region.UK) {
                            for (BlockPlan.Block kerb : cluster.blocks()) {
                                put(kerb.x(), kerb.y(), kerb.z(), kerb.state().replace("colour=buff", "colour=red"), kerb.data());
                            }
                        }
                        return;
                    }
                }
            }
        }

        /** The pole for traffic coming into the junction at {@code port}: on its near side's footway, a block in. */
        void armPole(Install install, RoadPlanParams.End port, Heading in, int width, Role role) {
            Vec2 along = in.tangent();
            Vec2 right = in.normal();
            double side = this.left ? -1 : 1;
            double baseX = port.x() + 0.5 + along.x();
            double baseZ = port.z() + 0.5 + along.z();
            for (double d = width / 2.0 + 0.5; d >= 0.5; d -= 0.5) {
                int x = (int) StrictMath.floor(baseX + right.x() * side * d);
                int z = (int) StrictMath.floor(baseZ + right.z() * side * d);
                BlockPlan.Block foot = footway(x, z);
                if (foot != null) {
                    BlockStep away = step(cardinal(right.x() * side, right.z() * side));
                    stand(install, foot, facing(-along.x(), -along.z()), role, null, null, away.dx(), away.dz());
                    return;
                }
            }
        }

        /** The footway top at {@code (x, z)} with nothing placed over it yet, or null. */
        private BlockPlan.Block footway(int x, int z) {
            BlockPlan.Block top = this.tops.get(key(x, z));
            if (top == null || !blockId(top.state()).equals(this.footway) || this.placed.containsKey(key3(x, top.y() + 1, z))) {
                return null;
            }
            return top;
        }

        /** A pole on {@code foot}: a push button and pedestrian head where they face somewhere, the vehicle head on top. */
        private void stand(Install install, BlockPlan.Block foot, String vehicleFacing, Role vehicle, String pedestrianFacing, String buttonFacing,
                int awayX, int awayZ) {
            String region = "region=" + this.region.name().toLowerCase(java.util.Locale.ROOT);
            int x = foot.x();
            int z = foot.z();
            int y = foot.y();
            for (int i = 1; i < HEAD_HEIGHT; i++) {
                put(x, y + i, z, i == 1 ? POLE + "[base=true]" : POLE + "[base=false]", null);
            }
            if (buttonFacing != null) {
                put(x, y + 1, z, BUTTON + "[facing=" + buttonFacing + "," + region + ",wait=true]", null);
                install.heads.add(new int[] {x, y + 1, z, Role.BUTTON.ordinal()});
            }
            if (pedestrianFacing != null) {
                put(x, y + 2, z, PEDESTRIAN + "[aspect=stop,facing=" + pedestrianFacing + "," + region + "]", null);
                install.heads.add(new int[] {x, y + 2, z, Role.PEDESTRIAN.ordinal()});
            }
            put(x, y + HEAD_HEIGHT, z, HEAD + "[aspect=red,facing=" + vehicleFacing + "," + region + "]", null);
            install.heads.add(new int[] {x, y + HEAD_HEIGHT, z, vehicle.ordinal()});
            if (install.firstFoot == null) {
                install.firstFoot = foot;
                install.awayX = awayX;
                install.awayZ = awayZ;
            }
        }

        /** The controller for {@code install}'s heads: on the footway behind its first pole, else under that pole. */
        void finish(Install install) {
            if (install.heads.isEmpty()) {
                return;
            }
            BlockPlan.Block foot = install.firstFoot;
            BlockPlan.Block behind = footway(foot.x() + install.awayX, foot.z() + install.awayZ);
            int cx;
            int cy;
            int cz;
            if (behind != null && behind.y() == foot.y()) {
                cx = behind.x();
                cy = behind.y() + 1;
                cz = behind.z();
            } else {
                cx = foot.x();
                cy = foot.y() - 1;
                cz = foot.z();
            }
            StringBuilder heads = new StringBuilder();
            for (int[] head : install.heads) {
                if (heads.length() > 0) {
                    heads.append(',');
                }
                heads.append(head[0] - cx).append(',').append(head[1] - cy).append(',').append(head[2] - cz).append(',').append(head[3]);
            }
            String data = "{heads:[I;" + heads + "],id:\"" + CONTROLLER + "\",plan:" + SignalTiming.plan(install.kind, this.region) + ",x:" + cx + ",y:" + cy
                    + ",z:" + cz + "}";
            put(cx, cy, cz, CONTROLLER + "[facing=" + facing(-install.awayX, -install.awayZ) + "]", data);
        }

        private void put(int x, int y, int z, String state, String data) {
            this.placed.put(key3(x, y, z), new BlockPlan.Block(x, y, z, state, data));
        }

        /** The plan with what was placed over it. */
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

    /** The block face a direction points to: Minecraft's north, east, south or west. */
    static String facing(double dx, double dz) {
        return cardinal(dx, dz);
    }

    private static String cardinal(double dx, double dz) {
        if (StrictMath.abs(dx) >= StrictMath.abs(dz)) {
            return dx >= 0 ? "east" : "west";
        }
        return dz >= 0 ? "south" : "north";
    }

    private static BlockStep step(String facing) {
        return switch (facing) {
            case "north" -> new BlockStep(0, -1);
            case "south" -> new BlockStep(0, 1);
            case "east" -> new BlockStep(1, 0);
            default -> new BlockStep(-1, 0);
        };
    }

    /** The value of {@code name} in {@code state}'s properties, or empty. */
    static String property(String state, String name) {
        int at = state.indexOf(name + "=");
        if (at < 0) {
            return "";
        }
        int start = at + name.length() + 1;
        int end = start;
        while (end < state.length() && state.charAt(end) != ',' && state.charAt(end) != ']') {
            end++;
        }
        return state.substring(start, end);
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
