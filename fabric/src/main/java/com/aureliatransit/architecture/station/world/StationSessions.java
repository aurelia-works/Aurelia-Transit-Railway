package com.aureliatransit.architecture.station.world;

import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.ParseResult;
import com.aureliatransit.architecture.station.StationAudit;
import com.aureliatransit.architecture.station.StationPlan;
import com.aureliatransit.architecture.station.StationSpec;
import com.aureliatransit.architecture.station.SurveyReport;
import com.aureliatransit.architecture.station.Violation;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Per-player state of the station generator and the one tick that drives it: pending plans, previews, site tasks, running
 * jobs and the last build's undo log (the builds before it are on disk). Server thread only. A pending plan and running jobs
 * stay when a player leaves so rejoining a running server shows the preview again; a site task and particle ticks stop.
 */
public final class StationSessions {

	/**
	 * Server time all jobs together may use in a tick: a fifth of the 50 ms tick. A placement costs about 10 µs, so this is
	 * roughly a thousand blocks a tick; pacing by count alone (64 a tick) kept a 6000-block station waiting 5 s on an idle
	 * server.
	 */
	public static final long NANOS_PER_TICK = 10_000_000L;
	/** Ops all jobs together may run in a tick, however fast they go. */
	public static final int OPS_PER_TICK = 4096;

	/**
	 * A plan waiting for confirmation. The frame is fixed at planning time; confirm never takes it from the player's position.
	 *
	 * @param railSkipped rail nodes will be left out because MTR is not loaded
	 */
	public record Pending(ParseResult parse, StationSpec spec, StationPlan plan, LocalFrame frame, RegistryKey<World> dimension,
			List<Violation> violations, StationAudit.Result audit, SurveyReport report, boolean railSkipped) {
	}

	/**
	 * Work for a player that reads a site over as many ticks as it needs (a survey, a rebuild's look at its own cells), so the
	 * chunks it loads can unload between ticks. It does whatever comes next itself once it is done.
	 */
	public interface Task {

		/** Works until done or {@code deadline} ({@link System#nanoTime}) has passed; true when done. */
		boolean step(long deadline);

		/** Called off before it is done: let go of what it holds. */
		void cancel();
	}

	/** The station a player's last confirmed build was planned as, for {@code /ata_station verify}; kept after the pending plan goes. */
	public record Built(StationPlan plan, StationSpec spec, LocalFrame frame, RegistryKey<World> dimension, boolean railSkipped) {
	}

	/** Maximum number of offline players whose pending plans stay in memory; oldest left goes first. */
	public static final int MAX_OFFLINE_PENDING = 16;

	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	/** Offline players who still have a pending plan, in the order they left (oldest first). */
	private static final Set<UUID> OFFLINE_PENDING = new LinkedHashSet<>();
	/** Players with a pending plan whose newer plan, survey or undo was stopped by leaving; they are told when they return. */
	private static final Set<UUID> INTERRUPTED = new HashSet<>();
	private static final Map<UUID, StationPreview> PREVIEWS = new HashMap<>();
	/** Players who chose the old particle outline instead of the hologram on the dev panel. */
	private static final Map<UUID, Boolean> PARTICLE_PREVIEW = new HashMap<>();
	private static final Map<UUID, Built> BUILT = new HashMap<>();
	private static final Map<UUID, StationBuildJob> JOBS = new LinkedHashMap<>();
	private static final Map<UUID, Task> TASKS = new LinkedHashMap<>();
	/** Each player's last build. The builds before it are on disk ({@link UndoStore}) and are read when their turn comes. */
	private static final Map<UUID, UndoLog> UNDO = new HashMap<>();
	/** Earlier builds, oldest first, whose journal could not be written, so memory is all there is. */
	private static final Map<UUID, Deque<UndoLog>> UNSAVED = new HashMap<>();
	/** Unsaved builds kept per player; a world folder that cannot be written is a broken server, not a history to grow. */
	private static final int MAX_UNSAVED = 3;
	/** Server tick of each player's last wrench cancel, so a held left-click does not repeat it. */
	private static final Map<UUID, Integer> LAST_CANCEL = new HashMap<>();
	/** Cells all running jobs together may change this tick; {@link StationBuildSettings} sets it each tick when a server ticks. */
	private static int blocksPerTick = Integer.MAX_VALUE;

	private StationSessions() {
	}

	// ---- pending plans and previews --------------------------------------------------------------------------------

	public static void setPending(UUID player, Pending pending) {
		PENDING.put(player, pending);
		OFFLINE_PENDING.remove(player);
	}

	/**
	 * A returning player's pending plan no longer counts against the offline bound. True, once, when leaving stopped
	 * something that was still being worked out.
	 */
	public static boolean playerReturned(UUID player) {
		OFFLINE_PENDING.remove(player);
		return INTERRUPTED.remove(player);
	}

	public static Pending pending(UUID player) {
		return PENDING.get(player);
	}

	public static void setBuilt(UUID player, Pending pending) {
		BUILT.put(player, new Built(pending.plan(), pending.spec(), pending.frame(), pending.dimension(), pending.railSkipped()));
	}

	/** Forgets the player's last station, as a build that is not a station (earthworks) now holds the undo log. */
	public static void forgetBuilt(UUID player) {
		BUILT.remove(player);
	}

	/** The plan of the player's last confirmed build; null when there is none. */
	public static Built built(UUID player) {
		return BUILT.get(player);
	}

	/** Drops the pending plan and its preview; true when there was a plan. */
	public static boolean discard(UUID player) {
		PREVIEWS.remove(player);
		OFFLINE_PENDING.remove(player);
		INTERRUPTED.remove(player);
		StationActions.forgetPlannedWords(player);
		return PENDING.remove(player) != null;
	}

	public static void startPreview(StationPreview preview) {
		PREVIEWS.put(preview.player(), preview);
	}

	public static StationPreview preview(UUID player) {
		return PREVIEWS.get(player);
	}

	/** Stops a running particle outline without touching the pending plan. */
	public static void stopPreview(UUID player) {
		PREVIEWS.remove(player);
	}

	/** True when the player chose the old particle outline instead of the hologram. */
	public static boolean particlePreview(UUID player) {
		return Boolean.TRUE.equals(PARTICLE_PREVIEW.get(player));
	}

	public static void setParticlePreview(UUID player, boolean on) {
		if (on) {
			PARTICLE_PREVIEW.put(player, Boolean.TRUE);
		} else {
			PARTICLE_PREVIEW.remove(player);
		}
	}

	/**
	 * A player left: their site task, particle ticks and particle preference go, while a finished pending plan stays for
	 * rejoin (up to {@link #MAX_OFFLINE_PENDING} offline players, oldest evicted first). A site task may be the survey of
	 * that very plan's build, so stopping one never drops the plan; the player is told on rejoin instead.
	 */
	public static void forgetPlayer(UUID player) {
		final boolean interrupted = cancelTask(player) | StationActions.cancelPlanning(player);
		stopPreview(player);
		BUILT.remove(player);
		LAST_CANCEL.remove(player);
		PARTICLE_PREVIEW.remove(player);
		if (PENDING.containsKey(player)) {
			if (interrupted) {
				INTERRUPTED.add(player);
			}
			OFFLINE_PENDING.remove(player);
			OFFLINE_PENDING.add(player);
			while (OFFLINE_PENDING.size() > MAX_OFFLINE_PENDING) {
				discard(OFFLINE_PENDING.iterator().next());
			}
		}
	}

	/** True (and starts the cooldown) when the player's last wrench cancel is at least {@code cooldown} ticks old. */
	static boolean cancelCooldown(UUID player, int now, int cooldown) {
		final Integer last = LAST_CANCEL.get(player);
		if (last != null && now - last < cooldown && now >= last) {
			return false;
		}
		LAST_CANCEL.put(player, now);
		return true;
	}

	// ---- site tasks ------------------------------------------------------------------------------------------------

	/**
	 * Runs a player's task for up to a tick's time budget now, so a small site is done at once, and leaves the rest to the
	 * following ticks. Calls off a task the player already has.
	 */
	public static void startTask(UUID player, Task task) {
		final Task old = TASKS.remove(player);
		if (old != null && old != task) {
			old.cancel();
		}
		TASKS.put(player, task);
		if (task.step(System.nanoTime() + NANOS_PER_TICK) && TASKS.get(player) == task) {
			TASKS.remove(player);
		}
	}

	/** The player's unfinished task, or null. */
	public static Task task(UUID player) {
		return TASKS.get(player);
	}

	/** Calls off the player's unfinished task; true when there was one. */
	public static boolean cancelTask(UUID player) {
		final Task task = TASKS.remove(player);
		if (task == null) {
			return false;
		}
		task.cancel();
		return true;
	}

	// ---- jobs ------------------------------------------------------------------------------------------------------

	/** Registers a job to be ticked; false when the owner already has one running. */
	public static boolean start(StationBuildJob job) {
		if (JOBS.containsKey(job.owner())) {
			return false;
		}
		JOBS.put(job.owner(), job);
		return true;
	}

	public static StationBuildJob job(UUID player) {
		return JOBS.get(player);
	}

	/** Cancels the player's running job, if any; true when one was cancelled. */
	public static boolean cancelJob(UUID player) {
		final StationBuildJob job = JOBS.get(player);
		if (job == null) {
			return false;
		}
		job.cancel();
		reap(job);
		return true;
	}

	/** The last build's undo log (null when there is nothing to undo). */
	public static UndoLog undoLog(UUID player) {
		return UNDO.get(player);
	}

	/**
	 * The player's last build's undo log, from memory or from its file when the server has restarted since. Null when neither
	 * has one.
	 */
	public static UndoLog undoLog(MinecraftServer server, UUID player) {
		final UndoLog log = UNDO.get(player);
		if (log != null && !log.isEmpty() || JOBS.containsKey(player)) {
			return log;
		}
		return last(player, UndoStore.latest(UndoStore.root(server), player));
	}

	/** Makes the newer of {@code saved} (the newest build on disk, or null) and the player's unsaved builds their last build again. */
	private static UndoLog last(UUID player, UndoLog saved) {
		final Deque<UndoLog> unsaved = UNSAVED.get(player);
		final UndoLog kept = unsaved == null ? null : unsaved.peekLast();
		final UndoLog last = kept != null && (saved == null || kept.createdAt() > saved.createdAt()) ? unsaved.pollLast() : saved;
		if (last != null) {
			UNDO.put(player, last);
		}
		return last;
	}

	/** How many builds the player can undo, one after another. */
	public static int undoable(MinecraftServer server, UUID player) {
		final UndoLog last = UNDO.get(player);
		final Deque<UndoLog> unsaved = UNSAVED.get(player);
		return UndoStore.count(UndoStore.root(server), player) + (unsaved == null ? 0 : unsaved.size())
				+ (last != null && !last.isEmpty() && (last.file() == null || !last.file().exists()) ? 1 : 0);
	}

	/** The player's last build changes; the one it was stays in the history. */
	private static void newLast(UUID player, UndoLog log) {
		final UndoLog earlier = UNDO.put(player, log);
		if (earlier == null || earlier == log || earlier.isEmpty() || earlier.buildId().equals(log.replaces())) {
			return;
		}
		earlier.saveUndone();
		if (!earlier.onDisk()) {
			final Deque<UndoLog> unsaved = UNSAVED.computeIfAbsent(player, key -> new ArrayDeque<>());
			unsaved.addLast(earlier);
			if (unsaved.size() > MAX_UNSAVED) {
				unsaved.removeFirst();
			}
		}
	}

	/**
	 * Undoes the player's last build. Its journal, and newer journals of other players, are read a piece at a time as a site
	 * task, so the undo job may start some ticks later.
	 *
	 * @param start gets the build and the cells of it that newer builds of other players cover; not called when nothing is left to undo
	 */
	public static void startUndo(MinecraftServer server, UUID player, BiConsumer<UndoLog, LongSet> start, Runnable nothing) {
		final UndoLog log = UNDO.get(player);
		if (log != null && !log.isEmpty()) {
			startTask(player, new UndoOverlap(server, log, start));
			return;
		}
		final UndoStore.Latest latest = new UndoStore.Latest(UndoStore.root(server), player);
		startTask(player, new Task() {
			@Override
			public boolean step(long deadline) {
				if (!latest.step(deadline)) {
					return false;
				}
				final UndoLog last = last(player, latest.result());
				if (last == null) {
					nothing.run();
				} else {
					startTask(player, new UndoOverlap(server, last, start));
				}
				return true;
			}

			@Override
			public void cancel() {
				latest.close();
			}
		});
	}

	/** Writes what every running build changed and how far every undo got; called before the server stops. */
	public static void flushUndo() {
		for (final StationBuildJob job : JOBS.values()) {
			job.flushUndo();
		}
		UNDO.values().forEach(UndoLog::saveUndone);
	}

	/** A chat sender for a player who may be offline by the time a job speaks. */
	public static Consumer<Text> messenger(MinecraftServer server, UUID player) {
		return text -> {
			final ServerPlayerEntity target = server.getPlayerManager().getPlayer(player);
			if (target != null) {
				target.sendMessage(text, false);
			}
		};
	}

	/** Reaps the finished jobs now instead of on the next tick; for the game tests, which run a job themselves. */
	public static void reapFinished() {
		new ArrayList<>(JOBS.values()).forEach(StationSessions::reap);
	}

	/** Forgets what memory holds of a player's undo, as a restart does; for the game tests. */
	public static void forgetUndo(UUID player) {
		UNDO.remove(player);
		UNSAVED.remove(player);
	}

	/** Forgets a finished job and keeps what it leaves for undo. */
	private static void reap(StationBuildJob job) {
		if (!job.finished() || JOBS.get(job.owner()) != job) {
			return;
		}
		JOBS.remove(job.owner());
		if (job.mode() == StationBuildJob.Mode.REBUILD) {
			// the rebuild's log took over the last build's cells, kept or not, so it replaces that log even when empty
			newLast(job.owner(), job.undoLog());
		} else if (job.mode() == StationBuildJob.Mode.BUILD) {
			if (!job.undoLog().isEmpty()) {
				newLast(job.owner(), job.undoLog());
			} else {
				BUILT.remove(job.owner());
			}
		} else if (job.undoLog().isEmpty()) {
			UNDO.remove(job.owner());
			// the last build is now another one, whose plan is no longer known, so a rebuild must not pair it with this one's
			BUILT.remove(job.owner());
		}
		job.tellEnded();
	}

	public static void clear() {
		PENDING.clear();
		OFFLINE_PENDING.clear();
		INTERRUPTED.clear();
		PREVIEWS.clear();
		PARTICLE_PREVIEW.clear();
		BUILT.clear();
		JOBS.clear();
		TASKS.values().forEach(Task::cancel);
		TASKS.clear();
		UNDO.clear();
		UNSAVED.clear();
		LAST_CANCEL.clear();
		StationActions.clearPlannedWords();
	}

	// ---- the one tick ----------------------------------------------------------------------------------------------

	/** Registered once by {@link StationSystems}; returns at once when nothing is active. */
	static void tick(MinecraftServer server) {
		if (JOBS.isEmpty() && PREVIEWS.isEmpty() && TASKS.isEmpty()) {
			return;
		}
		if (!TASKS.isEmpty()) {
			tickTasks();
		}
		if (!JOBS.isEmpty()) {
			blocksPerTick = StationBuildSettings.blocksPerTick(server);
			tickJobs();
		}
		if (!PREVIEWS.isEmpty()) {
			PREVIEWS.values().removeIf(preview -> !preview.tick(server));
		}
	}

	/**
	 * The tasks share one tick's time budget, in turn, the first at least one piece; a task done hands over to whatever it
	 * started next.
	 */
	private static void tickTasks() {
		final long deadline = System.nanoTime() + NANOS_PER_TICK;
		boolean first = true;
		for (final Map.Entry<UUID, Task> entry : new ArrayList<>(TASKS.entrySet())) {
			if (!first && System.nanoTime() >= deadline) {
				break;
			}
			first = false;
			final Task task = entry.getValue();
			if (TASKS.get(entry.getKey()) == task && task.step(deadline) && TASKS.get(entry.getKey()) == task) {
				TASKS.remove(entry.getKey());
			}
		}
	}

	private static void tickJobs() {
		final List<StationBuildJob> served = new ArrayList<>(JOBS.values());
		final boolean starved = runBatches(served, NANOS_PER_TICK, OPS_PER_TICK);
		for (final StationBuildJob job : served) {
			reap(job);
		}
		if (starved && served.size() > 1) {
			// the first job goes to the back of the queue so the others start the next tick
			final StationBuildJob first = served.get(0);
			if (JOBS.get(first.owner()) == first) {
				JOBS.remove(first.owner());
				JOBS.put(first.owner(), first);
			}
		}
	}

	/**
	 * One tick's work: runs the jobs in batches, taking turns, until {@code nanos} of server time, {@code ops} ops or the
	 * configured blocks-per-tick are used. A job that did less than a full batch (finished, stopped or waiting for a chunk) is
	 * not asked again, so a wait still counts once per tick. True if the budget ran out with work left. Public for the game tests.
	 */
	public static boolean runBatches(List<StationBuildJob> jobs, long nanos, int ops) {
		final long deadline = System.nanoTime() + nanos;
		int budget = Math.min(ops, blocksPerTick);
		final List<StationBuildJob> active = new ArrayList<>(jobs);
		while (!active.isEmpty()) {
			for (final java.util.Iterator<StationBuildJob> it = active.iterator(); it.hasNext(); ) {
				if (budget <= 0 || System.nanoTime() >= deadline) {
					return true;
				}
				final StationBuildJob job = it.next();
				final int ask = Math.min(StationBuildJob.OPS_PER_TICK, budget);
				final int used = job.step(ask);
				budget -= used;
				if (used < ask) {
					it.remove();
				}
			}
		}
		return false;
	}
}
