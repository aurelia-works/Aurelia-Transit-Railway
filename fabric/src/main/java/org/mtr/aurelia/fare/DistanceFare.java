package org.mtr.aurelia.fare;

/**
 * Fares with no setup: a base fare plus a rate per kilometre (1000 blocks) travelled along the lines, rounded to whole
 * units of the ticket balance. A journey costs at most {@code maxFare}, and one player pays at most {@code dailyCap} in a
 * Minecraft day. A max fare or cap of 0 means no limit.
 *
 * @param mode     whether distance or zone fares apply; {@link Mode#AUTO} uses zones only where stations have them
 * @param base     charged on every journey
 * @param perKm    added per kilometre ridden
 * @param maxFare  the most one journey costs
 * @param dailyCap the most one player pays in a Minecraft day, zone fares included
 */
public record DistanceFare(Mode mode, int base, int perKm, int maxFare, int dailyCap) {

	/** MTR's own base fare; zone fares add one per zone crossed. */
	public static final int ZONE_BASE = 2;
	public static final DistanceFare DEFAULT = new DistanceFare(Mode.AUTO, 2, 1, 10, 20);

	public enum Mode {
		/** Zone fares between stations that have zones set, distance fares everywhere else. */
		AUTO,
		DISTANCE,
		ZONES
	}

	public DistanceFare {
		mode = mode == null ? Mode.AUTO : mode;
		base = Math.max(0, base);
		perKm = Math.max(0, perKm);
		maxFare = Math.max(0, maxFare);
		dailyCap = Math.max(0, dailyCap);
	}

	/** True when a journey between stations with these zones is charged by distance. A station with no zones set has all three at 0. */
	public boolean byDistance(boolean zonesSet) {
		return switch (mode) {
			case DISTANCE -> true;
			case ZONES -> false;
			case AUTO -> !zonesSet;
		};
	}

	/** The fare for a ride of {@code blocks} along the lines. */
	public int forBlocks(double blocks) {
		final long fare = base + Math.round(perKm * Math.max(0, blocks) / 1000D);
		final long limited = maxFare > 0 ? Math.min(fare, Math.max(base, maxFare)) : fare;
		return (int) Math.min(Integer.MAX_VALUE, limited);
	}

	/** The most a journey can cost, or -1 when there is no limit. */
	public int maxJourney() {
		return maxFare > 0 ? Math.max(base, maxFare) : -1;
	}

	/** MTR's zone fare between two stations' zones. */
	public static int forZones(long[] from, long[] to) {
		long crossed = 0;
		for (int i = 0; i < 3; i++) {
			crossed += Math.abs(from[i] - to[i]);
		}
		return (int) Math.min(Integer.MAX_VALUE, ZONE_BASE + crossed);
	}

	/** What to take from a fare once {@code spentToday} has been paid today; never below 0. */
	public int capped(long fare, long spentToday) {
		final long clean = Math.max(0, fare);
		final long left = dailyCap > 0 ? Math.max(0, dailyCap - Math.max(0, spentToday)) : clean;
		return (int) Math.min(Integer.MAX_VALUE, Math.min(clean, left));
	}

	public static boolean zonesSet(long zone1, long zone2, long zone3) {
		return zone1 != 0 || zone2 != 0 || zone3 != 0;
	}
}
