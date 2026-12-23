package com.aureliatransit.architecture.station.world;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The undo history on disk: undo used to know only the last build, because a new build deleted the older journals. Every read
 * here is a restart: it knows nothing but the files.
 */
class UndoHistoryTest {

	private static final UUID ME = new UUID(0, 1);
	private static final UUID OTHER = new UUID(0, 2);

	private static BlockState air;
	private static BlockState stone;
	private static BlockState glass;

	@TempDir
	File root;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		air = Blocks.AIR.getDefaultState();
		stone = Blocks.STONE.getDefaultState();
		glass = Blocks.GLASS.getDefaultState();
	}

	private static BlockPos at(int x) {
		return new BlockPos(x, 64, 0);
	}

	private UndoLog build(UUID owner, BlockState previous, BlockState placed, int... cells) {
		final UndoLog log = new UndoLog(World.OVERWORLD);
		log.attach(root, owner);
		for (final int x : cells) {
			log.add(new UndoLog.Entry(at(x), previous, placed), "k" + x);
		}
		log.settle();
		log.flush(true);
		return log;
	}

	private UndoLog reload() {
		return UndoStore.latest(root, ME);
	}

	private static List<Integer> cells(UndoLog log) {
		return log.cells().keySet().stream().map(BlockPos::getX).toList();
	}

	@Test
	void everyBuildComesBackNewestFirstAfterARestart() {
		build(ME, air, stone, 1, 2);
		build(ME, stone, glass, 2, 3);
		build(ME, air, stone, 9);
		assertEquals(3, UndoStore.count(root, ME));
		for (final List<Integer> expected : List.of(List.of(9), List.of(2, 3), List.of(1, 2))) {
			final UndoLog log = reload();
			assertEquals(expected, cells(log));
			UndoStore.done(log);
		}
		assertNull(reload());
	}

	@Test
	void aClockSetBackDoesNotReorderTheHistory() throws IOException {
		final UndoLog first = build(ME, air, stone, 1);
		final File future = new File(first.file().getParentFile(), String.format("%019d-%s.undo", first.createdAt() + 1_000_000_000L, first.buildId()));
		Files.move(first.file().toPath(), future.toPath());
		build(ME, air, stone, 2);
		assertEquals(List.of(2), cells(reload()));
	}

	@Test
	void theHistoryIsBoundedAndTheNewestBuildAlwaysStays() {
		for (int i = 0; i < UndoStore.MAX_BUILDS + 3; i++) {
			build(ME, air, stone, i);
		}
		assertEquals(UndoStore.MAX_BUILDS, UndoStore.count(root, ME));
		assertEquals(List.of(UndoStore.MAX_BUILDS + 2), cells(reload()));
		final File mine = new File(root, ME.toString());
		UndoStore.trim(root, mine, UndoStore.MAX_BUILDS, 1, Long.MAX_VALUE);
		assertEquals(1, UndoStore.count(root, ME), "one build bigger than the whole allowance is kept");
		build(ME, air, stone, 100);
		build(OTHER, air, stone, 1);
		UndoStore.trim(root, mine, UndoStore.MAX_BUILDS, Long.MAX_VALUE, 1);
		assertEquals(List.of(100), cells(reload()));
		assertEquals(1, UndoStore.count(root, OTHER), "the world's limit never takes a player's last build");
	}

	@Test
	void anUndoPutAsideGoesOnWhereItStopped() {
		final UndoLog log = build(ME, air, stone, 1, 2, 3);
		log.addStation(7);
		log.takeStations();
		log.removeLast();
		assertFalse(log.onDisk(), "the file does not know yet");
		log.saveUndone();
		assertTrue(log.onDisk());
		final UndoLog loaded = reload();
		assertEquals(List.of(1, 2), cells(loaded), "cell 3 was taken back, what a player put there since is theirs");
		assertEquals(0, loaded.stations());
	}

	@Test
	void aLateAnswerFromMtrDoesNotBringAnUndoneBuildBack() {
		final UndoLog log = build(ME, air, stone, 1);
		UndoStore.done(log);
		log.addStation(7);
		assertEquals(0, UndoStore.count(root, ME));
	}

	private UndoLog rebuildOf(UndoLog last) {
		final UndoLog log = new UndoLog(World.OVERWORLD);
		log.replace(last);
		log.expect(new UndoLog.Entry(at(1), air, stone), "k1");
		log.expect(new UndoLog.Entry(at(2), air, stone), "k2");
		log.add(new UndoLog.Entry(at(3), air, stone), "k3");
		log.add(new UndoLog.Entry(at(4), air, stone), "k4");
		return log;
	}

	@Test
	void aRebuildReplacesOnlyTheBuildItStandsOn() {
		build(ME, air, stone, 50);
		final UndoLog log = rebuildOf(build(ME, air, stone, 1, 2, 3, 4));
		log.attach(root, ME);
		assertEquals(2, UndoStore.count(root, ME));
		log.removeLast(); // the new plan leaves cell 4 out
		log.add(new UndoLog.Entry(at(1), air, glass), "g1");
		log.add(new UndoLog.Entry(at(2), air, glass), "g2");
		log.settle();
		log.flush(true);
		final UndoLog loaded = reload();
		assertEquals(List.of(3, 1, 2), cells(loaded));
		assertSame(glass, loaded.cells().get(at(1)).placed());
		assertSame(air, loaded.cells().get(at(1)).previous());
		UndoStore.done(loaded);
		assertEquals(List.of(50), cells(reload()));
	}

	/** A rebuild that ended early forgot the old station's cells it had not reached, and undo left them standing. */
	@Test
	void aRebuildThatEndsEarlyStillUndoesTheCellsItDidNotReach() {
		final UndoLog cancelled = rebuildOf(build(ME, air, stone, 1, 2, 3, 4));
		cancelled.attach(root, ME);
		cancelled.add(new UndoLog.Entry(at(1), air, glass), "g1");
		cancelled.flush(true);
		assertEquals(Set.of(1, 2, 3, 4), Set.copyOf(cells(reload())), "the server died in the middle of it");
		cancelled.settle();
		assertEquals(Set.of(1, 2, 3, 4), Set.copyOf(cells(cancelled)), "a player cancelled it");
		assertSame(stone, cancelled.cells().get(at(2)).placed());
	}

	@Test
	void aRebuildThatDiedWhileTakingOverLeavesTheOldBuildToUndo() throws IOException {
		final UndoLog last = build(ME, air, stone, 1, 2, 3, 4);
		final byte[] old = Files.readAllBytes(last.file().toPath());
		final UndoLog log = rebuildOf(last);
		log.attach(root, ME);
		Files.write(last.file().toPath(), old);
		try (RandomAccessFile cut = new RandomAccessFile(log.file(), "rw")) {
			cut.setLength(cut.length() - 40);
		}
		assertEquals(List.of(1, 2, 3, 4), cells(reload()));
		assertFalse(log.file().exists());
	}

	@Test
	void anotherPlayersNewerBuildKeepsItsCells() {
		final UndoLog mine = build(ME, air, stone, 1, 2, 3);
		final UndoLog theirs = build(OTHER, stone, stone, 2, 3, 4);
		assertEquals(LongSet.of(at(2).asLong(), at(3).asLong()), covered(mine));
		assertEquals(LongSet.of(), covered(theirs), "mine is the older one");
		theirs.removeLast();
		theirs.removeLast();
		theirs.saveUndone();
		assertEquals(LongSet.of(at(2).asLong()), covered(mine), "cells they took back are free again");
	}

	private LongSet covered(UndoLog log) {
		final LongSet[] result = {null};
		assertTrue(new UndoOverlap(root, log, (same, cells) -> result[0] = cells).step(Long.MAX_VALUE));
		assertNotNull(result[0]);
		return result[0];
	}

	/** Journals written before the history existed: a header and cells, nothing else. */
	@Test
	void aTruncatedJournalStillUndoesWhatItHolds() throws IOException {
		final UndoLog log = build(ME, air, stone, 1, 2, 3);
		try (RandomAccessFile cut = new RandomAccessFile(log.file(), "rw")) {
			cut.setLength(cut.length() - 5);
		}
		assertEquals(List.of(1, 2), cells(reload()));
	}
}
