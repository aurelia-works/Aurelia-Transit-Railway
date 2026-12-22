package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.storey;

/** Amsterdam Centraal: placeholder while Woking is worked out. */
final class SiteAmsterdam extends RealSite {

	SiteAmsterdam() {
		super(-6, 312, -44, 68, -7, 64, 0, new Deck(-1, 306, 20.5, 29, true, true));
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.AMSTERDAM;
	}

	@Override
	StationStyle style() {
		return StationStyle.DUTCH;
	}

	@Override
	double[] street() {
		return new double[]{153, -40, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", "minecraft:smooth_quartz", "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		platforms(m);
	}
}
