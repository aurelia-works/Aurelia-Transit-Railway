package org.mtr.mod.passenger;

import java.util.Map;
import java.util.Random;

/**
 * Where a new passenger wants to go. Real riders are not spread evenly: more people head for big stations (an
 * interchange more than a halt) and for places within easy reach rather than across the whole map. This is the
 * "gravity model" planners use, in its simplest form:
 * <pre>
 *   weight = size of the destination / (1 + (distance / REACH)²)
 * </pre>
 * A station's size is how many route calls it has, so a stop served by four lines in both directions counts 8 and a
 * one-line halt counts 2. Pure Java, built fresh each passenger update from the routes.
 */
public final class PassengerDemand {

	/**
	 * A station as demand sees it.
	 *
	 * @param size how many route calls it has, at least 1
	 */
	public record Place(double x, double z, int size) {
	}

	/** Blocks within which distance hardly matters. Three times further away draws a tenth as many people. */
	public static final double REACH = 1000;

	private final Map<Long, Place> places;
	private final Map<Long, Long> stationOfPlatform;

	public PassengerDemand(Map<Long, Place> places, Map<Long, Long> stationOfPlatform) {
		this.places = places;
		this.stationOfPlatform = stationOfPlatform;
	}

	/** How strongly a station draws people from {@code from}: bigger and nearer is stronger. */
	public static double weight(Place from, Place to) {
		final double dx = to.x() - from.x();
		final double dz = to.z() - from.z();
		final double reach = Math.sqrt(dx * dx + dz * dz) / REACH;
		return Math.max(1, to.size()) / (1 + reach * reach);
	}

	/**
	 * One destination for a passenger starting at this platform, drawn by {@link #weight}. A station this class knows
	 * nothing about counts as size 1 at the same place, so an unknown map falls back to an even pick.
	 */
	public long pick(long platformId, long[] destinations, Random random) {
		final Place from = places.get(stationOfPlatform.get(platformId));
		if (from == null || destinations.length == 1) {
			return destinations[random.nextInt(destinations.length)];
		}
		final double[] running = new double[destinations.length];
		double total = 0;
		for (int i = 0; i < destinations.length; i++) {
			total += weight(from, places.getOrDefault(destinations[i], new Place(from.x(), from.z(), 1)));
			running[i] = total;
		}
		final double roll = random.nextDouble() * total;
		for (int i = 0; i < destinations.length; i++) {
			if (roll < running[i]) {
				return destinations[i];
			}
		}
		return destinations[destinations.length - 1];
	}
}
