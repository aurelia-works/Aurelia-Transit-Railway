package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.timetable.Timetable;
import org.mtr.core.data.Depot;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * Builds a depot's departures in bulk, three ways: clock times (even service, rest periods, shifting, "times at the first
 * station"), MTR's trains-per-hour mode (a gap for a range of hours), and loops that "repeat indefinitely" (trains spread
 * evenly round the loop). Nothing is sent until Save.
 */
public final class DepartureEditorScreen extends AureliaListFrame<Depot> {

	private enum Way {TIMED, HOURLY, LOOP}

	private final TextFieldWidget firstField = time("06:00");
	private final TextFieldWidget lastField = time("23:30");
	private final TextFieldWidget gapField = count("10");
	private final TextFieldWidget travelField = count("0");
	private final TextFieldWidget restFromField = time("01:00");
	private final TextFieldWidget restToField = time("05:00");
	private final TextFieldWidget shiftField = count("5");
	private final TextFieldWidget hourFromField = time("06:00");
	private final TextFieldWidget hourToField = time("23:00");
	private final TextFieldWidget hourGapField = count("15");
	private final TextFieldWidget loopFirstField = time("06:00");
	private final TextFieldWidget trainsField = count("3");
	private final TextFieldWidget roundTripField = count("24");
	private AureliaButton save;

	private Way way = Way.TIMED;
	private List<Long> pending = new ArrayList<>();
	private int[] pendingFrequencies = new int[24];
	private boolean dirty;

	public DepartureEditorScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.departures.title"), parent);
	}

	/** Opened from a depot: that depot is picked. */
	public DepartureEditorScreen(Screen parent, Depot depot) {
		this(parent);
		picked = depot;
		load();
	}

	private static TextFieldWidget time(String value) {
		return EditorRows.field(value, 8, text -> {
		});
	}

	private static TextFieldWidget count(String value) {
		return EditorRows.field(value, 4, text -> {
		});
	}

	@Override
	protected List<PickList.Row<Depot>> rows() {
		return MtrBridge.dashboardData().depots.stream()
				.filter(depot -> !depot.getTransportMode().continuousMovement)
				.sorted(Comparator.comparing(depot -> MtrBridge.displayName(depot.getName()).toLowerCase(Locale.ROOT)))
				.map(NetworkRows::depot).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.departures.no_depots");
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.departures.pick");
	}

	@Override
	protected void pickedAnother(@Nullable Depot before) {
		final boolean lost = dirty && before != null;
		load();
		if (lost) {
			say(Text.translatable("gui.aurelia.departures.discarded", MtrBridge.displayName(before.getName())), PickList.State.WARNING);
		}
	}

	/** Reads how the picked depot runs now and opens on that way. */
	private void load() {
		dirty = false;
		pending = picked == null ? new ArrayList<>() : MtrBridge.localDepartures(picked);
		pendingFrequencies = new int[24];
		if (picked != null) {
			for (int hour = 0; hour < 24; hour++) {
				pendingFrequencies[hour] = (int) picked.getFrequency(hour);
			}
			way = picked.getRepeatInfinitely() ? Way.LOOP : picked.getUseRealTime() ? Way.TIMED : Way.HOURLY;
		}
	}

	@Override
	protected void buildFooter() {
		save = foot(Text.translatable("gui.aurelia.departures.save"), true, this::save);
		save.active = canSave();
	}

	@Override
	public void tick() {
		super.tick();
		save.active = canSave();
	}

	private boolean canSave() {
		return picked != null && MtrBridge.canEdit() && (dirty || (way == Way.HOURLY) == picked.getUseRealTime());
	}

	@Override
	protected List<Option> options(Depot depot) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.segments("gui.aurelia.departures.way",
				List.of(Text.translatable("gui.aurelia.departures.tab.timed"), Text.translatable("gui.aurelia.departures.tab.hourly"), Text.translatable("gui.aurelia.departures.tab.loop")),
				() -> way.ordinal(), pick -> {
			way = Way.values()[pick];
			refreshDetails();
		}).help("gui.aurelia.departures.way.help"));
		options.add(Option.info(() -> Text.translatable(depot.getRepeatInfinitely() ? "gui.aurelia.departures.mode_loop" : depot.getUseRealTime() ? "gui.aurelia.departures.mode_timed" : "gui.aurelia.departures.mode_hourly"))
				.colour(AureliaPalette.TEXT_DIM));
		options.add(Option.info(this::summary).colour(() -> dirty ? AureliaPalette.CAUTION : AureliaPalette.TEXT));
		switch (way) {
			case TIMED -> timed(options);
			case HOURLY -> hourly(options);
			case LOOP -> loop(options);
		}
		if (way != Way.HOURLY && !pending.isEmpty()) {
			options.add(Option.heading("gui.aurelia.departures.times"));
			final StringBuilder times = new StringBuilder();
			for (int i = 0; i < pending.size() && i < 120; i++) {
				times.append(Timetable.format(pending.get(i))).append("   ");
			}
			options.add(Option.info(() -> Text.literal(times.toString().strip())).colour(AureliaPalette.TEXT_DIM));
		}
		return options;
	}

	private static Option field(String label, TextFieldWidget field) {
		return EditorRows.row("gui.aurelia.departures.label." + label, field);
	}

	private Option edit(String key, Runnable press) {
		return Option.action("gui.aurelia.departures." + key, () -> {
			press.run();
			refreshDetails();
		}).enabled(MtrBridge::canEdit);
	}

	private void timed(List<Option> options) {
		options.add(Option.heading("gui.aurelia.departures.add_heading"));
		options.add(field("from", firstField).help("gui.aurelia.departures.time.help"));
		options.add(field("to", lastField).help("gui.aurelia.departures.time.help"));
		options.add(field("every", gapField));
		options.add(field("travel", travelField).help("gui.aurelia.departures.travel.help"));
		options.add(edit("add", () -> generate(false)).tile());
		options.add(edit("replace", () -> generate(true)).tile());
		options.add(Option.heading("gui.aurelia.departures.rest_heading"));
		options.add(field("from", restFromField));
		options.add(field("to", restToField));
		options.add(edit("rest", this::rest));
		options.add(Option.heading("gui.aurelia.departures.shift_heading"));
		options.add(field("shift", shiftField));
		options.add(edit("earlier", () -> shift(-1)).tile());
		options.add(edit("later", () -> shift(1)).tile());
	}

	private void hourly(List<Option> options) {
		options.add(Option.heading("gui.aurelia.departures.hourly_heading"));
		options.add(field("from", hourFromField));
		options.add(field("to", hourToField));
		options.add(field("every", hourGapField).help("gui.aurelia.departures.hourly.help"));
		options.add(edit("hourly", this::setHours).tile());
		options.add(edit("no_trains", this::clearHours).tile());
		options.add(Option.heading("gui.aurelia.departures.times"));
		for (int line = 0; line < 8; line++) {
			final int first = line * 3;
			options.add(Option.info(() -> {
				final StringBuilder text = new StringBuilder();
				for (int hour = first; hour < first + 3; hour++) {
					final long gap = Timetable.gapForFrequency(pendingFrequencies[hour]);
					text.append(String.format(Locale.ROOT, "%02dh %-7s", hour, gap == 0 ? "—" : Math.round(gap / 60000.0) + " min"));
				}
				return Text.literal(text.toString());
			}).colour(AureliaPalette.TEXT_DIM));
		}
	}

	private void loop(List<Option> options) {
		options.add(Option.heading("gui.aurelia.departures.loop_heading"));
		options.add(field("first", loopFirstField).help("gui.aurelia.departures.time.help"));
		options.add(field("trains", trainsField));
		options.add(field("round_trip", roundTripField).help("gui.aurelia.departures.round_trip.help"));
		options.add(edit("space", this::spaceEvenly));
	}

	/** What Save would send. */
	private Text summary() {
		if (way == Way.HOURLY) {
			int hours = 0;
			for (final int frequency : pendingFrequencies) {
				hours += frequency > 0 ? 1 : 0;
			}
			return Text.translatable("gui.aurelia.departures.hours_running", hours);
		}
		return pending.isEmpty() ? Text.translatable("gui.aurelia.departures.none")
				: Text.translatable("gui.aurelia.departures.summary", pending.size(), Timetable.format(pending.get(0)), Timetable.format(pending.get(pending.size() - 1)), minutesText(Timetable.longestGap(pending)));
	}

	private void invalid() {
		say(Text.translatable("gui.aurelia.departures.invalid"), PickList.State.FAULT);
	}

	private void generate(boolean replace) {
		final OptionalLong first = Timetable.parseTime(firstField.getText());
		final OptionalLong last = Timetable.parseTime(lastField.getText());
		final OptionalLong gap = Timetable.parseMinutes(gapField.getText());
		final long travel = parseTravel();
		if (first.isEmpty() || last.isEmpty() || gap.isEmpty() || travel < 0) {
			invalid();
			return;
		}
		// Times typed are for the first station when a travel time is set; the depot departs that much earlier.
		final List<Long> generated = Timetable.departuresForFirstStation(Timetable.generate(first.getAsLong(), last.getAsLong(), gap.getAsLong()), travel);
		pending = replace ? Timetable.normalise(generated) : Timetable.merge(pending, generated);
		changed(Text.translatable("gui.aurelia.departures.generated", generated.size()));
	}

	private long parseTravel() {
		final String text = travelField.getText().strip();
		if (text.isEmpty() || text.equals("0")) {
			return 0;
		}
		final OptionalLong travel = Timetable.parseMinutes(text);
		return travel.isPresent() ? travel.getAsLong() : -1;
	}

	private void rest() {
		final OptionalLong from = Timetable.parseTime(restFromField.getText());
		final OptionalLong to = Timetable.parseTime(restToField.getText());
		if (from.isEmpty() || to.isEmpty()) {
			invalid();
			return;
		}
		final int before = pending.size();
		pending = Timetable.removeBetween(pending, from.getAsLong(), to.getAsLong());
		changed(Text.translatable("gui.aurelia.departures.rested", before - pending.size()));
	}

	private void shift(int direction) {
		final OptionalLong delta = Timetable.parseMinutes(shiftField.getText());
		if (delta.isEmpty()) {
			invalid();
			return;
		}
		pending = Timetable.shift(pending, direction * delta.getAsLong());
		changed(Text.translatable("gui.aurelia.departures.shifted"));
	}

	private void spaceEvenly() {
		final OptionalLong first = Timetable.parseTime(loopFirstField.getText());
		final OptionalLong roundTrip = Timetable.parseMinutes(roundTripField.getText());
		int trains;
		try {
			trains = Integer.parseInt(trainsField.getText().strip());
		} catch (NumberFormatException e) {
			trains = 0;
		}
		if (first.isEmpty() || roundTrip.isEmpty() || trains < 1 || trains > 100) {
			invalid();
			return;
		}
		pending = Timetable.evenlySpaced(first.getAsLong(), roundTrip.getAsLong(), trains);
		changed(Text.translatable("gui.aurelia.departures.spaced", trains, minutesText(roundTrip.getAsLong() / trains)));
	}

	/** Hours from the first to the last (whole hours, may pass midnight) get the gap; the others keep their value. */
	private void setHours() {
		final OptionalLong from = Timetable.parseTime(hourFromField.getText());
		final OptionalLong to = Timetable.parseTime(hourToField.getText());
		final OptionalLong gap = Timetable.parseMinutes(hourGapField.getText());
		if (from.isEmpty() || to.isEmpty() || gap.isEmpty()) {
			invalid();
			return;
		}
		final int frequency = Timetable.frequencyForGap(gap.getAsLong());
		final int[] range = fillHours(from.getAsLong(), to.getAsLong(), frequency);
		changed(Text.translatable("gui.aurelia.departures.hours_set", range[0], range[1], minutesText(Timetable.gapForFrequency(frequency))));
	}

	private void clearHours() {
		final OptionalLong from = Timetable.parseTime(hourFromField.getText());
		final OptionalLong to = Timetable.parseTime(hourToField.getText());
		if (from.isEmpty() || to.isEmpty()) {
			invalid();
			return;
		}
		final int[] range = fillHours(from.getAsLong(), to.getAsLong(), 0);
		changed(Text.translatable("gui.aurelia.departures.hours_cleared", range[0], range[1]));
	}

	private int[] fillHours(long from, long to, int frequency) {
		final int firstHour = (int) (from / 3_600_000);
		final int lastHour = (int) (to / 3_600_000);
		for (int i = 0; i < 24; i++) {
			final int hour = (firstHour + i) % 24;
			pendingFrequencies[hour] = frequency;
			if (hour == lastHour) {
				break;
			}
		}
		return new int[]{firstHour, lastHour};
	}

	/** "15 min", "7.5 min", "22 h 3 min". */
	private static String minutesText(long millis) {
		final long seconds = Math.round(millis / 1000.0);
		if (seconds >= 3600) {
			final long minutes = seconds / 60;
			return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min");
		}
		return seconds % 60 == 0 ? seconds / 60 + " min" : String.format(Locale.ROOT, "%.1f min", seconds / 60.0);
	}

	private void changed(Text message) {
		dirty = true;
		say(message, PickList.State.OK);
	}

	private void save() {
		if (!canSave()) {
			return;
		}
		if (way == Way.HOURLY) {
			MtrBridge.saveFrequencies(picked, pendingFrequencies);
			say(Text.translatable("gui.aurelia.departures.saved_hourly"), PickList.State.OK);
		} else {
			MtrBridge.saveDepartures(picked, pending);
			say(Text.translatable("gui.aurelia.departures.saved_timed", pending.size()), PickList.State.OK);
		}
		dirty = false;
		refresh();
	}
}
