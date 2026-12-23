package com.aureliatransit.architecture.station.world;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;
import org.mtr.atr.compat.Compat;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * One undo journal per build, under {@code <world>/data/ata_station_undo/<owner>/<start>-<build>.undo}: a header record, then
 * one NBT record per changed cell (with its previous state and block entity data) and per MTR id, appended in batches while
 * the build runs, so a server restart keeps the undo of everything written so far without rewriting the whole file each time.
 *
 * <p>A player's files are their undo history, newest first: undoing a build removes its file and the next one is the last
 * build again. A rebuild takes over the cells of the build it replaces, so it removes that one file. The history is bounded:
 * a player keeps their newest {@link #MAX_BUILDS} builds or {@link #MAX_PLAYER_BYTES}, a world {@link #MAX_WORLD_BYTES}, and
 * the oldest go first. A player's newest build is always kept, whatever its size.
 */
final class UndoStore {

	/** The directory under the save's data folder; nothing of MTR 4.0.5 reads it. */
	static final String DIRECTORY = "ata_station_undo";
	static final int MAX_BUILDS = 20;
	/** A station of 100,000 cells takes about 30 MB. */
	static final long MAX_PLAYER_BYTES = 512L << 20;
	static final long MAX_WORLD_BYTES = 2048L << 20;
	private static final String SUFFIX = ".undo";

	private UndoStore() {
	}

	/** The folder with every player's builds. */
	static File root(MinecraftServer server) {
		return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(DIRECTORY).toFile();
	}

	/** Names the build's journal, later than every other in the world even when the clock went back; false when its folder cannot be made. */
	static boolean begin(File root, UndoLog log) {
		final File directory = new File(root, log.owner().toString());
		if (!directory.isDirectory() && !directory.mkdirs()) {
			AureliaTransitArchitecture.LOGGER.warn("Could not create the station undo folder {}; undo of this build will not survive a restart", directory);
			return false;
		}
		for (final File owner : owners(root)) {
			for (final File file : newestFirst(owner)) {
				log.notBefore(created(file) + 1);
			}
		}
		log.file(new File(directory, String.format(Locale.ROOT, "%019d-%s%s", log.createdAt(), log.buildId(), SUFFIX)));
		return true;
	}

	/** Appends the log's pending records, after the header the first time; false when the file cannot be written (the caller stops retrying). */
	static boolean append(UndoLog log) {
		final File file = log.file();
		if (file == null) {
			return false;
		}
		if (log.started() && !file.exists()) {
			return true; // undone or dropped from the history already: a late MTR answer must not bring it back
		}
		try {
			if (!log.started()) {
				write(file, List.of(log.header()), false);
				log.started(true);
			}
			write(file, log.pending(), true);
			return true;
		} catch (IOException | RuntimeException e) {
			AureliaTransitArchitecture.LOGGER.warn("Could not write the station undo file {}; undo of this build will not survive a restart", file, e);
			return false;
		}
	}

	/** Once a build has cells on disk: removes the build it replaced, then what no longer fits the history. */
	static void trim(UndoLog log) {
		final File file = log.file();
		if (file == null) {
			return;
		}
		final File directory = file.getParentFile();
		if (log.replaces() != null) {
			delete(find(directory, log.replaces()));
		}
		trim(directory.getParentFile(), directory, MAX_BUILDS, MAX_PLAYER_BYTES, MAX_WORLD_BYTES);
	}

	static void trim(File root, File player, int maxBuilds, long maxPlayerBytes, long maxWorldBytes) {
		long bytes = 0;
		int builds = 0;
		for (final File file : newestFirst(player)) {
			bytes += file.length();
			if (++builds > 1 && (builds > maxBuilds || bytes > maxPlayerBytes)) {
				delete(file);
			}
		}
		final List<File> older = new ArrayList<>();
		long world = 0;
		for (final File owner : owners(root)) {
			final List<File> files = newestFirst(owner);
			for (final File file : files) {
				world += file.length();
			}
			older.addAll(files.subList(Math.min(1, files.size()), files.size()));
		}
		older.sort(Comparator.comparing(File::getName));
		for (final File file : older) {
			if (world <= maxWorldBytes) {
				break;
			}
			world -= file.length();
			delete(file);
		}
	}

	/** How many builds of the player are on disk. */
	static int count(File root, UUID owner) {
		return newestFirst(new File(root, owner.toString())).size();
	}

	/** The player's newest build on disk, or null when they have none (or none is readable). */
	@Nullable
	static UndoLog latest(File root, UUID owner) {
		final Latest latest = new Latest(root, owner);
		latest.step(Long.MAX_VALUE);
		return latest.result();
	}

	/** Reads {@link #latest} a piece at a time, so a big build's journal is read over several ticks. */
	static final class Latest {

		private final File directory;
		private final java.util.Iterator<File> files;
		@Nullable
		private Journal journal;
		@Nullable
		private UndoLog log;
		private boolean done;

		Latest(File root, UUID owner) {
			directory = new File(root, owner.toString());
			files = newestFirst(directory).iterator();
		}

		/** Reads until the build is there or {@code deadline} ({@link System#nanoTime}) has passed; true when done. */
		boolean step(long deadline) {
			while (!done) {
				if (journal == null) {
					if (!files.hasNext()) {
						done = true;
						break;
					}
					journal = new Journal(files.next());
					final NbtCompound header = journal.next();
					log = header == null ? null : UndoLog.fromHeader(header);
				}
				final NbtCompound record = log == null ? null : journal.next();
				if (record != null) {
					log.apply(record);
				} else {
					journal.close();
					done = log != null && usable(journal.file, log);
					if (!done) {
						log = null;
						journal = null;
					}
				}
				if (System.nanoTime() >= deadline) {
					break;
				}
			}
			return done;
		}

		private boolean usable(File file, UndoLog read) {
			final File replaced = read.replaces() == null ? null : find(directory, read.replaces());
			if (replaced != null) {
				if (!read.tookOver()) {
					// the server died while the rebuild was still taking over the last build's cells, before it changed any
					delete(file);
					return false;
				}
				delete(replaced);
			}
			read.file(file);
			read.settle();
			return !read.isEmpty();
		}

		void close() {
			if (journal != null) {
				journal.close();
			}
		}

		@Nullable
		UndoLog result() {
			return log;
		}
	}

	/** Journals of other players' builds started after {@code created}: what may stand on top of that build. */
	static List<File> newerOfOthers(File root, UUID owner, long created) {
		final List<File> newer = new ArrayList<>();
		for (final File other : owners(root)) {
			if (!other.getName().equals(owner.toString())) {
				for (final File file : newestFirst(other)) {
					if (created(file) > created) {
						newer.add(file);
					}
				}
			}
		}
		return newer;
	}

	/** Removes the file of a build that is undone. */
	static void done(UndoLog log) {
		if (log.file() != null) {
			delete(log.file());
		}
	}

	private static void delete(@Nullable File file) {
		if (file != null && file.exists() && !file.delete()) {
			AureliaTransitArchitecture.LOGGER.warn("Could not remove the station undo file {}", file);
		}
	}

	private static void write(File file, List<NbtCompound> records, boolean append) throws IOException {
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file, append)))) {
			for (final NbtCompound record : records) {
				NbtIo.write(record, out);
			}
		}
	}

	/** Reads a journal record by record; a truncated last record (a server stopped mid-write) ends it, the rest still undo. */
	static final class Journal {

		private final File file;
		@Nullable
		private DataInputStream in;

		Journal(File file) {
			this.file = file;
			try {
				in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
			} catch (IOException e) {
				AureliaTransitArchitecture.LOGGER.warn("Could not read the station undo file {}", file, e);
			}
		}

		/** The next record, or null at the end. */
		@Nullable
		NbtCompound next() {
			if (in == null) {
				return null;
			}
			try {
				final NbtCompound record = Compat.readNbt(in);
				if (record != null) {
					return record;
				}
			} catch (EOFException e) {
				// the end of the journal
			} catch (IOException | RuntimeException e) {
				AureliaTransitArchitecture.LOGGER.warn("Could not read the end of the station undo file {}; the rest still undoes", file, e);
			}
			close();
			return null;
		}

		void close() {
			if (in != null) {
				try {
					in.close();
				} catch (IOException e) {
					AureliaTransitArchitecture.LOGGER.warn("Could not close the station undo file {}", file, e);
				}
				in = null;
			}
		}
	}

	private static List<File> owners(File root) {
		final File[] owners = root.listFiles(File::isDirectory);
		return owners == null ? List.of() : Arrays.asList(owners);
	}

	/** Names start with the zero-padded start time, so they sort by it. */
	private static List<File> newestFirst(File directory) {
		final File[] files = directory.listFiles((folder, name) -> name.endsWith(SUFFIX));
		if (files == null) {
			return List.of();
		}
		Arrays.sort(files, Comparator.comparing(File::getName).reversed());
		return Arrays.asList(files);
	}

	private static long created(File file) {
		try {
			return Long.parseLong(file.getName().split("-", 2)[0]);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	@Nullable
	private static File find(File directory, UUID build) {
		final File[] files = directory.listFiles((folder, name) -> name.endsWith("-" + build + SUFFIX));
		return files == null || files.length == 0 ? null : files[0];
	}
}
