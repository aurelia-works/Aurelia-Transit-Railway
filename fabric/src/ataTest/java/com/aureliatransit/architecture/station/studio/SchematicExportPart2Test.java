package com.aureliatransit.architecture.station.studio;

import org.junit.jupiter.api.Test;

/** The second half of {@link SchematicExportTest}'s presets. */
class SchematicExportPart2Test {

	@Test
	void everyBlockOfEveryPresetComesBackAtItsPositionWithItsIdAndState() {
		SchematicExportTest.checkPresets(1);
	}
}
