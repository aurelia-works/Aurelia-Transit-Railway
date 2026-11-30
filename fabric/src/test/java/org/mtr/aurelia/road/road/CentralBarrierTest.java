package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.proto.PlanResult;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;

/**
 * The highway's central barrier: one unbroken line of concrete barrier blocks down the strip, corner to corner where the road
 * runs off the grid, and a road placed before it keeps its flat strip.
 */
class CentralBarrierTest {
    private static final RoadPlanParams CURVE = RoadPlanParams.curve("dual-33", End.at(0, 64, 0, Heading.E), End.at(80, 64, 80, Heading.S));

    /** Each column's top block in {@code plan}, by x and z. */
    private static Map<Long, BlockPlan.Block> tops(BlockPlan plan) {
        Map<Long, BlockPlan.Block> tops = new HashMap<>();
        for (BlockPlan.Block block : plan.blocks()) {
            if (block.state().equals("minecraft:air")) {
                continue;
            }
            tops.merge(key(block.x(), block.z()), block, (a, b) -> a.y() >= b.y() ? a : b);
        }
        return tops;
    }

    /** Each join's step in x and z, and the join that answers it from there. */
    private static final Map<String, int[]> STEPS = Map.of("east", new int[] {1, 0}, "west", new int[] {-1, 0}, "north", new int[] {0, -1},
            "south", new int[] {0, 1}, "north_east", new int[] {1, -1}, "north_west", new int[] {-1, -1}, "south_east", new int[] {1, 1},
            "south_west", new int[] {-1, 1});
    private static final Map<String, String> OPPOSITE = Map.of("east", "west", "west", "east", "north", "south", "south", "north", "north_east",
            "south_west", "south_west", "north_east", "north_west", "south_east", "south_east", "north_west");

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    @Test
    void theBarrierRunsAsOneUnbrokenLineAlongACurve() {
        // Stratos UK draws its white lines as line blocks, which a curve traces into the columns beside them.
        RoadPlanParams road = CURVE.withPalette(BuiltInPalettes.STRATOS_UK_ID).withBarrier(true);
        PlanResult result = RoadPlanner.plan(road, WorldLimits.OVERWORLD);
        assertTrue(result.isPlanned(), result.toString());
        BlockPlan plan = result.plan().orElseThrow();
        Map<Long, BlockPlan.Block> tops = tops(plan);
        Map<Long, BlockPlan.Block> barrier = new HashMap<>();
        for (BlockPlan.Block block : plan.blocks()) {
            if (BarrierJoins.isBarrier(block.state())) {
                barrier.put(key(block.x(), block.z()), block);
                // Nothing (a line block, a lane's surface) is planned over it.
                assertEquals(block, tops.get(key(block.x(), block.z())), "the barrier is covered at " + block);
            }
        }
        assertFalse(barrier.isEmpty());
        int ends = 0;
        for (BlockPlan.Block block : barrier.values()) {
            List<String> joins = BarrierJoins.joins(block.state());
            // One block thick: a line has two neighbours, an end one. Blocks go in without shape updates, so the plan's
            // joins are what stands in the world.
            assertTrue(joins.size() == 1 || joins.size() == 2, "the barrier branches or stands alone at " + block);
            ends += joins.size() == 1 ? 1 : 0;
            // A stair-step is a side join turning to another side: the barrier must cut the corner instead.
            boolean northSouth = joins.contains("north") || joins.contains("south");
            boolean eastWest = joins.contains("east") || joins.contains("west");
            assertFalse(northSouth && eastWest, "the barrier steps at " + block);
            for (String join : joins) {
                int[] step = STEPS.get(join);
                BlockPlan.Block next = barrier.get(key(block.x() + step[0], block.z() + step[1]));
                assertTrue(next != null && BarrierJoins.joins(next.state()).contains(OPPOSITE.get(join)), "a join of " + block + " leads nowhere");
            }
        }
        assertEquals(2, ends, "the barrier is broken: it has " + ends + " ends");
        // It runs the whole curve, from beside the start (x 0, running east) to beside the end (z 80, running south).
        assertTrue(barrier.values().stream().anyMatch(block -> block.x() == 0), "the barrier stops short of the start");
        assertTrue(barrier.values().stream().anyMatch(block -> block.z() == 80), "the barrier stops short of the end");
    }

    @Test
    void aStraightBarrierIsOneRow() {
        RoadPlanParams road = RoadPlanParams.straight("dual-33", End.at(0, 64, 0, Heading.E), End.at(40, 64, 0, Heading.E))
                .withPalette(BuiltInPalettes.STRATOS_UK_ID).withBarrier(true);
        BlockPlan plan = RoadPlanner.plan(road, WorldLimits.OVERWORLD).plan().orElseThrow();
        Set<Integer> rows = new HashSet<>();
        int blocks = 0;
        for (BlockPlan.Block block : plan.blocks()) {
            if (BarrierJoins.isBarrier(block.state())) {
                rows.add(block.z());
                blocks++;
                assertFalse(block.state().contains("north=true") || block.state().contains("south=true"), "a straight barrier turns at " + block);
            }
        }
        assertEquals(1, rows.size(), "the strip stands more than one barrier side by side: rows " + rows);
        assertEquals(41, blocks, "the barrier is broken along the straight");
    }

    @Test
    void aRoadPlacedBeforeTheBarrierKeepsItsFlatStrip() throws Exception {
        // A record from before the barrier has no key; Stratos UK, which has a barrier now, must still plan its strip flat.
        RoadPlanParams before = CURVE.withPalette(BuiltInPalettes.STRATOS_UK_ID);
        JsonObject placed = RoadParamsJson.toJson(before);
        assertFalse(placed.has("barrier"), "a road without the barrier writes no key");
        RoadPlanParams read = RoadParamsJson.fromJson(placed);
        assertEquals(before, read);
        assertEquals(before, RoadPlanParams.decode(before.encode()), "nor does its request carry one");
        BlockPlan plan = RoadPlanner.plan(read, WorldLimits.OVERWORLD).plan().orElseThrow();
        assertTrue(plan.blocks().stream().noneMatch(block -> BarrierJoins.isBarrier(block.state())));
    }
}
