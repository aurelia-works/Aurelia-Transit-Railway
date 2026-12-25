package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.dwell.DwellTime;

import java.util.List;

/**
 * A waiting time as one slider, fine where it matters: half seconds up to half a minute, then ever larger steps to ten
 * minutes. The field under it takes any time MTR does, such as 1:23.5.
 */
final class WaitTime {

	/** Up to {@code until} seconds the slider goes in steps of {@code step} seconds. */
	private record Stretch(int until, double step) {
	}

	private static final List<Stretch> STRETCHES = List.of(new Stretch(30, 0.5), new Stretch(60, 2.5), new Stretch(120, 5), new Stretch(300, 15), new Stretch(600, 30));

	private long millis;
	private final TextFieldWidget exact;

	WaitTime(long millis) {
		this.millis = DwellTime.clamp(millis);
		exact = EditorRows.field(DwellTime.format(this.millis), 10, text -> DwellTime.parseMillis(text).ifPresent(typed -> this.millis = typed));
	}

	long millis() {
		return millis;
	}

	/** The time the slider shows at step {@code index}, counted from half a second. */
	private static long at(int index) {
		double seconds = 0.5;
		int left = index;
		for (final Stretch stretch : STRETCHES) {
			final int steps = (int) Math.round((stretch.until - seconds) / stretch.step);
			if (left <= steps) {
				return Math.round((seconds + left * stretch.step) * 1000);
			}
			left -= steps;
			seconds = stretch.until;
		}
		return DwellTime.MAX_MILLIS;
	}

	private static int last() {
		int last = 0;
		while (at(last) < DwellTime.MAX_MILLIS) {
			last++;
		}
		return last;
	}

	/** The step nearest to the time now. */
	private int index() {
		int index = 0;
		while (at(index) < millis) {
			index++;
		}
		return index > 0 && millis - at(index - 1) < at(index) - millis ? index - 1 : index;
	}

	List<Option> rows(String name, String help) {
		final int last = last();
		return List.of(
				Option.slider(0, last, 1, this::index, value -> {
					if ((int) value != index()) {
						millis = at((int) value);
						exact.setText(DwellTime.format(millis));
					}
				}, value -> Text.translatable(name, DwellTime.format((int) value == index() ? millis : at((int) value)))).help(help),
				EditorRows.row("gui.aurelia.edit.wait.exact", exact).help("gui.aurelia.edit.wait.exact.help"));
	}
}
