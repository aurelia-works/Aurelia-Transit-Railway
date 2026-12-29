package com.aureliatransit.architecture.bridge.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/**
 * Two players building on one rail at once saved each other's half-built blocks as what was there before, so undo and
 * restyle brought half a bridge back. A rail takes one task at a time.
 */
public class BridgeSessionsTest {

	private static final String RAIL = "minecraft:overworld|1|2";

	@AfterEach
	public void clear() {
		BridgeSessions.clear();
	}

	@Test
	public void refusesASecondPlayerOnTheSameRailUntilTheFirstTaskEnds() {
		final Task first = new Task(RAIL);
		Assertions.assertTrue(BridgeSessions.start(UUID.randomUUID(), first));
		final UUID second = UUID.randomUUID();
		Assertions.assertFalse(BridgeSessions.start(second, new Task(RAIL)), "a second player started on a rail being built");
		Assertions.assertTrue(BridgeSessions.start(UUID.randomUUID(), new Task("minecraft:overworld|3|4")), "another rail is free");

		first.done = true;
		BridgeSessions.tick(null);
		Assertions.assertTrue(BridgeSessions.start(second, new Task(RAIL)), "the rail is free once the first task ends");
	}

	/** Bridges on neighbouring rails reach the same blocks, and each would save the other's half-built blocks. */
	@Test
	public void refusesATaskSharingABlockWithARunningOneOnAnotherRail() {
		final Task first = new Task(RAIL, 10, 11);
		Assertions.assertTrue(BridgeSessions.start(UUID.randomUUID(), first));
		final UUID second = UUID.randomUUID();
		Assertions.assertFalse(BridgeSessions.start(second, new Task("minecraft:overworld|3|4", 11, 12, 13)), "a second bridge started on blocks being built");
		Assertions.assertTrue(BridgeSessions.start(UUID.randomUUID(), new Task("minecraft:overworld|5|6", 20)), "bridges that do not meet run together");
		final Task elsewhere = new Task("minecraft:the_nether|1|2", 11);
		elsewhere.dimension = "minecraft:the_nether";
		Assertions.assertTrue(BridgeSessions.start(UUID.randomUUID(), elsewhere), "the same position in another dimension is free");

		first.done = true;
		BridgeSessions.tick(null);
		Assertions.assertTrue(BridgeSessions.start(second, new Task("minecraft:overworld|3|4", 11, 12, 13)), "the blocks are free once the first task ends");
	}

	@Test
	public void aTaskThatFailsFreesItsRailAndPlayer() {
		final UUID owner = UUID.randomUUID();
		final Task failing = new Task(RAIL);
		failing.fails = true;
		Assertions.assertThrows(IllegalStateException.class, () -> BridgeSessions.start(owner, failing));
		Assertions.assertTrue(BridgeSessions.start(owner, new Task(RAIL)), "the failed task still holds its player or rail");
	}

	private static final class Task implements BridgeTask {

		private final String rail;
		private boolean done;
		private boolean fails;
		private final LongSet cells;
		private String dimension = "minecraft:overworld";

		private Task(String rail, long... cells) {
			this.rail = rail;
			this.cells = new LongOpenHashSet(cells);
		}

		public LongSet cells() {
			return cells;
		}

		public String dimension() {
			return dimension;
		}

		// no @Override: the test still compiles, and fails on its assertion, where tasks have no rail
		public String rail() {
			return rail;
		}

		@Override
		public boolean step(long deadline) {
			if (fails) {
				throw new IllegalStateException("failed");
			}
			return done;
		}

		@Override
		public void finish() {
		}
	}
}
