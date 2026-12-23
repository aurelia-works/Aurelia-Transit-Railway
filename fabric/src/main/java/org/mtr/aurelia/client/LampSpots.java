package org.mtr.aurelia.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a car's own head and tail lamps are, read from its model, so the night glow sits on the real lamps whatever the
 * shape of the front.
 */
public final class LampSpots {

	/** Lamps whose centres are closer than this share one glow (a lamp built from several boxes). */
	private static final double SAME_LAMP = 0.12;
	private static final double MIN_RADIUS = 0.07;
	private static final double MAX_RADIUS = 0.3;

	private LampSpots() {
	}

	/**
	 * One lamp in car coordinates (blocks, +z towards the back of the car): its centre, its size, and whether it is lit when
	 * the train runs forwards or backwards.
	 */
	public record Spot(double x, double y, double z, double radius, boolean forwards) {

		/** White at the end the train runs towards, red at the other. */
		public boolean head() {
			return z < 0 == forwards;
		}
	}

	public static final class Builder {

		private final List<Spot> spots = new ArrayList<>();

		public void add(double x1, double y1, double z1, double x2, double y2, double z2, boolean forwards) {
			final double x = (x1 + x2) / 2;
			final double y = (y1 + y2) / 2;
			final double z = (z1 + z2) / 2;
			for (final Spot spot : spots) {
				if (spot.forwards() == forwards && Math.abs(spot.x() - x) < SAME_LAMP && Math.abs(spot.y() - y) < SAME_LAMP && Math.abs(spot.z() - z) < SAME_LAMP * 4) {
					return;
				}
			}
			final double size = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1)) / 2;
			spots.add(new Spot(x, y, z, Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, size)), forwards));
		}

		public List<Spot> build() {
			return List.copyOf(spots);
		}
	}
}
