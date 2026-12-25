package org.mtr.aurelia.client.screen;

import org.mtr.atr.compat.ClientCompat;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrackGapClient;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.depot.TrackGap;
import org.mtr.aurelia.depot.TrackGapSync;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.overlap.Point;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.mod.data.DepotOptions;
import org.mtr.mod.data.DepotSchedulesSync;
import org.mtr.mod.packet.PacketFetchNetworkData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every depot's last path generation result plus setup mistakes, worst first. MTR's own depot screen shows this for one
 * depot at a time; here it is the whole network. Reads data only when opened, on Refresh and after Regenerate. The right
 * side shows either what is wrong or the depot's controls, so both fit a 240 high screen.
 */
public final class DepotHealthScreen extends Screen {

	private static final int MARGIN = 8;
	private static final int TOP = 32;
	private static final int BUTTON_WIDTH = 110;
	private static final int COLOR_TEXT = AureliaPalette.TEXT;
	private static final int COLOR_DIM = AureliaPalette.TEXT_DIM;
	private static final int COLOR_OK = AureliaPalette.SUCCESS;
	private static final int COLOR_WARN = AureliaPalette.CAUTION;
	private static final int COLOR_ERROR = AureliaPalette.DANGER;

	private final Screen parent;
	private SimpleListWidget<DepotHealth.DepotInfo> depotList;
	private ButtonWidget regenerateOneButton;
	private ButtonWidget regenerateAllButton;
	private ButtonWidget refreshButton;
	private ButtonWidget deployButton;
	private ButtonWidget clearButton;
	private ButtonWidget allDoorsButton;
	private ButtonWidget announcementsButton;
	private ButtonWidget weeklyButton;
	private ButtonWidget saveWeekdayButton;
	private ButtonWidget saveWeekendButton;
	private ButtonWidget cancelRunButton;
	private ButtonWidget restoreRunsButton;
	private ButtonWidget gapButton;
	private ButtonWidget pageButton;
	/** The right side shows the depot's controls instead of its problems. */
	private boolean controls;
	private boolean loaded;

	private final Map<Long, List<DepotHealth.Problem>> problems = new LinkedHashMap<>();
	private DepotHealth.DepotInfo selected;
	private int errorDepots;
	private Text status = Text.empty();
	private int statusColor = COLOR_DIM;

	public DepotHealthScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.depots.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		final int half = (width - MARGIN * 3) / 2;
		final int rightX = MARGIN * 2 + half;
		final int listBottom = height - 58;
		depotList = addDrawableChild(new SimpleListWidget<>(client, MARGIN, TOP, half, listBottom - TOP, depot -> {
			selected = depot;
			TrackGapClient.forget();
			updateButtons();
		}));
		final int quarter = (half - 4) / 2;
		final int third = (half - 8) / 3;
		weeklyButton = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> scheduleAction(DepotSchedulesSync.Action.ENABLE, true)).dimensions(rightX, listBottom - 92, third, 20).build());
		saveWeekdayButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.save_weekday"), button -> scheduleAction(DepotSchedulesSync.Action.SAVE_WEEKDAY, false)).dimensions(rightX + third + 4, listBottom - 92, third, 20).build());
		saveWeekdayButton.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable("gui.aurelia.depots.save_weekday.tooltip")));
		saveWeekendButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.save_weekend"), button -> scheduleAction(DepotSchedulesSync.Action.SAVE_WEEKEND, false)).dimensions(rightX + (third + 4) * 2, listBottom - 92, third, 20).build());
		saveWeekendButton.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable("gui.aurelia.depots.save_weekend.tooltip")));
		cancelRunButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.cancel_next"), button -> scheduleAction(DepotSchedulesSync.Action.CANCEL_NEXT, false)).dimensions(rightX, listBottom - 68, quarter, 20).build());
		restoreRunsButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.restore_runs"), button -> scheduleAction(DepotSchedulesSync.Action.RESTORE, false)).dimensions(rightX + quarter + 4, listBottom - 68, quarter, 20).build());
		deployButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.instant_deploy"), button -> withSelectedDepot(MtrBridge::instantDeploy, "gui.aurelia.depots.deployed")).dimensions(rightX, listBottom - 44, quarter, 20).build());
		clearButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.clear_vehicles"), button -> withSelectedDepot(MtrBridge::clearVehicles, "gui.aurelia.depots.cleared")).dimensions(rightX + quarter + 4, listBottom - 44, quarter, 20).build());
		allDoorsButton = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> toggle(DepotOptions.Option.ALL_DOORS)).dimensions(rightX, listBottom - 20, quarter, 20).build());
		announcementsButton = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> toggle(DepotOptions.Option.NO_ANNOUNCEMENTS)).dimensions(rightX + quarter + 4, listBottom - 20, quarter, 20).build());
		regenerateOneButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.regenerate_one"), button -> regenerate(false)).dimensions(rightX, listBottom - 44, quarter, 20).build());
		gapButton = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> findOrGo()).dimensions(rightX + quarter + 4, listBottom - 44, quarter, 20).build());
		pageButton = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> {
			controls = !controls;
			updateButtons();
		}).dimensions(rightX + half - 70, TOP - 2, 70, 16).build());
		regenerateAllButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.regenerate_all"), button -> regenerate(true)).dimensions(rightX, listBottom - 20, half - BUTTON_WIDTH / 2 - 4, 20).build());
		refreshButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.refresh"), button -> refresh()).dimensions(rightX + half - BUTTON_WIDTH / 2, listBottom - 20, BUTTON_WIDTH / 2, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close()).dimensions(width / 2 - 75, height - 26, 150, 20).build());
		refresh();
	}

	private void refresh() {
		// before the Dashboard was opened this game knows a depot without its routes and sidings, which looks like a fault
		loaded = PacketFetchNetworkData.ensureLoaded();
		final long keep = selected == null ? 0 : selected.id();
		final List<DepotHealth.DepotInfo> depots = new ArrayList<>();
		final java.util.Map<Long, List<String>> suspendedByDepot = new java.util.HashMap<>();
		(loaded ? MtrBridge.dashboardData().depots : List.<Depot>of()).forEach(depot -> {
			depots.add(MtrBridge.depotInfo(depot));
			final List<String> hit = new ArrayList<>();
			for (final String suspended : com.aureliatransit.architecture.client.wayfinding.logic.ClientServiceMessages.suspendedRoutes()) {
				depot.routes.forEach(route -> {
					if (com.aureliatransit.architecture.wayfinding.RouteHold.affects(java.util.List.of(new com.aureliatransit.architecture.wayfinding.RouteHold(1, suspended, Long.MAX_VALUE)), route.getName(), 0) && !hit.contains(suspended)) {
						hit.add(suspended);
					}
				});
			}
			suspendedByDepot.put(depot.getId(), hit);
		});
		depots.sort(DepotHealth.worstFirst());
		problems.clear();
		errorDepots = 0;
		final List<SimpleListWidget.Item<DepotHealth.DepotInfo>> items = new ArrayList<>();
		DepotHealth.DepotInfo reselect = null;
		for (final DepotHealth.DepotInfo depot : depots) {
			final List<DepotHealth.Problem> depotProblems = DepotHealth.check(depot, suspendedByDepot.getOrDefault(depot.id(), List.of()));
			problems.put(depot.id(), depotProblems);
			final int rank = DepotHealth.rank(depotProblems);
			if (rank == 0) {
				errorDepots++;
			}
			final String mark = rank == 0 ? "✖ " : rank == 1 ? "! " : "✔ ";
			items.add(new SimpleListWidget.Item<>(Text.literal(mark + depot.name()), rank == 0 ? COLOR_ERROR : rank == 1 ? COLOR_WARN : COLOR_OK, depot));
			if (depot.id() == keep) {
				reselect = depot;
			}
		}
		selected = reselect;
		depotList.setItems(items, reselect);
		updateButtons();
	}

	private void updateButtons() {
		if (selected == null) {
			controls = false;
		}
		pageButton.visible = selected != null;
		pageButton.setMessage(Text.translatable(controls ? "gui.aurelia.depots.page.problems" : "gui.aurelia.depots.page.controls"));
		for (final ButtonWidget button : List.of(weeklyButton, saveWeekdayButton, saveWeekendButton, cancelRunButton, restoreRunsButton, deployButton, clearButton, allDoorsButton, announcementsButton)) {
			button.visible = controls;
		}
		for (final ButtonWidget button : List.of(regenerateOneButton, regenerateAllButton, refreshButton, gapButton)) {
			button.visible = !controls;
		}
		final boolean goThere = gapPosition() != null;
		gapButton.setMessage(Text.translatable(goThere ? "gui.aurelia.depots.gap.go" : "gui.aurelia.depots.gap.find"));
		gapButton.active = goThere ? ClientOperators.isOperator(client) : MtrBridge.canEdit() && selected != null && DepotHealth.pathProblem(selected) && TrackGapClient.available() && TrackGapClient.state() != TrackGapClient.State.ASKED;
		regenerateOneButton.active = MtrBridge.canEdit() && selected != null;
		regenerateAllButton.active = MtrBridge.canEdit() && errorDepots > 0;
		final boolean depotActions = MtrBridge.canEdit() && selected != null;
		deployButton.active = depotActions;
		clearButton.active = depotActions;
		allDoorsButton.active = depotActions;
		announcementsButton.active = depotActions;
		final DepotSchedulesSync.Summary schedule = selected == null ? null : DepotSchedulesSync.client(selected.id());
		final boolean weekly = schedule != null && schedule.enabled();
		weeklyButton.active = depotActions && (weekly || schedule != null && schedule.hasWeekday());
		saveWeekdayButton.active = depotActions;
		saveWeekendButton.active = depotActions;
		cancelRunButton.active = depotActions;
		restoreRunsButton.active = depotActions && schedule != null && schedule.cancelled() > 0;
		weeklyButton.setMessage(Text.translatable(weekly ? "gui.aurelia.depots.weekly_on" : "gui.aurelia.depots.weekly_off"));
		final DepotOptions.Flags flags = selected == null ? DepotOptions.Flags.NONE : DepotOptions.client(selected.id());
		allDoorsButton.setMessage(Text.translatable(flags.allDoors() ? "gui.aurelia.depots.all_doors_on" : "gui.aurelia.depots.all_doors_off"));
		announcementsButton.setMessage(Text.translatable(flags.noAnnouncements() ? "gui.aurelia.depots.announcements_off" : "gui.aurelia.depots.announcements_on"));
	}

	/** A paused single player world never answers, and this screen asks the server. */
	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void tick() {
		if (!loaded && PacketFetchNetworkData.ensureLoaded()) {
			refresh();
		}
		// The switches show what the server last sent, so a change shows once the server has saved it
		updateButtons();
	}

	/** Asks the server where the track stops; once it said where, takes the player there. */
	private void findOrGo() {
		final Position position = gapPosition();
		if (position == null) {
			TrackGapClient.ask(selected.id());
		} else if (client.player != null) {
			client.player.networkHandler.sendCommand(JumpTarget.command(new Point(position.getX(), position.getY() + 1, position.getZ())));
			client.setScreen(null);
		}
	}

	/** Where the track stops for the selected depot, or null when that is not known or nothing is in the way. */
	private Position gapPosition() {
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		return answer == null || selected == null || answer.depotId() != selected.id() || answer.gap().kind() == TrackGap.Kind.OPEN ? null : answer.gap().from();
	}

	/** What the server found, in words, or null when nobody asked. */
	private static Text describeGap() {
		if (TrackGapClient.state() == TrackGapClient.State.IDLE) {
			return null;
		}
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		if (answer == null) {
			return Text.translatable(TrackGapClient.state() == TrackGapClient.State.ASKED ? "gui.aurelia.depots.gap.looking" : "gui.aurelia.depots.gap.unknown");
		}
		final Text found = describeGap(answer.gap());
		return answer.siding().isEmpty() ? found : Text.translatable("gui.aurelia.depots.gap.siding", answer.siding(), found);
	}

	static Text describeGap(TrackGap.Result gap) {
		return Text.translatable("gui.aurelia.depots.gap." + gap.kind().name().toLowerCase(java.util.Locale.ROOT), coordinates(gap.from()), coordinates(gap.to()), gap.from().manhattanDistance(gap.to()));
	}

	private static String coordinates(Position position) {
		return position.getX() + " " + position.getY() + " " + position.getZ();
	}

	private void withSelectedDepot(java.util.function.Consumer<Depot> action, String doneKey) {
		final Depot depot = selected == null || !MtrBridge.canEdit() ? null : MtrBridge.dashboardData().depotIdMap.get(selected.id());
		if (depot != null) {
			action.accept(depot);
			status = Text.translatable(doneKey, selected.name());
			statusColor = COLOR_OK;
		}
	}

	/** @param toggle ENABLE switches the weekly timetable on or off */
	private void scheduleAction(DepotSchedulesSync.Action action, boolean toggle) {
		if (selected == null || !MtrBridge.canEdit()) {
			return;
		}
		final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(selected.id());
		MtrBridge.depotScheduleAction(selected.id(), toggle && schedule != null && schedule.enabled() ? DepotSchedulesSync.Action.DISABLE : action);
		status = Text.translatable("gui.aurelia.depots.schedule_sent." + action.name().toLowerCase(java.util.Locale.ENGLISH), selected.name());
		statusColor = COLOR_OK;
	}

	private void toggle(DepotOptions.Option option) {
		if (selected != null && MtrBridge.canEdit()) {
			MtrBridge.setDepotOption(selected.id(), option, !DepotOptions.client(selected.id()).get(option));
		}
	}

	/** "Path refreshed 5 min ago (31/10/2026 14:02)", without the date where that has no room. */
	private Text pathRefreshed(long lastGeneratedMillis, int room) {
		if (lastGeneratedMillis <= 0) {
			return Text.translatable("gui.aurelia.depots.path_never");
		}
		final long minutes = Math.max(0, (System.currentTimeMillis() - lastGeneratedMillis) / 60000);
		final String ago = minutes < 60 ? minutes + " min" : minutes < 60 * 48 ? minutes / 60 + " h" : minutes / 60 / 24 + " d";
		final Text full = Text.translatable("gui.aurelia.depots.path_refreshed", ago, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date(lastGeneratedMillis)));
		return textRenderer.getWidth(full) <= room ? full : Text.translatable("gui.aurelia.depots.path_refreshed_short", ago);
	}

	/** Same request as the Generate button in MTR's depot screen; only on click. */
	private void regenerate(boolean allWithErrors) {
		if (!MtrBridge.canEdit()) {
			return;
		}
		final List<Depot> depots = new ArrayList<>();
		if (allWithErrors) {
			MtrBridge.dashboardData().depots.forEach(depot -> {
				if (DepotHealth.rank(problems.getOrDefault(depot.getId(), List.of())) == 0) {
					depots.add(depot);
				}
			});
		} else if (selected != null) {
			final Depot depot = MtrBridge.dashboardData().depotIdMap.get(selected.id());
			if (depot != null) {
				depots.add(depot);
			}
		}
		final int count = MtrBridge.regenerateDepots(depots);
		TrackGapClient.forget();
		status = Text.translatable("gui.aurelia.depots.regenerating", count);
		statusColor = COLOR_OK;
	}

	private static Text describe(DepotHealth.Problem problem) {
		final String key = "gui.aurelia.depots.problem." + problem.key();
		if (problem.key().equals("path_between")) {
			return Text.translatable(key, MtrBridge.platformLabel((Long) problem.args().get(0)), MtrBridge.platformLabel((Long) problem.args().get(1)));
		}
		return Text.translatable(key, problem.args().toArray());
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, COLOR_TEXT);
		final int half = (width - MARGIN * 3) / 2;
		final int rightX = MARGIN * 2 + half;
		if (problems.isEmpty()) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable(loaded ? "gui.aurelia.depots.none" : "gui.aurelia.home.loading"), MARGIN + half / 2, height / 2, COLOR_DIM);
		}
		if (!loaded) {
			return;
		}
		if (selected == null) {
			AureliaChrome.wrapped(context, textRenderer, Text.translatable("gui.aurelia.depots.summary", problems.size(), errorDepots), rightX, TOP + 2, width - rightX - MARGIN, false, COLOR_DIM);
		} else {
			context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(selected.name(), half - 74)), rightX, TOP + 2, COLOR_TEXT);
			context.drawTextWithShadow(textRenderer, Text.translatable("gui.aurelia.depots.counts", selected.routeCount(), selected.sidingCount()), rightX, TOP + 14, COLOR_DIM);
			final Depot depot = MtrBridge.dashboardData().depotIdMap.get(selected.id());
			context.drawTextWithShadow(textRenderer, pathRefreshed(depot == null ? 0 : depot.getLastGeneratedMillis(), half), rightX, TOP + 26, COLOR_DIM);
			if (controls) {
				renderSchedule(context, rightX, half);
			} else {
				renderProblems(context, rightX, half);
			}
		}
		context.drawCenteredTextWithShadow(textRenderer, status, width / 2, height - 40, statusColor);
	}

	private void renderSchedule(DrawContext context, int x, int room) {
		final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(selected.id());
		if (schedule != null) {
			final String today = schedule.today().equals("WEEKEND") ? "gui.aurelia.depots.today_weekend" : "gui.aurelia.depots.today_weekday";
			AureliaChrome.wrapped(context, textRenderer, Text.translatable("gui.aurelia.depots.schedule_line", Text.translatable(today), Text.translatable(schedule.enabled() ? "gui.aurelia.depots.weekly_on" : "gui.aurelia.depots.weekly_off"), schedule.cancelled()), x, TOP + 38, room, false, COLOR_DIM);
		}
	}

	/** Where the track stops, once asked, then every problem, down to the buttons. */
	private void renderProblems(DrawContext context, int x, int room) {
		final List<DepotHealth.Problem> depotProblems = problems.getOrDefault(selected.id(), List.of());
		int y = TOP + 42;
		final Text gap = describeGap();
		if (gap != null) {
			y = AureliaChrome.wrapped(context, textRenderer, gap, x, y, room, false, COLOR_TEXT) + 3;
		}
		if (depotProblems.isEmpty()) {
			context.drawTextWithShadow(textRenderer, Text.translatable("gui.aurelia.depots.healthy"), x, y, COLOR_OK);
		}
		final int bottom = regenerateOneButton.getY() - 2;
		for (final DepotHealth.Problem problem : depotProblems) {
			final int color = problem.severity() == DepotHealth.Severity.ERROR ? COLOR_ERROR : COLOR_WARN;
			for (final var line : textRenderer.wrapLines(describe(problem), room)) {
				if (y + 9 > bottom) {
					return;
				}
				context.drawTextWithShadow(textRenderer, line, x, y, color);
				y += 10;
			}
			y += 3;
		}
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}
}
