package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.mtr.atr.mixin.EditDepotScreenAccessor;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrackGapClient;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.timetable.Timetable;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.EditDepotScreen;
import org.mtr.mod.screen.SidingScreen;
import org.mtr.mod.screen.VehicleSelectorScreen;

import javax.annotation.Nullable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * A depot at work on one page: its trains, the lines they run, when they leave, and whether they do. The timetable opens
 * from its picture there. It edits the same depot MTR's screen does and saves it the same way when it closes.
 */
public final class DepotWindowScreen extends AureliaFrame {

	private enum Tab {EDIT, TIMETABLE}

	private static final int DEFAULT_CRUISING_ALTITUDE = 256;
	private static final int STATE = 27;
	/** Trains an hour are in quarters; two an hour is what a quick choice starts from. */
	private static final int TWO_AN_HOUR = 8;
	/** MTR's fastest rail, 300 km/h, in blocks a second. */
	private static final double TOP_SPEED = 300 / 3.6;
	/** Faults that other lines cure, not another search. */
	private static final Set<String> LINE_PROBLEMS = Set.of("two_platforms", "route_too_short", "route_deleted_platform");
	/** Faults the steps before the path already show. */
	private static final Set<String> STEP_PROBLEMS = Set.of("no_sidings", "sidings_without_train", "no_routes", "no_departures", "never_generated");
	/** After this long without an answer the player may ask again. */
	private static final long SEARCH_MILLIS = 60_000;
	private static Tab firstTab = Tab.EDIT;

	private final Depot depot;
	/** MTR's own screen for this depot; MTR's route picker goes back to it, and this window opens again in its place. */
	private final EditDepotScreen mtrScreen;
	private final boolean scheduleControls;
	private final boolean cruisingAltitude;
	private final TextFieldWidget name;
	private final TextFieldWidget altitude;
	private final EditorRows.Colour colour;
	private Tab tab = firstTab;
	private OptionList options;
	@Nullable
	private DayChart chart;
	/** Trains an hour, typed: for the hour last pressed in the chart. */
	private final TextFieldWidget typed;
	/** What a quick choice fills the hours with: the last number of trains the player drew or typed. */
	private int level;
	private Box typedRow = new Box(0, 0, 0, 0);
	/** The footer's green button, and what the plain buttons say when the pointer is on them. */
	private final Map<AureliaButton, String> tips = new LinkedHashMap<>();
	/** When the player asked for a path, until the server has answered. */
	private long searchingSince;
	private long lastGenerated;
	@Nullable
	private String shownState;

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
		typed = EditorRows.field("", 4, text -> text.matches("\\d{0,2}(\\.\\d{0,2})?"), this::typed);
		if (!scheduleControls) {
			tab = Tab.EDIT;
		}
		firstTab = Tab.EDIT;
	}

	/** Dev only: the perf bench's screenshots open the window on a given tab ("EDIT" or "TIMETABLE"). */
	public static void openOnTabForScreenshots(String name) {
		firstTab = Tab.valueOf(name);
	}

	@Override
	protected int accent() {
		return 0xFF000000 | colour.value();
	}

	@Override
	protected Text board() {
		return name.getText().isBlank() ? title : Text.literal(MtrBridge.displayName(name.getText()));
	}

	@Override
	protected Text hint() {
		for (final Map.Entry<AureliaButton, String> tip : tips.entrySet()) {
			if (tip.getKey().isHovered()) {
				return Text.translatable(tip.getValue());
			}
		}
		if (tab == Tab.EDIT) {
			// the strip above says why; here only what did not fit there
			final Text why = state().why;
			return textRenderer.getWidth(why) > body.w() - 28 ? why : Text.translatable("gui.aurelia.depot_window.hint.edit");
		} else if (depot.getUseRealTime()) {
			return Text.translatable("gui.aurelia.depot_window.hint.real_time");
		}
		final Text needs = chart.isHovered() || trainsNeeded() > trainsHere() ? needs() : null;
		return needs == null ? Text.translatable("gui.aurelia.depot_window.hint.timetable") : needs;
	}

	@Override
	protected int hintColour() {
		return tab == Tab.TIMETABLE && !depot.getUseRealTime() && trainsNeeded() > trainsHere() ? AureliaPalette.CAUTION : super.hintColour();
	}

	/** What the shown hour asks of the depot, or null when nothing can be said about it yet. */
	@Nullable
	private Text needs() {
		final long needed = trainsNeeded();
		if (needed == 0) {
			return null;
		}
		final String wait = apart(depot.getFrequency(shownHour()));
		final long here = trainsHere();
		return here == 0 ? Text.translatable("gui.aurelia.depot_window.needs.none") : needed > here ? Text.translatable("gui.aurelia.depot_window.needs.more", wait, needed, here)
				: Text.translatable("gui.aurelia.depot_window.needs", wait, needed);
	}

	/**
	 * The fewest trains that can keep up the shown hour: a run lasts at least its waits at the stops and the straight way
	 * between them at the highest speed. The real run is longer, but only the server knows it.
	 */
	private long trainsNeeded() {
		final double frequency = depot.getFrequency(shownHour());
		double seconds = 0;
		Position from = null;
		for (final long routeId : depot.getRouteIds()) {
			final Route route = MinecraftClientData.getDashboardInstance().routeIdMap.get(routeId);
			if (route != null) {
				for (final RoutePlatformData stop : route.getRoutePlatforms()) {
					if (stop.platform != null) {
						final Position at = stop.platform.getMidPosition();
						seconds += stop.platform.getDwellTime() / 1000D + (from == null ? 0 : Math.hypot(at.getX() - from.getX(), at.getZ() - from.getZ()) / TOP_SPEED);
						from = at;
					}
				}
			}
		}
		return frequency <= 0 || seconds <= 0 ? 0 : (long) Math.max(1, Math.ceil(seconds * frequency / 200));
	}

	/** How many trains the sidings may send out at once. */
	private long trainsHere() {
		long trains = 0;
		for (final Siding siding : depot.savedRails) {
			if (!siding.getVehicleCars().isEmpty()) {
				if (siding.getIsUnlimited()) {
					return Long.MAX_VALUE;
				}
				trains += Math.max(0, siding.getMaxVehicles());
			}
		}
		return trains;
	}

	@Override
	protected Text closeText() {
		return tab == Tab.TIMETABLE ? ScreenTexts.BACK : super.closeText();
	}

	private void show(Tab next) {
		tab = next;
		clearAndInit();
	}

	@Override
	protected void build() {
		tips.clear();
		final DayChart before = chart;
		chart = null;
		if (tab == Tab.TIMETABLE) {
			timetable(before);
		} else {
			options = addDrawableChild(new OptionList(body.top(body.h() - STATE - 3), AureliaPalette.LINE_BUILD).set(running()));
			fix();
		}
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		if (tab == Tab.EDIT) {
			drawState(context, new Box(body.x(), body.bottom() - STATE, body.w(), STATE));
		} else if (chart != null && !depot.getUseRealTime()) {
			final int hour = shownHour();
			final int textY = typedRow.y() + 4;
			context.drawText(textRenderer, String.format(Locale.ROOT, "%02d:00", hour), typedRow.x(), textY, AureliaPalette.TEXT, false);
			final int value = (int) depot.getFrequency(hour);
			final int left = typed.getX() + typed.getWidth() + 5;
			context.drawText(textRenderer, OptionList.fitted(textRenderer, (value == 0 ? Text.translatable("gui.aurelia.depot_window.hour.none") : Text.translatable("gui.aurelia.depot_window.hour", apart(value))).getString(), typedRow.right() - left), left, textY, value == 0 ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT, false);
		} else if (chart != null) {
			final List<Long> departures = MtrBridge.localDepartures(depot);
			final Text text = departures.isEmpty() ? Text.translatable("gui.aurelia.depot_window.no_departures")
					: Text.translatable("gui.aurelia.depot_window.departures", departures.size(), Timetable.format(departures.get(0)), Timetable.format(departures.get(departures.size() - 1)));
			context.drawText(textRenderer, OptionList.fitted(textRenderer, text.getString(), typedRow.w()), typedRow.x(), typedRow.y() + 4, AureliaPalette.TEXT, false);
		}
	}

	/** What a depot needs before a train leaves, in the order it has to be done. */
	private enum Step {
		TRAINS, LINES, TIMES, PATH
	}

	/** The first step that is not done yet, or null when trains can run. */
	@Nullable
	private Step next() {
		if (depot.savedRails.stream().allMatch(siding -> siding.getVehicleCars().isEmpty())) {
			return Step.TRAINS;
		} else if (depot.getRouteIds().isEmpty()) {
			return Step.LINES;
		} else if (scheduleControls && MtrBridge.hasNoDepartures(depot)) {
			return Step.TIMES;
		} else {
			return health().status() == DepotHealth.Status.SUCCESSFUL ? null : Step.PATH;
		}
	}

	/** The depot as the server last sent it: the result of a path search comes back there, not on the copy being edited. */
	private DepotHealth.DepotInfo health() {
		final Depot latest = MinecraftClientData.getDashboardInstance().depotIdMap.get(depot.getId());
		return MtrBridge.depotInfo(latest == null ? depot : latest);
	}

	/** The depot at work, in the order it is set up: its trains, the lines they run, when they leave, and the track. */
	private List<Option> running() {
		final List<Option> rows = new ArrayList<>();
		final int room = body.w() - 20;
		int number = 0;

		final List<Siding> sidings = sidings();
		final int full = (int) sidings.stream().filter(siding -> !siding.getVehicleCars().isEmpty()).count();
		rows.add(EditorRows.row("gui.aurelia.edit.name", name).help("gui.aurelia.depot_window.name.help"));
		rows.add(step(++number, Step.TRAINS, sidings.isEmpty() ? Text.empty() : Text.translatable("gui.aurelia.depot_window.sidings_full", full, sidings.size())));
		if (sidings.isEmpty()) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.depot_window.no_sidings")).colour(AureliaPalette.CAUTION));
		} else {
			rows.add(picture(new DepotYard(sidings, room, this::openSiding)));
		}

		final List<Route> routes = new ArrayList<>();
		for (final long routeId : depot.getRouteIds()) {
			final Route route = MinecraftClientData.getDashboardInstance().routeIdMap.get(routeId);
			if (route != null) {
				routes.add(route);
			}
		}
		rows.add(step(++number, Step.LINES, Text.empty()));
		rows.add(picture(new LineBadges(routes, room, this::openInstructions)));

		if (scheduleControls) {
			rows.add(step(++number, Step.TIMES, times()));
			rows.add(picture(depot.getUseRealTime() ? DayChart.shown(24, departuresByHour(), busiest(departuresByHour()), () -> show(Tab.TIMETABLE))
					: DayChart.shown(24, hour -> (int) depot.getFrequency(hour), mostAnHour(), () -> show(Tab.TIMETABLE))));
		}

		rows.add(step(++number, Step.PATH, Text.empty()));
		rows.addAll(path());
		rows.add(Option.action("gui.aurelia.depot_window.refresh_path", this::refreshPath).help("gui.aurelia.depot_window.refresh_path.help").enabled(() -> !searching()).tile());
		rows.add(Option.action("gui.aurelia.depot_window.instant_deploy", this::sendOne).help("gui.aurelia.depot_window.instant_deploy.help").enabled(() -> next() == null).tile());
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
		rows.addAll(colour.rows(() -> options.set(running())));
		rows.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		return rows;
	}

	private static Option picture(PictureWidget picture) {
		return Option.widget(Text::empty, picture).wide().help(picture::help);
	}

	private static Option step(int number, Step step, Text state) {
		final Text name = Text.translatable("gui.aurelia.depot_window.step." + step.name().toLowerCase(Locale.ROOT), number);
		return Option.heading(() -> state.getString().isEmpty() ? name : name.copy().append("  ").append(state.copy().styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF))));
	}

	private List<Siding> sidings() {
		final List<Siding> sidings = new ArrayList<>(depot.savedRails);
		Collections.sort(sidings);
		return sidings;
	}

	private void sendOne() {
		save();
		MtrBridge.instantDeploy(depot);
	}

	/** Whether the depot runs, and if not, why, in one line and in full. */
	private record State(int lamp, Text name, Text why) {
	}

	private State state() {
		final Step next = next();
		if (searching()) {
			return new State(AureliaPalette.CAUTION, Text.translatable("gui.aurelia.depot_window.state.searching"), Text.translatable("gui.aurelia.depot_window.state.searching.why"));
		} else if (next == null) {
			return new State(AureliaPalette.SUCCESS, Text.translatable("gui.aurelia.depot_window.state.running"), Text.translatable("gui.aurelia.depot_window.next.none"));
		} else if (next == Step.PATH) {
			final Text fault = worstFirst(health()).stream().filter(problem -> !STEP_PROBLEMS.contains(problem.key())).map(DepotProblems::describe).findFirst().orElse(null);
			if (fault != null) {
				return new State(AureliaPalette.DANGER, Text.translatable("gui.aurelia.depot_window.state.stuck"), fault);
			}
		}
		return new State(AureliaPalette.CAUTION, Text.translatable("gui.aurelia.depot_window.state.not_yet"),
				Text.translatable(next == Step.TRAINS && depot.savedRails.isEmpty() ? "gui.aurelia.depot_window.next.siding" : "gui.aurelia.depot_window.next." + next.name().toLowerCase(Locale.ROOT)));
	}

	/** The depot's exit signal, with what it means beside it. */
	private void drawState(DrawContext context, Box at) {
		final State state = state();
		context.fill(at.x(), at.y(), at.right(), at.bottom(), AureliaChrome.mix(AureliaPalette.CHROME, state.lamp, 0.14F));
		AureliaChrome.frame(context, at.x(), at.y(), at.w(), at.h(), AureliaChrome.mix(AureliaPalette.LINE, state.lamp, 0.5F));
		SignalHead.draw(context, at.x() + 6, at.y() + 3, 7, state.lamp);
		context.drawText(textRenderer, OptionList.fitted(textRenderer, state.name.getString(), at.w() - 28), at.x() + 22, at.y() + 4, AureliaPalette.TEXT, false);
		context.drawText(textRenderer, OptionList.fitted(textRenderer, state.why.getString(), at.w() - 28), at.x() + 22, at.y() + 15, AureliaPalette.TEXT_DIM, false);
	}

	/** The green button does what is missing; once trains run it sends one out. */
	private void fix() {
		final Step next = next();
		if (next == Step.TRAINS) {
			sidings().stream().findFirst().ifPresent(siding -> foot(Text.translatable("gui.aurelia.depot_window.siding_empty"), true, () -> openSiding(siding)));
		} else if (next == Step.LINES || next == Step.PATH && worstFirst(health()).stream().anyMatch(problem -> LINE_PROBLEMS.contains(problem.key()))) {
			foot(Text.translatable("gui.aurelia.depot_window.edit_instructions"), true, this::openInstructions);
		} else if (next == Step.TIMES) {
			foot(Text.translatable("gui.aurelia.depot_window.fix_times"), true, () -> show(Tab.TIMETABLE));
		} else if (next == null) {
			foot(Text.translatable("gui.aurelia.depot_window.instant_deploy"), true, this::sendOne);
		} else if (DepotHealth.pathProblem(health()) && TrackGapClient.available() && !searching()) {
			final Position gap = DepotProblems.gapPosition(depot.getId());
			if (gap == null) {
				foot(Text.translatable("gui.aurelia.depots.gap.find"), true, () -> TrackGapClient.ask(depot.getId())).active = TrackGapClient.state() != TrackGapClient.State.ASKED;
			} else {
				foot(Text.translatable("gui.aurelia.depots.gap.go"), true, () -> {
					save();
					DepotProblems.goTo(gap);
				}).active = ClientOperators.isOperator(client);
			}
		} else {
			foot(Text.translatable("gui.aurelia.depot_window.refresh_path"), true, this::refreshPath).active = !searching();
		}
	}

	private void openSiding(Siding siding) {
		save();
		final ScreenExtension screen = siding.getVehicleCars().isEmpty() ? new VehicleSelectorScreen(siding, mtrScreen) : new SidingScreen(siding, depot.getTransportMode(), mtrScreen);
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(screen));
	}

	private Text times() {
		if (MtrBridge.hasNoDepartures(depot)) {
			return Text.translatable("gui.aurelia.depot_window.no_times");
		} else if (depot.getUseRealTime()) {
			return Text.translatable("gui.aurelia.depot_window.times_a_day", depot.getRealTimeDepartures().size());
		} else {
			final double each = everyHour();
			return each < 0 ? Text.translatable("gui.aurelia.depot_window.times_differ") : Text.translatable("gui.aurelia.depot_window.times_an_hour", trim(each / 4));
		}
	}

	private static List<DepotHealth.Problem> worstFirst(DepotHealth.DepotInfo health) {
		return DepotHealth.check(health).stream().sorted(Comparator.comparing(DepotHealth.Problem::severity)).toList();
	}

	/** How the last path search went: every fault left after the steps above, and where the track stops. */
	private List<Option> path() {
		final List<Option> rows = new ArrayList<>();
		final DepotHealth.DepotInfo health = health();
		for (final DepotHealth.Problem problem : worstFirst(health)) {
			if (!STEP_PROBLEMS.contains(problem.key())) {
				rows.add(Option.info(() -> DepotProblems.describe(problem)).colour(problem.severity() == DepotHealth.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION));
			}
		}
		final Text found = DepotHealth.pathProblem(health) ? DepotProblems.gap() : null;
		if (found != null) {
			rows.add(Option.info(() -> found));
		}
		if (rows.isEmpty() || health.status() == DepotHealth.Status.SUCCESSFUL) {
			rows.add(Option.info(this::pathStatus).colour(AureliaPalette.TEXT_DIM));
		}
		return rows;
	}

	/** Shows the next step as soon as the server has answered. */
	@Override
	public void tick() {
		super.tick();
		if (tab == Tab.EDIT) {
			final String now = next() + "/" + health().status() + "/" + health().failedSidingCount() + "/" + TrackGapClient.state() + "/" + depot.savedRails.size() + "/" + searching();
			if (!now.equals(shownState)) {
				final boolean first = shownState == null;
				shownState = now;
				if (!first) {
					clearAndInit();
				}
			}
		} else if (tab == Tab.TIMETABLE && chart != null && !typed.isFocused()) {
			final String value = trim(depot.getFrequency(shownHour()) / 4.0);
			if (!typed.getText().equals(value)) {
				put(typed, value);
			}
		}
	}

	private Depot latest() {
		final Depot latest = MinecraftClientData.getDashboardInstance().depotIdMap.get(depot.getId());
		return latest == null ? depot : latest;
	}

	/** Whether the server is still looking for the way it was last asked for. */
	private boolean searching() {
		return searchingSince > 0 && System.currentTimeMillis() - searchingSince < SEARCH_MILLIS && latest().getLastGeneratedMillis() == lastGenerated;
	}

	/** MTR's own words for how the last path search went. */
	private Text pathStatus() {
		final String status = EditDepotScreenAccessor.atr$pathStatus(latest()).replaceAll("[|\n]+", "  ·  ").strip();
		return status.isEmpty() ? Text.translatable("gui.aurelia.depot_window.no_path") : Text.literal(status);
	}

	private void timetable(@Nullable DayChart before) {
		final OptionList clock = addDrawableChild(new OptionList(body.top(22), accent()));
		clock.set(List.of(Option.segments("gui.aurelia.depot_window.clock",
				List.of(Text.translatable("gui.aurelia.depot_window.minecraft_time"), Text.translatable("gui.aurelia.depot_window.real_time")),
				() -> depot.getUseRealTime() ? 1 : 0, pick -> setRealTime(pick == 1)).help("gui.aurelia.depot_window.clock.help")));
		typedRow = new Box(body.x(), body.y() + 24, body.w(), 16);
		if (depot.getUseRealTime()) {
			final int bottom = quick(List.of("reset"));
			chart = DayChart.shown(60, departuresByHour(), busiest(departuresByHour()), null);
			chart.at(new Box(body.x(), typedRow.bottom() + 3, body.w(), bottom - typedRow.bottom() - 7));
			foot(Text.translatable("gui.aurelia.depot_window.edit_departures"), true, () -> {
				save();
				client.setScreen(new DepartureEditorScreen(this, depot));
			});
		} else {
			final int bottom = quick(List.of("all_day", "daytime", "rush", "reset"));
			chart = DayChart.drawn(hour -> (int) depot.getFrequency(hour), mostAnHour(), Timetable.MAX_FREQUENCY, (hour, value) -> {
				depot.setFrequency(hour, value);
				level = value > 0 ? value : level;
			}, this::save);
			chart.pick(before == null ? hourNow() : before.picked());
			chart.at(new Box(body.x(), typedRow.bottom() + 3, body.w(), bottom - typedRow.bottom() - 7));
			typed.setX(typedRow.x() + textRenderer.getWidth("00:00") + 6);
			typed.setY(typedRow.y());
			typed.setWidth(34);
			addDrawableChild(typed);
		}
		addDrawableChild(chart);
	}

	/** Buttons along the bottom of the page, in two rows when one is too narrow. Returns where the first row starts. */
	private int quick(List<String> keys) {
		int wanted = -4;
		for (final String key : keys) {
			wanted += textRenderer.getWidth(Text.translatable("gui.aurelia.depot_window." + key)) + 18;
		}
		final int columns = wanted <= body.w() ? keys.size() : 2;
		final int lines = (keys.size() + columns - 1) / columns;
		final int top = body.bottom() - lines * 20 + 2;
		for (int i = 0; i < keys.size(); i++) {
			final String key = keys.get(i);
			final int left = body.x() + i % columns * (body.w() + 4) / columns;
			final int right = body.x() + (i % columns + 1) * (body.w() + 4) / columns - 4;
			final AureliaButton button = addDrawableChild(new AureliaButton(new Box(left, top + i / columns * 20, Math.min(140, right - left), 18), Text.translatable("gui.aurelia.depot_window." + key), false, () -> fill(key)));
			tips.put(button, "gui.aurelia.depot_window." + key + ".help");
		}
		return top;
	}

	/** The quick choices: the last number of trains drawn, over the whole day or part of it. */
	private void fill(String key) {
		if (level == 0) {
			for (int hour = 0; hour < 24; hour++) {
				level = Math.max(level, (int) depot.getFrequency(hour));
			}
			level = level == 0 ? TWO_AN_HOUR : level;
		}
		for (int hour = 0; hour < 24; hour++) {
			final boolean day = hour >= 6 && hour < 22;
			depot.setFrequency(hour, switch (key) {
				case "all_day" -> level;
				case "daytime" -> day ? level : 0;
				case "rush" -> hour >= 7 && hour < 10 || hour >= 16 && hour < 19 ? level : day ? (level + 1) / 2 : 0;
				default -> 0;
			});
		}
		if (key.equals("reset")) {
			// MTR's Reset: every hour to none and every timed departure gone
			depot.getRealTimeDepartures().clear();
		}
		save();
	}

	/** Trains an hour from the keyboard, to the nearest quarter. */
	private void typed(String text) {
		if (chart == null || !typed.isFocused() || text.isEmpty() || text.equals(".")) {
			return;
		}
		final int value = (int) Math.max(0, Math.min(Timetable.MAX_FREQUENCY, Math.round(Double.parseDouble(text) * 4)));
		depot.setFrequency(chart.picked(), value);
		level = value > 0 ? value : level;
	}

	/** The hour the row above the chart is about: the one typed for, or else the one looked at. */
	private int shownHour() {
		return typed.isFocused() || chart.hour() < 0 ? Math.max(0, chart.picked()) : chart.hour();
	}

	private int hourNow() {
		return client.world == null ? 8 : (int) (Math.floorMod(client.world.getTimeOfDay() + 6000, 24000L) / 1000);
	}

	/** How many of the day's departures on the player's own clock leave in each hour. */
	private IntUnaryOperator departuresByHour() {
		final int[] hours = new int[24];
		for (final long departure : MtrBridge.localDepartures(depot)) {
			hours[(int) Math.floorMod(departure / Depot.MILLIS_PER_HOUR, 24)]++;
		}
		return hour -> hours[hour];
	}

	/** How high the chart goes: older worlds can hold more trains than MTR's sliders give. */
	private int mostAnHour() {
		return Math.max(Timetable.MAX_FREQUENCY, busiest(hour -> (int) depot.getFrequency(hour)));
	}

	private static int busiest(IntUnaryOperator hours) {
		int most = 0;
		for (int hour = 0; hour < 24; hour++) {
			most = Math.max(most, hours.applyAsInt(hour));
		}
		return most;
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

	private static String trim(double value) {
		return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	/** The seconds between trains at a number of quarter trains an hour of 50 seconds. */
	private static String apart(double quarters) {
		return BigDecimal.valueOf(200 / quarters).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	private void setRealTime(boolean realTime) {
		depot.setUseRealTime(realTime);
		save();
		clearAndInit();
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
		lastGenerated = latest().getLastGeneratedMillis();
		searchingSince = System.currentTimeMillis();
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

	/** The timetable goes back to the depot, the depot to where it was opened. */
	@Override
	public void close() {
		save();
		if (tab == Tab.TIMETABLE) {
			show(Tab.EDIT);
		} else {
			super.close();
		}
	}
}
