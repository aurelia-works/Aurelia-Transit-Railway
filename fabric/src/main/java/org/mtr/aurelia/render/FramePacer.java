package org.mtr.aurelia.render;

import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Shares a frame between optional texture work and the rest of the game. Never sleeps the render thread,
 * changes Minecraft's cap, skips a draw or reduces texture resolution. Only the two worker limits cross threads.
 */
public final class FramePacer {

	public static final FramePacer INSTANCE = new FramePacer(Runtime.getRuntime().availableProcessors(), System::nanoTime);

	private static final long WINDOW_NANOS = 250_000_000L;
	private final int maxGeneration;
	private final LongSupplier clock;
	private boolean sampling;
	private int targetFps;
	private long previousFrame;
	private long period;
	private long window;
	private int frames;
	private int missed;
	private int cleanWindows;
	private int pressure;
	private int uploadLimit = 4;
	private long uploadNanos;
	private volatile int workerLimit;
	private volatile long workerNanos = 8_000_000;

	FramePacer(int processors, LongSupplier clock) {
		maxGeneration = processors <= 4 ? 2 : 4;
		workerLimit = maxGeneration;
		this.clock = clock;
	}

	/** A zero cap means unlimited. A positive refresh rate applies only when VSync is enabled. */
	public void frame(long now, int cap, int vsyncHz, boolean active) {
		final int target = vsyncHz > 0 && (cap <= 0 || vsyncHz < cap) ? vsyncHz : Math.max(0, cap);
		final long elapsed = now - previousFrame;
		previousFrame = now;
		if (!sampling || !active || targetFps != target || elapsed <= 0 || elapsed > 500_000_000L) {
			sampling = active;
			targetFps = target;
			period = target == 0 ? 0 : 1_000_000_000L / target;
			pressure = cleanWindows = frames = missed = 0;
			window = 0;
		} else {
			if (target == 0) {
				// Uncapped: follow actual hardware throughput. Learn a faster pace quickly, but not a single hitch.
				period = period == 0 ? elapsed : period + (elapsed - period) / (elapsed < period ? 8 : 64);
			}
			frames++;
			window += elapsed;
			if (elapsed > period + period / 8) {
				missed++;
			}
			if (window >= WINDOW_NANOS) {
				if (missed * 4 >= frames && missed >= 2) {
					pressure = Math.min(2, pressure + 1);
					cleanWindows = 0;
				} else if (missed * 10 <= frames) {
					if (++cleanWindows == 4) {
						pressure = Math.max(0, pressure - 1);
						cleanWindows = 0;
					}
				} else {
					cleanWindows = 0;
				}
				window = 0;
				missed = frames = 0;
			}
		}

		final long budget = period == 0 ? 16_666_667 : period;
		uploadLimit = 4 >> pressure;
		uploadNanos = Math.max(125_000, Math.min(2_000_000, budget / 8) >> pressure);
		workerNanos = Math.max(250_000, Math.min(8_000_000, budget / 2) >> pressure);
	}

	/**
	 * Render thread, once per frame. Always make progress; a single upload cannot be preempted, but an expensive
	 * upload must not drag every other waiting sign into the same frame. Pause generation if uploads fall behind.
	 */
	public void upload(Deque<Runnable> ready) {
		if (!ready.isEmpty()) {
			final long start = clock.getAsLong();
			for (int i = 0; i < uploadLimit && !ready.isEmpty() && (i == 0 || clock.getAsLong() - start < uploadNanos); i++) {
				ready.removeFirst().run();
			}
		}
		workerLimit = ready.size() >= 4 ? 0 : Math.min(maxGeneration, uploadLimit);
	}

	public int workerLimit() {
		return workerLimit;
	}

	public long workerNanos() {
		return workerNanos;
	}
}
