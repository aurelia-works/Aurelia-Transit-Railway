package org.mtr.aurelia.road.fabric.block;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.state.property.Property;

/** A speed a sign posts, from {@code min} to {@code max} in steps (5 to 85 mph by 5), as its block state's number. */
public final class SpeedProperty extends Property<Integer> {
    private final List<Integer> values;

    public SpeedProperty(String name, int min, int max, int step) {
        super(name, Integer.class);
        List<Integer> values = new ArrayList<>();
        for (int value = min; value <= max; value += step) {
            values.add(value);
        }
        this.values = List.copyOf(values);
    }

    @Override
    public Collection<Integer> getValues() {
        return this.values;
    }

    @Override
    public String name(Integer value) {
        return value.toString();
    }

    @Override
    public Optional<Integer> parse(String name) {
        try {
            Integer value = Integer.valueOf(name);
            return this.values.contains(value) ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** The next speed up ({@code up}) or down, round from the last to the first. */
    public int next(int value, boolean up) {
        int index = this.values.indexOf(value);
        int size = this.values.size();
        return this.values.get(Math.floorMod(index + (up ? 1 : -1), size));
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof SpeedProperty speed && super.equals(other) && this.values.equals(speed.values);
    }

    @Override
    public int computeHashCode() {
        return 31 * super.computeHashCode() + this.values.hashCode();
    }
}
