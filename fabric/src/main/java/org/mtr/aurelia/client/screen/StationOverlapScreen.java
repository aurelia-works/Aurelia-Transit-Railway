package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.PlacePicture;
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
public final class StationOverlapScreen extends NetworkListFrame<StationOverlapScreen.Key> {

	/** A platform in one transport mode's zones. */
	record Key(TransportMode transportMode, long platformId) {
	}

	/** A conflict with the zones it was found in. */
	private record Entry(Zones zones, Zones.Conflict conflict) {
	}

	private static final int[] ZONES = {0xFF5C9DFF, 0xFFF2A81D, 0xFFB25AD9, 0xFF14A38B};

	private final Map<Key, Entry> entries = new LinkedHashMap<>();
	private Long stationId;
	@Nullable
	private OverlapResolver.Plan plan;
	private int mismatches;
	private PlacePicture picture;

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
			return new PickList.Row<>(entry.getKey(), Text.literal(platformName(entry.getKey().platformId()) + " · " + stationName(ids.get(0))),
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

	@Nullable
	@Override
	protected Key pickAtStart() {
		return entries.isEmpty() ? null : entries.keySet().iterator().next();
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

	@Override
	protected int detailTop(org.mtr.aurelia.client.ui.Box detail) {
		return PlacePicture.room(detail);
	}

	@Override
	protected void buildDetail(org.mtr.aurelia.client.ui.Box top) {
		picture = new PlacePicture(top);
	}

	/** The platform and every station zone it is in, from above; with a station chosen, the zones as they will be cut. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		final Entry entry = picked == null ? null : entries.get(picked);
		if (entry == null) {
			picture.drawHere(context);
			return;
		}
		final double x = entry.conflict().midpoint().x() + 0.5;
		final double z = entry.conflict().midpoint().z() + 0.5;
		final List<Long> ids = entry.conflict().stationIds();
		double reach = 24;
		for (final long id : ids) {
			final Box box = entry.zones().box(id);
			// the nearest edge of each zone has to be in the picture
			reach = Math.max(reach, Math.min(Math.min(x - box.minX(), box.maxX() - x), Math.min(z - box.minZ(), box.maxZ() - z)) + 6);
		}
		picture.draw(context, x, z, 2 * Math.min(reach, 200), false);
		for (int i = 0; i < ids.size(); i++) {
			final long id = ids.get(i);
			Box box = entry.zones().box(id);
			if (plan != null) {
				for (final OverlapResolver.Cut cut : plan.cuts()) {
					if (cut.stationId() == id) {
						box = cut.after();
					}
				}
			}
			picture.area(context, box.minX(), box.minZ(), box.maxX() + 1, box.maxZ() + 1, stationId == null ? ZONES[i % ZONES.length] : stationId == id ? AureliaPalette.SUCCESS : AureliaPalette.TEXT_DISABLED, stationName(id), i);
		}
		final Platform platform = MtrBridge.dashboardData().platformIdMap.get(picked.platformId());
		final String number = platform == null ? "?" : platform.getName();
		picture.sign(context, x, z, number, AureliaPalette.LINE_HOME);
		picture.value(context, Text.literal(Integer.toString(ids.size())), stationId == null ? AureliaPalette.CAUTION : AureliaPalette.SUCCESS, Text.translatable("gui.aurelia.overlap.zones", number),
				Text.translatable(stationId == null ? "gui.aurelia.overlap.today" : "gui.aurelia.overlap.after", stationName(stationId == null ? ids.get(0) : stationId)));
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
