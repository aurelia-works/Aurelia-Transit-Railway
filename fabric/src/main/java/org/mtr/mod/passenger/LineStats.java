package org.mtr.mod.passenger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The last hour of each line, in one-minute buckets: how many people got on, how full its trains ran and how late. The
 * passenger update feeds it once a second; nothing is saved, so a restart starts a fresh hour. Pure Java, simulation
 * thread only.
 */
public final class LineStats {

	/**
	 * One line's last hour.
	 *
	 * @param riders              people who got on in the last hour
	 * @param fullPercent         how full its trains ran on average, 0 to 100
	 * @param averageDelaySeconds how late its trains ran on average; early counts as on time
	 */
	public record Line(long routeId, String name, int riders, int fullPercent, long averageDelaySeconds) {
	}

	private static final int MINUTES = 60;
	private static final long MINUTE_MILLIS = 60_000;

	/** One line's buckets. A bucket is cleared when its minute comes round again an hour later. */
	private static final class Hour {
		final int[] riders = new int[MINUTES];
		final double[] fullSum = new double[MINUTES];
		final long[] delaySum = new long[MINUTES];
		final int[] samples = new int[MINUTES];
		long minute = -1;

		/** Moves to {@code now}'s minute, clearing every bucket skipped on the way. */
		int bucket(long now) {
			final long current = now / MINUTE_MILLIS;
			for (long skipped = Math.max(minute + 1, current - MINUTES + 1); skipped <= current; skipped++) {
				final int index = (int) (skipped % MINUTES);
				riders[index] = 0;
				fullSum[index] = 0;
				delaySum[index] = 0;
				samples[index] = 0;
			}
			minute = Math.max(minute, current);
			return (int) (current % MINUTES);
		}
	}

	private final Map<Long, Hour> lines = new HashMap<>();

	/** People got on a train of this line. */
	public void boarded(long routeId, int count, long now) {
		if (count > 0) {
			final Hour hour = lines.computeIfAbsent(routeId, id -> new Hour());
			hour.riders[hour.bucket(now)] += count;
		}
	}

	/** One train of this line, once a second: how many are on board, how many fit, and how late it is in milliseconds. */
	public void sample(long routeId, int onBoard, int capacity, long delayMillis, long now) {
		final Hour hour = lines.computeIfAbsent(routeId, id -> new Hour());
		final int index = hour.bucket(now);
		hour.fullSum[index] += capacity <= 0 ? 0 : Math.min(1, onBoard / (double) capacity);
		hour.delaySum[index] += Math.max(0, delayMillis);
		hour.samples[index]++;
	}

	/** Forgets lines that no longer exist. */
	public void retain(Set<Long> routeIds) {
		lines.keySet().retainAll(routeIds);
	}

	/** Every line with something to show, busiest first. {@code names} gives each line its name. */
	public List<Line> lastHour(long now, Map<Long, String> names) {
		final List<Line> result = new ArrayList<>();
		lines.forEach((routeId, hour) -> {
			hour.bucket(now);
			int riders = 0;
			double fullSum = 0;
			long delaySum = 0;
			int samples = 0;
			for (int i = 0; i < MINUTES; i++) {
				riders += hour.riders[i];
				fullSum += hour.fullSum[i];
				delaySum += hour.delaySum[i];
				samples += hour.samples[i];
			}
			if (riders > 0 || samples > 0) {
				final int full = samples == 0 ? 0 : (int) Math.round(100 * fullSum / samples);
				final long delay = samples == 0 ? 0 : Math.round(delaySum / 1000D / samples);
				result.add(new Line(routeId, names.getOrDefault(routeId, ""), riders, full, delay));
			}
		});
		result.sort(Comparator.comparingInt(Line::riders).reversed().thenComparing(Line::name));
		return result;
	}
}
