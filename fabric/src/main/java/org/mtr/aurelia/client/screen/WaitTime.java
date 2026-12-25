package org.mtr.aurelia.client.screen;

import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.Option;

import java.util.List;
import java.util.Locale;

/**
 * A waiting time as MTR's two sliders: minutes, and seconds in halves. Kept to MTR's rules: at least half a second and at
 * most ten minutes.
 */
final class WaitTime {

	private static final int MAX_MINUTES = 10;
	private static final int HALVES_PER_MINUTE = 120;

	private int minutes;
	private int halves;

	WaitTime(long millis) {
		minutes = (int) Math.min(MAX_MINUTES, millis / 60_000);
		halves = (int) (millis / 500 % HALVES_PER_MINUTE);
		limit();
	}

	long millis() {
		return minutes * 60_000L + halves * 500L;
	}

	private void limit() {
		if (minutes == MAX_MINUTES) {
			halves = 0;
		} else if (minutes == 0 && halves == 0) {
			halves = 1;
		}
	}

	List<Option> rows(String help) {
		return List.of(
				Option.slider(0, MAX_MINUTES, 1, () -> minutes, value -> {
					minutes = (int) value;
					limit();
				}, value -> Text.translatable("gui.aurelia.edit.minutes", (int) value)).help(help),
				Option.slider(0, HALVES_PER_MINUTE - 1, 1, () -> halves, value -> {
					halves = (int) value;
					limit();
				}, value -> Text.translatable("gui.aurelia.edit.seconds", value % 2 == 0 ? String.valueOf((int) value / 2) : String.format(Locale.ROOT, "%.1f", value / 2))).help(help));
	}
}
