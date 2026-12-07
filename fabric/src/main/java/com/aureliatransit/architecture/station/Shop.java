package com.aureliatransit.architecture.station;

import java.util.List;

/**
 * What the generator's shop units are fitted with: ATR's own shelves, fascias and basin (registry/ShopBlocks), never
 * vanilla barrels, hay or concrete. Shops only go where real stations have them: the ticket hall, the concourse (also a
 * hall over the tracks), the paid side of a Japanese hall and an airport's airside; never on a platform.
 *
 * @param name   the name on the fascia
 * @param shelf  the shelving along the back wall, two high
 * @param fascia the sign box along the top of the front
 */
record Shop(String name, String shelf, String fascia) {

	static final String COFFEE_SHELF = ata("shop_shelf_coffee");
	static final String BAKERY_SHELF = ata("shop_shelf_bakery");
	static final String NEWS_SHELF = ata("shop_shelf_news");
	static final String FLOWER_SHELF = ata("shop_shelf_flowers");
	static final String SNACK_SHELF = ata("shop_shelf_snacks");
	/** A ticket office's binders and forms. */
	static final String FILE_SHELF = ata("shop_shelf_files");

	static final String GREEN = ata("shop_fascia_green");
	static final String ORANGE = ata("shop_fascia_orange");
	static final String BLUE = ata("shop_fascia_blue");
	static final String PINK = ata("shop_fascia_pink");
	static final String YELLOW = ata("shop_fascia_yellow");
	static final String RED = ata("shop_fascia_red");

	static final String WASH_BASIN = ata("wash_basin");

	/** The shops a concourse or hall gets, in turn. */
	static final List<Shop> KINDS = List.of(
			new Shop("Coffee", COFFEE_SHELF, GREEN),
			new Shop("Bakery", BAKERY_SHELF, ORANGE),
			new Shop("Books & News", NEWS_SHELF, BLUE),
			new Shop("Flowers", FLOWER_SHELF, PINK));

	/** A kiosk: a counter with drinks and snacks behind it. */
	static final Shop KIOSK = new Shop("Kiosk", SNACK_SHELF, YELLOW);

	/** The same shop under another name. */
	Shop named(String other) {
		return new Shop(other, shelf, fascia);
	}

	private static String ata(String id) {
		return "aurelia_transit_architecture:" + id;
	}
}
