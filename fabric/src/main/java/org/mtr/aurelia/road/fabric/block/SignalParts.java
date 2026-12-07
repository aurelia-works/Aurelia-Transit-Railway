package org.mtr.aurelia.road.fabric.block;

import java.util.Locale;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.util.StringIdentifiable;

/** The block properties traffic signals share (traffic lights brief): the country a head is styled for, and what it shows. */
public final class SignalParts {
    /** UK (black heads on a white-bordered backboard) or US (yellow heads on a black backboard). */
    public static final EnumProperty<Region> REGION = EnumProperty.of("region", Region.class);
    public static final EnumProperty<VehicleAspect> VEHICLE_ASPECT = EnumProperty.of("aspect", VehicleAspect.class);
    public static final EnumProperty<WalkAspect> WALK_ASPECT = EnumProperty.of("aspect", WalkAspect.class);

    private SignalParts() {
    }

    public enum Region implements StringIdentifiable {
        UK, US;

        @Override
        public String asString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A three-aspect head: red, red and amber (UK only), green, amber. */
    public enum VehicleAspect implements StringIdentifiable {
        RED, RED_AMBER, GREEN, AMBER;

        @Override
        public String asString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A pedestrian head: red man or don't walk, green man or walk, or dark (a US flashing don't walk between flashes). */
    public enum WalkAspect implements StringIdentifiable {
        STOP, WALK, OFF;

        @Override
        public String asString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
