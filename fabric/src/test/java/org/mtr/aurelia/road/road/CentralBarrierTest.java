package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.proto.PlanResult;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;
import org.mtr.aurelia.road.road.raster.Rasteriser;
import org.mtr.aurelia.road.road.raster.RoadPiece;
import org.mtr.aurelia.road.road.solve.RoadSolution;
import org.mtr.aurelia.road.road.solve.RoadSolver;

/** The highway's central barrier: it stands on every strip column, and a road placed before it keeps its flat strip. */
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

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /** The columns of {@code params}' central strip, as the rasteriser lays out the barrier layout. */
    private static Set<Long> strip(RoadPlanParams params) {
        RoadProfile profile = RoadProfiles.HIGHWAY_33;
        RoadSolution solution = RoadSolver.solve(profile, params.preset(), params.vertical(), params.ends().get(0), params.ends().get(1));
        Set<Long> strip = new HashSet<>();
        for (RoadPiece piece : RoadPlanner.rasterPieces(profile.withCentralBarrier(), ((RoadSolution.Solved) solution).pieces(), params.dashes())) {
            Rasteriser.columns(piece).forEach((at, column) -> {
                if (column.band() == Band.BARRIER) {
                    strip.add(key(at.x(), at.z()));
                }
            });
        }
        return strip;
    }

    @Test
    void theBarrierStandsOnEveryStripColumnOfACurve() {
        // Stratos UK draws its white lines as line blocks, which a curve traces into the columns beside them.
        RoadPlanParams road = CURVE.withPalette(BuiltInPalettes.STRATOS_UK_ID).withBarrier(true);
        PlanResult result = RoadPlanner.plan(road, WorldLimits.OVERWORLD);
        assertTrue(result.isPlanned(), result.toString());
        Map<Long, BlockPlan.Block> tops = tops(result.plan().orElseThrow());
        Set<Long> strip = strip(road);
        assertFalse(strip.isEmpty());
        for (long at : strip) {
            assertTrue(tops.get(at).state().startsWith("minecraft:andesite_wall"), "the barrier is broken at " + tops.get(at));
            // Blocks go in without shape updates, so an unjoined wall would stand in the world as a lone post.
            assertTrue(tops.get(at).state().contains("=low"), "the wall stands alone at " + tops.get(at));
        }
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
        assertTrue(plan.blocks().stream().noneMatch(block -> block.state().startsWith("minecraft:andesite_wall")));
    }
}
