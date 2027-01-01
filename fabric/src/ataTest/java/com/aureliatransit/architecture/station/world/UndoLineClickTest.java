package com.aureliatransit.architecture.station.world;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A line builder click stays known as one, also when it stopped before MTR heard of it and the server restarted. */
class UndoLineClickTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void aStoppedClickIsStillAClickAfterARestart(@TempDir File root) {
		final UUID me = UUID.randomUUID();
		assertTrue(reload(root, me, true, true).isLineClick(), "marked before the journal has a file");
		assertTrue(reload(root, me, true, false).isLineClick(), "marked after it");
		assertFalse(reload(root, me, false, false).isLineClick(), "another tool's build");
	}

	private static UndoLog reload(File root, UUID me, boolean click, boolean markFirst) {
		final UndoLog log = new UndoLog(World.OVERWORLD);
		if (click && markFirst) {
			log.markLineClick();
		}
		log.attach(root, me);
		if (click && !markFirst) {
			log.markLineClick();
		}
		log.add(new UndoLog.Entry(new BlockPos(1, 2, 3), Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState()));
		log.flush(true);
		final UndoLog back = UndoStore.latest(root, me);
		assertEquals(1, back.size());
		UndoStore.done(back);
		return back;
	}
}
