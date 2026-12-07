package org.mtr.aurelia.road.road;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.mtr.aurelia.road.geom.Vec2;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.road.junction.JunctionFootprint;
import org.mtr.aurelia.road.road.junction.JunctionTemplate;
import org.mtr.aurelia.road.road.junction.JunctionTemplates;
import org.mtr.aurelia.road.road.junction.PlacedJunction;
import org.mtr.aurelia.road.road.palette.Family;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteRole;

/**
 * Street furniture the road tools place where real roads have it (road furniture brief), each kind behind its own switch
 * ({@link Furniture}), planned from the road's own blocks so a road plans the same furniture every time.
 * <ul>
 *   <li><b>Crossing bollards</b> ({@link Furniture#CROSSING_BOLLARDS}): a steel bollard on the footway either side of each
 *       crossing's dropped kerbs, a block back from the kerb line, where UK councils put them to keep vehicles off the
 *       dropped kerb and the footway behind it.</li>
 *   <li><b>Lit bollards</b> ({@link Furniture#LIT_BOLLARDS}): a junction's give-way arms (a T-junction's stem, a
 *       crossroads' side roads, every roundabout arm) get a kerbed splitter island on their centre line just outside the
 *       give-way line, with an internally lit keep-left bollard (keep right where traffic drives on the right) on its nose,
 *       facing the traffic coming in, as UK splitter islands have (TSRGD diagram 610/611 on a lit bollard).</li>
 *   <li>Only with a palette whose kerbs, dropped kerbs and footway are Stratos's own: furniture stands on those.</li>
 * </ul>
 * What stands on a footway's or a kerb's one top layer is {@code sunk} onto it. The other furniture blocks (cones,
 * litter bins, bus stop flags) are for players to place; the tools place none.
 */
public final class StreetFurniture {
    public static final String BOLLARD = "stratos:bollard";
    public static final String LIT_BOLLARD = "stratos:lit_bollard";
    static final String KERB = "stratos:kerb";
    static final String DROPPED_KERB = "stratos:dropped_kerb";
    /** How far from a junction's port its give-way line may be, and still be that arm's. */
    private static final int ARM_REACH = 16;
    /** How many blocks long a splitter island is, outward from the give-way line. */
    static final int ISLAND = 3;

    private StreetFurniture() {
    }

    /** {@code plan} with the furniture {@code params} switches on along a road; else unchanged. */
    public static BlockPlan road(BlockPlan plan, RoadPlanParams params, Palette palette) {
        if (!params.has(Furniture.CROSSING_BOLLARDS) || params.crossings().isEmpty() || !stratos(palette)) {
            return plan;
        }
        Site site = new Site(plan, palette);
        site.crossingBollards();
        return site.merged();
    }

    /** {@code plan}, the junction {@code at} places, with the furniture {@code params} switches on; else unchanged. */
    public static BlockPlan junction(BlockPlan plan, RoadPlanParams params, PlacedJunction at, Palette palette) {
        if (params.furniture() == 0 || !stratos(palette)) {
            return plan;
        }
        Site site = new Site(plan, palette);
        if (params.has(Furniture.LIT_BOLLARDS)) {
            JunctionTemplate template = at.template();
            boolean roundabout = template.templateId().equals(JunctionTemplates.ROUNDABOUT);
            String keep = params.drivingSide() == RoadPlanParams.DrivingSide.LHT ? "left" : "right";
            for (int i = 0; i < template.arms().size(); i++) {
                if (roundabout || JunctionFootprint.minor(template.templateId(), i)) {
                    site.island(at.arm(i), keep);
                }
            }
        }
        if (params.has(Furniture.CROSSING_BOLLARDS)) {
            site.crossingBollards();
        }
        return site.merged();
    }

    /** Whether {@code palette} builds with Stratos's own kerbs, dropped kerbs and footway, which furniture stands on. */
    static boolean stratos(Palette palette) {
        Optional<Family> kerb = palette.family(PaletteRole.KERB);
        Optional<Family> dropped = palette.family(PaletteRole.DROPPED_KERB);
        return kerb.isPresent() && blockId(kerb.get().full()).equals(KERB) && dropped.isPresent() && blockId(dropped.get().full()).equals(DROPPED_KERB)
                && palette.family(PaletteRole.FOOTWAY).isPresent();
    }

    /** The road's plan as furniture is added to it: its top blocks, and what is placed over them. */
    private static final class Site {
        final BlockPlan plan;
        final String footway;
        final Map<Long, BlockPlan.Block> tops = new HashMap<>();
        final Map<Long, BlockPlan.Block> placed = new LinkedHashMap<>();

        Site(BlockPlan plan, Palette palette) {
            this.plan = plan;
            this.footway = blockId(palette.family(PaletteRole.FOOTWAY).orElseThrow().full());
            for (BlockPlan.Block block : plan.blocks()) {
                if (!block.state().startsWith("minecraft:air")) {
                    this.tops.merge(key(block.x(), block.z()), block, (a, b) -> a.y() >= b.y() ? a : b);
                }
            }
        }

        /** A bollard on the footway either side of every crossing's dropped kerbs, a block back from the kerb line. */
        void crossingBollards() {
            for (List<BlockPlan.Block> cluster : droppedKerbs()) {
                String facing = property(cluster.get(0).state(), "facing");
                int fx = facing.equals("east") ? 1 : facing.equals("west") ? -1 : 0;
                int fz = facing.equals("south") ? 1 : facing.equals("north") ? -1 : 0;
                int ax = fz != 0 ? 1 : 0; // along the kerb line
                int az = fx != 0 ? 1 : 0;
                BlockPlan.Block first = cluster.stream().min(Comparator.comparingInt(b -> b.x() * ax + b.z() * az)).orElseThrow();
                BlockPlan.Block last = cluster.stream().max(Comparator.comparingInt(b -> b.x() * ax + b.z() * az)).orElseThrow();
                bollard(first.x() - ax, first.z() - az, fx, fz);
                bollard(last.x() + ax, last.z() + az, fx, fz);
            }
        }

        /**
         * A steel bollard on the footway behind the kerb line at {@code (x, z)}: a block back, or two where a corner's kerb
         * is there; none where there is no footway with nothing over it.
         */
        private void bollard(int x, int z, int fx, int fz) {
            for (int back = 1; back <= 2; back++) {
                BlockPlan.Block foot = footway(x - fx * back, z - fz * back);
                if (foot != null) {
                    put(foot.x(), foot.y() + 1, foot.z(), BOLLARD + "[sunk=" + thin(foot) + "]");
                    return;
                }
            }
        }

        /** Each crossing side's dropped kerbs: tops that are dropped kerbs, joined where they touch and face the same way. */
        private List<List<BlockPlan.Block>> droppedKerbs() {
            Map<Long, BlockPlan.Block> kerbs = new LinkedHashMap<>();
            for (BlockPlan.Block top : this.tops.values()) {
                if (blockId(top.state()).equals(DROPPED_KERB)) {
                    kerbs.put(key(top.x(), top.z()), top);
                }
            }
            List<BlockPlan.Block> order = new ArrayList<>(kerbs.values());
            order.sort(Comparator.comparingInt(BlockPlan.Block::x).thenComparingInt(BlockPlan.Block::z));
            List<List<BlockPlan.Block>> clusters = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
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
                clusters.add(blocks);
            }
            return clusters;
        }

        /**
         * A splitter island on {@code port}'s arm: kerbs on its centre line for {@link #ISLAND} blocks out from the give-way
         * line, and a lit bollard on the outer one facing the traffic coming in, its arrow pointing to {@code keep}.
         */
        void island(RoadPlanParams.End port, String keep) {
            Vec2 in = port.heading().opposite().tangent();
            int tx = (int) StrictMath.round(in.x());
            int tz = (int) StrictMath.round(in.z());
            if (StrictMath.abs(tx) + StrictMath.abs(tz) != 1) {
                return; // junction arms are cardinal
            }
            int giveWay = -1;
            for (int k = 1; k <= ARM_REACH && giveWay < 0; k++) {
                int painted = 0;
                for (int s = -12; s <= 12; s++) {
                    BlockPlan.Block top = this.tops.get(key(port.x() + tx * k - tz * s, port.z() + tz * k + tx * s));
                    if (top != null && top.state().contains(Family.CHORD + "=")) {
                        painted++;
                    }
                }
                if (painted >= 2) {
                    giveWay = k;
                }
            }
            // Stratos's kerb, facing across the arm; a one-block island's kerb faces both ways, so either side will do.
            String across = facingName(-tz, tx);
            List<int[]> blocks = new ArrayList<>();
            for (int k = giveWay - 1; k >= giveWay - ISLAND && k >= 1; k--) {
                int x = port.x() + tx * k;
                int z = port.z() + tz * k;
                BlockPlan.Block top = this.tops.get(key(x, z));
                if (top == null || blockId(top.state()).equals(KERB) || blockId(top.state()).equals(DROPPED_KERB) || this.placed.containsKey(key3(x, top.y(), z))) {
                    break;
                }
                blocks.add(new int[] {x, top.y(), z});
            }
            if (giveWay < 0 || blocks.size() < 2) {
                return;
            }
            for (int[] block : blocks) {
                put(block[0], block[1], block[2], KERB + "[facing=" + across + ",layers=8,shape=straight]");
                put(block[0], block[1] + 1, block[2], KERB + "[facing=" + across + ",layers=1,shape=straight]");
            }
            int[] nose = blocks.get(blocks.size() - 1);
            put(nose[0], nose[1] + 2, nose[2], LIT_BOLLARD + "[facing=" + facingName(-tx, -tz) + ",keep=" + keep + ",sunk=true]"); // on the kerb's one layer
        }

        /** Whether {@code top} is one layer thick, so what stands on it is sunk onto that layer. */
        private static boolean thin(BlockPlan.Block top) {
            return property(top.state(), "layers").equals("1");
        }

        /** The footway top at {@code (x, z)} with nothing placed over it yet, or null. */
        private BlockPlan.Block footway(int x, int z) {
            BlockPlan.Block top = this.tops.get(key(x, z));
            if (top == null || !blockId(top.state()).equals(this.footway) || this.placed.containsKey(key3(x, top.y() + 1, z))) {
                return null;
            }
            return top;
        }

        private void put(int x, int y, int z, String state) {
            this.placed.put(key3(x, y, z), new BlockPlan.Block(x, y, z, state, null));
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

    /** Minecraft's name for the horizontal direction {@code (dx, dz)}, one of whose parts is zero. */
    private static String facingName(int dx, int dz) {
        if (dx != 0) {
            return dx > 0 ? "east" : "west";
        }
        return dz > 0 ? "south" : "north";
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
