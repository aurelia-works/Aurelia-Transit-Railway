/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.preview;

/**
 * A circle the preview draws flat on the ground: a curve's tightest turn. The road's centre line must stay outside it;
 * {@code tight} marks one the drawn road cuts into, drawn in the error colour.
 */
public record Ring(double centreX, double y, double centreZ, double radius, boolean tight) {
    public Ring {
        if (!(radius > 0)) {
            throw new IllegalArgumentException("A ring needs a radius, not " + radius);
        }
    }
}
