package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.mtr.aurelia.road.ops.BlockChange;
import org.mtr.aurelia.road.ops.BlockPlan;

/**
 * Lighting columns on a highway's central barrier, as on a UK motorway's central reserve: a stepped galvanised steel
 * column every {@link #SPACING} blocks with a twin bracket, an arm out over each carriageway and a flat LED lantern at
 * each arm's end, its lens about 11.5 m above the road. Built from Stratos's lighting column blocks, which never change
 * with their neighbours, so the states written here are final.
 */
final class StripLights {
    /**
     * Blocks between two columns along the strip: 36 m, about three times the mounting height, as UK motorway lighting
     * spaces 10–12 m columns (some 30–40 m apart).
     */
    static final int SPACING = 36;
    /** The column's height above the barrier, to its bracket: the lantern's lens 11.5 m above the road. */
    static final int HEIGHT = 11;
    /** Column blocks of the lower stage above the base; the upper, narrower stage goes on to the bracket. */
    static final int LOWER = 5;
    /** Blocks from the column to each lantern's block; its lantern reaches on to 2 m out, over the inside lane. */
    static final int REACH = 1;
    static final String COLUMN = "stratos:lighting_column";
    static final String BRACKET = "stratos:lighting_column_bracket";
    static final String LANTERN = "stratos:lighting_lantern";
    private static final String[] SIDES = {"north", "east", "south", "west"};

    private StripLights() {
    }

    /** {@code plan} with lighting columns on its barrier, if it has one; where a column's spot is taken, that column is left out. */
    static BlockPlan add(BlockPlan plan) {
        Map<Long, BlockPlan.Block> blocks = new LinkedHashMap<>();
        List<BlockPlan.Block> barriers = new ArrayList<>();
        for (BlockPlan.Block block : plan.blocks()) {
            blocks.put(BlockChange.positionKey(block.x(), block.y(), block.z()), block);
            if (BarrierJoins.isBarrier(block.state())) {
                barriers.add(block);
            }
        }
        if (barriers.isEmpty()) {
            return plan;
        }
        barriers.sort(Comparator.comparingInt(BlockPlan.Block::x).thenComparingInt(BlockPlan.Block::z));
        List<BlockPlan.Block> columns = new ArrayList<>();
        for (BlockPlan.Block barrier : barriers) {
            boolean far = true;
            for (BlockPlan.Block column : columns) {
                long dx = barrier.x() - column.x();
                long dz = barrier.z() - column.z();
                far &= dx * dx + dz * dz >= (long) SPACING * SPACING;
            }
            if (far && column(blocks, barrier, armsAlongZ(barrier, barriers))) {
                columns.add(barrier);
            }
        }
        if (columns.isEmpty()) {
            return plan;
        }
        BlockPlan.Builder builder = BlockPlan.builder(plan.dataVersion());
        blocks.values().forEach(block -> builder.set(block.x(), block.y(), block.z(), block.state(), block.data()));
        return builder.build();
    }

    /**
     * Whether a column on {@code barrier} has its arms north and south, across a road running east-west; else east and
     * west. The barrier's own joins say which way the road runs; where they don't (a diagonal, or a joint of both), the way
     * the barrier near it spreads most does, so a road at 45° takes the nearer axis.
     */
    private static boolean armsAlongZ(BlockPlan.Block barrier, List<BlockPlan.Block> barriers) {
        boolean northSouth = joined(barrier.state(), "north") || joined(barrier.state(), "south");
        boolean eastWest = joined(barrier.state(), "east") || joined(barrier.state(), "west");
        if (northSouth != eastWest) {
            return eastWest;
        }
        int spreadX = 0;
        int spreadZ = 0;
        for (BlockPlan.Block other : barriers) {
            if (StrictMath.abs(other.x() - barrier.x()) <= 3 && StrictMath.abs(other.z() - barrier.z()) <= 3) {
                spreadX = StrictMath.max(spreadX, StrictMath.abs(other.x() - barrier.x()));
                spreadZ = StrictMath.max(spreadZ, StrictMath.abs(other.z() - barrier.z()));
            }
        }
        return spreadX >= spreadZ;
    }

    /**
     * Puts a column on {@code barrier} into {@code blocks}, standing in the blocks above it (its flange sits on the barrier's
     * top) with its arms across the road; false, with nothing put, if any of its spots is already something other than air.
     */
    private static boolean column(Map<Long, BlockPlan.Block> blocks, BlockPlan.Block barrier, boolean armsAlongZ) {
        int x = barrier.x();
        int y = barrier.y();
        int z = barrier.z();
        Map<Long, BlockPlan.Block> put = new LinkedHashMap<>();
        for (int up = 1; up < HEIGHT; up++) {
            String section = up == 1 ? "base" : up <= 1 + LOWER ? "lower" : "upper";
            put.put(BlockChange.positionKey(x, y + up, z), new BlockPlan.Block(x, y + up, z, COLUMN + "[section=" + section + "]"));
        }
        int top = y + HEIGHT;
        put.put(BlockChange.positionKey(x, top, z), new BlockPlan.Block(x, top, z, BRACKET + "[facing=" + (armsAlongZ ? "north" : "east") + ",twin=true]"));
        for (int side = 0; side < SIDES.length; side++) {
            if ((side % 2 == 0) != armsAlongZ) {
                continue;
            }
            int lx = x + (side == 1 ? REACH : side == 3 ? -REACH : 0);
            int lz = z + (side == 2 ? REACH : side == 0 ? -REACH : 0);
            put.put(BlockChange.positionKey(lx, top, lz), new BlockPlan.Block(lx, top, lz, LANTERN + "[facing=" + SIDES[side] + "]"));
        }
        for (Map.Entry<Long, BlockPlan.Block> spot : put.entrySet()) {
            BlockPlan.Block there = blocks.get(spot.getKey());
            if (there != null && !there.state().equals("minecraft:air")) {
                return false;
            }
        }
        blocks.putAll(put);
        return true;
    }

    /** Whether the barrier state {@code state} joins its neighbour to {@code side} ({@code side=true}). */
    private static boolean joined(String state, String side) {
        int open = state.indexOf('[');
        if (open < 0) {
            return false;
        }
        for (String property : state.substring(open + 1, state.length() - 1).split(",")) {
            if (property.equals(side + "=true")) {
                return true;
            }
        }
        return false;
    }
}
