package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.overlap.Box;
import org.mtr.aurelia.overlap.OverlapResolver;
import org.mtr.aurelia.overlap.Zones;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Platforms inside two or more station zones. MTR gives such a platform to the first station in its list; this screen
 * lets the player pick the station instead, by cutting the other zones back so only the chosen one contains it.
 */
public final class StationOverlapScreen extends AureliaListFrame<StationOverlapScreen.Key> {

	/** A platform in one transport mode's zones. */
	record Key(TransportMode transportMode, long platformId) {
	}

	/** A conflict with the zones it was found in. */
	private record Entry(Zones zones, Zones.Conflict conflict) {
	}

	private final Map<Key, Entry> entries = new LinkedHashMap<>();
	private Long stationId;
	@Nullable
	private OverlapResolver.Plan plan;
	private int mismatches;

	public StationOverlapScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.overlap.title"), parent);
		load();
	}

	/** Re-reads zones from MTR's dashboard data. Only on open and after Apply; never per frame. */
	private void load() {
		entries.clear();
		mismatches = 0;
		for (final TransportMode transportMode : TransportMode.values()) {
			final Zones zones = MtrBridge.zones(transportMode);
			zones.conflicts().forEach(conflict -> entries.put(new Key(transportMode, conflict.platformId()), new Entry(zones, conflict)));
			// Honesty check: ATU's copy of MTR's rule must agree with what MTR itself assigned.
			zones.assignment().forEach((platformId, station) -> {
				final Platform platform = MtrBridge.dashboardData().platformIdMap.get(platformId);
				if (platform != null && (platform.area == null || platform.area.getId() != station)) {
					mismatches++;
				}
			});
		}
	}

	@Override
	protected List<PickList.Row<Key>> rows() {
		return entries.entrySet().stream().map(entry -> {
			final List<Long> ids = entry.getValue().conflict().stationIds();
			final StringJoiner others = new StringJoiner(", ");
			ids.stream().skip(1).forEach(id -> others.add(stationName(id)));
			return new PickList.Row<>(entry.getKey(), Text.literal(stationName(ids.get(0)) + " · " + platformName(entry.getKey().platformId())),
					Text.translatable("gui.aurelia.overlap.also", others.toString()), 0, PickList.State.WARNING);
		}).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.overlap.none");
	}

	@Override
	protected Text pickText() {
		return Text.translatable(entries.isEmpty() ? "gui.aurelia.overlap.nothing" : "gui.aurelia.overlap.pick");
	}

	@Override
	protected void pickedAnother(@Nullable Key before) {
		stationId = null;
		plan = null;
	}

	@Override
	protected List<Option> options(Key key) {
		final Entry entry = entries.get(key);
		if (entry == null) {
			return List.of();
		}
		final List<Option> options = new ArrayList<>();
		options.add(Option.heading("gui.aurelia.overlap.choose"));
		for (final long id : entry.conflict().stationIds()) {
			final boolean chosen = stationId != null && stationId == id;
			options.add(Option.action(() -> Text.literal((chosen ? "✔ " : "") + stationName(id)), () -> {
				stationId = id;
				plan = OverlapResolver.plan(entry.zones(), entry.conflict(), id);
				refreshDetails();
			}).detail(id == entry.conflict().stationIds().get(0) ? "gui.aurelia.overlap.current" : "gui.aurelia.overlap.covers")
					.colour(chosen ? AureliaPalette.SUCCESS : AureliaPalette.TEXT));
		}
		if (stationId != null) {
			// Picking the station MTR already uses is valid too: it removes the overlap so the choice stays stable.
			options.add(Option.action(() -> Text.translatable("gui.aurelia.overlap.apply", stationName(stationId)), this::apply).primary().enabled(this::canApply));
			describePlan(options);
		}
		return options;
	}

	private void describePlan(List<Option> options) {
		if (plan == null) {
			options.add(info(Text.translatable("gui.aurelia.overlap.impossible"), AureliaPalette.DANGER));
			return;
		}
		if (!plan.reachesGoal()) {
			options.add(info(Text.translatable("gui.aurelia.overlap.not_reached"), AureliaPalette.DANGER));
		}
		final StringBuilder cuts = new StringBuilder(Text.translatable("gui.aurelia.overlap.will_change").getString());
		plan.cuts().forEach(cut -> cuts.append('\n').append(stationName(cut.stationId())).append(": ").append(describeCut(cut)));
		options.add(info(Text.literal(cuts.toString()), AureliaPalette.TEXT));
		if (plan.sideEffects().isEmpty()) {
			options.add(info(Text.translatable("gui.aurelia.overlap.no_side_effects"), AureliaPalette.SUCCESS));
		} else {
			final StringBuilder effects = new StringBuilder(Text.translatable("gui.aurelia.overlap.side_effects", plan.sideEffects().size()).getString());
			plan.sideEffects().forEach((platformId, change) -> effects.append('\n').append(platformName(platformId)).append(": ").append(stationName(change[0])).append(" → ").append(stationName(change[1])));
			options.add(info(Text.literal(effects.toString()), AureliaPalette.CAUTION));
		}
	}

	private static Option info(Text text, int colour) {
		return Option.info(() -> text).colour(colour);
	}

	private static String describeCut(OverlapResolver.Cut cut) {
		final Box before = cut.before();
		final Box after = cut.after();
		return switch (cut.side()) {
			case WEST -> "west edge x " + before.minX() + " → " + after.minX();
			case EAST -> "east edge x " + before.maxX() + " → " + after.maxX();
			case NORTH -> "north edge z " + before.minZ() + " → " + after.minZ();
			case SOUTH -> "south edge z " + before.maxZ() + " → " + after.maxZ();
			case BELOW -> "bottom y " + before.minY() + " → " + after.minY();
			case ABOVE -> "top y " + before.maxY() + " → " + after.maxY();
		};
	}

	private boolean canApply() {
		return MtrBridge.canEdit() && plan != null && plan.reachesGoal() && !plan.cuts().isEmpty();
	}

	private void apply() {
		if (!MtrBridge.canEdit() || plan == null || !plan.reachesGoal() || picked == null) {
			return;
		}
		final Text applied = Text.translatable("gui.aurelia.overlap.applied", platformName(picked.platformId()), stationName(stationId));
		MtrBridge.applyCuts(plan.cuts());
		load();
		pick(null);
		say(applied, PickList.State.OK);
	}

	private static String stationName(Long stationId) {
		if (stationId == null) {
			return Text.translatable("gui.aurelia.stops.no_station").getString();
		}
		final Station station = MtrBridge.dashboardData().stationIdMap.get(stationId.longValue());
		return station == null ? "?" : MtrBridge.displayName(station.getName());
	}

	private static String platformName(long platformId) {
		final Platform platform = MtrBridge.dashboardData().platformIdMap.get(platformId);
		return Text.translatable("gui.aurelia.stops.platform", platform == null ? "?" : platform.getName()).getString();
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && mismatches > 0 ? Text.translatable("gui.aurelia.overlap.mismatch", mismatches) : said;
	}

	@Override
	protected int hintColour() {
		return super.hint().getString().isEmpty() && mismatches > 0 ? AureliaPalette.DANGER : super.hintColour();
	}
}
