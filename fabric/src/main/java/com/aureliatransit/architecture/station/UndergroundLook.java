package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.RoomModel.Skin;
import java.util.Arrays;

/**
 * How an {@link UndergroundSite} is lined and lit: the walls its words ask for, else its operator's, and what goes with them. The
 * rooms are the same behind every look.
 */
final class UndergroundLook {

	/** What stands over a station's stairs in the street. */
	enum Entrance {
		/** A glass shell rising over the escalators, open at the street. */
		SHELL,
		/** A glazed box under a thin flat roof. */
		PAVILION,
		/** A small station building of brick or stone. */
		HOUSE
	}

	private static final String ATA = "aurelia_transit_architecture:";
	/** The slab the rails lie on. */
	static final String BED = "minecraft:polished_andesite";
	private static final String QUARTZ = "minecraft:smooth_quartz";

	/** The walls beside the trains, the band their names stand on, and the lining of tunnels with its rings. */
	final String wall;
	final String band;
	final String lining;
	final String ring;
	/** Columns and what caps them, the underside of stairs, the parapet round a stairwell in the street. */
	final String column;
	final String cap;
	final String soffit;
	final String parapet;
	final String light;
	final String paving;
	final String stairs;
	final Entrance entrance;
	/** The platform hall, the concourses, and what stands in the street. */
	final Skin hall;
	final Skin concourse;
	final Skin street;
	/** The hall of a terminus, as a station of its name or its region is built, and whether that is glass. */
	final Skin head;
	final boolean glazed;
	private final String bench;
	private final String counter;

	private UndergroundLook(String wall, String band, String lining, String ring, String column, String cap, String soffit, String parapet, String light, String paving, Entrance entrance,
			Skin hall, Skin concourse, Skin street, BuildingStyle building, String bench, String counter) {
		this.wall = wall;
		this.band = band;
		this.lining = lining;
		this.ring = ring;
		this.column = column;
		this.cap = cap;
		this.soffit = soffit;
		this.parapet = parapet;
		this.light = light;
		this.paving = paving;
		this.stairs = "aurelia_transit_architecture:station_stair";
		this.entrance = entrance;
		this.hall = hall;
		this.concourse = concourse;
		this.street = street;
		final Skin built = StationLook.of(StationSpec.builder().building(building).build()).skin();
		this.head = built.lining(null);
		this.glazed = switch (building) {
			case NONE, MODERN, CONCRETE, MODERNIST, BERLIN, HONG_KONG, BEIJING -> true;
			default -> false;
		};
		this.bench = bench;
		this.counter = counter;
	}

	static UndergroundLook of(StationSpec spec) {
		final String asked = spec.options().tile();
		final boolean bored = spec.options().type().tube();
		final boolean london = spec.operator() == Operator.UNDERGROUND || spec.operator() == Operator.NATIONAL_RAIL;
		final boolean berlin = spec.operator() == Operator.DB || spec.operator() == Operator.SBAHN || spec.style() == StationStyle.GERMAN_SBAHN;
		final boolean shallow = spec.options().type() == UndergroundType.SHALLOW;
		final String wall = !asked.isEmpty() ? asked : berlin ? ATA + "metro_tile_orange" : london && bored ? ATA + "uk_white_render" : london ? ATA + "metro_pale_concrete"
				: ATA + "metro_blue_grey_tile";
		final String band = wall.endsWith("metro_tile_orange") ? ATA + "metro_ochre_tile" : wall.endsWith("metro_tile_green") || wall.endsWith("metro_tile_yellow") ? QUARTZ
				: london && bored ? ATA + "metro_tile_green" : wall.endsWith("concrete") ? ATA + "metro_steel_cladding" : QUARTZ;
		final boolean raw = wall.endsWith("concrete") || wall.endsWith("blue_grey_tile");
		final String floor = raw ? ATA + "metro_granite_floor" : ATA + "metro_terrazzo_floor";
		final String[] lead = {"minecraft:smooth_stone", "minecraft:stone_stairs", "minecraft:smooth_stone_slab"};
		final Skin hall = new Skin(wall, band, wall, null, floor, null, raw ? ATA + "metro_acoustic_ceiling" : ATA + "uk_white_render", ATA + "metro_pale_concrete", lead[1], lead[2],
				ATA + "low_iron_glass");
		final Skin concourse = new Skin(raw ? ATA + "metro_pale_concrete" : wall, band, ATA + "metro_granite_floor", null, floor, null, raw ? ATA + "metro_acoustic_ceiling" : ATA + "uk_white_render",
				ATA + "metro_pale_concrete", lead[1], lead[2], ATA + "low_iron_glass");
		final Entrance entrance = bored ? Entrance.HOUSE : london ? Entrance.SHELL : Entrance.PAVILION;
		final Skin street = entrance == Entrance.HOUSE
				? london ? new Skin(ATA + "uk_red_brick_dressing", QUARTZ, ATA + "metro_granite_floor", ATA + "uk_white_render", ATA + "metro_quarry_floor", null, ATA + "uk_white_render", lead[0], lead[1], lead[2], "minecraft:glass")
						: new Skin(ATA + "metro_pale_concrete", QUARTZ, ATA + "metro_granite_floor", ATA + "uk_white_render", floor, null, ATA + "uk_white_render", lead[0], lead[1], lead[2], ATA + "low_iron_glass")
				: new Skin(ATA + "metro_steel_cladding", ATA + "metro_steel_cladding", ATA + "metro_granite_floor", null, ATA + "metro_granite_floor", null, null,
						entrance == Entrance.SHELL ? ATA + "clear_float_glass" : ATA + "steel_panel_brushed", "minecraft:quartz_stairs", "minecraft:quartz_slab", ATA + "clear_float_glass");
		return new UndergroundLook(wall, band, ATA + "metro_tunnel_lining", raw ? ATA + "metro_steel_cladding" : band, shallow && !raw ? ATA + "metro_column_tiled" : ATA + "metro_column_steel",
				ATA + "metro_steel_cladding", ATA + "steel_panel_brushed", shallow ? "minecraft:polished_andesite" : ATA + "metro_steel_cladding", ATA + "metro_recessed_light",
				ATA + "metro_granite_floor", entrance, hall, concourse, street, building(spec), ATA + (london || raw ? "steel_bench" : "wooden_bench"), band);
	}

	/** The buildings of the city a station is named after or its words ask for; otherwise of today. */
	private static BuildingStyle building(StationSpec spec) {
		if (spec.building() != BuildingStyle.NONE) {
			return spec.building();
		}
		final String sheet = spec.options().sheet();
		for (final Landmark landmark : Landmarks.ALL) {
			if (landmark.named(spec.name()) || !sheet.isEmpty() && landmark.named(sheet)) {
				return switch (landmark.key()) {
					case "st_pancras" -> BuildingStyle.GOTHIC_BRICK;
					case "grand_central" -> BuildingStyle.BEAUX_ARTS;
					case "frankfurt" -> BuildingStyle.SANDSTONE;
					case "munich", "munchen_ost" -> BuildingStyle.CONCRETE;
					case "hamburg" -> BuildingStyle.CLINKER;
					case "surbiton" -> BuildingStyle.ART_DECO;
					case "coventry" -> BuildingStyle.MODERNIST;
					case "teddington" -> BuildingStyle.VICTORIAN;
					case "beijing_south" -> BuildingStyle.BEIJING;
					default -> Arrays.stream(BuildingStyle.values()).filter(b -> b.name().equalsIgnoreCase(landmark.key())).findFirst().orElse(BuildingStyle.MODERN);
				};
			}
		}
		return BuildingStyle.MODERN;
	}

	RoomModel.Kit kit() {
		return new RoomModel.Kit(bench, ATA + "hall_pendant_lamp", light, counter, ATA + "ticket_vending_machine");
	}
}
