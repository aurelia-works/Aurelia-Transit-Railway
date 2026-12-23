package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.RoomModel.Kit;
import com.aureliatransit.architecture.station.RoomModel.Room;
import com.aureliatransit.architecture.station.RoomModel.Side;

import java.util.ArrayList;
import java.util.List;

/**
 * What tells a chemist from a bookshop: every shop and café has the goods of its trade on its walls and its stands, and one place
 * where somebody serves, near the door in a shop and across the back of a room one eats in. The trade follows from the room's name.
 */
final class RoomTrades {

	private static final String ATA = "aurelia_transit_architecture:";
	private static final String NEWS = ATA + "shop_shelf_news";
	private static final String SNACKS = ATA + "shop_shelf_snacks";
	private static final String FILES = ATA + "shop_shelf_files";
	private static final String FLOWERS = ATA + "shop_shelf_flowers";
	private static final String COFFEE = ATA + "shop_shelf_coffee";
	private static final String BAKERY = ATA + "shop_shelf_bakery";

	/**
	 * @param walls  goods along the walls, one after the other
	 * @param stands goods on the stands in the middle of the floor; {@code low} is what stands on top of each, or empty
	 * @param colour the board over the counter
	 */
	private record Trade(List<String> walls, List<String> stands, List<String> low, String colour) {
	}

	private final RoomModel m;
	private final Kit kit;

	RoomTrades(RoomModel m, Kit kit) {
		this.m = m;
		this.kit = kit;
	}

	private static Trade trade(String name) {
		if (name.contains("book")) {
			return new Trade(List.of("minecraft:bookshelf", "minecraft:bookshelf", "minecraft:chiseled_bookshelf"), List.of("minecraft:bookshelf"), List.of(), "red");
		}
		if (name.contains("flower")) {
			return new Trade(List.of(FLOWERS, FLOWERS, "minecraft:moss_block"), List.of("minecraft:composter", "minecraft:moss_block"), List.of("minecraft:potted_red_tulip", "minecraft:potted_allium", "minecraft:potted_oxeye_daisy", "minecraft:potted_blue_orchid"), "green");
		}
		if (name.contains("chemist")) {
			return new Trade(List.of(FILES, FILES, "minecraft:quartz_block"), List.of("minecraft:smooth_quartz"), List.of("minecraft:flower_pot", "minecraft:candle"), "green");
		}
		if (name.contains("food")) {
			return new Trade(List.of(SNACKS, SNACKS, "minecraft:barrel", BAKERY), List.of("minecraft:barrel", "minecraft:melon", "minecraft:hay_block", "minecraft:pumpkin"), List.of(), "orange");
		}
		if (name.contains("bakery")) {
			return new Trade(List.of(BAKERY, BAKERY, "minecraft:barrel"), List.of(BAKERY), List.of(), "orange");
		}
		if (name.contains("bicycle") || name.contains("locksmith")) {
			return new Trade(List.of("minecraft:smithing_table", "minecraft:barrel", "minecraft:crafting_table"), name.contains("bicycle") ? List.of(ATA + "bicycle_rack") : List.of("minecraft:anvil"), List.of(), "blue");
		}
		return new Trade(List.of(NEWS, NEWS, SNACKS), List.of(NEWS), List.of(), "blue");
	}

	void shop(Room room, List<int[]> floor) {
		final Trade trade = trade(room.name());
		till(room, floor, trade);
		int n = 0;
		// stands in rows one can walk round, four long
		for (final int[] c : floor) {
			if (Math.floorMod(c[0], 4) != 2 || Math.floorMod(c[2], 7) != 1) {
				continue;
			}
			boolean clear = true;
			for (int w = 0; w < 4 && clear; w++) {
				clear = m.around(room, new int[]{c[0], c[1], c[2] + w}, w == 0 || w == 3 ? 2 : 1);
			}
			for (int w = 0; w < 4 && clear; w++) {
				m.set(c[0], c[1], c[2] + w, Role.FIXTURE, trade.stands().get(n % trade.stands().size()), Side.STREET, "");
				if (!trade.low().isEmpty()) {
					m.set(c[0], c[1] + 1, c[2] + w, Role.FIXTURE, trade.low().get(n % trade.low().size()), Side.STREET, "");
				}
				n++;
			}
		}
		m.along(room, floor, 1, 1, trade.walls(), 2, "", "");
		m.along(room, floor, 1, 1, trade.walls(), 1, "", ""); // under a window
	}

	/** Three cells of counter with somewhere to pay, room behind it for who serves, as near the way in as it finds. */
	private void till(Room room, List<int[]> floor, Trade trade) {
		for (final int[] c : floor) {
			boolean clear = true;
			for (int dk = -1; dk <= 1 && clear; dk++) {
				clear = m.around(room, new int[]{c[0], c[1], c[2] + dk}, 2);
			}
			if (clear) {
				for (int dk = -1; dk <= 1; dk++) {
					m.set(c[0], c[1], c[2] + dk, Role.FIXTURE, kit.counter(), Side.STREET, "");
				}
				m.set(c[0], c[1] + 1, c[2], Role.FIXTURE, ATA + "passenger_info_terminal", Side.STREET, "");
				return;
			}
		}
	}

	/** A counter across the back with the machines on the wall behind it and a lit board over it, and tables to the door. */
	void cafe(Room room, List<int[]> floor) {
		final boolean restaurant = room.name().contains("restaurant");
		service(room, floor, restaurant ? "red" : "green");
		final int apart = restaurant ? 6 : 5;
		for (final int[] c : floor) {
			if (Math.floorMod(c[0], apart) != 2 || Math.floorMod(c[2], apart) != 2 || !m.around(room, c, 2)) {
				continue;
			}
			m.set(c[0], c[1], c[2], Role.FIXTURE, "minecraft:dark_oak_fence", Side.STREET, "");
			m.set(c[0], c[1] + 1, c[2], Role.FIXTURE, restaurant ? "minecraft:white_carpet" : "minecraft:dark_oak_pressure_plate", Side.STREET, "");
			for (final Side side : Side.values()) {
				if (restaurant || side.dk != 0) {
					m.set(c[0] + side.di, c[1], c[2] + side.dk, Role.FIXTURE, "minecraft:dark_oak_stairs", side, "half=bottom,shape=straight");
				}
			}
		}
		if (restaurant) {
			m.along(room, floor, 9, 4, List.of(kit.bench()), 1, "", "");
		}
	}

	private void service(Room room, List<int[]> floor, String colour) {
		final int y = room.floor() + 1;
		for (final int wide : new int[]{9, 7, 5, 4}) {
			final int[] s = m.wallRun(floor, wide, (i, k, wall) -> {
				if (m.space(i + wall.di, y, k + wall.dk) != -1 || m.space(i + wall.di, y + 1, k + wall.dk) != -1) {
					return false;
				}
				for (int n = 0; n < 5; n++) {
					if (!m.free(i - n * wall.di, y, k - n * wall.dk) || !m.free(i - n * wall.di, y + 1, k - n * wall.dk) || m.space(i - n * wall.di, y - 1, k - n * wall.dk) != -1) {
						return false;
					}
				}
				return true;
			});
			if (s == null) {
				continue;
			}
			final Side wall = Side.values()[s[2]];
			final Side on = wall.right();
			final Side out = wall.opposite();
			final List<String> back = new ArrayList<>(List.of(COFFEE, BAKERY, COFFEE, SNACKS));
			for (int w = 0; w < wide; w++) {
				final int i = s[0] + w * on.di;
				final int k = s[1] + w * on.dk;
				m.set(i, y, k, Role.FIXTURE, "minecraft:barrel", out, "");
				m.set(i, y + 1, k, Role.FIXTURE, back.get(w % back.size()), out, "");
				if (w == wide - 1) {
					continue; // the way behind it
				}
				m.set(i + 2 * out.di, y, k + 2 * out.dk, Role.FIXTURE, w % 3 == 1 ? ATA + "shop_shelf_bakery" : kit.counter(), out, "");
			}
			boolean high = true;
			for (int w = 0; w < wide - 1 && high; w++) {
				for (int up = 1; up <= 4 && high; up++) {
					high = m.free(s[0] + w * on.di + 2 * out.di, y + up, s[1] + w * on.dk + 2 * out.dk) || up == 1 && m.piece(s[0] + w * on.di + 2 * out.di, y + 1, s[1] + w * on.dk + 2 * out.dk) == null;
				}
			}
			for (int w = 0; w < wide - 1 && high; w++) {
				final int i = s[0] + w * on.di + 2 * out.di;
				final int k = s[1] + w * on.dk + 2 * out.dk;
				for (int up = 1; up <= 2 && (w == 0 || w == wide - 2); up++) {
					m.set(i, y + up, k, Role.FIXTURE, "minecraft:dark_oak_fence", out, "");
				}
				m.set(i, y + 3, k, Role.FIXTURE, ATA + "shop_fascia_" + colour, out, "");
			}
			return;
		}
	}
}
