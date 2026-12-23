package com.aureliatransit.architecture.station.world;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Iterator;
import java.util.function.BiConsumer;

/**
 * Finds the cells of a build that newer builds of other players wrote since. A player undoes their own builds newest first,
 * so those never overlap the wrong way round; but another player may have built over this one, perhaps with the same block,
 * which the world alone cannot tell apart. Those cells are the newer build's, and undo leaves them. Reads the other builds'
 * journals a piece at a time, then hands the build and the cells on.
 */
final class UndoOverlap implements StationSessions.Task {

	private final UndoLog log;
	private final BiConsumer<UndoLog, LongSet> then;
	private final Iterator<File> newer;
	private final LongOpenHashSet own = new LongOpenHashSet();
	private final LongOpenHashSet covered = new LongOpenHashSet();
	@Nullable
	private UndoStore.Journal journal;
	private final LongArrayList cells = new LongArrayList();

	UndoOverlap(MinecraftServer server, UndoLog log, BiConsumer<UndoLog, LongSet> then) {
		this(UndoStore.root(server), log, then);
	}

	UndoOverlap(File root, UndoLog log, BiConsumer<UndoLog, LongSet> then) {
		this.log = log;
		this.then = then;
		newer = (log.owner() == null ? java.util.List.<File>of() : UndoStore.newerOfOthers(root, log.owner(), log.createdAt())).iterator();
		if (newer.hasNext()) {
			log.positions(own::add);
		}
	}

	@Override
	public boolean step(long deadline) {
		while (journal != null || newer.hasNext()) {
			if (journal == null) {
				journal = new UndoStore.Journal(newer.next());
				cells.clear();
				final NbtCompound header = journal.next();
				if (header == null || !header.getString("dimension").equals(log.dimension().getValue().toString())) {
					journal.close();
					journal = null;
					continue;
				}
			}
			final NbtCompound record = journal.next();
			if (record == null) {
				for (int i = 0; i < cells.size(); i++) {
					if (own.contains(cells.getLong(i))) {
						covered.add(cells.getLong(i));
					}
				}
				journal = null;
			} else {
				read(record);
			}
			if (System.nanoTime() >= deadline) {
				return false;
			}
		}
		then.accept(log, covered);
		return true;
	}

	private void read(NbtCompound record) {
		switch (record.getString("type")) {
			// every cell counts here, so the journal's own places in the list stay right
			case "cell" -> cells.add(record.getLong("pos"));
			case "dropped" -> {
				final int at = Math.min(cells.size(), Math.max(0, record.getInt("at")));
				cells.removeElements(at, Math.min(cells.size(), at + Math.max(0, record.getInt("count"))));
			}
			case "undone" -> cells.size(Math.min(cells.size(), Math.max(0, record.getInt("left"))));
			default -> {
			}
		}
	}

	@Override
	public void cancel() {
		if (journal != null) {
			journal.close();
		}
	}
}
