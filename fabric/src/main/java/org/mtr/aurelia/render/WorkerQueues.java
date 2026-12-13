package org.mtr.aurelia.render;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import javax.annotation.Nullable;

/**
 * Locked access to the worker thread's task queues. The render thread adds tasks and the worker thread takes them, but the
 * queues are plain {@link ObjectArrayList}s (MTR 4.0.5's field types, which add-ons may read), so every access goes through
 * here and holds the list's own lock. Without it a task could be lost or run twice, and {@code remove(0)} could throw or
 * return {@code null}, leaving a sign or PIDS blank until the next refresh.
 */
public final class WorkerQueues {

	private WorkerQueues() {
	}

	/** Adds the task unless the queue already holds {@code maxSize} tasks. Returns whether it was added. */
	public static <T> boolean offer(ObjectArrayList<T> queue, T task, int maxSize) {
		synchronized (queue) {
			if (queue.size() < maxSize) {
				queue.add(task);
				return true;
			} else {
				return false;
			}
		}
	}

	/** Takes the oldest task, or {@code null} when the queue is empty. */
	@Nullable
	public static <T> T poll(ObjectArrayList<T> queue) {
		synchronized (queue) {
			return queue.isEmpty() ? null : queue.remove(0);
		}
	}

	public static boolean isEmpty(ObjectArrayList<?> queue) {
		synchronized (queue) {
			return queue.isEmpty();
		}
	}
}
