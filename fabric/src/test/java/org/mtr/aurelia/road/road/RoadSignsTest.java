package org.mtr.aurelia.road.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.WorldLimits;
import org.mtr.aurelia.road.proto.PlanResult;
import org.mtr.aurelia.road.road.RoadPlanParams.End;
import org.mtr.aurelia.road.road.palette.BlockLookup;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteException;
import org.mtr.aurelia.road.road.palette.Palettes;
import org.mtr.aurelia.road.undo.SideEffect;

/**
 * Road signs (Jah 2026-11-30): with British Buses and Road installed, a Stratos UK road gets its speed limit sign at each
 * open end, facing the traffic entering, posting the speed of the road's hidden MTR track; without that mod, or with the
 * option off, the road is exactly as before.
 */
class RoadSignsTest {
    /** Stratos UK as a game with British Buses and Road resolves it. */
    private static final Palette UK_WITH_SIGNS;

    static {
        try {
            UK_WITH_SIGNS = Palette.resolve(BuiltInPalettes.files().get(0), BlockLookup.RESOLVED);
        } catch (PaletteException e) {
            throw new AssertionError(e);
        }
    }

    private static final WorldLimits WITH_BBR = WorldLimits.OVERWORLD.withPalettes(Palettes.of(List.of(UK_WITH_SIGNS), List.of()));
    private static final WorldLimits WITHOUT_BBR = WorldLimits.OVERWORLD.withPalettes(Palettes.of(BuiltInPalettes.all(), List.of()));

    private static RoadPlanParams road(String profile) {
        return RoadPlanParams.straight(profile, End.at(0, 64, 0, Heading.E), End.at(60, 64, 0, Heading.E)).withPalette(BuiltInPalettes.STRATOS_UK_ID)
                .withSigns(true);
    }

    /** The British Buses and Road blocks a plan places, by position. */
    private static Map<String, String> signs(BlockPlan plan) {
        Map<String, String> found = new TreeMap<>();
        plan.blocks().stream().filter(block -> block.state().startsWith("britishbusesandroad:"))
                .forEach(block -> found.put(block.x() + "," + block.y() + "," + block.z(), block.state()));
        return found;
    }

    @Test
    void aCityStreetGetsA30SignAtEachEndFacingTheTrafficEnteringIt() {
        Map<String, String> signs = signs(RoadPlanner.plan(road("city-17"), WITH_BBR).plan().orElseThrow());
        List<String> faces = signs.values().stream().filter(state -> state.contains("speed_limit_30")).toList();
        assertEquals(2, faces.size(), signs.toString());
        assertTrue(faces.contains("britishbusesandroad:road_sign_speed_limit_30[facing=west]"), "read by traffic heading east from the start");
        assertTrue(faces.contains("britishbusesandroad:road_sign_speed_limit_30[facing=east]"), "read by traffic heading west from the end");
        assertEquals(2 * RoadSigns.POLES, signs.values().stream().filter(state -> state.equals("britishbusesandroad:road_sign_pole")).count());
    }

    @Test
    void leftHandTrafficReadsItsSignsOnTheLeft() {
        Map<String, String> signs = signs(RoadPlanner.plan(road("city-17"), WITH_BBR).plan().orElseThrow());
        signs.forEach((at, state) -> {
            int z = Integer.parseInt(at.split(",")[2]);
            if (state.contains("facing=west")) {
                assertTrue(z < 0, "heading east, the left is north: " + at);
            } else if (state.contains("facing=east")) {
                assertTrue(z > 0, "heading west, the left is south: " + at);
            }
        });
    }

    @Test
    void withoutTheModOrWithTheOptionOffTheRoadIsUnchanged() {
        RoadPlanParams signed = road("city-17");
        BlockPlan off = RoadPlanner.plan(signed.withSigns(false), WITH_BBR).plan().orElseThrow();
        assertTrue(signs(off).isEmpty());
        BlockPlan noMod = RoadPlanner.plan(signed, WITHOUT_BBR).plan().orElseThrow();
        assertEquals(RoadPlanner.plan(signed.withSigns(false), WITHOUT_BBR).plan().orElseThrow(), noMod, "no British Buses and Road: no signs");
        assertFalse(BuiltInPalettes.stratosUk().snapshotJson().contains("signs"), "so Stratos UK's snapshot is as before");
        assertTrue(UK_WITH_SIGNS.signs().isPresent());
    }

    @Test
    void aUsCityStreetGetsItsOwn25SignsOnTheRight() {
        RoadPlanParams us = road("city-17").withPalette(BuiltInPalettes.STRATOS_US_ID).withDrivingSide(RoadPlanParams.DrivingSide.RHT);
        BlockPlan plan = RoadPlanner.plan(us, WITHOUT_BBR).plan().orElseThrow();
        Map<String, String> signs = new TreeMap<>();
        plan.blocks().stream().filter(block -> block.state().startsWith("stratos:us_"))
                .forEach(block -> signs.put(block.x() + "," + block.y() + "," + block.z(), block.state()));
        List<String> faces = signs.values().stream().filter(state -> state.startsWith("stratos:us_speed_limit[")).toList();
        assertEquals(List.of("stratos:us_speed_limit[facing=east,speed=25]", "stratos:us_speed_limit[facing=west,speed=25]"),
                faces.stream().sorted().toList(), "a city street's track runs at 40 km/h: 25 mph; " + signs);
        signs.forEach((at, state) -> {
            int z = Integer.parseInt(at.split(",")[2]);
            if (state.contains("facing=west")) {
                assertTrue(z > 0, "heading east, the right is south: " + at);
            }
        });
    }

    @Test
    void aRoadSetFasterRunsItsTrackAndPostsItsSignsAtThatSpeed() {
        RoadPlanParams fast = road("city-17").withSpeed(80).withNodeAids(RoadPlanParams.NodeAids.TRACK);
        PlanResult result = RoadPlanner.plan(fast, WITH_BBR.withModBlocks(java.util.Set.of(org.mtr.aurelia.road.road.nodes.MtrNodes.BLOCK)));
        List<Integer> speeds = result.sideEffects().stream().filter(SideEffect.TrackRail.class::isInstance)
                .map(effect -> ((SideEffect.TrackRail) effect).speed()).distinct().toList();
        assertEquals(List.of(80), speeds, "the hidden track runs at the road's speed");
        assertEquals(2, signs(result.plan().orElseThrow()).values().stream().filter(state -> state.contains("speed_limit_50")).count(),
                "and its signs post it: 80 km/h is 50 mph");
    }

    @Test
    void aRailMedianSetFasterRunsItsMedianTracksAtThatSpeedToo() {
        RoadPlanParams fast = road("dual-51").withSpeed(120).withNodeAids(RoadPlanParams.NodeAids.TRACK);
        PlanResult result = RoadPlanner.plan(fast, WITH_BBR.withModBlocks(java.util.Set.of(org.mtr.aurelia.road.road.nodes.MtrNodes.BLOCK)));
        List<Integer> speeds = result.sideEffects().stream().filter(SideEffect.TrackRail.class::isInstance)
                .map(effect -> ((SideEffect.TrackRail) effect).speed()).distinct().toList();
        assertEquals(List.of(120), speeds, "the lanes' and the median's MTR tracks all run at the road's speed, as its signs post");
    }

    @Test
    void theOptionIsSavedOnlyWhenOn() throws Exception {
        assertFalse(RoadsModule.INSTANCE.paramsToJson(road("city-17").withSigns(false)).contains("signs"));
        String on = RoadsModule.INSTANCE.paramsToJson(road("city-17"));
        assertTrue(on.contains("\"signs\":true"), on);
        assertEquals(road("city-17"), RoadPlanParams.decode(road("city-17").encode()));
        RoadPlanParams fast = road("city-17").withSigns(false).withSpeed(80);
        assertTrue(RoadsModule.INSTANCE.paramsToJson(fast).contains("\"speed\":80"));
        assertEquals(fast, RoadPlanParams.decode(fast.encode()));
    }
}
