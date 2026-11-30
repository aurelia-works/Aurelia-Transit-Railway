package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.proto.PlanResult;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteException;
import org.mtr.aurelia.road.road.palette.Palettes;

/**
 * Stratos US: the same road in the US palette has yellow lines between the two directions, and roads in Stratos UK keep
 * their white lines and their palette snapshot, so roads already built in a world plan exactly as placed.
 */
class CountryPaletteTest {
    private static final Palette US = BuiltInPalettes.stratosUs();
    private static final WorldLimits LIMITS = WorldLimits.OVERWORLD.withPalettes(Palettes.of(BuiltInPalettes.all(), List.of()));

    private static RoadPlanParams road(String profile) {
        return RoadPlanParams.straight(profile, End.at(0, 64, 0, Heading.E), End.at(60, 64, 0, Heading.E));
    }

    /** The paint lines a plan holds, by block name: {@code white_line}, {@code yellow_line}... */
    private static Set<String> lines(PlanResult result) {
        Set<String> lines = new TreeSet<>();
        result.plan().orElseThrow().blocks().forEach(block -> {
            String state = block.state();
            if (state.startsWith("stratos:") && state.contains("_line")) {
                lines.add(state.substring("stratos:".length(), state.indexOf('[')));
            }
        });
        return lines;
    }

    @Test
    void aUsCityStreetHasAYellowCentreLineAndAUkOneStaysWhite() {
        assertEquals(Set.of("white_line"), lines(RoadPlanner.plan(road("city-17").withPalette(BuiltInPalettes.STRATOS_UK_ID), LIMITS)));
        assertEquals(Set.of("yellow_line"), lines(RoadPlanner.plan(road("city-17").withPalette(BuiltInPalettes.STRATOS_US_ID), LIMITS)));
    }

    @Test
    void aUsFourLaneStreetHasADoubleYellowCentreLine() {
        assertEquals(Set.of("double_yellow_line", "white_line"), lines(RoadPlanner.plan(road("city-29").withPalette(BuiltInPalettes.STRATOS_US_ID), LIMITS)));
        assertEquals(Set.of("white_line"), lines(RoadPlanner.plan(road("city-29").withPalette(BuiltInPalettes.STRATOS_UK_ID), LIMITS)));
    }

    @Test
    void usDashesAreThreeOnNineOff() {
        RoadProfile us = RoadProfiles.byId("a-road-21").orElseThrow().forCountry(US.centreLine(), US.dash());
        assertTrue(us.sections().stream().flatMap(s -> s.marking().stream()).filter(m -> !m.isSolid())
                .allMatch(m -> m.mark() == 3 && m.gap() == 9));
    }

    @Test
    void aUsDualCarriagewayHasYellowInnerEdgesAndWhiteLaneLines() {
        Set<String> us = lines(RoadPlanner.plan(road("dual-33").withPalette(BuiltInPalettes.STRATOS_US_ID), LIMITS));
        assertEquals(Set.of("white_line", "yellow_line"), us);
        assertFalse(lines(RoadPlanner.plan(road("dual-33").withPalette(BuiltInPalettes.STRATOS_UK_ID), LIMITS)).contains("yellow_line"));
    }

    @Test
    void theUkSnapshotIsUnchangedAndTheUsOneKeepsItsColour() throws PaletteException {
        assertFalse(BuiltInPalettes.stratosUk().snapshotJson().contains("centreLine"), "a UK world's roads still name the same snapshot");
        Palette back = Palette.read(US.snapshotJson(), "test");
        assertEquals(US.snapshotId(), back.snapshotId());
        assertEquals(Optional.of(LineMarking.Colour.YELLOW), back.centreLine());
        assertTrue(BuiltInPalettes.isBuiltIn(BuiltInPalettes.STRATOS_US_ID));
    }
}
