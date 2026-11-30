/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.road.line;

/**
 * How worn road paint looks where it lies: a smooth patchwork over the world, so a line fades and comes back along its
 * length as real lines do where wheels cross them, the same in every game and for every player. Drawing only: the paint
 * in the world is unchanged.
 */
public final class PaintWear {
    /** How far apart, in blocks, the wear's patches lie. */
    private static final double PATCH = 7;
    /** The grey worn paint fades to at the most: the asphalt showing through. */
    private static final float BARE = 0.5F;

    private PaintWear() {
    }

    /**
     * The paint's brightness at (x, z), 1 unworn, down to {@link #BARE}: {@code wear} (0 none, 1 the most) of the way
     * there, varied place by place.
     */
    public static float brightness(double x, double z, float wear) {
        if (wear <= 0) {
            return 1;
        }
        return 1 - (1 - BARE) * wear * (float) noise(x / PATCH, z / PATCH);
    }

    /** Smooth value noise in 0..1: a random value at each whole point, eased in between. */
    static double noise(double x, double z) {
        int x0 = (int) StrictMath.floor(x);
        int z0 = (int) StrictMath.floor(z);
        double fx = ease(x - x0);
        double fz = ease(z - z0);
        double a = lerp(fx, at(x0, z0), at(x0 + 1, z0));
        double b = lerp(fx, at(x0, z0 + 1), at(x0 + 1, z0 + 1));
        return lerp(fz, a, b);
    }

    private static double ease(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double t, double a, double b) {
        return a + (b - a) * t;
    }

    /** A fixed random value in 0..1 for the whole point (x, z). */
    private static double at(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
