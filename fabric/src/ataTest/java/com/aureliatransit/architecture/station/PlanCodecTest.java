package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The preview of a big station fits one packet and comes out whole (12-22: Amsterdam's was over 1 MiB, so nothing was shown). */
class PlanCodecTest {

	@Test
	void amsterdamFitsAPacketAndComesBackWhole() {
		final List<PlannedBlock> blocks = StationPlanner.plan(StationDescriptionParser.parse("amsterdam centraal").spec()).blocks();
		final byte[] bytes = PlanCodec.encode(blocks, block -> block.v() % 7 == 0);
		assertTrue(blocks.size() > 400_000 && bytes.length < 1_000_000, blocks.size() + " blocks in " + bytes.length + " bytes");
		final Set<PlannedBlock> sent = new HashSet<>();
		blocks.forEach(b -> sent.add(new PlannedBlock(b.u(), b.y(), b.v(), b.role(), b.blockId(), b.front(), "", b.state())));
		final Set<PlannedBlock> read = new HashSet<>();
		PlanCodec.decode(bytes, (block, marked) -> {
			assertEquals(block.v() % 7 == 0, marked);
			read.add(block);
		});
		assertEquals(sent, read);
		assertThrows(IllegalArgumentException.class, () -> PlanCodec.decode(Arrays.copyOf(bytes, bytes.length / 2), (block, marked) -> { }));
	}
}
