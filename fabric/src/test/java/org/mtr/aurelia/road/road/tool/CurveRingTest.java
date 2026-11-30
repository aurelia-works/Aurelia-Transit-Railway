package org.mtr.aurelia.road.road.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.preview.Ring;
import org.mtr.aurelia.road.road.solve.PieceSolver;
import org.mtr.aurelia.road.tool.Target;
import org.mtr.aurelia.road.tool.ToolInput;

/** The curve tool's ring is the tightest turn the planner builds: a quarter turn just outside it plans, just inside it is refused. */
class CurveRingTest {
    private static Optional<Target> at(int x, int y, int z) {
        return Optional.of(new Target(x, y, z, 12.5));
    }

    /** The right-hand ring of a curve started east at (0, 64, 0), after aiming a quarter turn of radius {@code r} and planning it. */
    private static Ring quarterTurn(CurveTool tool, int r) {
        tool.input(new ToolInput.Use(at(0, 64, 0), CurveToolTest.EAST));
        tool.input(new ToolInput.Aim(at(r, 64, r), CurveToolTest.SOUTH));
        StraightTool.RoadJob job = (StraightTool.RoadJob) tool.output().job().orElseThrow();
        tool.planned(job, job.run(WorldLimits.OVERWORLD));
        return tool.rings().get(0);
    }

    @Test
    void aTurnOutsideTheRingPlansAndOneInsideIsRefused() {
        double ring = quarterTurn(new CurveTool(), 40).radius();
        int outside = (int) StrictMath.ceil(ring) + 1;
        int inside = (int) StrictMath.floor(ring) - 1;

        CurveTool wide = new CurveTool();
        Ring wideRing = quarterTurn(wide, outside);
        assertTrue(wide.planned().orElseThrow().result().code().isEmpty(), "a turn outside the ring must plan: " + wide.planned());
        assertFalse(wideRing.tight());

        CurveTool tight = new CurveTool();
        Ring tightRing = quarterTurn(tight, inside);
        assertEquals(Optional.of(PieceSolver.RADIUS_TOO_SMALL), tight.planned().orElseThrow().result().code());
        assertTrue(tightRing.tight(), "the ring on the turn's side shows the refusal");
        assertFalse(tight.rings().get(1).tight(), "the other side's ring doesn't");
    }
}
