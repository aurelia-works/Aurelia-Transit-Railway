package org.mtr.aurelia.road.road.signal;

import java.util.List;

/**
 * How a traffic signal controller cycles (traffic lights brief): a fixed list of stages, each a time in ticks and what every
 * group of heads shows during it. One controller runs one junction or one signalled crossing, and its heads only show what
 * it sets, so nothing ticks per head.
 * <p>
 * Timings follow the published standards, rounded to whole seconds (20 ticks):
 * <ul>
 *   <li><b>UK</b> (Traffic Signs Manual chapter 6; LTN 1/95 and the puffin crossing guidance): amber 3 s, red and amber
 *       2 s, an all-red of 2 s between conflicting greens, green man 7 s, then a puffin's red-man clearance of 3 s before
 *       traffic gets red and amber.</li>
 *   <li><b>US</b> (MUTCD 4D.26 and 4E): yellow 4 s at a crossing, all red 1–2 s, walk 7 s, then a flashing don't walk of
 *       10 s; there is no red and yellow.</li>
 * </ul>
 * Greens are the shorter ends of the real ranges (UK junction green 7–60 s), so a player waiting at a light sees it change.
 * Every controller starts its cycle at a point its position picks ({@link #offset}), so neighbouring junctions don't change
 * in step.
 */
public final class SignalTiming {
    /** The ticks a US flashing head stays lit, then dark. */
    public static final int FLASH_TICKS = 10;

    /** What a vehicle head shows: its {@code aspect} block property. */
    public enum Vehicle {
        RED,
        RED_AMBER,
        GREEN,
        AMBER;

        public String property() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What a pedestrian head shows: red man (don't walk), green man (walk), or a US flashing don't walk. */
    public enum Walk {
        STOP,
        WALK,
        FLASH
    }

    /** The groups of heads a controller sets, as {@code TrafficSignals} numbers them in its plan. */
    public enum Role {
        /** The main road's heads at a junction; every vehicle head at a crossing. */
        MAIN,
        /** The side road's heads at a junction. */
        SIDE,
        /** The heads for traffic leaving a junction over a side road's crossing: red only while people cross. */
        EXIT,
        /** Pedestrian heads. */
        PEDESTRIAN,
        /** Push-button boxes: their WAIT lamp is lit until the green man. */
        BUTTON;

        public static Role of(int index) {
            return values()[index];
        }
    }

    public enum Region {
        UK,
        US
    }

    public enum Kind {
        CROSSING,
        JUNCTION
    }

    /** One stage: {@code ticks} long, and what the main, side and exit vehicle heads and the pedestrian heads show. */
    public record Stage(int ticks, Vehicle main, Vehicle side, Vehicle exit, Walk walk) {
        public Stage {
            if (ticks <= 0) {
                throw new IllegalArgumentException("A stage lasts at least a tick");
            }
        }
    }

    private static final Vehicle R = Vehicle.RED;
    private static final Vehicle RA = Vehicle.RED_AMBER;
    private static final Vehicle G = Vehicle.GREEN;
    private static final Vehicle A = Vehicle.AMBER;

    /** A UK puffin crossing: green 30 s, amber 3 s, red 2 s, green man 7 s, red man clearance 3 s, red and amber 2 s. */
    static final SignalTiming UK_CROSSING = new SignalTiming(List.of(
            new Stage(600, G, R, G, Walk.STOP),
            new Stage(60, A, R, A, Walk.STOP),
            new Stage(40, R, R, R, Walk.STOP),
            new Stage(140, R, R, R, Walk.WALK),
            new Stage(60, R, R, R, Walk.STOP),
            new Stage(40, RA, R, RA, Walk.STOP)));

    /** A US mid-block signalled crosswalk: green 30 s, yellow 4 s, all red 1 s, walk 7 s, flashing don't walk 10 s. */
    static final SignalTiming US_CROSSING = new SignalTiming(List.of(
            new Stage(600, G, R, G, Walk.STOP),
            new Stage(80, A, R, A, Walk.STOP),
            new Stage(20, R, R, R, Walk.STOP),
            new Stage(140, R, R, R, Walk.WALK),
            new Stage(200, R, R, R, Walk.FLASH)));

    /**
     * A UK junction of three stages: the main road (25 s), the side road (15 s), then an all-red pedestrian stage across
     * the side road's crossings (7 s green man, 3 s clearance). Exit heads over the crossings stop only for the people.
     */
    static final SignalTiming UK_JUNCTION = new SignalTiming(List.of(
            new Stage(500, G, R, G, Walk.STOP),
            new Stage(60, A, R, G, Walk.STOP),
            new Stage(40, R, R, G, Walk.STOP),
            new Stage(40, R, RA, G, Walk.STOP),
            new Stage(300, R, G, G, Walk.STOP),
            new Stage(60, R, A, A, Walk.STOP),
            new Stage(40, R, R, R, Walk.STOP),
            new Stage(140, R, R, R, Walk.WALK),
            new Stage(60, R, R, R, Walk.STOP),
            new Stage(40, RA, R, RA, Walk.STOP)));

    /** A US junction: main road 25 s, side road 15 s, then a walk with its flashing don't walk; yellow 4 s, all red 2 s. */
    static final SignalTiming US_JUNCTION = new SignalTiming(List.of(
            new Stage(500, G, R, G, Walk.STOP),
            new Stage(80, A, R, G, Walk.STOP),
            new Stage(40, R, R, G, Walk.STOP),
            new Stage(300, R, G, G, Walk.STOP),
            new Stage(80, R, A, A, Walk.STOP),
            new Stage(40, R, R, R, Walk.STOP),
            new Stage(140, R, R, R, Walk.WALK),
            new Stage(200, R, R, R, Walk.FLASH),
            new Stage(20, R, R, R, Walk.STOP)));

    private final List<Stage> stages;
    private final int cycle;

    private SignalTiming(List<Stage> stages) {
        this.stages = List.copyOf(stages);
        this.cycle = stages.stream().mapToInt(Stage::ticks).sum();
    }

    public static SignalTiming of(Kind kind, Region region) {
        return switch (kind) {
            case CROSSING -> region == Region.UK ? UK_CROSSING : US_CROSSING;
            case JUNCTION -> region == Region.UK ? UK_JUNCTION : US_JUNCTION;
        };
    }

    /** A controller's {@code plan} number: its kind and region in one int, as its block entity keeps it. */
    public static int plan(Kind kind, Region region) {
        return kind.ordinal() + 2 * region.ordinal();
    }

    /** The timing a controller's {@code plan} number names; a crossing's for a number it doesn't know. */
    public static SignalTiming ofPlan(int plan) {
        Kind kind = (plan & 1) == 1 ? Kind.JUNCTION : Kind.CROSSING;
        Region region = (plan >> 1) == 1 ? Region.US : Region.UK;
        return of(kind, region);
    }

    public List<Stage> stages() {
        return this.stages;
    }

    /** The whole cycle in ticks. */
    public int cycle() {
        return this.cycle;
    }

    /** Where in its cycle the controller at {@code (x, y, z)} starts: a hash of its position, so it is the same every load. */
    public int offset(int x, int y, int z) {
        long h = x * 3_129_871L ^ z * 116_129_781L ^ y;
        h = h * h * 42_317_861L + h * 11L;
        return (int) StrictMath.floorMod(h >> 16, (long) this.cycle);
    }

    /** The stage at {@code tick} of the cycle (any tick: it wraps). */
    public Stage at(long tick) {
        long t = StrictMath.floorMod(tick, (long) this.cycle);
        for (Stage stage : this.stages) {
            if (t < stage.ticks()) {
                return stage;
            }
            t -= stage.ticks();
        }
        return this.stages.get(this.stages.size() - 1);
    }

    /**
     * The value of the {@code aspect} (vehicle and pedestrian heads) or {@code wait} (push buttons) property a head of
     * {@code role} shows at {@code tick}. A US flashing don't walk is {@code stop} and {@code off} in turn.
     */
    public String property(Role role, long tick) {
        Stage stage = at(tick);
        return switch (role) {
            case MAIN -> stage.main().property();
            case SIDE -> stage.side().property();
            case EXIT -> stage.exit().property();
            case PEDESTRIAN -> switch (stage.walk()) {
                case WALK -> "walk";
                case STOP -> "stop";
                case FLASH -> StrictMath.floorMod(tick / FLASH_TICKS, 2L) == 0 ? "stop" : "off";
            };
            case BUTTON -> stage.walk() == Walk.WALK ? "false" : "true";
        };
    }

    /** The ticks from {@code tick} until any head of this controller next changes: the end of its stage, or of a flash. */
    public int untilChange(long tick) {
        long t = StrictMath.floorMod(tick, (long) this.cycle);
        for (Stage stage : this.stages) {
            if (t < stage.ticks()) {
                int left = (int) (stage.ticks() - t);
                return stage.walk() == Walk.FLASH ? (int) StrictMath.min(left, FLASH_TICKS - StrictMath.floorMod(tick, (long) FLASH_TICKS)) : left;
            }
            t -= stage.ticks();
        }
        return 1;
    }
}
