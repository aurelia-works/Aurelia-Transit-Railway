package com.aureliatransit.architecture.station;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

/** Part 3 of {@link StationRecipeTest}'s looks. */
class StationRecipePart3Test {

	static Stream<StationRecipe.Look> looks() {
		return StationRecipeTest.looks(3);
	}

	@ParameterizedTest
	@MethodSource("looks")
	void everyChoiceGivesACleanBuildableStation(final StationRecipe.Look look) {
		StationRecipeTest.checkEveryChoice(look);
	}
}
