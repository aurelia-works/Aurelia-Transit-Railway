package org.mtr.aurelia.sim;

/**
 * Notices when a single player world was paused, so the engine can skip the pause instead of catching up on it.
 * <p>
 * The integrated server stops ticking while the game is paused. Without this, the first engine tick after a 10 minute
 * pause simulates all 600 missed seconds at once (a stall), and a pause of over an hour clears every siding and
 * redeploys its trains. Skipped time is not simulated: trains stay where they were, as in a frozen world.
 */
public final class PauseDetector {

	/**
	 * A gap between two ticks this long or longer counts as a pause. A slow tick (a lag spike) is well under this.
	 */
	public static final long PAUSE_MILLIS = 2000;
	/**
	 * One normal tick of the gap is still simulated, so the first tick after a pause moves trains as usual.
	 */
	public static final long TICK_MILLIS = 50;

	private long lastTickMillis;

	/**
	 * Call once at the start of every engine tick.
	 *
	 * @return how many milliseconds to skip without simulating, or 0
	 */
	public long onTick(long nowMillis) {
		final long gap = lastTickMillis == 0 ? 0 : nowMillis - lastTickMillis;
		lastTickMillis = nowMillis;
		// The first tick after loading a world keeps the engine's own catch-up, and a clock set back skips nothing
		return gap >= PAUSE_MILLIS ? gap - TICK_MILLIS : 0;
	}

	/**
	 * Call once at the start of every unpaused engine tick on the client, passing the last timestamp the client was
	 * observed paused. Skips elapsed pause time only when a pause actually occurred since the previous tick, so
	 * unpaused LAN stalls are never discarded.
	 */
	public long onTick(long nowMillis, long lastPausedMillis) {
		final long prev = lastTickMillis;
		final long gap = prev == 0 ? 0 : nowMillis - prev;
		lastTickMillis = nowMillis;
		if (prev == 0 || lastPausedMillis < prev) {
			return 0;
		}
		return gap > TICK_MILLIS ? gap - TICK_MILLIS : 0;
	}

	/**
	 * Call when a threaded simulator tick fires while the single-player game is paused. Advances the detector's clock
	 * and returns the elapsed milliseconds to skip immediately so the simulator's saved timestamp never falls behind
	 * during a pause (preventing catch-up after Save and Quit from the pause menu).
	 */
	public long onPausedTick(long nowMillis) {
		final long prev = lastTickMillis;
		lastTickMillis = nowMillis;
		if (prev == 0 || nowMillis <= prev) {
			return 0;
		}
		return nowMillis - prev;
	}
}
