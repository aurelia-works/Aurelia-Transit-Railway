package com.aureliatransit.architecture.live.announce;

import java.util.List;

/**
 * One thing worth announcing, detected from snapshot changes for a logical station.
 *
 * @param trackId       stable id of the tracked train visit (survives small arrival-time changes)
 * @param expiresMillis after this instant the event is stale and must not be played
 * @param delayMinutes  only meaningful for DELAY
 * @param fastTrain     a SAFETY warning for a train that passes the platform without stopping; route, destination and
 *                      calling points are then empty and {@code trackId} is the train's own id
 */
public record AnnouncementEvent(
		AnnouncementCategory category,
		long stationKey,
		String stationName,
		long platformId,
		String platformName,
		long routeId,
		String routeName,
		String routeNumber,
		String destination,
		long trackId,
		long arrivalMillis,
		int delayMinutes,
		List<String> callingAt,
		long createdMillis,
		long expiresMillis,
		boolean fastTrain
) {

	public AnnouncementEvent {
		callingAt = List.copyOf(callingAt);
	}

	/** A stopping train's announcement (the shape before fast-train warnings). */
	public AnnouncementEvent(AnnouncementCategory category, long stationKey, String stationName, long platformId, String platformName, long routeId, String routeName,
							 String routeNumber, String destination, long trackId, long arrivalMillis, int delayMinutes, List<String> callingAt, long createdMillis,
							 long expiresMillis) {
		this(category, stationKey, stationName, platformId, platformName, routeId, routeName, routeNumber, destination, trackId, arrivalMillis, delayMinutes,
				callingAt, createdMillis, expiresMillis, false);
	}

	/**
	 * "Stand back, fast train approaching" for the train {@code vehicleId} passing {@code platformId} without stopping.
	 */
	public static AnnouncementEvent passing(long stationKey, String stationName, long platformId, String platformName, long vehicleId, long passMillis, long now) {
		return new AnnouncementEvent(AnnouncementCategory.SAFETY, stationKey, stationName, platformId, platformName, 0, "", "", "", vehicleId, passMillis, 0,
				List.of(), now, Math.max(passMillis, now) + 5_000, true);
	}

	/**
	 * Identity used for de-duplication: the same train visit and kind of announcement.
	 */
	public DedupKey dedupKey() {
		return new DedupKey(stationKey, platformId, routeId, trackId, category);
	}

	public record DedupKey(long stationKey, long platformId, long routeId, long trackId, AnnouncementCategory category) {
	}
}
