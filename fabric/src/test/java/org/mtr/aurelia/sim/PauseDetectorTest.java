package org.mtr.aurelia.sim;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Guards the stall on resume: a paused single player world used to make the engine simulate the whole pause in one tick.
 */
public class PauseDetectorTest {

	@Test
	public void pausesAreSkippedOnce() {
		final PauseDetector pauseDetector = new PauseDetector();
		long now = 1_000_000;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "first tick after loading a world");
		now += 50;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "normal tick");
		now += 2 * 60 * 1000;
		Assertions.assertEquals(2 * 60 * 1000 - 50, pauseDetector.onTick(now), "2 minute pause");
		now += 50;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "the tick after the pause");
		now += 61 * 60 * 1000;
		Assertions.assertEquals(61 * 60 * 1000 - 50, pauseDetector.onTick(now), "pause over an hour");
	}

	@Test
	public void slowTicksAndClockChangesSkipNothing() {
		final PauseDetector pauseDetector = new PauseDetector();
		long now = 1_000_000;
		pauseDetector.onTick(now);
		now += 1500;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "a 1.5 s lag spike is still caught up");
		now -= 60 * 60 * 1000;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "clock set back an hour");
		now += 50;
		Assertions.assertEquals(0, pauseDetector.onTick(now), "normal tick after the clock change");
	}
}
