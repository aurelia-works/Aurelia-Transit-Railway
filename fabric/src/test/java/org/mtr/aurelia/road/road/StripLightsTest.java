package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;

/** Lighting columns on a highway's barrier: spaced along it, carried by the request and the record, and absent from a road placed before them. */
class StripLightsTest {
    private static final RoadPlanParams HIGHWAY = RoadPlanParams.straight("dual-33", End.at(0, 64, 0, Heading.E), End.at(120, 64, 0, Heading.E))
            .withPalette(BuiltInPalettes.STRATOS_UK_ID).withBarrier(true);

    private static long count(BlockPlan plan, String id) {
        return plan.blocks().stream().filter(block -> block.state().startsWith(id + "[")).count();
    }

    @Test
    void aLitHighwayHasTwoLanternsAColumnAlongItsBarrier() throws Exception {
        RoadPlanParams lit = HIGHWAY.withStripLights(true);
        BlockPlan plan = RoadPlanner.plan(lit, WorldLimits.OVERWORLD).plan().orElseThrow();
        long columns = count(plan, StripLights.BRACKET);
        // 121 blocks of barrier, a column every 36: three or four, each with a lantern over both carriageways
        assertTrue(columns >= 3 && columns <= 4, "columns: " + columns);
        assertEquals(2 * columns, count(plan, StripLights.LANTERN));
        assertEquals((StripLights.HEIGHT - 1) * columns, count(plan, StripLights.COLUMN));

        assertEquals(lit, RoadPlanParams.decode(lit.encode()));
        JsonObject record = RoadParamsJson.toJson(lit);
        assertTrue(record.get("stripLights").getAsBoolean());
        assertEquals(lit, RoadParamsJson.fromJson(record));
    }

    @Test
    void aHighwayPlacedBeforeTheLightsStaysDark() throws Exception {
        JsonObject record = RoadParamsJson.toJson(HIGHWAY);
        assertFalse(record.has("stripLights"));
        RoadPlanParams read = RoadParamsJson.fromJson(record);
        assertEquals(HIGHWAY, read);
        assertEquals(HIGHWAY, RoadPlanParams.decode(HIGHWAY.encode()));
        assertEquals(0, count(RoadPlanner.plan(read, WorldLimits.OVERWORLD).plan().orElseThrow(), StripLights.LANTERN));
    }
}
