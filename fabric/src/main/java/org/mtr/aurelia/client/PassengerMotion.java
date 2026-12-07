package org.mtr.aurelia.client;

/**
 * How drawn people move, without Minecraft: eased leg swing and turns on walks, and riders who sit in free seats, stand up and
 * walk to a door before the train's stop, then go back to a seat after it leaves. Pure arithmetic, called each frame.
 */
public final class PassengerMotion {

	/** Sitting down or standing up takes this long. */
	public static final long SIT_MILLIS = 700;
	/** Those getting off start to stand up this long before the stop (some later, see {@link #stagger}). */
	public static final long STAND_LEAD_MILLIS = 20_000;
	/** At most this much later than {@link #STAND_LEAD_MILLIS}, so not everyone stands at once. */
	public static final long STAGGER_MILLIS = 6_000;
	/** Leg swing grows over the first blocks of a walk and dies away over the last, so feet never snap still. */
	public static final double EASE_BLOCKS = 0.6;
	/** A walk turns a corner over this many blocks, half before it and half after. */
	public static final double TURN_BLOCKS = 0.8;
	/** One rider in this many gets off at the next stop. The server counts riders, not where they go, so this is a guess. */
	public static final int LEAVING_ONE_IN = 3;

	private PassengerMotion() {
	}

	/** 0 to 1 with no jolt at either end. */
	public static double smooth(double t) {
		final double c = Math.max(0, Math.min(1, t));
		return c * c * (3 - 2 * c);
	}

	/** How much of a full leg swing to use, {@code progress} along a walk of {@code length} blocks. */
	public static float swing(double progress, double length) {
		if (length <= 0) {
			return 0;
		}
		final double walked = Math.max(0, Math.min(1, progress)) * length;
		return (float) smooth(Math.min(walked, length - walked) / EASE_BLOCKS);
	}

	/**
	 * The heading at {@code progress} along {@code points} (x, y, z triples) of {@code length} blocks, written as dx, dz into
	 * {@code out}: the leg's own direction, blended into the next leg's around each corner.
	 */
	public static void heading(double[] points, double length, double progress, double[] out) {
		out[0] = 0;
		out[1] = 1;
		if (points.length < 6) {
			return;
		}
		final double walked = Math.max(0, Math.min(1, progress)) * length;
		double legStart = 0;
		for (int i = 3; i < points.length; i += 3) {
			final double dx = points[i] - points[i - 3];
			final double dz = points[i + 2] - points[i - 1];
			final double leg = Math.hypot(dx, dz);
			final double legEnd = legStart + leg;
			if (walked <= legEnd || i == points.length - 3) {
				if (leg <= 1.0E-6) {
					legStart = legEnd;
					continue;
				}
				final double ux = dx / leg;
				final double uz = dz / leg;
				// Near the corner at either end of this leg, lean towards the leg on the other side of it
				final double[] next = i + 3 < points.length ? direction(points, i + 3) : null;
				final double[] previous = i > 3 ? direction(points, i - 3) : null;
				final double half = TURN_BLOCKS / 2;
				if (next != null && legEnd - walked < half) {
					blend(ux, uz, next[0], next[1], 0.5 - (legEnd - walked) / TURN_BLOCKS, out);
				} else if (previous != null && walked - legStart < half) {
					blend(previous[0], previous[1], ux, uz, 0.5 + (walked - legStart) / TURN_BLOCKS, out);
				} else {
					out[0] = ux;
					out[1] = uz;
				}
				return;
			}
			legStart = legEnd;
		}
	}

	/** Whether rider {@code index} of a car gets off at the next stop. */
	public static boolean leaving(long seed, int index) {
		return Long.remainderUnsigned(mix(seed * 0x9E3779B97F4A7C15L + index), LEAVING_ONE_IN) == 0;
	}

	/** How much later than the others rider {@code index} stands up, so they go to the doors a few at a time. */
	public static long stagger(long seed, int index) {
		return Long.remainderUnsigned(mix(seed + 0x632BE59BD9B4E019L * (index + 1)), STAGGER_MILLIS);
	}

	/**
	 * Which seat each rider of a car takes: a fixed shuffle of the seat numbers, so a car fills in a scattered way. Rider
	 * {@code i} keeps the {@code i}-th seat of the shuffle while it is free, so a player sitting down, or riders coming and
	 * going, move only the riders they touch.
	 *
	 * @param usable which seats may be taken (not held by a player, not booked)
	 * @return for each rider, the seat number, or -1 to stand
	 */
	public static int[] seats(long seed, boolean[] usable, int riders) {
		final int count = usable.length;
		final int[] order = new int[count];
		final long[] keys = new long[count];
		for (int seat = 0; seat < count; seat++) {
			final long key = mix(seed ^ (seat + 1) * 0xD1B54A32D192ED03L);
			// Insertion sort: cars have tens of seats
			int at = seat;
			while (at > 0 && Long.compareUnsigned(keys[at - 1], key) > 0) {
				keys[at] = keys[at - 1];
				order[at] = order[at - 1];
				at--;
			}
			keys[at] = key;
			order[at] = seat;
		}
		final int[] seats = new int[riders];
		int spare = riders;
		for (int rider = 0; rider < riders; rider++) {
			seats[rider] = rider < count && usable[order[rider]] ? order[rider] : -1;
		}
		// Riders whose own seat is taken, or who have none, get the free seats past the riders' own
		for (int rider = 0; rider < riders; rider++) {
			if (seats[rider] < 0) {
				while (spare < count && !usable[order[spare]]) {
					spare++;
				}
				if (spare < count) {
					seats[rider] = order[spare++];
				}
			}
		}
		return seats;
	}

	/**
	 * Where a rider getting off is, given how long until the train stops at its next stop (or, after a stop, how long since it
	 * left: the same steps played backwards, back to a seat). Writes into {@code out}: how seated they are (0 to 1), how far from
	 * their seat or spot to the door (0 to 1), the walk's stride (-1 when not walking), and the leg swing to use (0 to 1).
	 *
	 * @param untilMillis time to the stop, or since leaving it; {@link Long#MAX_VALUE} when neither is near
	 * @param seated     whether they have a seat to get up from
	 * @param blocks     the walk from the seat or spot to the door
	 */
	public static void leave(long untilMillis, long staggerMillis, boolean seated, double blocks, double strides, double[] out) {
		final double into = untilMillis == Long.MAX_VALUE ? -1 : STAND_LEAD_MILLIS - staggerMillis - (double) untilMillis;
		final double sitMillis = seated ? SIT_MILLIS : 0;
		final double walkMillis = Math.max(400, blocks / PassengerWalk.SPEED * 1000);
		out[0] = seated ? 1 : 0;
		out[1] = 0;
		out[2] = -1;
		out[3] = 0;
		if (into <= 0) {
			return;
		}
		if (into < sitMillis) {
			out[0] = 1 - smooth(into / sitMillis);
			return;
		}
		out[0] = 0;
		final double walked = into - sitMillis;
		if (walked >= walkMillis) {
			out[1] = 1;
			return;
		}
		final double progress = walked / walkMillis;
		out[1] = progress;
		out[2] = walked / 1000 * strides;
		out[3] = swing(progress, blocks);
	}

	/** The angle between {@code from} and {@code to} degrees, {@code t} of the way, turning the short way round. */
	public static float lerpYaw(float from, float to, double t) {
		final float difference = ((to - from) % 360 + 540) % 360 - 180;
		return (float) (from + difference * Math.max(0, Math.min(1, t)));
	}

	private static double[] direction(double[] points, int i) {
		final double dx = points[i] - points[i - 3];
		final double dz = points[i + 2] - points[i - 1];
		final double leg = Math.hypot(dx, dz);
		return leg <= 1.0E-6 ? null : new double[]{dx / leg, dz / leg};
	}

	private static void blend(double ax, double az, double bx, double bz, double t, double[] out) {
		final double w = smooth(t);
		final double x = ax * (1 - w) + bx * w;
		final double z = az * (1 - w) + bz * w;
		final double length = Math.hypot(x, z);
		if (length <= 1.0E-6) {
			// A U-turn: face across rather than nowhere
			out[0] = w < 0.5 ? ax : bx;
			out[1] = w < 0.5 ? az : bz;
		} else {
			out[0] = x / length;
			out[1] = z / length;
		}
	}

	private static long mix(long value) {
		long z = value + 0x9E3779B97F4A7C15L;
		z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return z ^ z >>> 31;
	}
}
