package org.mtr.aurelia.linebuilder;

import java.util.Collection;
import java.util.List;

/** Names for new stops, made up so that no real town is meant. Players change them on the dashboard. */
final class StopNames {

	private static final List<String> FIRST = List.of("Oak", "Mill", "Stone", "River", "Bright", "Fern", "Ash", "Lark", "Marsh", "Clover", "Fox", "Maple", "Silver", "West", "Amber", "Heron", "Willow", "High", "Copper", "Rose");
	private static final List<String> LAST = List.of("field", "brook", "bridge", "side", "water", "dale", "ford", "wood", "gate", "mere");

	private StopNames() {
	}

	/** The first name that no station has. */
	static String next(Collection<String> taken) {
		final int all = FIRST.size() * LAST.size();
		for (int i = 0; i < all; i++) {
			// steps through both lists at once, so neighbours on a line don't sound alike
			final String name = FIRST.get(i % FIRST.size()) + LAST.get((i + i / FIRST.size()) % LAST.size());
			if (taken.stream().noneMatch(name::equalsIgnoreCase)) {
				return name;
			}
		}
		return "Stop " + (taken.size() + 1);
	}
}
