package com.aureliatransit.architecture.live.announce;

/**
 * Pure rules for "a train is about to reach this platform", worked out from where the train is along its own path
 * (ATR's client-side run of MTR's trains), not from MTR's arrival list, which leaves out trains that pass without
 * stopping. Distances are blocks along the path, speeds blocks per millisecond, as in MTR.
 */
public final class PlatformApproach {

	/** A train this close in time to a platform counts as approaching. */
	public static final long WINDOW_MILLIS = 60_000;
	/** Slower than this (3.6 km/h) a train is standing or creeping: it is not approaching anything. */
	public static final double MIN_SPEED = 0.001;
	/** A path is never searched further ahead than this, however fast the train. */
	public static final double MAX_LOOKAHEAD = 4_000;

	private PlatformApproach() {
	}

	/**
	 * How far along its path a train at {@code speed} can get within {@link #WINDOW_MILLIS}.
	 */
	public static double lookahead(double speed) {
		return Math.min(MAX_LOOKAHEAD, Math.max(0, speed) * WINDOW_MILLIS);
	}

	/**
	 * Millis until the head of the train reaches the platform's stretch of path {@code [start, end)}, 0 while it is
	 * running alongside it, or -1 when it is not approaching: standing, too far away, or past. A train that stops there
	 * stops approaching once its head reaches the stopping point at the end of the stretch (it is then standing or
	 * leaving); one that passes keeps approaching until its tail has cleared the platform.
	 *
	 * @param railProgress where the head is, along the path
	 * @param totalLength  the train's length
	 */
	public static long eta(double railProgress, double speed, double totalLength, double start, double end, boolean stops) {
		if (speed < MIN_SPEED) {
			return -1;
		}
		if (stops ? railProgress >= end - 0.5 : railProgress - totalLength >= end) {
			return -1;
		}
		if (railProgress >= start) {
			return 0;
		}
		final double millis = (start - railProgress) / speed;
		return millis > WINDOW_MILLIS ? -1 : (long) millis;
	}
}
