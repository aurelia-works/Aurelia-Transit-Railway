package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.Station;
import org.mtr.core.data.StationExit;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.screen.EditStationScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A station: its name, colour and fare zone, and its exits with the places each one leads to. Saves like MTR's station
 * screen, when it closes.
 */
public final class StationEditorScreen extends AureliaListFrame<Object> {

	private static final Object STATION = "station";
	private static final Object NEW_EXIT = "new exit";

	private final Station station;
	private final Screen mtrScreen;
	private final TextFieldWidget name;
	private final TextFieldWidget zone;
	private final TextFieldWidget letter;
	private final TextFieldWidget number;
	private final TextFieldWidget destination;
	private final EditorRows.Colour colour;
	/** The destination being changed, or -1 while the field adds one. */
	private int chosen = -1;

	public StationEditorScreen(Station station, Screen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.station.title"), parent);
		this.station = station;
		this.mtrScreen = mtrScreen;
		name = EditorRows.field(station.getName(), 1024, text -> refreshList());
		zone = EditorRows.field(String.valueOf(station.getZone1()), 6, text -> text.matches("-?\\d*"), text -> {
		});
		letter = EditorRows.field("", 2, text -> text.matches("[A-Za-z]*"), this::upperCase);
		number = EditorRows.field("", 2, text -> text.matches("\\d*"), text -> {
		});
		destination = EditorRows.field("", 1024, text -> {
		});
		colour = new EditorRows.Colour(station.getColor(), value -> refreshList());
		picked = STATION;
	}

	@Override
	protected Text board() {
		return name.getText().isBlank() ? title : Text.literal(MtrBridge.displayName(name.getText()));
	}

	@Override
	protected List<PickList.Row<Object>> rows() {
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		rows.add(new PickList.Row<>(STATION, Text.translatable("gui.aurelia.edit.station.this"), Text.translatable("gui.aurelia.edit.station.this.detail"), 0xFF000000 | colour.value(), PickList.State.NONE));
		rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.edit.station.exits", exits().size())));
		for (final StationExit exit : exits()) {
			final List<String> places = exit.getDestinations();
			final Text detail = places.isEmpty() ? Text.translatable("gui.aurelia.edit.station.no_places")
					: Text.literal(MtrBridge.displayName(places.get(0)) + (places.size() > 1 ? "  (+" + (places.size() - 1) + ")" : ""));
			rows.add(new PickList.Row<>(exit, Text.translatable("gui.aurelia.edit.station.exit", exit.getName()), detail, 0, places.isEmpty() ? PickList.State.WARNING : PickList.State.NONE));
		}
		rows.add(PickList.Row.of(NEW_EXIT, Text.translatable("gui.aurelia.edit.station.new_exit"), Text.translatable("gui.aurelia.edit.station.new_exit.detail")));
		return rows;
	}

	@Override
	protected List<Option> options(Object item) {
		final List<Option> options = new ArrayList<>();
		if (item == STATION) {
			options.add(EditorRows.row("gui.aurelia.edit.name", name).help("gui.aurelia.edit.station.name.help"));
			options.addAll(colour.rows());
			options.add(EditorRows.row("gui.aurelia.edit.station.zone", zone).help("gui.aurelia.edit.station.zone.help"));
			options.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		} else if (item == NEW_EXIT) {
			options.add(EditorRows.row("gui.aurelia.edit.station.letter", letter).help("gui.aurelia.edit.station.letter.help"));
			options.add(EditorRows.row("gui.aurelia.edit.station.number", number).help("gui.aurelia.edit.station.letter.help"));
			options.add(Option.action("gui.aurelia.edit.station.add_exit", this::addExit).primary().enabled(() -> typedExit() != null));
		} else {
			exitOptions((StationExit) item, options);
		}
		return options;
	}

	private void exitOptions(StationExit exit, List<Option> options) {
		final List<String> places = exit.getDestinations();
		options.add(Option.heading("gui.aurelia.edit.station.places"));
		if (places.isEmpty()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.edit.station.places.none")).colour(AureliaPalette.TEXT_DIM));
		}
		for (int i = 0; i < places.size(); i++) {
			final int at = i;
			options.add(Option.action(() -> Text.literal((at + 1) + ". " + MtrBridge.displayName(places.get(at))), () -> choose(exit, chosen == at ? -1 : at))
					.help("gui.aurelia.edit.station.place.help").colour(at == chosen ? AureliaPalette.LINE_BUILD : AureliaPalette.TEXT));
		}
		options.add(Option.widget(() -> Text.translatable(chosen < 0 ? "gui.aurelia.edit.station.place_new" : "gui.aurelia.edit.station.place_change"), destination)
				.help("gui.aurelia.edit.station.place_new.help").wide());
		if (chosen < 0) {
			options.add(Option.action("gui.aurelia.edit.station.place_add", () -> {
				if (!destination.getText().isBlank()) {
					places.add(destination.getText());
					choose(exit, -1);
				}
			}).enabled(() -> !destination.getText().isBlank()));
		} else {
			options.add(Option.action("gui.aurelia.edit.station.place_save", () -> {
				if (!destination.getText().isBlank()) {
					places.set(chosen, destination.getText());
					choose(exit, -1);
				}
			}).tile());
			options.add(Option.action("gui.aurelia.edit.up", () -> move(exit, -1)).enabled(() -> chosen > 0).tile());
			options.add(Option.action("gui.aurelia.edit.down", () -> move(exit, 1)).enabled(() -> chosen < places.size() - 1).tile());
			options.add(Option.action("gui.aurelia.edit.remove", () -> {
				places.remove(chosen);
				choose(exit, -1);
			}).tile());
		}
		options.add(Option.heading("gui.aurelia.edit.station.this_exit"));
		options.add(EditorRows.row("gui.aurelia.edit.station.letter", letter).help("gui.aurelia.edit.station.letter.help"));
		options.add(EditorRows.row("gui.aurelia.edit.station.number", number).help("gui.aurelia.edit.station.letter.help"));
		options.add(Option.action("gui.aurelia.edit.station.rename", () -> rename(exit)).enabled(() -> typedExit() != null && !typedExit().equals(exit.getName())));
		options.add(Option.action("gui.aurelia.edit.station.remove_exit", () -> {
			station.getExits().remove(exit);
			pick(STATION);
		}).colour(AureliaPalette.DANGER));
	}

	@Override
	protected Text emptyText() {
		return Text.empty();
	}

	@Override
	protected Text pickText() {
		return Text.empty();
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() ? Text.translatable("gui.aurelia.edit.station.hint") : said;
	}

	@Override
	protected void pickedAnother(@Nullable Object before) {
		chosen = -1;
		destination.setText("");
		if (picked instanceof StationExit exit) {
			letter.setText(exit.getName().replaceAll("[^A-Za-z]", ""));
			number.setText(exit.getName().replaceAll("\\D", ""));
		} else if (picked == NEW_EXIT) {
			suggestExit();
		}
	}

	/** The next free number of the last letter in use, so adding the usual exit is one press. */
	private void suggestExit() {
		final List<StationExit> exits = exits();
		final String last = exits.isEmpty() ? "A" : exits.get(exits.size() - 1).getName().replaceAll("[^A-Za-z]", "");
		final String next = last.isEmpty() ? "A" : last;
		int free = 1;
		while (exit(next + free) != null) {
			free++;
		}
		letter.setText(next);
		number.setText(String.valueOf(free));
	}

	private void upperCase(String text) {
		final String upper = text.toUpperCase(Locale.ENGLISH);
		if (!upper.equals(text)) {
			letter.setText(upper);
		}
	}

	private ObjectArrayList<StationExit> exits() {
		return EditStationScreen.getStationExits(station, false);
	}

	@Nullable
	private StationExit exit(String exitName) {
		for (final StationExit exit : station.getExits()) {
			if (exit.getName().equals(exitName)) {
				return exit;
			}
		}
		return null;
	}

	/** The exit the two fields spell, such as "A1", or null. */
	@Nullable
	private String typedExit() {
		return letter.getText().isEmpty() || number.getText().isEmpty() ? null : letter.getText() + Integer.parseInt(number.getText());
	}

	private void addExit() {
		final String exitName = typedExit();
		if (exitName == null) {
			return;
		}
		StationExit exit = exit(exitName);
		if (exit == null) {
			exit = new StationExit();
			exit.setName(exitName);
			station.getExits().add(exit);
		}
		pick(exit);
	}

	/** A name that another exit has already joins the two, as in MTR. */
	private void rename(StationExit exit) {
		final String exitName = typedExit();
		if (exitName == null) {
			return;
		}
		final StationExit other = exit(exitName);
		if (other == null || other == exit) {
			exit.setName(exitName);
			pick(exit);
		} else {
			other.getDestinations().addAll(exit.getDestinations());
			station.getExits().remove(exit);
			pick(other);
		}
	}

	private void choose(StationExit exit, int at) {
		chosen = at;
		destination.setText(at < 0 ? "" : exit.getDestinations().get(at));
		refresh();
	}

	private void move(StationExit exit, int by) {
		final int to = chosen + by;
		if (to >= 0 && to < exit.getDestinations().size()) {
			Collections.swap(exit.getDestinations(), chosen, to);
			chosen = to;
			refresh();
		}
	}

	private void refreshList() {
		if (list != null) {
			list.set(rows(), picked);
		}
	}

	private void save() {
		station.setName(name.getText());
		station.setColor(colour.value());
		long fareZone;
		try {
			fareZone = Long.parseLong(zone.getText());
		} catch (NumberFormatException e) {
			fareZone = 0;
		}
		station.setZone1(fareZone);
		final Set<String> seen = new HashSet<>();
		final List<StationExit> twice = new ArrayList<>();
		station.getExits().forEach(exit -> {
			if (!seen.add(exit.getName())) {
				twice.add(exit);
			}
		});
		twice.forEach(station.getExits()::remove);
		MtrBridge.send(request -> request.addStation(station));
	}

	@Override
	public void close() {
		save();
		super.close();
	}
}
