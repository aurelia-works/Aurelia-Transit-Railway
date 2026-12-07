package org.mtr.aurelia.road.road.line;

import java.util.Locale;
import java.util.Optional;

/**
 * Road paint that isn't a line along the road (road markings brief): zebra stripes, a box junction's hatching, red bus
 * lane surfacing, and words and symbols painted on a lane. Like a line ({@link LineKind}) it is paint over Stratos asphalt,
 * kept and drawn as data; the core plans, journals and undoes it as a state of its own name, such as
 * {@code stratos:marking_slow[cell=3,facing=north,ground=none,layers=8]}. Three shapes:
 * <ul>
 *   <li>{@link Shape#STRIPE}: one stripe {@link #STRIPE_WIDTH} wide through the block along a chord ({@link LineChords}),
 *       so it lies at the road's own angle: a zebra crossing's stripes.</li>
 *   <li>{@link Shape#TILE}: a pattern laid by the world's grid, {@link #across} by {@link #along} blocks to a repeat, with
 *       a yellow edge line on any of the block's sides ({@code edges}: 1 north, 2 east, 4 south, 8 west).</li>
 *   <li>{@link Shape#WORD}: a picture {@link #across} blocks wide and {@link #along} long, read by traffic heading
 *       {@code facing}; each block is one {@code cell} of it, row by row from the nearest ({@code row * across + column},
 *       the columns from the reader's left). Over a red bus lane it keeps the red under it ({@code ground=red}).</li>
 * </ul>
 * Sizes are in blocks, from UK and US practice scaled to ATR's five-block lanes: words about 4 m long a line (TSRGD
 * 1.6 m letters, elongated as painted), the give-way triangle 3 by 4 (diagram 1023's 3.75 m), turn arrows 6 long (diagram 1014).
 */
public enum RoadGlyph {
    ZEBRA("zebra_stripe", Shape.STRIPE, "white", 0, 0),
    YELLOW_BOX("yellow_box", Shape.TILE, "yellow", 4, 4),
    BUS_LANE_RED("bus_lane_red", Shape.TILE, "red", 1, 1),
    GIVE_WAY("give_way_triangle", Shape.WORD, "white", 3, 4),
    SLOW("marking_slow", Shape.WORD, "white", 5, 4),
    STOP("marking_stop", Shape.WORD, "white", 5, 4),
    BUS_LANE("marking_bus_lane", Shape.WORD, "white", 5, 4),
    BUS_ONLY("marking_bus_only", Shape.WORD, "white", 5, 8),
    ARROW_AHEAD_LEFT("arrow_ahead_left", Shape.WORD, "white", 3, 6),
    ARROW_AHEAD_RIGHT("arrow_ahead_right", Shape.WORD, "white", 3, 6),
    ARROW_LEFT_RIGHT("arrow_left_right", Shape.WORD, "white", 3, 6);

    /** A zebra stripe's width, in blocks: the stripe and the gap after it share each block (UK: 500–710 mm each). */
    public static final double STRIPE_WIDTH = 0.5;
    /** Set in every glyph's paint value, and in no line's ({@code (kind + 1) << 16 | chord} stays below it). */
    public static final int FLAG = 1 << 30;
    /** The horizontal facings, in a cell's order: as the game's {@code Direction} horizontal ids. */
    public static final String[] FACINGS = {"south", "west", "north", "east"};

    public enum Shape {
        STRIPE, TILE, WORD
    }

    private final String id;
    private final Shape shape;
    private final String colour;
    private final int across;
    private final int along;

    RoadGlyph(String id, Shape shape, String colour, int across, int along) {
        this.id = id;
        this.shape = shape;
        this.colour = colour;
        this.across = across;
        this.along = along;
    }

    /** The name it has in Stratos's namespace, as a line's ({@code zebra_stripe}, {@code marking_slow}…). */
    public String id() {
        return this.id;
    }

    public Shape shape() {
        return this.shape;
    }

    /** Its paint: {@code white}, {@code yellow} or {@code red}. */
    public String colour() {
        return this.colour;
    }

    public int across() {
        return this.across;
    }

    public int along() {
        return this.along;
    }

    /** The glyph named {@code id} in Stratos's namespace, or empty. */
    public static Optional<RoadGlyph> byId(String id) {
        for (RoadGlyph glyph : values()) {
            if (glyph.id.equals(id)) {
                return Optional.of(glyph);
            }
        }
        return Optional.empty();
    }

    /**
     * One painted block of a glyph: its {@code part} (a stripe's chord, a tile's edges, a word's cell), the way a word
     * reads ({@code facing}, an index into {@link #FACINGS}; 0 for the others), whether a word lies on red, and the
     * asphalt's layers.
     */
    public record Paint(RoadGlyph glyph, int part, int facing, boolean red, int layers) {
        public Paint {
            int max = switch (glyph.shape) {
                case STRIPE -> LineChords.COUNT - 1;
                case TILE -> 15;
                case WORD -> glyph.across * glyph.along - 1;
            };
            if (part < 0 || part > max) {
                throw new IllegalArgumentException(glyph + " has parts 0 to " + max + ", not " + part);
            }
            if (facing < 0 || facing > 3 || layers < 1 || layers > 8) {
                throw new IllegalArgumentException("facing " + facing + ", layers " + layers);
            }
        }

        /** The state the core knows it by, properties in the game's (alphabetical) order. */
        public String state() {
            String name = "stratos:" + this.glyph.id;
            return switch (this.glyph.shape) {
                case STRIPE -> name + "[chord=" + this.part + ",layers=" + this.layers + "]";
                case TILE -> name + "[edges=" + this.part + ",layers=" + this.layers + "]";
                case WORD -> name + "[cell=" + this.part + ",facing=" + FACINGS[this.facing] + ",ground=" + (this.red ? "red" : "none") + ",layers="
                        + this.layers + "]";
            };
        }

        /** Its paint value: {@link #FLAG}, the glyph, then the part (and a word's facing and ground). */
        public int value() {
            int payload = this.glyph.shape == Shape.WORD ? this.part | this.facing << 8 | (this.red ? 1 << 10 : 0) : this.part;
            return FLAG | this.glyph.ordinal() << 16 | payload;
        }
    }

    /** Whether {@code value} is a glyph's paint value (it may still name nothing: see {@link #of(int, int)}). */
    public static boolean isGlyph(int value) {
        return (value & FLAG) != 0;
    }

    /** The paint {@code value} stands for on asphalt of {@code layers}, or empty if it isn't a glyph's. */
    public static Optional<Paint> of(int value, int layers) {
        if (!isGlyph(value)) {
            return Optional.empty();
        }
        int index = (value & ~FLAG) >>> 16;
        if (index >= values().length || layers < 1 || layers > 8) {
            return Optional.empty();
        }
        RoadGlyph glyph = values()[index];
        int payload = value & 0xFFFF;
        try {
            if (glyph.shape == Shape.WORD) {
                if ((payload & ~0x7FF) != 0) {
                    return Optional.empty();
                }
                return Optional.of(new Paint(glyph, payload & 0xFF, payload >>> 8 & 3, (payload & 1 << 10) != 0, layers));
            }
            return Optional.of(new Paint(glyph, payload, 0, false, layers));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * The glyph paint {@code state} names, such as {@code stratos:zebra_stripe[chord=12,layers=8]}; empty if it names
     * something else or can't be one. A property left out takes its default (part 0, facing south, no red, 8 layers).
     */
    public static Optional<Paint> parse(String state) {
        String text = state.trim().toLowerCase(Locale.ROOT);
        int open = text.indexOf('[');
        String block = open < 0 ? text : text.substring(0, open);
        if (!block.startsWith("stratos:")) {
            return Optional.empty();
        }
        Optional<RoadGlyph> glyph = byId(block.substring("stratos:".length()));
        if (glyph.isEmpty()) {
            return Optional.empty();
        }
        int part = 0;
        int facing = 0;
        boolean red = false;
        int layers = 8;
        if (open >= 0) {
            if (!text.endsWith("]")) {
                return Optional.empty();
            }
            String body = text.substring(open + 1, text.length() - 1);
            for (String pair : body.isEmpty() ? new String[0] : body.split(",", -1)) {
                int equals = pair.indexOf('=');
                if (equals < 0) {
                    return Optional.empty();
                }
                String name = pair.substring(0, equals).trim();
                String value = pair.substring(equals + 1).trim();
                try {
                    switch (name) {
                        case "chord", "edges", "cell" -> {
                            if (!name.equals(partName(glyph.get().shape))) {
                                return Optional.empty();
                            }
                            part = Integer.parseInt(value);
                        }
                        case "facing" -> {
                            facing = java.util.Arrays.asList(FACINGS).indexOf(value);
                            if (facing < 0 || glyph.get().shape != Shape.WORD) {
                                return Optional.empty();
                            }
                        }
                        case "ground" -> {
                            if (!value.equals("red") && !value.equals("none") || glyph.get().shape != Shape.WORD) {
                                return Optional.empty();
                            }
                            red = value.equals("red");
                        }
                        case "layers" -> layers = Integer.parseInt(value);
                        default -> {
                            return Optional.empty();
                        }
                    }
                } catch (NumberFormatException e) {
                    return Optional.empty();
                }
            }
        }
        try {
            return Optional.of(new Paint(glyph.get(), part, facing, red, layers));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String partName(Shape shape) {
        return switch (shape) {
            case STRIPE -> "chord";
            case TILE -> "edges";
            case WORD -> "cell";
        };
    }

    @Override
    public String toString() {
        return name().toLowerCase(Locale.ROOT);
    }
}
