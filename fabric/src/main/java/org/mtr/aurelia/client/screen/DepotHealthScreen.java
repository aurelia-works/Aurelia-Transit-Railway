package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrackGapClient;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.depot.TrackGap;
import org.mtr.aurelia.depot.TrackGapSync;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.overlap.Point;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.mod.data.DepotOptions;
import org.mtr.mod.data.DepotSchedulesSync;
import org.mtr.mod.packet.PacketFetchNetworkData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Every depot's last path generation result plus setup mistakes, worst first. MTR's own depot screen shows this for one
 * depot at a time; here it is the whole network. Reads data only when opened, on Refresh and after Regenerate. A depot
 * shows what is wrong first; its timetable and train controls are under "advanced".
 */
public final class DepotHealthScreen extends AureliaListFrame<Long> {

	private final Map<Long, DepotHealth.DepotInfo> depots = new LinkedHashMap<>();
	private final Map<Long, List<DepotHealth.Problem>> problems = new LinkedHashMap<>();
	private int errorDepots;
	private boolean loaded;
	/** What the server had said about the break when the options were last built. */
	private Object gapSeen;

	public DepotHealthScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.depots.title"), parent);
		load();
	}

	private void load() {
		// before the Dashboard was opened this game knows a depot without its routes and sidings, which looks like a fault
		loaded = PacketFetchNetworkData.ensureLoaded();
		final List<DepotHealth.DepotInfo> read = new ArrayList<>();
		final Map<Long, List<String>> suspendedByDepot = new java.util.HashMap<>();
		(loaded ? MtrBridge.dashboardData().depots : List.<Depot>of()).forEach(depot -> {
			read.add(MtrBridge.depotInfo(depot));
			final List<String> hit = new ArrayList<>();
			for (final String suspended : com.aureliatransit.architecture.client.wayfinding.logic.ClientServiceMessages.suspendedRoutes()) {
				depot.routes.forEach(route -> {
					if (com.aureliatransit.architecture.wayfinding.RouteHold.affects(List.of(new com.aureliatransit.architecture.wayfinding.RouteHold(1, suspended, Long.MAX_VALUE)), route.getName(), 0) && !hit.contains(suspended)) {
						hit.add(suspended);
					}
				});
			}
			suspendedByDepot.put(depot.getId(), hit);
		});
		read.sort(DepotHealth.worstFirst());
		depots.clear();
		problems.clear();
		errorDepots = 0;
		for (final DepotHealth.DepotInfo depot : read) {
			final List<DepotHealth.Problem> found = DepotHealth.check(depot, suspendedByDepot.getOrDefault(depot.id(), List.of()));
			depots.put(depot.id(), depot);
			problems.put(depot.id(), found);
			if (DepotHealth.rank(found) == 0) {
				errorDepots++;
			}
		}
	}

	@Override
	protected List<PickList.Row<Long>> rows() {
		return depots.values().stream().map(info -> {
			final int rank = DepotHealth.rank(problems.get(info.id()));
			final int count = problems.get(info.id()).size();
			final Depot depot = MtrBridge.dashboardData().depotIdMap.get(info.id());
			final Text health = count == 0 ? Text.translatable("gui.aurelia.depots.ok") : Text.translatable(count == 1 ? "gui.aurelia.depots.one_problem" : "gui.aurelia.depots.problems", count);
			// where it is, so depots with long look-alike names can be told apart
			return new PickList.Row<>(info.id(), Text.literal(info.name()),
					depot == null ? health : health.copy().append(" · " + depot.getCenter().getX() + ", " + depot.getCenter().getZ()),
					depot == null ? 0 : 0xFF000000 | depot.getColor(), rank == 0 ? PickList.State.FAULT : rank == 1 ? PickList.State.WARNING : PickList.State.OK);
		}).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable(loaded ? "gui.aurelia.depots.none" : "gui.aurelia.home.loading");
	}

	@Override
	protected Text pickText() {
		return depots.isEmpty() ? Text.empty() : Text.translatable("gui.aurelia.depots.summary", depots.size(), errorDepots);
	}

	@Nullable
	@Override
	protected Long pickAtStart() {
		return depots.isEmpty() ? null : depots.keySet().iterator().next();
	}

	@Override
	protected void pickedAnother(@Nullable Long before) {
		// asked for another depot; a resize keeps what was found
		if (before != null) {
			TrackGapClient.forget();
		}
	}

	@Override
	protected List<Option> options(Long id) {
		final DepotHealth.DepotInfo info = depots.get(id);
		if (info == null) {
			return List.of();
		}
		final List<Option> options = new ArrayList<>();
		final List<DepotHealth.Problem> found = problems.get(id);
		gapSeen = gapState();
		final Text gap = describeGap(id);
		if (gap != null) {
			options.add(Option.info(() -> gap));
		}
		if (found.isEmpty()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.depots.healthy")).colour(AureliaPalette.SUCCESS));
		}
		for (final DepotHealth.Problem problem : found) {
			final Text text = describe(problem);
			options.add(Option.info(() -> text).colour(problem.severity() == DepotHealth.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION));
		}
		final Option regenerate = Option.action("gui.aurelia.depots.regenerate_one", () -> regenerate(false)).tile().enabled(MtrBridge::canEdit);
		options.add(DepotHealth.rank(found) == 0 ? regenerate.primary() : regenerate);
		if (DepotHealth.pathProblem(info)) {
			options.add(Option.action(() -> Text.translatable(gapPosition() != null ? "gui.aurelia.depots.gap.go" : "gui.aurelia.depots.gap.find"), this::findOrGo).tile()
					.help("gui.aurelia.depots.gap.tooltip").enabled(this::canFindOrGo));
		}
		if (errorDepots > (DepotHealth.rank(found) == 0 ? 1 : 0)) {
			options.add(Option.action(() -> Text.translatable("gui.aurelia.depots.regenerate_all", errorDepots), () -> regenerate(true)).enabled(MtrBridge::canEdit));
		}
		options.add(Option.info(() -> about(info)).colour(AureliaPalette.TEXT_DIM));
		addControls(options, id, info.name());
		return options;
	}

	/** The switches show what the server last sent, so a change shows once the server has saved it. */
	private void addControls(List<Option> options, long id, String name) {
		options.add(Option.heading("gui.aurelia.depots.timetable").advanced());
		options.add(Option.info(() -> scheduleLine(id)).colour(AureliaPalette.TEXT_DIM).advanced());
		options.add(Option.toggle("gui.aurelia.depots.weekly", () -> weekly(id), () -> scheduleAction(DepotSchedulesSync.Action.ENABLE, true)).advanced()
				.help("gui.aurelia.depots.weekly.tooltip").enabled(() -> {
					final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(id);
					return MtrBridge.canEdit() && schedule != null && (schedule.enabled() || schedule.hasWeekday());
				}));
		options.add(scheduleTile("save_weekday", DepotSchedulesSync.Action.SAVE_WEEKDAY).help("gui.aurelia.depots.save_weekday.tooltip"));
		options.add(scheduleTile("save_weekend", DepotSchedulesSync.Action.SAVE_WEEKEND).help("gui.aurelia.depots.save_weekend.tooltip"));
		options.add(scheduleTile("cancel_next", DepotSchedulesSync.Action.CANCEL_NEXT));
		options.add(scheduleTile("restore_runs", DepotSchedulesSync.Action.RESTORE).enabled(() -> {
			final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(id);
			return MtrBridge.canEdit() && schedule != null && schedule.cancelled() > 0;
		}));
		options.add(Option.heading("gui.aurelia.depots.trains").advanced());
		options.add(Option.action("gui.aurelia.depots.instant_deploy", () -> withDepot(id, name, MtrBridge::instantDeploy, "gui.aurelia.depots.deployed")).tile().advanced().enabled(MtrBridge::canEdit));
		options.add(Option.action("gui.aurelia.depots.clear_vehicles", () -> withDepot(id, name, MtrBridge::clearVehicles, "gui.aurelia.depots.cleared")).tile().advanced().enabled(MtrBridge::canEdit));
		options.add(Option.toggle("gui.aurelia.depots.all_doors", () -> flags(id).allDoors(), () -> toggle(id, DepotOptions.Option.ALL_DOORS)).advanced().enabled(MtrBridge::canEdit));
		options.add(Option.toggle("gui.aurelia.depots.announcements", () -> !flags(id).noAnnouncements(), () -> toggle(id, DepotOptions.Option.NO_ANNOUNCEMENTS)).advanced().enabled(MtrBridge::canEdit));
	}

	private Option scheduleTile(String key, DepotSchedulesSync.Action action) {
		return Option.action("gui.aurelia.depots." + key, () -> scheduleAction(action, false)).tile().advanced().enabled(MtrBridge::canEdit);
	}

	private static boolean weekly(long id) {
		final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(id);
		return schedule != null && schedule.enabled();
	}

	private static DepotOptions.Flags flags(long id) {
		return DepotOptions.client(id);
	}

	private static Text scheduleLine(long id) {
		final DepotSchedulesSync.Summary schedule = DepotSchedulesSync.client(id);
		return schedule == null ? Text.empty() : Text.translatable("gui.aurelia.depots.schedule_line",
				Text.translatable(schedule.today().equals("WEEKEND") ? "gui.aurelia.depots.today_weekend" : "gui.aurelia.depots.today_weekday"), schedule.cancelled());
	}

	/** Routes, sidings and when the path was last made. */
	private static Text about(DepotHealth.DepotInfo info) {
		final Depot depot = MtrBridge.dashboardData().depotIdMap.get(info.id());
		return Text.translatable("gui.aurelia.depots.counts", info.routeCount(), info.sidingCount()).append("\n").append(pathRefreshed(depot == null ? 0 : depot.getLastGeneratedMillis()));
	}

	private static Text pathRefreshed(long lastGeneratedMillis) {
		if (lastGeneratedMillis <= 0) {
			return Text.translatable("gui.aurelia.depots.path_never");
		}
		final long minutes = Math.max(0, (System.currentTimeMillis() - lastGeneratedMillis) / 60000);
		final String ago = minutes < 60 ? minutes + " min" : minutes < 60 * 48 ? minutes / 60 + " h" : minutes / 60 / 24 + " d";
		return Text.translatable("gui.aurelia.depots.path_refreshed", ago, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date(lastGeneratedMillis)));
	}

	@Override
	protected void buildFooter() {
		foot(Text.translatable("gui.aurelia.depots.refresh"), false, () -> {
			load();
			reselect();
		});
	}

	private void reselect() {
		if (depots.containsKey(picked)) {
			refresh();
		} else {
			pick(pickAtStart());
		}
	}

	/** A paused single player world never answers, and this screen asks the server. */
	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void tick() {
		if (!loaded && PacketFetchNetworkData.ensureLoaded()) {
			load();
			reselect();
			if (picked == null) {
				pick(pickAtStart());
			}
		}
		if (picked != null && !Objects.equals(gapSeen, gapState())) {
			refreshDetails();
		}
	}

	private static Object gapState() {
		return List.of(TrackGapClient.state(), Objects.toString(TrackGapClient.answer()));
	}

	private boolean canFindOrGo() {
		return gapPosition() != null ? ClientOperators.isOperator(client) : MtrBridge.canEdit() && TrackGapClient.available() && TrackGapClient.state() != TrackGapClient.State.ASKED;
	}

	/** Asks the server where the track stops; once it said where, takes the player there. */
	private void findOrGo() {
		final Position position = gapPosition();
		if (position == null) {
			TrackGapClient.ask(picked);
		} else if (client.player != null) {
			client.player.networkHandler.sendCommand(JumpTarget.command(new Point(position.getX(), position.getY() + 1, position.getZ())));
			client.setScreen(null);
		}
	}

	/** Where the track stops for the selected depot, or null when that is not known or nothing is in the way. */
	@Nullable
	private Position gapPosition() {
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		return answer == null || picked == null || answer.depotId() != picked || answer.gap().kind() == TrackGap.Kind.OPEN ? null : answer.gap().from();
	}

	/** What the server found, in words, or null when nobody asked about this depot. */
	@Nullable
	private static Text describeGap(long depotId) {
		if (TrackGapClient.state() == TrackGapClient.State.IDLE) {
			return null;
		}
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		if (answer == null) {
			return Text.translatable(TrackGapClient.state() == TrackGapClient.State.ASKED ? "gui.aurelia.depots.gap.looking" : "gui.aurelia.depots.gap.unknown");
		}
		if (answer.depotId() != depotId) {
			return null;
		}
		final Text found = describeGap(answer.gap());
		return answer.siding().isEmpty() ? found : Text.translatable("gui.aurelia.depots.gap.siding", answer.siding(), found);
	}

	static Text describeGap(TrackGap.Result gap) {
		return Text.translatable("gui.aurelia.depots.gap." + gap.kind().name().toLowerCase(Locale.ROOT), coordinates(gap.from()), coordinates(gap.to()), gap.from().manhattanDistance(gap.to()));
	}

	private static String coordinates(Position position) {
		return position.getX() + " " + position.getY() + " " + position.getZ();
	}

	private void withDepot(long id, String name, Consumer<Depot> action, String doneKey) {
		final Depot depot = MtrBridge.canEdit() ? MtrBridge.dashboardData().depotIdMap.get(id) : null;
		if (depot != null) {
			action.accept(depot);
			say(Text.translatable(doneKey, name), PickList.State.OK);
		}
	}

	/** @param toggle ENABLE switches the weekly timetable on or off */
	private void scheduleAction(DepotSchedulesSync.Action action, boolean toggle) {
		if (picked == null || !MtrBridge.canEdit()) {
			return;
		}
		MtrBridge.depotScheduleAction(picked, toggle && weekly(picked) ? DepotSchedulesSync.Action.DISABLE : action);
		say(Text.translatable("gui.aurelia.depots.schedule_sent." + action.name().toLowerCase(Locale.ENGLISH), depots.get(picked).name()), PickList.State.OK);
	}

	private static void toggle(long id, DepotOptions.Option option) {
		if (MtrBridge.canEdit()) {
			MtrBridge.setDepotOption(id, option, !DepotOptions.client(id).get(option));
		}
	}

	/** Same request as the Generate button in MTR's depot screen; only on click. */
	private void regenerate(boolean allWithErrors) {
		if (!MtrBridge.canEdit()) {
			return;
		}
		final List<Depot> targets = new ArrayList<>();
		if (allWithErrors) {
			MtrBridge.dashboardData().depots.forEach(depot -> {
				if (DepotHealth.rank(problems.getOrDefault(depot.getId(), List.of())) == 0) {
					targets.add(depot);
				}
			});
		} else if (picked != null) {
			final Depot depot = MtrBridge.dashboardData().depotIdMap.get(picked.longValue());
			if (depot != null) {
				targets.add(depot);
			}
		}
		final int count = MtrBridge.regenerateDepots(targets);
		TrackGapClient.forget();
		say(Text.translatable("gui.aurelia.depots.regenerating", count), PickList.State.OK);
	}

	private static Text describe(DepotHealth.Problem problem) {
		final String key = "gui.aurelia.depots.problem." + problem.key();
		if (problem.key().equals("path_between")) {
			return Text.translatable(key, MtrBridge.platformLabel((Long) problem.args().get(0)), MtrBridge.platformLabel((Long) problem.args().get(1)));
		}
		return Text.translatable(key, problem.args().toArray());
	}
}
