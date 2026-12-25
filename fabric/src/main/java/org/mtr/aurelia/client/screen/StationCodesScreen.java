package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.codes.StationCodes;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Number the stations of a route (JR East style "JY17"). Codes are added as the last '|' parts of the station name, so
 * MTR's own signs and maps show them.
 */
public final class StationCodesScreen extends AureliaListFrame<Route> {

	private final TextFieldWidget prefixField = field("prefix", "JY", 4);
	private final TextFieldWidget startField = field("start", "1", 5);
	private final TextFieldWidget stepField = field("step", "1", 5);
	private final TextFieldWidget digitsField = field("digits", "2", 1);
	private final List<Station> stations = new ArrayList<>();
	private final List<String> newNames = new ArrayList<>();
	@Nullable
	private Text problem;

	public StationCodesScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.codes.title"), parent);
	}

	private TextFieldWidget field(String key, String value, int maxLength) {
		final TextFieldWidget field = field(Text.translatable("gui.aurelia.codes." + key), maxLength);
		field.setText(value);
		field.setChangedListener(text -> preview());
		return field;
	}

	@Override
	protected List<PickList.Row<Route>> rows() {
		return MtrBridge.dashboardData().routes.stream().sorted(Comparator.comparing(route -> MtrBridge.displayName(route.getName()).toLowerCase(Locale.ROOT))).map(NetworkRows::route).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.stops.no_routes");
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.codes.pick");
	}

	@Override
	protected void pickedAnother(@Nullable Route before) {
		stations.clear();
		if (picked != null) {
			// Each station once, in route order (a loop's return visit is not numbered twice).
			final Set<Station> ordered = new LinkedHashSet<>();
			for (final RoutePlatformData data : picked.getRoutePlatforms()) {
				if (data.platform != null && data.platform.area != null) {
					ordered.add(data.platform.area);
				}
			}
			stations.addAll(ordered);
		}
		preview();
	}

	@Override
	protected List<Option> options(Route route) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.codes.prefix"), prefixField).help("gui.aurelia.codes.prefix.tooltip"));
		options.add(Option.action(() -> Text.translatable("gui.aurelia.codes.apply", stations.size()), this::apply).primary()
				.enabled(() -> MtrBridge.canEdit() && !newNames.isEmpty()));
		options.add(Option.info(this::previewText).colour(() -> problem == null ? AureliaPalette.TEXT : AureliaPalette.DANGER));
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.codes.start"), startField).advanced());
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.codes.step"), stepField).advanced());
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.codes.digits"), digitsField).advanced());
		options.add(Option.action("gui.aurelia.codes.remove", this::remove).advanced().enabled(this::canRemove));
		return options;
	}

	/** On field edits and route choice only. */
	private void preview() {
		newNames.clear();
		problem = null;
		final String prefix = StationCodes.normalisePrefix(prefixField.getText());
		final Integer start = parseInt(startField.getText());
		final Integer step = parseInt(stepField.getText());
		final Integer digits = parseInt(digitsField.getText());
		if (prefix == null) {
			problem = Text.translatable("gui.aurelia.codes.bad_prefix");
		} else if (start == null || step == null || digits == null || digits < 1 || digits > 4 || step == 0) {
			problem = Text.translatable("gui.aurelia.codes.bad_numbers");
		} else if (!stations.isEmpty()) {
			final List<String> codes = StationCodes.number(prefix, stations.size(), start, step, digits);
			if (codes.isEmpty()) {
				problem = Text.translatable("gui.aurelia.codes.out_of_range");
			} else {
				for (int i = 0; i < stations.size(); i++) {
					newNames.add(StationCodes.withCode(stations.get(i).getName(), codes.get(i)));
				}
			}
		}
	}

	/** What the stations will be called, one a line. */
	private Text previewText() {
		if (problem != null) {
			return problem;
		}
		final StringBuilder lines = new StringBuilder();
		for (int i = 0; i < newNames.size(); i++) {
			// the code first: a long name is wrapped under it, not cut
			final List<String> codes = StationCodes.codesOf(newNames.get(i));
			lines.append(i == 0 ? "" : "\n").append(codes.get(codes.size() - 1)).append("  ").append(MtrBridge.displayName(stations.get(i).getName().split("\\|")[0]));
		}
		return newNames.isEmpty() ? Text.translatable("gui.aurelia.codes.no_stations") : Text.literal(lines.toString());
	}

	private static Integer parseInt(String text) {
		try {
			return Integer.parseInt(text.strip());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private boolean canRemove() {
		final String prefix = StationCodes.normalisePrefix(prefixField.getText());
		return MtrBridge.canEdit() && prefix != null && stations.stream().anyMatch(station -> StationCodes.codesOf(station.getName()).stream().anyMatch(code -> prefix.equals(StationCodes.prefixOf(code))));
	}

	private void apply() {
		if (!MtrBridge.canEdit() || newNames.size() != stations.size()) {
			return;
		}
		final List<Station> changed = new ArrayList<>();
		for (int i = 0; i < stations.size(); i++) {
			if (!stations.get(i).getName().equals(newNames.get(i))) {
				stations.get(i).setName(newNames.get(i));
				changed.add(stations.get(i));
			}
		}
		send(changed, "gui.aurelia.codes.applied");
	}

	private void remove() {
		final String prefix = StationCodes.normalisePrefix(prefixField.getText());
		if (!MtrBridge.canEdit() || prefix == null) {
			return;
		}
		final List<Station> changed = new ArrayList<>();
		for (final Station station : stations) {
			final String renamed = StationCodes.withoutCodes(station.getName(), prefix);
			if (!renamed.equals(station.getName())) {
				station.setName(renamed);
				changed.add(station);
			}
		}
		send(changed, "gui.aurelia.codes.removed");
	}

	private void send(List<Station> changed, String key) {
		if (!changed.isEmpty()) {
			MtrBridge.send(request -> changed.forEach(request::addStation));
		}
		preview();
		say(Text.translatable(key, changed.size()), PickList.State.OK);
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && picked != null ? Text.translatable("gui.aurelia.codes.help") : said;
	}
}
