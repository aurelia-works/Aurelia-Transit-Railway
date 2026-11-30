package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.mtr.aurelia.road.ops.BlockChange;
import org.mtr.aurelia.road.ops.BlockPlan;

/**
 * Lamp columns on a highway's central barrier, as on a UK dual carriageway's central reserve: a column every
 * {@link #SPACING} blocks with an arm out over each carriageway and a lamp hanging from each arm's end. Built from the
 * barrier's walls once {@link WallJoins} has joined them, in the same wall block.
 */
final class StripLights {
    /** Blocks between two columns along the strip. */
    static final int SPACING = 24;
    /** The column's height above the barrier, to the arms. */
    private static final int HEIGHT = 6;
    /** How far each arm reaches out from the column. */
    private static final int REACH = 2;
    private static final String LAMP = "minecraft:lantern[hanging=true,waterlogged=false]";

    private StripLights() {
    }

    /** {@code plan} with lamp columns on its barrier, if it has one; where a column's spot is taken, that column is left out. */
    static BlockPlan add(BlockPlan plan) {
        Map<Long, BlockPlan.Block> blocks = new LinkedHashMap<>();
        List<BlockPlan.Block> walls = new ArrayList<>();
        for (BlockPlan.Block block : plan.blocks()) {
            blocks.put(BlockChange.positionKey(block.x(), block.y(), block.z()), block);
            if (WallJoins.isWall(block.state())) {
                walls.add(block);
            }
        }
        if (walls.isEmpty()) {
            return plan;
        }
        walls.sort(Comparator.comparingInt(BlockPlan.Block::x).thenComparingInt(BlockPlan.Block::z));
        List<BlockPlan.Block> columns = new ArrayList<>();
        for (BlockPlan.Block wall : walls) {
            boolean far = true;
            for (BlockPlan.Block column : columns) {
                long dx = wall.x() - column.x();
                long dz = wall.z() - column.z();
                far &= dx * dx + dz * dz >= (long) SPACING * SPACING;
            }
            if (far && column(blocks, walls, wall)) {
                columns.add(wall);
            }
        }
        BlockPlan.Builder builder = BlockPlan.builder(plan.dataVersion());
        blocks.values().forEach(block -> builder.set(block.x(), block.y(), block.z(), block.state(), block.data()));
        return builder.build();
    }

    /**
     * Puts a column on {@code wall} into {@code blocks}, its arms across the road; false, with nothing put, if any of its
     * spots is already something other than air.
     */
    private static boolean column(Map<Long, BlockPlan.Block> blocks, List<BlockPlan.Block> walls, BlockPlan.Block wall) {
        // The road runs the way the barrier near the column spreads most; the arms go across it, east-west or north-south.
        int spreadX = 0;
        int spreadZ = 0;
        for (BlockPlan.Block other : walls) {
            if (StrictMath.abs(other.x() - wall.x()) <= 3 && StrictMath.abs(other.z() - wall.z()) <= 3) {
                spreadX = StrictMath.max(spreadX, StrictMath.abs(other.x() - wall.x()));
                spreadZ = StrictMath.max(spreadZ, StrictMath.abs(other.z() - wall.z()));
            }
        }
        boolean armsAlongZ = spreadX >= spreadZ;
        String id = wall.state().substring(0, wall.state().indexOf('[') < 0 ? wall.state().length() : wall.state().indexOf('['));
        int x = wall.x();
        int y = wall.y();
        int z = wall.z();
        Map<Long, BlockPlan.Block> put = new LinkedHashMap<>();
        for (int up = 1; up < HEIGHT; up++) {
            put.put(BlockChange.positionKey(x, y + up, z), new BlockPlan.Block(x, y + up, z, wall(id, false, false, false, false, true)));
        }
        int top = y + HEIGHT;
        put.put(BlockChange.positionKey(x, top, z), new BlockPlan.Block(x, top, z,
                armsAlongZ ? wall(id, true, false, true, false, true) : wall(id, false, true, false, true, true)));
        for (int side = -1; side <= 1; side += 2) {
            for (int out = 1; out <= REACH; out++) {
                int ax = armsAlongZ ? x : x + side * out;
                int az = armsAlongZ ? z + side * out : z;
                boolean end = out == REACH;
                // An arm's wall joins the one inward of it and, but at its end, the one outward; its end shows a post.
                boolean towardPlus = !end || side < 0;
                boolean towardMinus = !end || side > 0;
                String state = armsAlongZ ? wall(id, towardMinus, false, towardPlus, false, end) : wall(id, false, towardPlus, false, towardMinus, end);
                put.put(BlockChange.positionKey(ax, top, az), new BlockPlan.Block(ax, top, az, state));
                if (end) {
                    put.put(BlockChange.positionKey(ax, top - 1, az), new BlockPlan.Block(ax, top - 1, az, LAMP));
                }
            }
        }
        for (Map.Entry<Long, BlockPlan.Block> spot : put.entrySet()) {
            BlockPlan.Block there = blocks.get(spot.getKey());
            if (there != null && !there.state().equals("minecraft:air")) {
                return false;
            }
        }
        blocks.putAll(put);
        // the barrier's wall under the column shows its post, as a wall with another on top does in game
        blocks.put(BlockChange.positionKey(x, y, z), new BlockPlan.Block(x, y, z, wall.state().replace("up=false", "up=true"), wall.data()));
        return true;
    }

    private static String wall(String id, boolean north, boolean east, boolean south, boolean west, boolean up) {
        return id + "[east=" + side(east) + ",north=" + side(north) + ",south=" + side(south) + ",up=" + up + ",waterlogged=false,west="
                + side(west) + "]";
    }

    private static String side(boolean joined) {
        return joined ? "low" : "none";
    }
}
