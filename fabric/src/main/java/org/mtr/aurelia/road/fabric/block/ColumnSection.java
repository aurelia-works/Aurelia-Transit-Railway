/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.block;

import java.util.Locale;
import net.minecraft.util.StringIdentifiable;

/** A stage of a stepped lighting column: the base with its flange and door, then the wider lower stage, then the upper. */
public enum ColumnSection implements StringIdentifiable {
    BASE, LOWER, UPPER;

    @Override
    public String asString() {
        return name().toLowerCase(Locale.ROOT);
    }
}
