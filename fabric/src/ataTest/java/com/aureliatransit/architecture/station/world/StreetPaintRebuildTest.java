package com.aureliatransit.architecture.station.world;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.WorldOp;
import com.aureliatransit.architecture.station.world.BlockStateResolver.Prepared;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** A rebuild writes only cells whose key changed. A painted line is not in the block state, so the key has to carry it. */
class StreetPaintRebuildTest {

	private static final String LINE = "stratos_paint=white_line";

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void aNewOrTurnedLineIsWrittenAgain() {
		assertNotEquals(key("", Heading.NORTH), key(LINE, Heading.NORTH));
		assertNotEquals(key(LINE, Heading.NORTH), key(LINE, Heading.EAST));
	}

	@Test
	void theSameStreetIsLeftAlone() {
		assertEquals(key(LINE, Heading.NORTH), key(LINE, Heading.SOUTH));
		assertEquals(key("", Heading.NORTH), key("", Heading.EAST));
	}

	/** Any block does: asphalt's own state is the same for painted and plain cells. */
	private static String key(String state, Heading facing) {
		return StationBuildJob.key(new Prepared(new WorldOp(WorldOp.Kind.PLACE, 0, 0, 0, Role.values()[0], "minecraft:stone", facing, null, state), Blocks.STONE.getDefaultState()));
	}
}
