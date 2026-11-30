package org.mtr.aurelia.road.road;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.mtr.aurelia.road.ops.BlockChange;
import org.mtr.aurelia.road.ops.BlockPlan;

/**
 * Joins the walls of a plan to each other. The apply job places blocks without shape updates, so a wall left in its
 * default state would stand as a lone post; this writes each wall's sides as Minecraft would join them.
 */
final class WallJoins {
    private WallJoins() {
    }

    /**
     * {@code plan} with each wall's north, east, south and west side low where a wall stands beside it at its height.
     * Walls join only on their sides, so where two walls touch only at a corner (a barrier at 45°) a wall goes into the
     * corner between them, on the road beside it, and the barrier stays one wall.
     */
    static BlockPlan join(BlockPlan plan) {
        Map<Long, BlockPlan.Block> blocks = new LinkedHashMap<>();
        Set<Long> walls = new HashSet<>();
        for (BlockPlan.Block block : plan.blocks()) {
            long at = BlockChange.positionKey(block.x(), block.y(), block.z());
            blocks.put(at, block);
            if (isWall(block.state())) {
                walls.add(at);
            }
        }
        if (walls.isEmpty()) {
            return plan;
        }
        for (BlockPlan.Block block : plan.blocks()) {
            if (!isWall(block.state())) {
                continue;
            }
            int x = block.x(), y = block.y(), z = block.z();
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dz = -1; dz <= 1; dz += 2) {
                    if (!walls.contains(BlockChange.positionKey(x + dx, y, z + dz)) || walls.contains(BlockChange.positionKey(x + dx, y, z))
                            || walls.contains(BlockChange.positionKey(x, y, z + dz))) {
                        continue;
                    }
                    BlockPlan.Block bridge = bridge(blocks, x + dx, y, z, block.state());
                    if (bridge == null) {
                        bridge = bridge(blocks, x, y, z + dz, block.state());
                    }
                    if (bridge != null) {
                        long at = BlockChange.positionKey(bridge.x(), bridge.y(), bridge.z());
                        blocks.put(at, bridge);
                        walls.add(at);
                    }
                }
            }
        }
        BlockPlan.Builder builder = BlockPlan.builder(plan.dataVersion());
        for (BlockPlan.Block block : blocks.values()) {
            if (!isWall(block.state())) {
                builder.set(block.x(), block.y(), block.z(), block.state(), block.data());
                continue;
            }
            int x = block.x(), y = block.y(), z = block.z();
            boolean north = walls.contains(BlockChange.positionKey(x, y, z - 1));
            boolean east = walls.contains(BlockChange.positionKey(x + 1, y, z));
            boolean south = walls.contains(BlockChange.positionKey(x, y, z + 1));
            boolean west = walls.contains(BlockChange.positionKey(x - 1, y, z));
            // A straight run hides the post, as in game; an end, a corner or a lone wall shows it.
            boolean up = !(north && south && !east && !west || east && west && !north && !south);
            String state = id(block.state()) + "[east=" + side(east) + ",north=" + side(north) + ",south=" + side(south)
                    + ",up=" + up + ",waterlogged=false,west=" + side(west) + "]";
            builder.set(x, y, z, state, block.data());
        }
        return builder.build();
    }

    /** A wall at ({@code x}, {@code y}, {@code z}), if that spot is open and a planned block stands under it; else null. */
    private static BlockPlan.Block bridge(Map<Long, BlockPlan.Block> blocks, int x, int y, int z, String wall) {
        BlockPlan.Block there = blocks.get(BlockChange.positionKey(x, y, z));
        BlockPlan.Block below = blocks.get(BlockChange.positionKey(x, y - 1, z));
        boolean open = there == null || there.state().equals("minecraft:air");
        boolean standing = below != null && !below.state().equals("minecraft:air");
        return open && standing ? new BlockPlan.Block(x, y, z, wall) : null;
    }

    static boolean isWall(String state) {
        return id(state).endsWith("_wall");
    }

    private static String id(String state) {
        int bracket = state.indexOf('[');
        return bracket < 0 ? state : state.substring(0, bracket);
    }

    private static String side(boolean joined) {
        return joined ? "low" : "none";
    }
}
