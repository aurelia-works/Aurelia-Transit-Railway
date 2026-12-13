package org.mtr.aurelia.render;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The render thread queues dynamic textures while the worker thread takes them. MTR's unlocked {@code add} and
 * {@code remove(0)} on the same list lost tasks, ran some twice and threw, which left signs and PIDS blank until a refresh.
 */
public final class WorkerQueuesTest {

	private static final int TASKS = 100_000;

	@Test
	@Timeout(30)
	public void everyTaskRunsExactlyOnceWhileBothThreadsUseTheQueue() throws Exception {
		final ObjectArrayList<Integer> queue = new ObjectArrayList<>();
		final int[] runs = new int[TASKS];
		final AtomicBoolean producerDone = new AtomicBoolean();
		final AtomicReference<Throwable> failure = new AtomicReference<>();

		final Thread producer = new Thread(() -> {
			for (int i = 0; i < TASKS; i++) {
				WorkerQueues.offer(queue, i, Integer.MAX_VALUE);
			}
			producerDone.set(true);
		});
		final Thread consumer = new Thread(() -> {
			try {
				while (true) {
					final Integer task = WorkerQueues.poll(queue);
					if (task != null) {
						runs[task]++;
					} else if (producerDone.get() && WorkerQueues.isEmpty(queue)) {
						return;
					} else {
						Thread.onSpinWait();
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
