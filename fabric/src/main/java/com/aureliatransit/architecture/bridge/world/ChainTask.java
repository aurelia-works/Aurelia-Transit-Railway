package com.aureliatransit.architecture.bridge.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/** Runs tasks one after another as one task: a restyle takes the old bridge down, then builds the new one. */
final class ChainTask implements BridgeTask {

	private final Deque<BridgeTask> tasks;
	private final String rail;
	private final LongSet cells = new LongOpenHashSet();
	private final String dimension;

	ChainTask(List<BridgeTask> tasks) {
		this.tasks = new ArrayDeque<>(tasks);
		rail = tasks.stream().map(BridgeTask::rail).filter(Objects::nonNull).findFirst().orElse(null);
		// kept for the whole chain: what an earlier part wrote stays taken while a later one runs
		tasks.forEach(task -> cells.addAll(task.cells()));
		dimension = tasks.stream().map(BridgeTask::dimension).filter(Objects::nonNull).findFirst().orElse(null);
	}

	@Override
	public String rail() {
		return rail;
	}

	@Override
	public LongSet cells() {
		return cells;
	}

	@Override
	public String dimension() {
		return dimension;
	}

	@Override
	public boolean step(long deadline) {
		while (!tasks.isEmpty()) {
			final BridgeTask task = tasks.peekFirst();
			if (!task.step(deadline)) {
				return false;
			}
			task.finish();
			tasks.removeFirst();
			if (System.nanoTime() >= deadline) {
				return tasks.isEmpty();
			}
		}
		return true;
	}

	@Override
	public void finish() {
		while (!tasks.isEmpty()) {
			tasks.removeFirst().finish();
		}
	}
}
