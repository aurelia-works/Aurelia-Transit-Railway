package org.mtr.aurelia.road.road;

/**
 * The street furniture the road tools place, each with its own switch on the hub's Roads page (road furniture brief), kept
 * in the plan's parameters as a bit set ({@link RoadPlanParams#furniture}) so undo, redo and rebuilds place the same.
 */
public enum Furniture {
    /** Steel bollards on the footway either side of each crossing's dropped kerbs, as UK streets keep cars off them. */
    CROSSING_BOLLARDS,
    /**
     * A splitter island down the middle of each arm that gives way (every arm of a roundabout), with a lit keep-left bollard
     * (keep-right where traffic drives on the right) on its nose, as UK junctions have them.
     */
    LIT_BOLLARDS;

    /** Every bit a plan may hold. */
    public static final int ALL = (1 << values().length) - 1;

    public int bit() {
        return 1 << ordinal();
    }
}
