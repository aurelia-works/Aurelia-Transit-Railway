package org.mtr.mod.passenger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where passengers can get to from each station, changing trains up to a few times, and which train they take first.
 * Built from the routes: each platform reaches the stations after it on its route. A trip with fewer changes always
 * wins. With no changes allowed, every passenger rides one train, as before.
 */
public final class PassengerRoutes {

	/** The first train of a trip: wait at this platform and get off at this station. */
	public record Leg(long platformId, long stationId) {
	}

	/** The most changes a trip may have when changing is on. */
	public static final int MAX_CHANGES = 2;
	private record Step(long station, Leg first, int changes) {
	}

	private final Map<Long, Map<Long, Leg>> legsByStation;
	/** Per platform: each station a passenger starting there can go to, and where they get off this first train. */
	private final Map<Long, Map<Long, Long>> legsByPlatform;
	private final Map<Long, long[]> destinationsByPlatform = new HashMap<>();

	private PassengerRoutes(Map<Long, Map<Long, Leg>> legsByStation, Map<Long, Map<Long, Long>> legsByPlatform) {
		this.legsByStation = legsByStation;
		this.legsByPlatform = legsByPlatform;
		legsByPlatform.forEach((platformId, legs) -> destinationsByPlatform.put(platformId, legs.keySet().stream().mapToLong(Long::longValue).toArray()));
	}

	/**
	 * @param stationOfPlatform platform id to its station id
	 * @param directByPlatform  platform id to the stations after it on its route
	 * @param maxChanges        0 for one train only
	 */
	public static PassengerRoutes build(Map<Long, Long> stationOfPlatform, Map<Long, long[]> directByPlatform, int maxChanges) {
		final Map<Long, List<Long>> platformsAt = new HashMap<>();
		directByPlatform.keySet().forEach(platformId -> {
			final Long stationId = stationOfPlatform.get(platformId);
			if (stationId != null) {
				platformsAt.computeIfAbsent(stationId, id -> new ArrayList<>()).add(platformId);
			}
		});

		// For a transfer, only the order of the distinct reachable stations matters, not which of the
		// interchangeable platforms reaches them. Flatten that order once instead of scanning every
		// overlapping platform's destinations again for every starting station.
		final Map<Long, long[]> outgoing = new HashMap<>();
		final Set<Long> allDestinations = new HashSet<>();
		if (maxChanges > 0) {
			platformsAt.forEach((stationId, platforms) -> {
				final Set<Long> unique = new LinkedHashSet<>();
				for (final long platformId : platforms) {
					for (final long station : directByPlatform.get(platformId)) {
						unique.add(station);
					}
				}
				allDestinations.addAll(unique);
				outgoing.put(stationId, unique.stream().mapToLong(Long::longValue).toArray());
			});
		}
		final long[] noDestinations = new long[0];
		final Map<Long, Map<Long, Leg>> legsByStation = new HashMap<>();
		// every platform keeps all the stations its own route reaches, as without changing
		final Map<Long, Map<Long, Long>> legsByPlatform = new HashMap<>();
		directByPlatform.forEach((platformId, stations) -> {
			final Map<Long, Long> legs = legsByPlatform.computeIfAbsent(platformId, id -> new HashMap<>());
			for (final long stationId : stations) {
				legs.put(stationId, stationId);
			}
		});
		platformsAt.forEach((start, startPlatforms) -> {
			final Map<Long, Leg> legs = new HashMap<>();
			// breadth first, so the trip with the fewest changes is found first
			final ArrayDeque<Step> queue = new ArrayDeque<>();
			for (final long platformId : startPlatforms) {
				for (final long stationId : directByPlatform.get(platformId)) {
					if (stationId != start && !legs.containsKey(stationId)) {
						final Leg leg = new Leg(platformId, stationId);
						legs.put(stationId, leg);
						if (maxChanges > 0) {
							queue.add(new Step(stationId, leg, 0));
						}
					}
				}
			}
			// Once every possible destination (apart from the start) has a leg, a further
			// breadth-first expansion cannot add anything or change the tie-breaking order.
			final int possible = allDestinations.size() - (allDestinations.contains(start) ? 1 : 0);
			while (!queue.isEmpty() && legs.size() < possible) {
				final Step entry = queue.poll();
				for (final long stationId : outgoing.getOrDefault(entry.station(), noDestinations)) {
					if (stationId != start && !legs.containsKey(stationId)) {
						legs.put(stationId, entry.first());
						if (entry.changes() + 1 < maxChanges) {
							queue.add(new Step(stationId, entry.first(), entry.changes() + 1));
						}
					}
				}
			}
			legsByStation.put(start, legs);
			// a station only reached by changing starts from the platform the search picked
			legs.forEach((destination, leg) -> legsByPlatform.computeIfAbsent(leg.platformId(), id -> new HashMap<>()).putIfAbsent(destination, leg.stationId()));
		});
		return new PassengerRoutes(legsByStation, legsByPlatform);
	}

	/** Every station a passenger starting at this platform can get to; their first train leaves from here. */
	public long[] destinations(long platformId) {
		return destinationsByPlatform.getOrDefault(platformId, new long[0]);
	}

	/** Where a passenger starting at this platform for this destination gets off their first train. */
	public long firstLeg(long platformId, long destinationStationId) {
		return legsByPlatform.getOrDefault(platformId, Map.of()).getOrDefault(destinationStationId, destinationStationId);
	}

	/** The next train from this station towards the destination, or null when there is no way there. */
	public Leg leg(long stationId, long destinationStationId) {
		final Map<Long, Leg> legs = legsByStation.get(stationId);
		return legs == null ? null : legs.get(destinationStationId);
	}

	public Map<Long, long[]> destinationsByPlatform() {
		return destinationsByPlatform;
	}
}
