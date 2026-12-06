package org.mtr.aurelia.ride;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Seat numbers as a UK train shows them: 1 upwards in each coach, from the front of the coach to the back, and across the
 * coach within a row. Worked out from the coach's seat spots ({@link SeatSpots}), so every player sees the same numbers.
 */
public final class SeatNumbers {

	/** Seats this close along the coach count as one row. */
	private static final double ROW = 0.3;

	private SeatNumbers() {
	}

	/**
	 * @return each spot's number, by its position in {@code spots}
	 */
	public static int[] of(List<SeatSpots.Spot> spots) {
		final List<Integer> order = new ArrayList<>();
		for (int i = 0; i < spots.size(); i++) {
			order.add(i);
		}
		// +Z is towards the back of the coach: front rows first, then left to right
		order.sort(Comparator.<Integer>comparingLong(i -> Math.round(spots.get(i).z() / ROW)).thenComparingDouble(i -> spots.get(i).x()));
		final int[] numbers = new int[spots.size()];
		for (int position = 0; position < order.size(); position++) {
			numbers[order.get(position)] = position + 1;
		}
		return numbers;
	}
}
