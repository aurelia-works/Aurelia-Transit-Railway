package org.mtr.aurelia.road.road.palette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.mtr.aurelia.road.road.RoadGroup;

/**
 * A palette's road signs (Jah 2026-11-30): the pole they stand on and, for each road group, the sign at a road's open
 * ends (a speed limit, or the motorway sign). Each sign's state names {@code facing=north}; the planner turns it to face
 * the traffic that reads it. The blocks often come from another mod (British Buses and Road for Stratos UK), so a game
 * without them resolves the palette with no signs ({@link Palette#resolve}), and its snapshot is the palette's without
 * them.
 */
public record SignSet(String pole, Map<RoadGroup, String> signs) {
    /** The facing every sign's state is written with. */
    public static final String FACING = "facing=north";

    public SignSet {
        Objects.requireNonNull(pole, "pole");
        if (pole.isBlank()) {
            throw new IllegalArgumentException("signs.pole is empty");
        }
        Map<RoadGroup, String> copy = new LinkedHashMap<>();
        for (RoadGroup group : RoadGroup.values()) {
            String sign = signs.get(group);
            if (sign != null) {
                if (!sign.contains(FACING)) {
                    throw new IllegalArgumentException("signs." + group.slug() + " must be written " + FACING + ": " + sign);
                }
                copy.put(group, sign);
            }
        }
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("signs names no road group's sign");
        }
        signs = java.util.Collections.unmodifiableMap(copy);
    }

    /** The sign for a road of {@code group}, if this set has one. */
    public Optional<String> sign(RoadGroup group) {
        return Optional.ofNullable(this.signs.get(group));
    }

    /** Every block id it names, without states. */
    public List<String> blocks() {
        List<String> blocks = new ArrayList<>();
        blocks.add(id(this.pole));
        this.signs.values().forEach(sign -> blocks.add(id(sign)));
        return blocks;
    }

    /** The same set with every state written by {@code canonical}. */
    SignSet canonical(UnaryOperator<String> canonical) {
        Map<RoadGroup, String> signs = new LinkedHashMap<>();
        this.signs.forEach((group, sign) -> signs.put(group, canonical.apply(sign)));
        return new SignSet(canonical.apply(this.pole), signs);
    }

    /** The group a slug names ({@code city}, {@code motorway}...), if any. */
    static Optional<RoadGroup> group(String slug) {
        return Arrays.stream(RoadGroup.values()).filter(group -> group.slug().equals(slug)).findFirst();
    }

    private static String id(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }
}
