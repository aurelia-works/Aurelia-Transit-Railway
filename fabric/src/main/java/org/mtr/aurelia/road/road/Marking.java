package org.mtr.aurelia.road.road;

/**
 * The road markings the road tools paint beyond a road's own lines (road markings brief), each with its own switch on the
 * hub's Roads page, kept in the plan's parameters as a bit set ({@link RoadPlanParams#markings}) so undo, redo and
 * rebuilds paint the same. {@link RoadMarkings} paints them.
 */
public enum Marking {
    /** A road's crossings painted as zebras: stripes kerb to kerb; with UK markings, Belisha beacons and red tactile paving. */
    ZEBRA_CROSSINGS,
    /** Junction mouths: the UK's double give-way line and triangle, or a US stop line with STOP before it. */
    JUNCTION_LINES,
    /** A yellow box across a UK crossroads' or T-junction's middle, hatched, edged with a yellow line. */
    BOX_JUNCTIONS,
    /** Bus lanes surfaced red, with BUS LANE (BUS ONLY on US roads) painted at each start. */
    BUS_LANES,
    /** SLOW before a road's crossings, and turn arrows in a T-junction's entry lanes. */
    LETTERING;

    /** Every bit a plan may hold. */
    public static final int ALL = (1 << values().length) - 1;

    public int bit() {
        return 1 << ordinal();
    }
}
