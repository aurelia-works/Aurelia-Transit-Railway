package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.atr.mixin.EditDepotScreenAccessor;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.timetable.Timetable;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Route;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.EditDepotScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A depot, in three stops: what it takes to get trains running (lines, track path, trains), when they leave, and its name
 * and colour. It edits the same depot MTR's screen does and saves it the same way when it closes.
 */
public final class DepotWindowScreen extends AureliaFrame {

	private enum Tab {
		EDIT("gui.aurelia.depot_window.tab.edit"),
		TIMETABLE("gui.aurelia.depot_window.tab.timetable"),
		COLOUR("gui.aurelia.depot_window.tab.colour");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	private static final int DEFAULT_CRUISING_ALTITUDE = 256;
	private static Tab lastTab = Tab.EDIT;

	private final Depot depot;
	/** MTR's own screen for this depot; MTR's route picker goes back to it, and this window opens again in its place. */
	private final EditDepotScreen mtrScreen;
	private final boolean scheduleControls;
	private final boolean cruisingAltitude;
	private final TextFieldWidget name;
	private final TextFieldWidget altitude;
	private final EditorRows.Colour colour;
	private Tab tab = lastTab;
	private OptionList options;

	public DepotWindowScreen(Depot depot, EditDepotScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.depot_window.title"), parent);
		this.depot = depot;
		this.mtrScreen = mtrScreen;
		scheduleControls = ((EditDepotScreenAccessor) mtrScreen).atr$showScheduleControls();
		cruisingAltitude = ((EditDepotScreenAccessor) mtrScreen).atr$showCruisingAltitude();
		name = EditorRows.field(depot.getName(), 1024, text -> {
		});
		altitude = EditorRows.field(String.valueOf(depot.getCruisingAltitude()), 5, text -> text.matches("-?\\d*"), text -> {
		});
		colour = new EditorRows.Colour(depot.getColor(), value -> {
		});
		if (!scheduleControls && tab == Tab.TIMETABLE) {
			tab = Tab.EDIT;
		}
	}

	/** Dev only: the perf bench's screenshots open the window on a given tab ("EDIT", "COLOUR" or "TIMETABLE"). */
	public static void openOnTabForScreenshots(String name) {
		lastTab = Tab.valueOf(name);
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text board() {
		return Text.literal(MtrBridge.displayName(name.getText()));
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.depot_window.hint." + tab.name().toLowerCase(Locale.ROOT));
	}

	@Override
	protected List<Line> lines() {
		final List<Stop> stops = new ArrayList<>();
		for (final Tab each : Tab.values()) {
			if (each != Tab.TIMETABLE || scheduleControls) {
				stops.add(new Stop(Text.translatable(each.key), each == tab, () -> show(each)));
			}
		}
		return List.of(new Line(Text.translatable("gui.aurelia.depot_window.line"), AureliaPalette.LINE_BUILD, true, () -> show(Tab.EDIT), stops));
	}

	private void show(Tab next) {
		tab = next;
		lastTab = next;
		clearAndInit();
	}

	@Override
	protected void build() {
		options = addDrawableChild(new OptionList(body, accent()).set(options()));
	}

	private List<Option> options() {
		return switch (tab) {
			case EDIT -> running();
			case TIMETABLE -> timetable();
			case COLOUR -> looks();
		};
	}

	private List<Option> looks() {
		final List<Option> rows = new ArrayList<>();
		rows.add(EditorRows.row("gui.aurelia.edit.name", name).help("gui.aurelia.depot_window.name.help"));
		rows.addAll(colour.rows());
		rows.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		return rows;
	}

	private List<Option> running() {
		final List<Option> rows = new ArrayList<>();
		final boolean none = depot.getRouteIds().isEmpty();
		rows.add(Option.heading("gui.aurelia.depot_window.lines"));
		if (none) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.depot_window.no_lines")).colour(AureliaPalette.CAUTION));
		}
		int place = 0;
		for (final long routeId : depot.getRouteIds()) {
			final Route route = MinecraftClientData.getDashboardInstance().routeIdMap.get(routeId);
			if (route != null) {
				final int at = ++place;
				rows.add(Option.info(() -> Text.literal(at + ".  " + MtrBridge.displayName(route.getName()))));
			}
		}
		final Option choose = Option.action("gui.aurelia.depot_window.edit_instructions", this::openInstructions).help("gui.aurelia.depot_window.edit_instructions.help");
		rows.add(none ? choose.primary() : choose);
		rows.add(Option.heading("gui.aurelia.depot_window.path"));
		final Option refresh = Option.action("gui.aurelia.depot_window.refresh_path", this::refreshPath).help("gui.aurelia.depot_window.refresh_path.help");
		rows.add(none ? refresh : refresh.primary());
		rows.add(Option.info(this::pathStatus));
		rows.add(Option.heading("gui.aurelia.depot_window.trains"));
		rows.add(Option.action("gui.aurelia.depot_window.instant_deploy", () -> {
			save();
			MtrBridge.instantDeploy(depot);
		}).help("gui.aurelia.depot_window.instant_deploy.help").tile());
		rows.add(Option.action("gui.aurelia.depot_window.clear_vehicles", () -> {
			save();
			MtrBridge.clearVehicles(depot);
		}).help("gui.aurelia.depot_window.clear_vehicles.help").enabled(() -> scheduleControls).tile());
		if (scheduleControls && canRepeat()) {
			rows.add(Option.toggle("gui.aurelia.depot_window.repeat", depot::getRepeatInfinitely, () -> {
				depot.setRepeatInfinitely(!depot.getRepeatInfinitely());
				save();
				MtrBridge.regenerateDepots(List.of(depot));
			}).help("gui.aurelia.depot_window.repeat.help"));
		}
		if (cruisingAltitude) {
			rows.add(EditorRows.row("gui.aurelia.depot_window.altitude", altitude).help("gui.aurelia.depot_window.altitude.help"));
		}
		rows.add(Option.info(() -> Text.translatable(depot.savedRails.isEmpty() ? "gui.aurelia.depot_window.no_sidings" : "gui.aurelia.depot_window.sidings", depot.savedRails.size()))
				.colour(() -> depot.savedRails.isEmpty() ? AureliaPalette.CAUTION : AureliaPalette.TEXT_DIM));
		return rows;
	}

	/** MTR's own words for how the last path search went. */
	private Text pathStatus() {
		final Depot latest = MinecraftClientData.getDashboardInstance().depotIdMap.get(depot.getId());
		final String status = latest == null ? "" : EditDepotScreenAccessor.atr$pathStatus(latest).replace('|', '\n').replaceAll("\n{2,}", "\n").strip();
		return status.isEmpty() ? Text.translatable("gui.aurelia.depot_window.no_path") : Text.literal(status);
	}

	private List<Option> timetable() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.segments("gui.aurelia.depot_window.clock",
				List.of(Text.translatable("gui.aurelia.depot_window.minecraft_time"), Text.translatable("gui.aurelia.depot_window.real_time")),
				() -> depot.getUseRealTime() ? 1 : 0, pick -> setRealTime(pick == 1)).help("gui.aurelia.depot_window.clock.help"));
		if (depot.getUseRealTime()) {
			rows.add(Option.info(() -> {
				final List<Long> departures = MtrBridge.localDepartures(depot);
				return departures.isEmpty() ? Text.translatable("gui.aurelia.depot_window.no_departures")
						: Text.translatable("gui.aurelia.depot_window.departures", departures.size(), Timetable.format(departures.get(0)), Timetable.format(departures.get(departures.size() - 1)));
			}));
			rows.add(Option.action("gui.aurelia.depot_window.edit_departures", () -> {
				save();
				client.setScreen(new DepartureEditorScreen(this, depot));
			}).primary());
		} else {
			rows.add(Option.slider(-1, Timetable.MAX_FREQUENCY, 1, this::everyHour, value -> {
				if (value >= 0) {
					fillHours((int) value);
				}
			}, value -> Text.translatable("gui.aurelia.depot_window.all_hours", value < 0 ? Text.translatable("gui.aurelia.depot_window.mixed") : perHour((int) value)))
					.released(this::save).help("gui.aurelia.depot_window.per_hour.help"));
			for (int i = 0; i < 24; i++) {
				final int hour = i;
				rows.add(Option.slider(0, Timetable.MAX_FREQUENCY, 1, () -> depot.getFrequency(hour), value -> depot.setFrequency(hour, (int) value),
						value -> Text.literal(String.format(Locale.ROOT, "%02d:00: ", hour) + perHour((int) value).getString()))
						.released(() -> {
							// MTR's shift-drag: one hour's value for the whole day
							if (hasShiftDown()) {
								fillHours((int) depot.getFrequency(hour));
							}
							save();
						}).help("gui.aurelia.depot_window.per_hour.help"));
			}
		}
		rows.add(Option.action("gui.aurelia.depot_window.reset", () -> {
			// MTR's Reset: every hour to none and every timed departure gone
			fillHours(0);
			depot.getRealTimeDepartures().clear();
			save();
		}).help("gui.aurelia.depot_window.reset.tooltip").colour(AureliaPalette.DANGER));
		return rows;
	}

	/** The value every hour has, or -1 when they differ. */
	private double everyHour() {
		for (int hour = 1; hour < 24; hour++) {
			if (depot.getFrequency(hour) != depot.getFrequency(0)) {
				return -1;
			}
		}
		return depot.getFrequency(0);
	}

	private void fillHours(int frequency) {
		for (int hour = 0; hour < 24; hour++) {
			depot.setFrequency(hour, frequency);
		}
	}

	/** MTR's quarter steps of trains per Minecraft hour (50 real seconds) and the wait between them: "2.5 · 20 s". */
	private static Text perHour(int quarters) {
		final double perHour = quarters / 4.0;
		return perHour == 0 ? Text.translatable("gui.aurelia.depot_window.no_trains")
				: Text.translatable("gui.aurelia.depot_window.per_hour", trim(perHour), trim(50 / perHour));
	}

	private static String trim(double value) {
		return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
	}

	private void setRealTime(boolean realTime) {
		depot.setUseRealTime(realTime);
		save();
		options.set(options());
	}

	/** MTR's rule: a depot's trains can loop for ever when its first route starts where its last route ends. */
	private boolean canRepeat() {
		if (depot.routes.isEmpty()) {
			return false;
		}
		final Route first = MinecraftClientData.getDashboardInstance().routeIdMap.get(Utilities.getElement(depot.routes, 0).getId());
		final Route last = MinecraftClientData.getDashboardInstance().routeIdMap.get(Utilities.getElement(depot.routes, -1).getId());
		return first != null && last != null && !first.getRoutePlatforms().isEmpty() && !last.getRoutePlatforms().isEmpty()
				&& Utilities.getElement(first.getRoutePlatforms(), 0).getPlatform().getId() == Utilities.getElement(last.getRoutePlatforms(), -1).getPlatform().getId();
	}

	private void openInstructions() {
		save();
		final ObjectArrayList<DashboardListItem> routes = new ObjectArrayList<>(MinecraftClientData.getFilteredDataSet(depot.getTransportMode(), MinecraftClientData.getDashboardInstance().routes));
		Collections.sort(routes);
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(
				new DashboardListSelectorScreen(new ObjectImmutableList<>(routes), depot.getRouteIds(), false, true, mtrScreen)));
	}

	private void refreshPath() {
		save();
		EditDepotScreenAccessor.atr$generationStartTimes().put(depot.getId(), System.currentTimeMillis());
		MtrBridge.regenerateDepots(List.of(depot));
	}

	private void save() {
		depot.setName(name.getText());
		depot.setColor(colour.value());
		depot.setRepeatInfinitely(depot.getRepeatInfinitely() && scheduleControls && canRepeat());
		if (cruisingAltitude) {
			try {
				depot.setCruisingAltitude(Integer.parseInt(altitude.getText()));
			} catch (NumberFormatException e) {
				depot.setCruisingAltitude(DEFAULT_CRUISING_ALTITUDE);
			}
		}
		MtrBridge.send(request -> request.addDepot(depot));
	}

	@Override
	public void close() {
		save();
		super.close();
	}
}
