/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.road.tool;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.mtr.aurelia.road.road.Ramps;
import org.mtr.aurelia.road.road.Furniture;
import org.mtr.aurelia.road.road.Marking;
import org.mtr.aurelia.road.road.RoadMarkings;
import org.mtr.aurelia.road.road.RoadGroup;
import org.mtr.aurelia.road.road.RoadPlanParams;
import org.mtr.aurelia.road.road.RoadProfile;
import org.mtr.aurelia.road.road.RoadProfiles;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.Palettes;
import org.mtr.aurelia.road.road.palette.SignSet;
import org.mtr.aurelia.road.road.raster.Crossing;
import org.mtr.aurelia.road.road.solve.PieceSolver;
import org.mtr.aurelia.road.tool.HudModel.Text;

/**
 * The road tools' shared settings (task R-4; owner, 2026-10-06): the vertical shape sloped roads get, and Two radii's
 * vertical radius. Kept when a tool is put away, as tool settings are (R-1). Client thread only.
 * <ul>
 *   <li><b>The layout</b> (G-4+; owner, 2026-10-07): City street to start; the hub's Layout list chooses another built-in
 *       profile.</li>
 *   <li><b>Quadratic</b> (MTR's default) is the starting shape; Home switches to <b>Two radii</b> (MTR's constant
 *       grade with curved ends) and back.</li>
 *   <li>The radius starts at {@link #DEFAULT_RADIUS}. Insert and Delete change it by {@link #STEP}, never below
 *       {@link #STEP}; a typed radius can be anything from {@link #MIN_RADIUS} to {@link #MAX_RADIUS}, to a tenth (MTR's
 *       rail screen takes tenths). MTR shortens it on a piece too short or steep for it, and so does the planner.</li>
 *   <li><b>The node aid</b> (R-6, T-2; owner, 2026-10-08): <b>Track</b> to start with, where it can be built (the
 *       server can build MTR track); otherwise blue-wool markers. {@code '} goes
 *       Track → blue wool → MTR nodes placed already facing the right way → none → Track, leaving out Track where it
 *       can't be built and MTR nodes where the game has no node block.</li>
 *   <li><b>The palette</b> (R-9; owner, 2026-10-10): Stratos UK to start (B-1, ADR-0044); the hub's palette button steps
 *       through the server's palettes. A palette chosen on another server and missing here stands for Stratos UK.</li>
 *   <li><b>The Crossing option</b> (#193; owner, 2026-11-24): off to start; {@code ;} switches it. While it is on, new
 *       roads get a pedestrian crossing across their middle ({@link #crossed}).</li>
 *   <li><b>The Barrier option</b> (2026-11-29): on to start; the hub's Roads settings switch it. While it is on, a new
 *       highway's central strip is a concrete barrier, where the palette has one ({@link #options}).</li>
 *   <li><b>The Station stop option</b> (brief 4): off to start; the hub's Roads settings switch it. While it is on, a new
 *       highway with a rail median gets a station stop across its middle ({@link #stopped}).</li>
 *   <li><b>The Traffic lights option</b>: off to start; the hub's Roads settings switch it. While it is on, a new road's
 *       crossing and a new junction are signalled ({@code TrafficSignals}).</li>
 *   <li><b>Street furniture</b> (road furniture brief): each kind off to start, switched on the hub's Roads settings.
 *       A new road's crossings get the crossing bollards while they are on; a new junction gets both kinds
 *       ({@link #furnished}).</li>
 *   <li><b>Road markings</b> (road markings brief): each kind off to start, switched on the hub's Roads settings. A new
 *       road gets the kinds that apply to it (zebras and SLOW where it has a crossing, red bus lanes where it has bus
 *       lanes); a new junction gets its kinds ({@link #marked}).</li>
 *   <li><b>The driving side</b> (P9) isn't the player's to choose: it is the world's, as the server says, left-hand until it
 *       does.</li>
 * </ul>
 */
public final class RoadSettings {
    public static final double DEFAULT_RADIUS = 100;
    public static final double STEP = 10;
    public static final double MIN_RADIUS = 0.1;
    public static final double MAX_RADIUS = 100_000;
    /**
     * The platform length a station stop gets to start, in blocks (brief 4): the station planner's SEPTA Frankford
     * terminus is 130 long, which takes a Market-Frankford Line train of six cars.
     */
    public static final int DEFAULT_STOP_LENGTH = 130;

    private final BooleanSupplier mtrNodes;
    private final BooleanSupplier track;
    private final Supplier<Palettes> palettes;
    private final Supplier<RoadPlanParams.DrivingSide> drivingSide;
    private String paletteId = BuiltInPalettes.DEFAULT_ID;
    private RoadProfile profile = RoadProfiles.CITY_17;
    private RoadPlanParams.Vertical.Shape shape = RoadPlanParams.Vertical.Shape.QUADRATIC;
    private double radius = DEFAULT_RADIUS;
    /** The aid chosen; Track stands for blue wool while track can't be built. */
    private RoadPlanParams.NodeAids nodeAids = RoadPlanParams.NodeAids.TRACK;
    /** Whether new roads get a pedestrian crossing across their middle (#193); off to start. */
    private boolean crossings;
    /** Whether new roads get the palette's road signs at their open ends ({@code RoadSigns}); off to start, as crossings. */
    private boolean signs;
    /** The street furniture new roads and junctions get, as {@link Furniture} bits; none to start. */
    private int furniture;
    /** The road markings new roads and junctions get, as {@link Marking} bits; none to start. */
    private int markings;
    /** Each road group's speed for new roads in km/h, where it isn't the group's own: their hidden MTR track's and signs'. */
    private final Map<RoadGroup, Integer> speeds = new EnumMap<>(RoadGroup.class);
    /** Whether a new highway's central strip is a barrier; on to start. */
    private boolean barrier = true;
    /** Whether lamp columns stand on a new highway's barrier; on to start. */
    private boolean stripLights = true;
    /** Whether a new highway with a rail median gets a station stop across its middle (brief 4); off to start. */
    private boolean stationStop;
    /** Slip road ramps (2026-12-01): off to start; while on, a new highway gets an exit and an entry on each carriageway. */
    private boolean slipRamps;
    /** The platform length a station stop gets, in blocks. */
    private int stopLength = DEFAULT_STOP_LENGTH;
    /** Whether new crossings and junctions are signalled (the Traffic lights option); off to start, as crossings. */
    private boolean signals;

    /** Settings for a game without MTR (tests). */
    public RoadSettings() {
        this(() -> false);
    }

    /** Settings where {@code mtrNodes} says whether the game has MTR's node block, and track can never be built. */
    public RoadSettings(BooleanSupplier mtrNodes) {
        this(mtrNodes, () -> false);
    }

    /**
     * Settings where {@code mtrNodes} says whether the game has MTR's node block, and {@code track} whether the server can
     * build track (its {@code track} capability, T-2). Both are asked each time the aid is read or changed.
     */
    public RoadSettings(BooleanSupplier mtrNodes, BooleanSupplier track) {
        this(mtrNodes, track, () -> Palettes.BUILT_IN);
    }

    /** As {@link #RoadSettings(BooleanSupplier, BooleanSupplier)}, where {@code palettes} gives the palettes roads may use (R-9: the server's). */
    public RoadSettings(BooleanSupplier mtrNodes, BooleanSupplier track, Supplier<Palettes> palettes) {
        this(mtrNodes, track, palettes, () -> RoadPlanParams.DrivingSide.LHT);
    }

    /** As {@link #RoadSettings(BooleanSupplier, BooleanSupplier, Supplier)}, where {@code drivingSide} gives the world's driving side (P9). */
    public RoadSettings(BooleanSupplier mtrNodes, BooleanSupplier track, Supplier<Palettes> palettes, Supplier<RoadPlanParams.DrivingSide> drivingSide) {
        this.mtrNodes = Objects.requireNonNull(mtrNodes, "mtrNodes");
        this.track = Objects.requireNonNull(track, "track");
        this.palettes = Objects.requireNonNull(palettes, "palettes");
        this.drivingSide = Objects.requireNonNull(drivingSide, "drivingSide");
    }

    /** The side new roads keep to (P9): the world's. */
    public RoadPlanParams.DrivingSide drivingSide() {
        return this.drivingSide.get();
    }

    /** The palette roads get: the one chosen, while this game has it; else the default (Stratos UK), else Vanilla. */
    public Palette palette() {
        Palettes available = this.palettes.get();
        return available.byId(this.paletteId)
                .or(() -> available.byId(BuiltInPalettes.DEFAULT_ID))
                .or(() -> available.byId(BuiltInPalettes.VANILLA_ID))
                .orElse(BuiltInPalettes.vanilla());
    }

    /** The palettes the player can choose from, in the hub's order. */
    public Palettes palettes() {
        return this.palettes.get();
    }

    /** Chooses the palette {@code id} (the hub's palette button); false, changing nothing, if this game hasn't got it. */
    public boolean setPalette(String id) {
        if (this.palettes.get().byId(id).isEmpty()) {
            return false;
        }
        this.paletteId = id;
        return true;
    }

    /** The next palette in the hub's order, wrapping round. */
    public void cyclePalette() {
        this.paletteId = this.palettes.get().next(palette().id());
    }

    /**
     * How the HUD names {@code palette}: a built-in one by its lang key ({@code stratos.palette.<id>}), any other by the
     * name its file gives, else its id.
     */
    public static Text name(Palette palette) {
        return BuiltInPalettes.isBuiltIn(palette.id()) ? Text.of("stratos.palette." + palette.id())
                : Text.of("stratos.palette.named", palette.name().orElse(palette.id()));
    }

    /** How the HUD names the palette with id {@code id} among {@code palettes}: as {@link #name(Palette)}, else its id. */
    public static Text name(String id, Palettes palettes) {
        return palettes.byId(id).map(RoadSettings::name).orElse(Text.of("stratos.palette.named", id));
    }

    /** The layout roads get: a built-in profile, City street 17 to start. */
    public RoadProfile profile() {
        return this.profile;
    }

    /** Chooses the layout (the hub's Layout list). */
    public void setProfile(RoadProfile profile) {
        this.profile = Objects.requireNonNull(profile, "profile");
    }

    /**
     * The node aid roads get: Track, blue wool, MTR nodes or none. Track only where it can be built, and MTR nodes only
     * where the game has them (UI-1a: a choice remembered from another game), else blue wool.
     */
    public RoadPlanParams.NodeAids nodeAids() {
        return switch (this.nodeAids) {
            case TRACK -> trackAvailable() ? RoadPlanParams.NodeAids.TRACK : RoadPlanParams.NodeAids.WOOL;
            case PREORIENTED -> mtrNodesAvailable() ? RoadPlanParams.NodeAids.PREORIENTED : RoadPlanParams.NodeAids.WOOL;
            case WOOL, NONE -> this.nodeAids;
        };
    }

    /** Whether Track can be chosen: the server can build track and the game has MTR's node block. */
    public boolean trackAvailable() {
        return this.track.getAsBoolean() && this.mtrNodes.getAsBoolean();
    }

    /** Whether MTR nodes can be chosen: the game has MTR's node block. */
    public boolean mtrNodesAvailable() {
        return this.mtrNodes.getAsBoolean();
    }

    /**
     * Chooses the node aid (UI-1a: the toolbar's Nodes pop-up). False, changing nothing, for Track where it can't be built
     * or MTR nodes where the game hasn't got them.
     */
    public boolean setNodeAids(RoadPlanParams.NodeAids aids) {
        boolean usable = switch (Objects.requireNonNull(aids, "aids")) {
            case TRACK -> trackAvailable();
            case PREORIENTED -> mtrNodesAvailable();
            case WOOL, NONE -> true;
        };
        if (usable) {
            this.nodeAids = aids;
        }
        return usable;
    }

    /** The layout, palette and node aid chosen, to keep across restarts (UI-1a). The aid is the one chosen, not the one in use. */
    public RoadChoices choices() {
        return new RoadChoices(this.profile.id(), this.paletteId, this.nodeAids);
    }

    /**
     * Takes back choices kept across restarts (UI-1a). A layout this game hasn't got leaves the layout as it was; a
     * palette or node aid this server can't give is kept, and stands for the default until one that can is joined, as
     * {@link #palette()} and {@link #nodeAids()} say.
     */
    public void restore(RoadChoices choices) {
        RoadProfiles.byId(choices.layoutId()).ifPresent(this::setProfile);
        this.paletteId = choices.paletteId();
        this.nodeAids = choices.nodeAids();
    }

    /** Track (where it can be built) → blue wool → MTR nodes (only when the game has them) → none → Track. */
    public void cycleNodeAids() {
        this.nodeAids = switch (nodeAids()) {
            case TRACK -> RoadPlanParams.NodeAids.WOOL;
            case WOOL -> this.mtrNodes.getAsBoolean() ? RoadPlanParams.NodeAids.PREORIENTED : RoadPlanParams.NodeAids.NONE;
            case PREORIENTED -> RoadPlanParams.NodeAids.NONE;
            case NONE -> trackAvailable() ? RoadPlanParams.NodeAids.TRACK : RoadPlanParams.NodeAids.WOOL;
        };
    }

    /** Whether new roads get a pedestrian crossing across their middle (#193). */
    public boolean crossings() {
        return this.crossings;
    }

    /** The Crossing option on or off. */
    public void toggleCrossings() {
        this.crossings = !this.crossings;
    }

    /** Whether new roads get the palette's road signs at their open ends. */
    public boolean signs() {
        return this.signs;
    }

    /** The Road signs option on or off. */
    public void setSigns(boolean signs) {
        this.signs = signs;
    }

    /** {@code road} with road signs while the option is on, at the speed chosen for its group. */
    public RoadPlanParams signed(RoadPlanParams road) {
        RoadGroup group = RoadProfiles.byId(road.profileId()).map(RoadProfile::group).orElse(null);
        return road.withSigns(this.signs).withSpeed(group == null ? 0 : this.speeds.getOrDefault(group, 0));
    }

    /** Whether new roads and junctions get {@code kind} of street furniture. */
    public boolean furniture(Furniture kind) {
        return (this.furniture & kind.bit()) != 0;
    }

    /** {@code kind} of street furniture on or off for new roads and junctions. */
    public void setFurniture(Furniture kind, boolean on) {
        this.furniture = on ? this.furniture | kind.bit() : this.furniture & ~kind.bit();
    }

    /**
     * {@code params} with the street furniture that applies to it: a junction takes every kind that is on; a road only the
     * crossing bollards, and only where it has a crossing, so a road without one reads as it did.
     */
    public RoadPlanParams furnished(RoadPlanParams params) {
        if (params.junction().isPresent()) {
            return params.withFurniture(this.furniture);
        }
        return params.withFurniture(params.crossings().isEmpty() ? 0 : this.furniture & Furniture.CROSSING_BOLLARDS.bit());
    }

    /** Whether new roads and junctions get {@code kind} of road marking. */
    public boolean marking(Marking kind) {
        return (this.markings & kind.bit()) != 0;
    }

    /** {@code kind} of road marking on or off for new roads and junctions. */
    public void setMarking(Marking kind, boolean on) {
        this.markings = on ? this.markings | kind.bit() : this.markings & ~kind.bit();
    }

    /** The marking kinds a junction can have: its mouths' lines, a box, and arrows (lettering). */
    static final int JUNCTION_MARKINGS = Marking.JUNCTION_LINES.bit() | Marking.BOX_JUNCTIONS.bit() | Marking.LETTERING.bit();

    /**
     * {@code params} with the road markings that apply to it: a junction its kinds; a road zebras and SLOW only where it has
     * a crossing and red bus lanes only where it has bus lanes, so a road with none reads as it did.
     */
    public RoadPlanParams marked(RoadPlanParams params) {
        if (params.junction().isPresent()) {
            return params.withMarkings(this.markings & JUNCTION_MARKINGS);
        }
        int applies = 0;
        if (!params.crossings().isEmpty()) {
            applies |= Marking.ZEBRA_CROSSINGS.bit() | Marking.LETTERING.bit();
        }
        if (RoadMarkings.hasBusLanes(params.profileId())) {
            applies |= Marking.BUS_LANES.bit();
        }
        return params.withMarkings(this.markings & applies);
    }

    /** The speed new roads of {@code group} get, in km/h: the one chosen, or the group's own. */
    public int speed(RoadGroup group) {
        return this.speeds.getOrDefault(group, group.trackSpeed());
    }

    /** What the speed is shown in: the palette's signs' unit, or km/h (MTR's) without signs. */
    public SignSet.Unit speedUnit() {
        return palette().signs().map(SignSet::unit).orElse(SignSet.Unit.KMH);
    }

    /** The speed new roads of {@code group} get, as their signs post it (the nearest sign there is), in {@link #speedUnit}. */
    public int postedSpeed(RoadGroup group) {
        int kmh = speed(group);
        return palette().signs().filter(set -> !set.speeds().isEmpty()).map(set -> set.posted(kmh)).orElse(speedUnit().fromKmh(kmh));
    }

    /** Whether {@code group} runs at its own speed, none having been chosen. */
    public boolean ownSpeed(RoadGroup group) {
        return !this.speeds.containsKey(group);
    }

    /**
     * Steps the speed of new roads of {@code group} up or down to the next posted one: the palette's next speed sign, or
     * the unit's step (5 mph, 10 km/h) without signs; from {@code step} up to {@link RoadPlanParams#MAX_SPEED}.
     */
    public void stepSpeed(RoadGroup group, boolean up) {
        SignSet.Unit unit = speedUnit();
        int now = postedSpeed(group);
        java.util.SortedSet<Integer> posted = palette().signs().filter(set -> !set.speeds().isEmpty())
                .map(set -> (java.util.SortedSet<Integer>) new java.util.TreeSet<>(set.speeds().keySet())).orElse(null);
        int next;
        if (posted != null) {
            java.util.SortedSet<Integer> side = up ? posted.tailSet(now + 1) : posted.headSet(now);
            if (side.isEmpty()) {
                return;
            }
            next = up ? side.first() : side.last();
        } else {
            next = now + (up ? unit.step : -unit.step);
            if (next < unit.step || unit.toKmh(next) > RoadPlanParams.MAX_SPEED) {
                return;
            }
        }
        int kmh = StrictMath.min(RoadPlanParams.MAX_SPEED, unit.toKmh(next));
        if (kmh == group.trackSpeed()) {
            this.speeds.remove(group);
        } else {
            this.speeds.put(group, kmh);
        }
    }

    /** Every group back to its own speed. */
    public void resetSpeeds() {
        this.speeds.clear();
    }

    public boolean stripLights() {
        return this.stripLights;
    }

    /** The Strip lights option on or off. */
    public void setStripLights(boolean stripLights) {
        this.stripLights = stripLights;
    }

    public boolean stationStop() {
        return this.stationStop;
    }

    /** The Station stop option on or off. */
    public boolean slipRamps() {
        return this.slipRamps;
    }

    public void setSlipRamps(boolean slipRamps) {
        this.slipRamps = slipRamps;
    }

    public void setStationStop(boolean stationStop) {
        this.stationStop = stationStop;
    }

    public int stopLength() {
        return this.stopLength;
    }

    public boolean barrier() {
        return this.barrier;
    }

    /** Whether new crossings and junctions get traffic signals ({@code TrafficSignals}). */
    public boolean signals() {
        return this.signals;
    }

    /** The Traffic lights option on or off. */
    public void setSignals(boolean signals) {
        this.signals = signals;
    }

    /** {@code junction} signalled while the Traffic lights option is on. */
    public RoadPlanParams signalled(RoadPlanParams junction) {
        return junction.withSignals(this.signals);
    }

    /** The Barrier option on or off. */
    public void setBarrier(boolean barrier) {
        this.barrier = barrier;
    }

    /**
     * {@code road} with the options a new road takes: the Crossing option's crossing ({@link #crossed}) and, where its layout
     * has a central strip, the Barrier option. A layout without one is left without the flag, so it reads as it did.
     */
    public RoadPlanParams options(RoadPlanParams road) {
        RoadPlanParams crossed = crossed(road);
        crossed = crossed.withSignals(this.signals && !crossed.crossings().isEmpty()); // only a crossing takes signals on a road
        return marked(furnished(ramped(stopped(crossed.withBarrier(this.barrier && strip(road)).withStripLights(this.stripLights)))));
    }

    /** How far each ramp's port is from a highway's middle, in blocks: room for the slip roads to meet a crossing road. */
    public static final int RAMP_GAP = 30;

    /**
     * {@code road} with the Slip road ramps option's ramps: while it is on, a highway (dual carriageway) gets, on each
     * carriageway, an exit {@link #RAMP_GAP} blocks before its middle and an entry as far after it, as a diamond
     * interchange has them. The planner refuses a road too short for their tapers ({@link Ramps#RAMP_NOT_HERE}).
     */
    public RoadPlanParams ramped(RoadPlanParams road) {
        boolean highway = RoadProfiles.byId(road.profileId()).map(p -> p.group() == RoadGroup.DUAL_CARRIAGEWAY).orElse(false);
        if (!this.slipRamps || !highway || road.ends().size() != 2) {
            return road;
        }
        return PieceSolver.centreLine(road.ends().get(0), road.ends().get(1)).map(centre -> {
            double middle = StrictMath.rint(centre.getLength() / 2);
            return road.withRamps(List.of(
                    new RoadPlanParams.Ramp(StrictMath.max(1, middle - RAMP_GAP), RoadPlanParams.Ramp.Kind.EXIT, true),
                    new RoadPlanParams.Ramp(middle + RAMP_GAP, RoadPlanParams.Ramp.Kind.ENTRY, true),
                    new RoadPlanParams.Ramp(middle + RAMP_GAP, RoadPlanParams.Ramp.Kind.EXIT, false),
                    new RoadPlanParams.Ramp(StrictMath.max(1, middle - RAMP_GAP), RoadPlanParams.Ramp.Kind.ENTRY, false)));
        }).orElse(road);
    }

    /**
     * {@code road} with the Station stop option's stop (brief 4): while it is on, a platform {@link #stopLength} long
     * across the middle of a highway with a rail median, from its first end to its last, measured as {@link #crossed}
     * measures. Unchanged while it is off, for another layout, or for a road whose centre line can't be found. The planner
     * says when the stop doesn't fit ({@code STOP_NOT_HERE}).
     */
    public RoadPlanParams stopped(RoadPlanParams road) {
        boolean median = RoadProfiles.byId(road.profileId()).map(RoadProfile::railMedian).orElse(false);
        if (!this.stationStop || !median || road.ends().size() < 2) {
            return road;
        }
        return PieceSolver.centreLine(road.ends().get(0), road.ends().get(road.ends().size() - 1))
                .map(centre -> road.withStop(Optional.of(new RoadPlanParams.Stop(StrictMath.max(1, StrictMath.rint(centre.getLength()) / 2), this.stopLength))))
                .orElse(road);
    }

    /** Whether {@code road}'s layout has a central strip the Barrier option makes a barrier. */
    private static boolean strip(RoadPlanParams road) {
        return RoadProfiles.byId(road.profileId()).map(p -> !p.withCentralBarrier().equals(p)).orElse(false);
    }

    /** The width of the crossing the Crossing option puts in: three blocks, a wide UK flush kerb (2.4–3.2 m). */
    public static final int CROSSING_WIDTH = 3;

    /**
     * {@code road} with the Crossing option's crossing (#193): while it is on, one {@link #CROSSING_WIDTH} blocks wide
     * across the middle of a road of one piece from its first end to its last (its centre line's length, which the
     * planner's measure, the lanes' average, matches on a layout symmetric about it). Unchanged while it is off, or for a
     * road whose centre line can't be found (the planner refuses it anyway).
     */
    public RoadPlanParams crossed(RoadPlanParams road) {
        if (!this.crossings || road.ends().size() < 2) {
            return road;
        }
        return PieceSolver.centreLine(road.ends().get(0), road.ends().get(road.ends().size() - 1))
                .map(centre -> road.withCrossings(List.of(new Crossing(StrictMath.rint(centre.getLength()) / 2, CROSSING_WIDTH))))
                .orElse(road);
    }

    public RoadPlanParams.Vertical.Shape shape() {
        return this.shape;
    }

    public double radius() {
        return this.radius;
    }

    /** The vertical profile a road gets: Quadratic, or Two radii with the radius. */
    public RoadPlanParams.Vertical vertical() {
        return this.shape == RoadPlanParams.Vertical.Shape.QUADRATIC ? RoadPlanParams.Vertical.QUADRATIC
                : new RoadPlanParams.Vertical(RoadPlanParams.Vertical.Shape.TWO_RADII, OptionalDouble.of(this.radius));
    }

    /** Quadratic to Two radii, or back. */
    public void toggleShape() {
        this.shape = this.shape == RoadPlanParams.Vertical.Shape.QUADRATIC ? RoadPlanParams.Vertical.Shape.TWO_RADII
                : RoadPlanParams.Vertical.Shape.QUADRATIC;
    }

    /** {@link #STEP} up ({@code up}) or down; down stops at {@link #STEP}, and a radius already below it stays. */
    public void stepRadius(boolean up) {
        double next = up ? StrictMath.min(MAX_RADIUS, this.radius + STEP) : this.radius - STEP;
        if (!up && next < STEP) {
            next = this.radius > STEP ? STEP : this.radius;
        }
        this.radius = tenths(next);
    }

    /**
     * Sets a typed radius and switches to Two radii. Returns false (and changes nothing) unless {@code value} is a number
     * from {@link #MIN_RADIUS} to {@link #MAX_RADIUS}; it is rounded to a tenth.
     */
    public boolean setRadius(double value) {
        if (!(value >= MIN_RADIUS && value <= MAX_RADIUS)) {
            return false;
        }
        this.radius = StrictMath.max(MIN_RADIUS, tenths(value));
        this.shape = RoadPlanParams.Vertical.Shape.TWO_RADII;
        return true;
    }

    /**
     * Takes {@code road}'s layout, palette, node aid, crossing (#193), a highway's barrier, shape and radius (R-10; owner, 2026-10-13: the hub follows the road
     * being edited, and keeps them for the next road). A palette or layout this game hasn't got stays as it was.
     */
    public void follow(RoadPlanParams road) {
        RoadProfiles.byId(road.profileId()).ifPresent(this::setProfile);
        setPalette(road.paletteId());
        this.nodeAids = road.nodeAids();
        this.crossings = !road.crossings().isEmpty(); // #193: an edited road keeps its crossing, put back mid-road
        if (!road.crossings().isEmpty() || road.junction().isPresent()) {
            this.signals = road.signals(); // an edited crossing or junction keeps its signals
        }
        if (strip(road)) {
            this.barrier = road.barrier(); // an edited highway keeps its strip as it was
            this.stripLights = road.stripLights();
        }
        if (RoadProfiles.byId(road.profileId()).map(RoadProfile::railMedian).orElse(false)) { // brief 4: an edited median keeps its stop
            this.stationStop = road.stop().isPresent();
            road.stop().ifPresent(stop -> this.stopLength = stop.length());
        }
        if (!road.crossings().isEmpty() || road.junction().isPresent()) { // an edited road keeps its furniture where it has any to keep
            int kept = road.junction().isPresent() ? Furniture.ALL : Furniture.CROSSING_BOLLARDS.bit();
            this.furniture = (this.furniture & ~kept) | road.furniture();
        }
        int keptMarkings = road.junction().isPresent() ? JUNCTION_MARKINGS
                : (road.crossings().isEmpty() ? 0 : Marking.ZEBRA_CROSSINGS.bit() | Marking.LETTERING.bit())
                        | (RoadMarkings.hasBusLanes(road.profileId()) ? Marking.BUS_LANES.bit() : 0);
        this.markings = (this.markings & ~keptMarkings) | road.markings(); // an edited road keeps the markings it has
        this.shape = road.vertical().shape();
        road.vertical().radius().ifPresent(r -> this.radius = r);
    }

    /** The radius as the HUD and MTR's screen show it: whole numbers without decimals, else one decimal. */
    public static String format(double radius) {
        return radius == StrictMath.rint(radius) ? String.format(Locale.ROOT, "%.0f", radius) : String.format(Locale.ROOT, "%.1f", radius);
    }

    private static double tenths(double value) {
        return StrictMath.rint(value * 10) / 10;
    }
}
