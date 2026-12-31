package com.aureliatransit.architecture.bridge.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-player bridge work and the one server tick that drives it: running build/undo tasks and the last build's undo log.
 * Server thread only. A running task keeps going when its player leaves, as the station builder's jobs do. The undo log
 * is in memory, like the station builder's, so restarting the server loses undo. A rail, and each block, takes one task at a
 * time, whoever asks: two would save each other's half-built blocks as what was there before.
 */
final class BridgeSessions {

	/** Server time all bridge tasks together may use in a tick: a fifth of the 50 ms tick. */
	static final long NANOS_PER_TICK = 10_000_000L;
	static final String RAIL_BUSY = "message.aurelia_transit_architecture.bridge.rail_busy";

	private record Undo(RegistryKey<World> dimension, String rail, List<BridgeBuildJob.Entry> entries, long buildId) {
	}

	private record Finished(long id, UUID owner, RegistryKey<World> dimension, String rail, Long2ObjectMap<BlockState> needed) {
	}

	private static final Map<UUID, BridgeTask> JOBS = new LinkedHashMap<>();
	private static final Map<UUID, Undo> UNDO = new HashMap<>();
	private static final List<Finished> FINISHED = new ArrayList<>();
	private static long nextBuildId;

	private BridgeSessions() {
	}

	/** Starts a task and runs its first slice at once; false when the player already has one running or it is {@link #blocked}. */
	static boolean start(UUID owner, BridgeTask task) {
		if (JOBS.containsKey(owner) || blocked(task)) {
			return false;
		}
		JOBS.put(owner, task);
		final boolean done;
		try {
			done = task.step(System.nanoTime() + NANOS_PER_TICK);
		} catch (RuntimeException e) {
			// a task that fails here would never be ticked away, so drop it and free its player and rail
			JOBS.remove(owner);
			throw e;
		}
		if (done) {
			JOBS.remove(owner);
			task.finish();
		}
		return true;
	}

	/** Whether a running task is working on this rail; a task keeps its rail until it ends, even if its player leaves. */
	static boolean railBusy(String rail) {
		return rail != null && JOBS.values().stream().anyMatch(task -> rail.equals(task.rail()));
	}

	/** Whether a running task has this task's rail, or writes a block it would write: bridges on neighbouring rails meet. */
	static boolean blocked(BridgeTask task) {
		return railBusy(task.rail()) || JOBS.values().stream().anyMatch(other -> overlap(task, other));
	}

	private static boolean overlap(BridgeTask a, BridgeTask b) {
		if (!Objects.equals(a.dimension(), b.dimension())) {
			return false;
		}
		final boolean aIsSmaller = a.cells().size() <= b.cells().size();
		final LongSet more = aIsSmaller ? b.cells() : a.cells();
		for (final LongIterator fewer = (aIsSmaller ? a : b).cells().iterator(); fewer.hasNext(); ) {
			if (more.contains(fewer.nextLong())) {
				return true;
			}
		}
		return false;
	}

	static boolean hasJob(UUID owner) {
		return JOBS.containsKey(owner);
	}

	static void tick(MinecraftServer server) {
		if (JOBS.isEmpty()) {
			return;
		}
		final long deadline = System.nanoTime() + NANOS_PER_TICK;
		final Iterator<Map.Entry<UUID, BridgeTask>> jobs = JOBS.entrySet().iterator();
		while (jobs.hasNext()) {
			final BridgeTask task = jobs.next().getValue();
			if (task.step(deadline)) {
				jobs.remove();
				task.finish();
			} else if (System.nanoTime() >= deadline) {
				break;
			}
		}
	}

	/** The dimension of the player's last build, or null when there is nothing to undo. */
	static RegistryKey<World> undoDimension(UUID owner) {
		final Undo undo = UNDO.get(owner);
		return undo == null ? null : undo.dimension();
	}

	/** Whether undoing the player's last build has to wait for a running task; {@code world} is the one it was built in. */
	static boolean undoBlocked(ServerWorld world, UUID owner) {
		final Undo undo = UNDO.get(owner);
		return undo != null && blocked(new BridgeUndoJob(world, owner, undo.rail(), undo.entries()));
	}

	/** Starts undoing the player's last build; false when there is nothing to undo, it was in another dimension, a task is already running or it is {@link #blocked}. */
	static boolean undo(ServerWorld world, UUID owner) {
		final Undo undo = UNDO.get(owner);
		if (undo == null || undo.entries().isEmpty() || !undo.dimension().equals(world.getRegistryKey())) {
			return false;
		}
		if (JOBS.containsKey(owner)) {
			return false;
		}
		return start(owner, new BridgeUndoJob(world, owner, undo.rail(), undo.entries(), undo.buildId()));
	}

	/** Keeps a finished build's changes for undo; a build that changed nothing leaves the last log alone. */
	static void rememberUndo(UUID owner, RegistryKey<World> dimension, String rail, List<BridgeBuildJob.Entry> entries) {
		rememberUndo(owner, dimension, rail, entries, 0L);
	}

	static void rememberUndo(UUID owner, RegistryKey<World> dimension, String rail, List<BridgeBuildJob.Entry> entries, long buildId) {
		if (!entries.isEmpty()) {
			UNDO.put(owner, new Undo(dimension, rail, List.copyOf(entries), buildId));
		}
	}

	/** Remembers every block a finished bridge relies on, including identical blocks already in place, so another bridge's undo leaves them. */
	static long rememberFinished(UUID owner, RegistryKey<World> dimension, String rail, Long2ObjectMap<BlockState> needed) {
		if (needed.isEmpty()) {
			return 0L;
		}
		FINISHED.removeIf(finished -> finished.owner().equals(owner) && finished.dimension().equals(dimension) && Objects.equals(finished.rail(), rail));
		final long id = ++nextBuildId;
		FINISHED.add(new Finished(id, owner, dimension, rail, new Long2ObjectOpenHashMap<>(needed)));
		return id;
	}

	/** Whether another finished bridge in this dimension still needs {@code state} at {@code pos}. */
	static boolean neededByOther(RegistryKey<World> dimension, long buildId, String rail, long pos, BlockState state) {
		for (final Finished other : FINISHED) {
			if (!other.dimension().equals(dimension)) {
				continue;
			}
			if (buildId != 0L ? other.id() == buildId : Objects.equals(other.rail(), rail)) {
				continue;
			}
			if (state.equals(other.needed().get(pos))) {
				return true;
			}
		}
		return false;
	}

	static void forgetFinished(long buildId, RegistryKey<World> dimension, String rail) {
		if (buildId != 0L) {
			FINISHED.removeIf(finished -> finished.id() == buildId);
		} else {
			FINISHED.removeIf(finished -> finished.dimension().equals(dimension) && Objects.equals(finished.rail(), rail));
		}
	}

	/** A finished build's blocks are its own from now on: undoing someone's earlier build would take them out of it. */
	static void takeOver(UUID owner, RegistryKey<World> dimension, LongSet cells) {
		UNDO.replaceAll((other, undo) -> other.equals(owner) || !undo.dimension().equals(dimension) ? undo
				: new Undo(dimension, undo.rail(), undo.entries().stream().filter(entry -> !cells.contains(entry.pos().asLong())).toList(), undo.buildId()));
		UNDO.values().removeIf(undo -> undo.entries().isEmpty());
	}

	static void clearUndo(UUID owner) {
		UNDO.remove(owner);
	}

	static void clear() {
		JOBS.clear();
		UNDO.clear();
		FINISHED.clear();
	}
}
