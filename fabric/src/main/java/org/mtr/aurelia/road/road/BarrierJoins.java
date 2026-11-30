package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.mtr.aurelia.road.ops.BlockPlan;

/**
 * Joins the concrete barrier blocks of a plan ({@code stratos:concrete_barrier}). The apply job places blocks without shape
 * updates, so this writes which neighbours each barrier block runs to, as the block does when placed by hand: its four
 * sides, and its four corners where no side neighbour already turns that way, so a barrier at 45° runs corner to corner
 * instead of stepping. A barrier one block up or down a slope still joins.
 */
final class BarrierJoins {
    static final String ID = "stratos:concrete_barrier";

    /** The joins in the order of their properties' names, with each one's step in x and z. */
    private static final String[] NAMES = {"east", "north", "north_east", "north_west", "south", "south_east", "south_west", "west"};
    private static final int[][] STEPS = {{1, 0}, {0, -1}, {1, -1}, {-1, -1}, {0, 1}, {1, 1}, {-1, 1}, {-1, 0}};

    private BarrierJoins() {
    }

    /** {@code plan} with each barrier block's joins written. */
    static BlockPlan join(BlockPlan plan) {
        Map<Long, List<Integer>> barriers = new HashMap<>();
        for (BlockPlan.Block block : plan.blocks()) {
            if (isBarrier(block.state())) {
                barriers.computeIfAbsent(column(block.x(), block.z()), key -> new ArrayList<>()).add(block.y());
            }
        }
        if (barriers.isEmpty()) {
            return plan;
        }
        BlockPlan.Builder builder = BlockPlan.builder(plan.dataVersion());
        for (BlockPlan.Block block : plan.blocks()) {
            if (!isBarrier(block.state())) {
                builder.set(block.x(), block.y(), block.z(), block.state(), block.data());
                continue;
            }
            boolean[] joined = new boolean[NAMES.length];
            for (int i = 0; i < NAMES.length; i++) {
                int dx = STEPS[i][0];
                int dz = STEPS[i][1];
                boolean there = near(barriers, block.x() + dx, block.y(), block.z() + dz);
                if (dx != 0 && dz != 0) {
                    // A corner joins only where neither side between already reaches it, so a line never closes a triangle.
                    there &= !near(barriers, block.x() + dx, block.y(), block.z()) && !near(barriers, block.x(), block.y(), block.z() + dz);
                }
                joined[i] = there;
            }
            builder.set(block.x(), block.y(), block.z(), state(joined), block.data());
        }
        return builder.build();
    }

    /** Whether a barrier block stands at column ({@code x}, {@code z}), at {@code y} or one block above or below it. */
    private static boolean near(Map<Long, List<Integer>> barriers, int x, int y, int z) {
        List<Integer> ys = barriers.get(column(x, z));
        if (ys == null) {
            return false;
        }
        for (int other : ys) {
            if (StrictMath.abs(other - y) <= 1) {
                return true;
            }
        }
        return false;
    }

    /** The barrier block's state with {@code joined}, in {@link #NAMES}' order. */
    static String state(boolean[] joined) {
        StringBuilder state = new StringBuilder(ID).append('[');
        for (int i = 0; i < NAMES.length; i++) {
            state.append(i == 0 ? "" : ",").append(NAMES[i]).append('=').append(joined[i]);
        }
        return state.append(']').toString();
    }

    /** The names of the joins {@code state} has on, in {@link #NAMES}' order. */
    static List<String> joins(String state) {
        List<String> joins = new ArrayList<>();
        for (String name : NAMES) {
            if (state.contains("[" + name + "=true") || state.contains("," + name + "=true")) {
                joins.add(name);
            }
        }
        return joins;
    }

    static boolean isBarrier(String state) {
        return state.equals(ID) || state.startsWith(ID + "[");
    }

    private static long column(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
