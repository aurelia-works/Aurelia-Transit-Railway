package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.road.junction.JunctionTemplate;
import org.mtr.aurelia.road.road.junction.JunctionTemplates;
import org.mtr.aurelia.road.road.junction.PlacedJunction;
import org.mtr.aurelia.road.road.line.LineChords;
import org.mtr.aurelia.road.road.line.RoadGlyph;
import org.mtr.aurelia.road.road.raster.Crossing;

/** Road markings (road markings brief): what is saved, and the give-way line on a junction placed turned. */
class RoadMarkingsTest {
    private static RoadPlanParams road() {
        return RoadPlanParams.straight("city-17", RoadPlanParams.End.at(0, 64, 0, Heading.E), RoadPlanParams.End.at(40, 64, 0, Heading.E))
                .withPalette("stratos_uk").withCrossings(List.of(new Crossing(20, 4)));
    }

    @Test
    void roadsSavedBeforeMarkingsReadTheSameAndMarkingsAreKept() throws Exception {
        RoadPlanParams plain = road();
        assertFalse(RoadsModule.INSTANCE.paramsToJson(plain).contains("markings"), "a road without markings saves as before");
        assertEquals(plain, RoadPlanParams.decode(plain.encode()));
        RoadPlanParams marked = plain.withMarkings(Marking.ZEBRA_CROSSINGS.bit() | Marking.LETTERING.bit());
        assertTrue(RoadsModule.INSTANCE.paramsToJson(marked).contains("\"markings\":[\"zebra_crossings\",\"lettering\"]"),
                RoadsModule.INSTANCE.paramsToJson(marked));
        assertEquals(marked, RoadPlanParams.decode(marked.encode()));
        assertEquals(marked, RoadsModule.INSTANCE.paramsFromJson(marked.tool().name(), RoadsModule.INSTANCE.paramsToJson(marked)));
    }

    @Test
    void everyGlyphStateSurvivesItsSavedPaintValue() {
        // A painted glyph is kept in the world as its value (PaintStore) and rebuilt as its state on load.
        for (RoadGlyph glyph : RoadGlyph.values()) {
            int parts = switch (glyph.shape()) {
                case STRIPE -> LineChords.COUNT;
                case TILE -> 16;
                case WORD -> glyph.across() * glyph.along();
            };
            for (int part = 0; part < parts; part += glyph.shape() == RoadGlyph.Shape.STRIPE ? 97 : 1) {
                for (int facing = 0; facing < (glyph.shape() == RoadGlyph.Shape.WORD ? 4 : 1); facing++) {
                    RoadGlyph.Paint paint = new RoadGlyph.Paint(glyph, part, facing, glyph.shape() == RoadGlyph.Shape.WORD && part % 2 == 0, 1 + part % 8);
                    assertEquals(Optional.of(paint), RoadGlyph.parse(paint.state()), paint.state());
                    assertEquals(Optional.of(paint), RoadGlyph.of(paint.value(), paint.layers()), paint.state());
                }
            }
        }
        assertFalse(RoadGlyph.isGlyph((4 << 16) | (LineChords.COUNT - 1)), "no line's value reads as a glyph");
    }

    @Test
    void aJunctionPlacedTurnedKeepsItsGiveWayLineAcrossItsArm() {
        JunctionTemplate t = JunctionTemplates.of(JunctionTemplates.T_JUNCTION, 10, Collections.nCopies(3, "city-17"), RoadPlanParams.DrivingSide.LHT)
                .orElseThrow();
        for (int turns = 0; turns < 4; turns++) {
            PlacedJunction at = new PlacedJunction(t, 0, 64, 0, turns);
            RoadPlanParams params = at.params(Collections.nCopies(3, Optional.empty())).withPalette("stratos_uk");
            BlockPlan plan = RoadPlanner.plan(params, WorldLimits.OVERWORLD).plan().orElseThrow();
            RoadPlanParams.End stem = at.arm(2);
            boolean armAlongX = stem.heading() == Heading.E || stem.heading() == Heading.W;
            List<String> lines = new ArrayList<>();
            for (BlockPlan.Block block : plan.blocks()) {
                if (block.state().startsWith("stratos:white_line[")) {
                    lines.add(block.state());
                    double[] ends = LineChords.ends(Integer.parseInt(RoadMarkings.property(block.state(), "chord")));
                    boolean lineAlongX = StrictMath.abs(ends[2] - ends[0]) > StrictMath.abs(ends[3] - ends[1]);
                    assertEquals(!armAlongX, lineAlongX, "turned " + turns + ": the give-way line runs across the stem, " + block);
                }
            }
            assertFalse(lines.isEmpty(), "turned " + turns + ": the stem has its give-way line");
        }
    }
}
