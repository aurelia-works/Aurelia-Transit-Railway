package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** "130 m long" was read as 130 blocks, so a platform said in metres came out two thirds of its real length. */
class MetreWordsTest {

	private static StationSpec spec(String text) {
		return StationDescriptionParser.parse(text).spec();
	}

	@Test
	void metresAreScaledToBlocks() {
		assertEquals(StationGeometry.metres(130), spec("two track station, island platform, 130 m long, 8 m wide").platformLength());
		assertEquals(StationGeometry.metres(8), spec("two track station, island platform, 130 m long, 8 m wide").platformWidth());
		assertEquals(StationGeometry.metres(120), spec("two track station, length of 120 metres").platformLength());
		// 400 m is 600 blocks: past the longest platform, so it is cut to that like a number of blocks would be
		assertEquals(StationSpec.MAX_LENGTH, spec("two track station, 400 m long").platformLength());
	}

	@Test
	void plainNumbersAndBlocksStayBlocks() {
		assertEquals(130, spec("two track station, island platform, 130 long, 12 wide").platformLength());
		assertEquals(130, spec("two track station, island platform, 130 blocks long").platformLength());
		assertEquals(12, spec("two track station, island platform, 130 long, 12 wide").platformWidth());
	}
}
