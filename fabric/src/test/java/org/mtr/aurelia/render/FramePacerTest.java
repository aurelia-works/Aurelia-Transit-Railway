package org.mtr.aurelia.render;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.*;

class FramePacerTest {

	@Test
	void fortyReadySignsDoNotAllUploadOnTheFirstLookup() {
		final FramePacer pacer = new FramePacer(8, () -> 0);
		final Deque<Runnable> ready = new ArrayDeque<>();
		final int[] next = {0};
		for (int i = 0; i < 40; i++) {
			final int expected = i;
			ready.add(() -> assertEquals(expected, next[0]++));
		}
		for (int frame = 0; frame < 10; frame++) {
			pacer.frame(frame * 16_666_667L, 60, 0, true);
			pacer.upload(ready);
			assertEquals((frame + 1) * 4, next[0]);
			assertEquals(frame == 9 ? 4 : 0, pacer.workerLimit());
		}
		assertTrue(ready.isEmpty());
	}

	@Test
	void theSameUploadCostConsumesMoreOfAShorterFrame() {
		assertEquals(4, uploads(60, 0, 16_666_667));
		assertEquals(2, uploads(120, 0, 8_333_333));
		assertEquals(1, uploads(240, 0, 4_166_667));
		assertEquals(1, uploads(360, 0, 2_777_778));
		assertEquals(4, uploads(240, 60, 16_666_667));
		assertEquals(2, uploads(0, 0, 8_333_333));
		assertEquals(1, uploads(0, 0, 4_166_667));
	}

	@Test
	void missedFramesApplyBackpressureButAThrottleDoesNotStickAfterRecoveryOrPause() {
		final FramePacer pacer = new FramePacer(8, () -> 0);
		final Deque<Runnable> ready = new ArrayDeque<>();
		long now = 0;
		pacer.frame(now, 120, 0, true);
		for (int i = 0; i < 32; i++) {
			now += 16_666_667;
			pacer.frame(now, 120, 0, true);
			pacer.upload(ready);
		}
		assertEquals(1, pacer.workerLimit());
		for (int i = 0; i < 260; i++) {
			now += 8_333_333;
			pacer.frame(now, 120, 0, true);
			pacer.upload(ready);
			if (i == 50) {
				assertEquals(1, pacer.workerLimit(), "don't flap on a brief recovery");
			}
		}
		assertEquals(4, pacer.workerLimit());
		pacer.frame(now + 5_000_000_000L, 60, 0, false);
		pacer.upload(ready);
		assertEquals(8_000_000L, pacer.workerNanos());
		assertEquals(2, new FramePacer(4, () -> 0).workerLimit());
	}

	private static int uploads(int cap, int vsync, long period) {
		final long[] now = {0};
		final FramePacer pacer = new FramePacer(8, () -> now[0]);
		pacer.frame(0, cap, vsync, true);
		pacer.frame(period, cap, vsync, true);
		final Deque<Runnable> ready = new ArrayDeque<>();
		for (int i = 0; i < 8; i++) {
			ready.add(() -> now[0] += 650_000);
		}
		pacer.upload(ready);
		return 8 - ready.size();
	}
}
