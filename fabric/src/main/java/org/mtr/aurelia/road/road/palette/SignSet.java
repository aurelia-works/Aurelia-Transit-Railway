package org.mtr.aurelia.road.road.palette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import org.mtr.aurelia.road.road.RoadGroup;

/**
 * A palette's road signs (Jah 2026-11-30): the pole they stand on, its speed limit signs by the speed they post, and
 * signs a road group always gets whatever its speed (the UK motorway sign). A road's sign posts the speed of its hidden
 * MTR track, in this set's {@link Unit}, as the nearest speed it has a sign for. Each sign's state names
 * {@code facing=north}; the planner turns it to face the traffic that reads it. The blocks often come from another mod
 * (British Buses and Road for Stratos UK), so a game without them resolves the palette with no signs
 * ({@link Palette#resolve}), and its snapshot is the palette's without them.
 */
public record SignSet(String pole, Unit unit, SortedMap<Integer, String> speeds, Map<RoadGroup, String> signs) {
    /** The facing every sign's state is written with. */
    public static final String FACING = "facing=north";

    /** What a country posts its limits in. MTR's rails are in km/h. */
    public enum Unit {
        MPH("mph", 1.609344, 5),
        KMH("km/h", 1, 10);

        public final String slug;
        private final double kilometres;
        /** The step a speed setting moves by: 5 mph, 10 km/h. */
        public final int step;

        Unit(String slug, double kilometres, int step) {
            this.slug = slug;
            this.kilometres = kilometres;
            this.step = step;
        }

        /** {@code kmh} km/h in this unit, to the nearest whole one. */
        public int fromKmh(int kmh) {
            return (int) StrictMath.round(kmh / this.kilometres);
        }

        /** {@code speed} in this unit as whole km/h. */
        public int toKmh(int speed) {
            return (int) StrictMath.round(speed * this.kilometres);
        }

        static Optional<Unit> of(String slug) {
            return Arrays.stream(values()).filter(unit -> unit.slug.equals(slug)).findFirst();
        }
    }

    public SignSet {
        Objects.requireNonNull(pole, "pole");
        Objects.requireNonNull(unit, "unit");
        if (pole.isBlank()) {
            throw new IllegalArgumentException("signs.pole is empty");
        }
        SortedMap<Integer, String> bySpeed = new TreeMap<>();
        speeds.forEach((speed, sign) -> {
            if (speed <= 0) {
                throw new IllegalArgumentException("signs.speeds." + speed + " isn't a speed");
            }
            bySpeed.put(speed, facing("speeds." + speed, sign));
        });
        Map<RoadGroup, String> byGroup = new LinkedHashMap<>();
        for (RoadGroup group : RoadGroup.values()) {
            String sign = signs.get(group);
            if (sign != null) {
                byGroup.put(group, facing(group.slug(), sign));
            }
        }
        if (bySpeed.isEmpty() && byGroup.isEmpty()) {
            throw new IllegalArgumentException("signs names no sign");
        }
        speeds = Collections.unmodifiableSortedMap(bySpeed);
        signs = Collections.unmodifiableMap(byGroup);
    }

    /**
     * The sign for a road of {@code group} whose track runs at {@code kmh} km/h: its group's if it has one, else the
     * speed sign nearest that speed in {@link #unit} (the faster one on a tie, as limits round up to the posted one).
     */
    public Optional<String> sign(RoadGroup group, int kmh) {
        String own = this.signs.get(group);
        if (own != null || this.speeds.isEmpty()) {
            return Optional.ofNullable(own);
        }
        return Optional.of(this.speeds.get(posted(kmh)));
    }

    /** The speed a sign posts for {@code kmh} km/h: the nearest this set has a sign for, in {@link #unit}. */
    public int posted(int kmh) {
        int wanted = this.unit.fromKmh(kmh);
        int best = this.speeds.firstKey();
        for (int speed : this.speeds.keySet()) {
            if (StrictMath.abs(speed - wanted) <= StrictMath.abs(best - wanted)) {
                best = speed;
            }
        }
        return best;
    }

    /** Every block id it names, without states. */
    public List<String> blocks() {
        List<String> blocks = new ArrayList<>();
        blocks.add(id(this.pole));
        this.speeds.values().forEach(sign -> blocks.add(id(sign)));
        this.signs.values().forEach(sign -> blocks.add(id(sign)));
        return blocks;
    }

    /** The same set with every state written by {@code canonical}. */
    SignSet canonical(UnaryOperator<String> canonical) {
        SortedMap<Integer, String> speeds = new TreeMap<>();
        this.speeds.forEach((speed, sign) -> speeds.put(speed, canonical.apply(sign)));
        Map<RoadGroup, String> signs = new LinkedHashMap<>();
        this.signs.forEach((group, sign) -> signs.put(group, canonical.apply(sign)));
        return new SignSet(canonical.apply(this.pole), this.unit, speeds, signs);
    }

    /** The group a slug names ({@code city}, {@code motorway}...), if any. */
    static Optional<RoadGroup> group(String slug) {
        return Arrays.stream(RoadGroup.values()).filter(group -> group.slug().equals(slug)).findFirst();
    }

    private static String facing(String key, String sign) {
        if (!sign.contains(FACING)) {
            throw new IllegalArgumentException("signs." + key + " must be written " + FACING + ": " + sign);
        }
        return sign;
    }

    private static String id(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }
}
