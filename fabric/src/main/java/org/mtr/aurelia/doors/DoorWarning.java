package org.mtr.aurelia.doors;

/**
 * When a train standing at a stop warns that its doors are closing, worked out from MTR's own dwell rule so the warning
 * ends exactly when the doors start to close and never holds the train. MTR opens the doors {@link #DOOR_DELAY} after
 * stopping, takes {@link #DOOR_MOVE_TIME} to open them, and starts closing them at {@link #closeAt}. In the time the
 * doors stand fully open before that, the warning takes the last {@link #WARNING_LEAD}: the "doors closing"
 * announcement, then {@link #BEEP_LEAD} of beeps and flashing door lights. A short stop gets beeps only, a very short one
 * nothing. Plain Java, so it can be checked without a game.
 */
public final class DoorWarning {

	/** MTR's {@code Vehicle.DOOR_MOVE_TIME}: how long the doors take to open or close. */
	public static final long DOOR_MOVE_TIME = 3200;
	/** MTR's {@code Vehicle.DOOR_DELAY}: how long after stopping the doors start to open. */
	public static final long DOOR_DELAY = 1000;
	/** How long before the doors close the warning starts, when the stop is long enough. */
	public static final long WARNING_LEAD = 7000;
	/** How long before the doors close the beeps and lights start. */
	public static final long BEEP_LEAD = 3000;
	/** The announcement needs this long before the beeps; a shorter stop skips it. */
	public static final long ANNOUNCE_MIN = 2000;
	/** A stop whose doors are fully open for less than this gets no warning. */
	public static final long MIN_WINDOW = 1000;

	public enum Phase {
		/** Doors open, or no warning for this stop. */
		NONE,
		/** "Doors closing": the announcement. */
		ANNOUNCE,
		/** Beeps sound and the door lights flash. */
		BEEPS,
		/** The doors are closing: the lights keep flashing until they are shut. */
		CLOSING
	}

	private DoorWarning() {
	}

	/** MTR's door close time for a stop of {@code dwellMillis}: when, after stopping, the doors start to close. */
	public static long closeAt(long dwellMillis) {
		return Math.max(dwellMillis / 2, dwellMillis - DOOR_MOVE_TIME - DOOR_DELAY);
	}

	/** How long the warning runs at a stop of {@code dwellMillis}: 0 for none. */
	public static long window(long dwellMillis) {
		final long open = closeAt(dwellMillis) - DOOR_DELAY - DOOR_MOVE_TIME;
		return open < MIN_WINDOW ? 0 : Math.min(WARNING_LEAD, open);
	}

	/**
	 * @param dwellMillis   the stop's dwell time ({@code PathData.getDwellTime()})
	 * @param elapsedMillis how long the train has stood there
	 */
	public static Phase phase(long dwellMillis, long elapsedMillis) {
		if (dwellMillis <= 0) {
			return Phase.NONE;
		}
		final long close = closeAt(dwellMillis);
		if (elapsedMillis >= close) {
			return Phase.CLOSING;
		}
		final long window = window(dwellMillis);
		if (window == 0) {
			return Phase.NONE;
		}
		final long beep = Math.min(BEEP_LEAD, window);
		if (elapsedMillis >= close - beep) {
			return Phase.BEEPS;
		}
		if (window - beep >= ANNOUNCE_MIN && elapsedMillis >= close - window) {
			return Phase.ANNOUNCE;
		}
		return Phase.NONE;
	}

	/**
	 * The client's guess of how long a train has stood at its stop. The server sends the dwell time now and then; in
	 * between it runs on with the clock, never backwards within a stop.
	 */
	public static final class Clock {

		private long stop = Long.MIN_VALUE;
		private long server;
		private long seenAt;
		private long last;

		/**
		 * @param stop          anything that changes when the train reaches another stop
		 * @param serverElapsed the dwell time the client last heard from the server
		 * @return how long the train has stood there now
		 */
		public long elapsed(long stop, long serverElapsed, long now) {
			if (stop != this.stop || serverElapsed < server) {
				this.stop = stop;
				server = serverElapsed;
				seenAt = now;
				last = serverElapsed;
			} else if (serverElapsed != server) {
				server = serverElapsed;
				seenAt = now;
			}
			last = Math.max(last, server + Math.max(0, now - seenAt));
			return last;
		}
	}
}
