package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The render thread queues dynamic textures while the worker thread takes them. MTR's unlocked {@code add} and
 * {@code remove(0)} on the same list lost tasks, ran some twice and threw, which left signs and PIDS blank until a refresh.
 */
public final class WorkerThreadTest {

	private static final int TASKS = 100_000;

	@Test
	@Timeout(30)
	public void everyTaskRunsExactlyOnceWhileBothThreadsUseTheQueue() throws Exception {
		final WorkerThread workerThread = new WorkerThread();
		final int[] runs = new int[TASKS];
		final AtomicInteger ran = new AtomicInteger();
		final AtomicBoolean producerDone = new AtomicBoolean();
		final AtomicReference<Throwable> failure = new AtomicReference<>();

		final Thread producer = new Thread(() -> {
			for (int i = 0; i < TASKS; i++) {
				final int task = i;
				workerThread.scheduleDynamicTextures(() -> {
					runs[task]++;
					ran.incrementAndGet();
				});
			}
			producerDone.set(true);
		});
		final Thread consumer = new Thread(() -> {
			try {
				// Drains until the producer has finished and one more pass finds nothing left.
				while (true) {
					final boolean done = producerDone.get();
					final int before = ran.get();
					workerThread.runDynamicTextures();
					if (done && ran.get() == before) {
						return;
					}
				}
			} catch (Throwable e) {
				failure.set(e);
			}
		});

		consumer.start();
		producer.start();
		producer.join();
		consumer.join();

		assertNull(failure.get());
		int lost = 0;
		int duplicated = 0;
		for (final int count : runs) {
			if (count == 0) {
				lost++;
			} else if (count > 1) {
				duplicated++;
			}
		}
		assertEquals(0, lost, "tasks lost");
		assertEquals(0, duplicated, "tasks run more than once");
	}
}
