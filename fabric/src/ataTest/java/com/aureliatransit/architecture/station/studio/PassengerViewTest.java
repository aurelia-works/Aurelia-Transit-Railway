package com.aureliatransit.architecture.station.studio;

import com.aureliatransit.architecture.station.TrackLayout;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PassengerViewTest {

	@Test
	void avoidsTheColumnInFrontOfTheAmsterdamWalkStart() {
		final TrackLayout layout = new TrackLayout(181, 241, 0, List.of(), List.of(new TrackLayout.PlatformBand(1, 26, 44, false, true)));
		final Map<Long, String> columns = Map.of(
				StudioApi.cell(35, 2, -4), "steel_column_round",
				StudioApi.cell(34, 2, -6), "steel_column_round",
				StudioApi.cell(36, 2, -11), "amsterdam_brick_sandstone_band");
		assertEquals("{\"x\":33,\"z\":-3,\"tx\":33,\"tz\":-241}", StudioApi.passenger(StudioApi.FRAME, layout, columns));
	}
}
