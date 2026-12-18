package com.aureliatransit.architecture.station;

import java.util.List;

/**
 * Ready-made descriptions behind the wrench screen's preset buttons, one per building look, laid out like the station each look
 * is after: the through stations (Amsterdam Centraal, Munchen Ost, Tokyo, Berlin Hbf, Beijing South, Kuala
 * Lumpur, Teddington, Surbiton, Coventry) with their building beside the tracks, and the termini (St Pancras, Antwerp,
 * Frankfurt, Grand Central, Zurich, Paris, Milan, West Kowloon, Hua Lamphong, CSMT) as they are, up to
 * {@link StationSpec#MAX_TRACKS} tracks and 300 blocks (Jah, 10-20: the geography was wrong, with Tokyo, Berlin and Beijing
 * built as termini and Amsterdam Centraal as a two-track halt). They are plain descriptions, so the parser, the design rules
 * and the station checks treat them like typed text; the tests keep every preset free of warnings, ignored words, rule breaks
 * and failed checks.
 */
public final class StationPresets {

	/**
	 * @param key         stable id; the button label is {@code screen.aurelia_transit_architecture.station_wrench.preset.<key>}
	 * @param building    the building look the description must give
	 * @param description the text put in the wrench
	 */
	public record Preset(String key, BuildingStyle building, String description) {
	}

	public static final List<Preset> ALL = List.of(
			// the real stations: their halls, platforms and operators (see RealStation), not looks after them
			new Preset("utrecht", BuildingStyle.NONE, "utrecht centraal"),
			new Preset("hamburg_hbf", BuildingStyle.CLINKER, "hamburg hauptbahnhof"),
			// platformed tracks on one surface level (see docs/STATION_PRESETS.md): Amsterdam's 11 platformed of 15, St Pancras's 13
			// terminus + 2 Thameslink, Antwerp's 6+4+4 stacked levels on one level, Frankfurt's Gleis 1-24 (1a omitted), Grand Central's
			// 30 upper-level tracks (of 44), Zurich's 16 Gleishalle faces and Beijing South's 24 faces paired into islands, Paris Nord's
			// 32 surface hall tracks, Hua Lamphong's 14-track arched terminus (BuildingStyle.BANGKOK), and CSMT's 18 platforms (11+7)
			new Preset("amsterdam", BuildingStyle.AMSTERDAM,
					"eleven track amsterdam station, island and side platforms, 240 long, 20 wide platforms, escalators, train shed, grand station building with footbridge, 9 wide entrance, named Amsterdam Centraal"),
			new Preset("st_pancras", BuildingStyle.GOTHIC_BRICK,
					"fifteen track st pancras terminus, island and side platforms, 200 long, 15 wide platforms, train shed, named St Pancras"),
			new Preset("antwerp", BuildingStyle.ANTWERP,
					"fourteen track antwerp terminus, seven island platforms, 180 long, 14 wide platforms, train shed, named Antwerpen Centraal"),
			new Preset("frankfurt", BuildingStyle.SANDSTONE,
					"twenty-four track frankfurt terminus, twelve island platforms, 240 long, 15 wide platforms, train shed, named Frankfurt Hbf"),
			new Preset("munich", BuildingStyle.CONCRETE,
					"twelve track munich station, six island platforms, 210 long, 15 wide platforms, escalators, station building with footbridge, named Munchen Ost"),
			new Preset("grand_central", BuildingStyle.BEAUX_ARTS,
					"thirty track cut and cover box terminus, fifteen island platforms, 200 long, 12 wide platforms, named Grand Central"),
			new Preset("tokyo", BuildingStyle.TOKYO,
					"twenty track tokyo station, ten island platforms, 300 long, 15 wide platforms, escalators, station building with footbridge, named Tokyo"),
			new Preset("zurich", BuildingStyle.ZURICH,
					"sixteen track zurich terminus, eight island platforms, 200 long, 20 wide platforms, train shed, named Zurich HB"),
			new Preset("paris", BuildingStyle.PARIS,
					"thirty-two track paris terminus, sixteen island platforms, 200 long, 15 wide platforms, train shed, named Paris Nord"),
			new Preset("milan", BuildingStyle.MILAN,
					"twenty-four track milan terminus, twelve island platforms, 240 long, 15 wide platforms, train shed, named Milano Centrale"),
			// Berlin Hbf's upper (Stadtbahn) level: six tracks and three islands on a viaduct about 10 m over the street under the
			// glass barrel vault, 321 m long (the most the generator builds is 300 m); under it the north-south line's eight tracks and
			// four islands cross in a box, shallower here than the real 15 m
			new Preset("berlin", BuildingStyle.BERLIN,
					"six track elevated berlin station, three island platforms, 300 m long, 15 wide platforms, escalators, train shed, lower level of eight tracks, named Berlin Hbf"),
			new Preset("hong_kong", BuildingStyle.HONG_KONG,
					"fifteen track cut and cover box terminus, island and side platforms, 200 long, 15 wide platforms, escalators, named West Kowloon"),
			new Preset("beijing", BuildingStyle.BEIJING,
					"twenty-four track beijing station, twelve island platforms, 300 long, 15 wide platforms, escalators, train shed, station building with mezzanine, named Beijing South"),
			new Preset("bangkok", BuildingStyle.BANGKOK,
					"fourteen track bangkok terminus, seven island platforms, 200 long, 15 wide platforms, train shed, named Hua Lamphong"),
			new Preset("kuala_lumpur", BuildingStyle.KUALA_LUMPUR,
					"four track kuala lumpur station, two island platforms, 160 long, 12 wide platforms, escalators, station building with footbridge, named Kuala Lumpur"),
			// KL Sentral's lower level (research 10-20): KTM Komuter on three islands, KLIA Ekspres and KLIA Transit beside
			// them, under a modern glass and steel hall; ten tracks on five islands is the honest fit (no tracks under the hall)
			new Preset("kl_sentral", BuildingStyle.MODERN,
					"ten track modern station, five island platforms, 190 long, 15 wide platforms, glass canopy, grand station building with footbridge, escalators, named KL Sentral"),
			// SEPTA's two Market-Frankford Line termini (research 10-20), at ground level (the generator builds no viaduct):
			// Frankford's one island under a canopy with the transit centre at its end, and 69th Street's island and side
			// platform in front of its brick hall; the bus loops beside them are not built
			// Frankford itself is on the El's viaduct (12-13): an elevated terminus, its fare hall under the deck; the Transportation
			// Center's own front does not stand under a deck yet
			new Preset("frankford", BuildingStyle.MODERN,
					"two track concrete elevated terminus, island platform, 130 long, 12 wide platforms, glass canopy, step-free, named Frankford"),
			new Preset("sixty_ninth_street", BuildingStyle.AMSTERDAM,
					"three track brick terminus, island and side platforms, 110 long, 12 wide platforms, glass canopy, city station building, named 69th Street"),
			// SEPTA's Spring Garden (Jah 11-30): the Market-Frankford Line's island in I-95's rail median, on a deck over the cross
			// street, its fare hall under the deck and stairs and a lift up through the island; as long as the highway's stop
			new Preset("spring_garden", BuildingStyle.NONE,
					"two track station, highway median, 130 long, steel canopy, no catenary, named Spring Garden"),
			new Preset("mumbai", BuildingStyle.MUMBAI,
					"eighteen track mumbai terminus, nine island platforms, 280 long, 15 wide platforms, train shed, named Mumbai CSMT"),
			// British suburban stations (Enviro, 10-20), laid out as the real ones: Teddington's two side platforms and
			// footbridge, Surbiton's two islands, Coventry's island and side platform under a covered overbridge
			new Preset("teddington", BuildingStyle.VICTORIAN,
					"two track teddington station, side platforms, 6 wide, 200 long, small station building with footbridge, named Teddington"),
			new Preset("surbiton", BuildingStyle.ART_DECO,
					"four track surbiton station, two island platforms, 250 long, 12 wide platforms, escalators, city station building with footbridge, named Surbiton"),
			new Preset("coventry", BuildingStyle.MODERNIST,
					"three track coventry station, island and side platforms, 250 long, 12 wide platforms, escalators, city station building with footbridge, named Coventry"),
			// an underground station (Enviro, 10-20): Berlin's U8 at Rosenthaler Platz, one island in an orange-tiled box with
			// stairs at both ends straight up to the street
			new Preset("rosenthaler_platz", BuildingStyle.NONE,
					"two track berlin underground station, island platform, 130 m long, 12 wide platforms, escalators, named Rosenthaler Platz"),
			// deep stations (research 10-20, docs/research): Angel is a bored tube 27 m down (41 blocks at 1.5 blocks a metre) with
			// escalators only ("no ramps": no lift); Canary Wharf and Vijzelgracht are cut-and-cover boxes (24 m and 26 m, 36 and
			// 39 blocks) with lifts. Lengths are the most the generator builds (Canary Wharf's 265 m is capped at 300 blocks);
			// Vijzelgracht's 125 m island is built 188 long (a lamp on a lift landing used to float at 188; PlanDeep clears the
			// landing to the lamp head)
			new Preset("angel", BuildingStyle.NONE,
					"2 track deep tube station, 27 m deep, 120 long, no ramps, tfl signs, named Angel"),
			new Preset("canary_wharf", BuildingStyle.NONE,
					"2 track cut and cover box station, 24 m deep, 300 long, tfl signs, named Canary Wharf"),
			new Preset("vijzelgracht", BuildingStyle.NONE,
					"2 track cut and cover box station, island platform, 26 m deep, 188 long, gvb signs, named Vijzelgracht"),
			// Westminster: the deep Jubilee platforms one above the other in a 39 m (58 block) box, and the District and Circle in a
			// cut-and-cover box just under the street, crossing under the ticket hall (SubSurface; square, not on the real diagonal).
			// Grey: the Jubilee platforms are bare concrete and steel (the green tiles are the sub-surface box's own)
			new Preset("westminster", BuildingStyle.NONE,
					"2 track stacked deep tube station, 58 blocks deep, 100 long, step-free, grey tiles, tfl signs, sub-surface level, named Westminster"),
			new Preset("modern", BuildingStyle.MODERN,
					"four track modern station, two island platforms, 96 long, glass canopy, station building with footbridge, escalators, named Riverside"),
			// a small unstaffed halt: one track, one short open platform, a shelter and no building or hall
			new Preset("halt", BuildingStyle.NONE, "halt class station with footbridge, named Halt"),
			// a kerb-side tram (or bus) stop: one street track, an open platform with a shelter and stop signs
			new Preset("bus_tram_stop", BuildingStyle.NONE, "single track tram stop with footbridge, named Bus or Tram Stop"));

	private StationPresets() {
	}
}
