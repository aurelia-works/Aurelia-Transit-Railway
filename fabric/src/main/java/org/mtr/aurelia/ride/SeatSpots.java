package org.mtr.aurelia.ride;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Where a rider can sit in one car, read from the train model's seat parts. A part is a seat when one of its names has
 * "seat" in it and none has "floor" (class_345 names the floor under a seat {@code seat_1_floor}). Each placement of a seat
 * part gives one spot, or several along a long bench, about {@value #SPOT_WIDTH} blocks apart.
 *
 * <p>A seat faces away from its back: the tallest of its elements. A part with no clear back (one element, or OBJ models)
 * faces the middle of the car when it is a bench along the car, and otherwise the way MTR's own seats face: towards the
 * front of the car (-Z), or the back when flipped.
 *
 * <p>Coordinates are the car's own, in blocks, as the riding code uses them: +Z towards the back of the car, X across it.
 */
public final class SeatSpots {

	/** The width one rider takes on a bench. */
	public static final double SPOT_WIDTH = 0.6;
	/** At most this many spots per car, so a seat index fits the ride pose packet comfortably. */
	public static final int MAX_SPOTS = 512;
	/** A back must be at least this tall (blocks) to tell which way the seat faces. */
	private static final double MIN_BACK_HEIGHT = 0.3;
	/** The back must sit at least this far (blocks) from the seat's middle to give a direction. */
	private static final double MIN_BACK_OFFSET = 0.02;
	/** Boxes thinner than this are not seats. */
	private static final double MIN_SIZE = 0.05;

	private SeatSpots() {
	}

	public static boolean isSeatPart(Iterable<String> names) {
		boolean seat = false;
		for (final String name : names) {
			final String lower = name.toLowerCase(Locale.ENGLISH);
			if (lower.contains("floor")) {
				return false;
			}
			seat |= lower.contains("seat");
		}
		return seat;
	}

	/**
	 * One place to sit. {@code facingX} and {@code facingZ} are a unit vector along one axis of the car; the box is the part of
	 * the seat this spot takes, for the highlight.
	 */
	public record Spot(int index, double x, double y, double z, double facingX, double facingZ, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

		/** Height of the spot's middle, for aiming at it. */
		public double middleY() {
			return (minY + maxY) / 2;
		}
	}

	/**
	 * Collects the seat placements of one car, in the order the models give them, so every client numbers the seats alike.
	 */
	public static final class Builder {

		private final List<Spot> spots = new ArrayList<>();

		/**
		 * @param elements the part's element boxes, six numbers each (min x, y, z, max x, y, z)
		 */
		public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double[] elements, boolean flipped) {
			if (maxX - minX < MIN_SIZE || maxZ - minZ < MIN_SIZE || spots.size() >= MAX_SPOTS) {
				return;
			}
			final double middleX = (minX + maxX) / 2;
			final double middleZ = (minZ + maxZ) / 2;
			double facingX = 0;
			double facingZ = 0;

			// The back is the tallest element; the seat faces from the back towards the seat's middle
			int back = -1;
			double backHeight = 0;
			for (int i = 0; i + 5 < elements.length; i += 6) {
				final double height = elements[i + 4] - elements[i + 1];
				if (height > backHeight) {
					backHeight = height;
					back = i;
				}
			}
			if (back >= 0 && elements.length >= 12 && backHeight >= MIN_BACK_HEIGHT) {
				final double offsetX = middleX - (elements[back] + elements[back + 3]) / 2;
				final double offsetZ = middleZ - (elements[back + 2] + elements[back + 5]) / 2;
				if (Math.max(Math.abs(offsetX), Math.abs(offsetZ)) >= MIN_BACK_OFFSET) {
					if (Math.abs(offsetX) > Math.abs(offsetZ)) {
						facingX = Math.signum(offsetX);
					} else {
						facingZ = Math.signum(offsetZ);
					}
				}
			}
			if (facingX == 0 && facingZ == 0) {
				if (maxZ - minZ > 1.5 * (maxX - minX) && Math.abs(middleX) > MIN_BACK_OFFSET) {
					facingX = -Math.signum(middleX);
				} else {
					facingZ = flipped ? 1 : -1;
				}
			}

			// Split a long bench into spots along its width
			final boolean acrossX = facingZ != 0;
			final double from = acrossX ? minX : minZ;
			final double width = (acrossX ? maxX : maxZ) - from;
			final int count = Math.max(1, (int) Math.floor((width + 0.1) / SPOT_WIDTH));
			for (int i = 0; i < count && spots.size() < MAX_SPOTS; i++) {
				final double sliceMin = from + width * i / count;
				final double sliceMax = from + width * (i + 1) / count;
				final double along = (sliceMin + sliceMax) / 2;
				spots.add(acrossX
						? new Spot(spots.size(), along, minY, middleZ, facingX, facingZ, sliceMin, minY, minZ, sliceMax, maxY, maxZ)
						: new Spot(spots.size(), middleX, minY, along, facingX, facingZ, minX, minY, sliceMin, maxX, maxY, sliceMax));
			}
		}

		public List<Spot> build() {
			return List.copyOf(spots);
		}
	}
}
