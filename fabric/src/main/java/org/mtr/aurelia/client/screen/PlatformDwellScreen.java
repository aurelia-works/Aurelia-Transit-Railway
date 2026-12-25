package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.dwell.DwellTime;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.LongUnaryOperator;

/** Set the dwell time of many platforms at once: all platforms, one station's, or every stop of one route. */
public final class PlatformDwellScreen extends AureliaListFrame<Object> {

	private static final long NUDGE_MILLIS = 5000;
	/** The first row of the list; the others are MTR's stations and routes. */
	private static final Object ALL = new Object();

	private final TextFieldWidget dwell = field(Text.translatable("gui.aurelia.dwell.field"), 10);
	private final List<Platform> scope = new ArrayList<>();
	private final Set<Platform> ticked = new LinkedHashSet<>();
	private final Set<Depot> depotsToRegenerate = new LinkedHashSet<>();

	public PlatformDwellScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.dwell.title"), parent);
	}

	@Override
	protected List<PickList.Row<Object>> rows() {
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		rows.add(PickList.Row.of(ALL, Text.translatable("gui.aurelia.dwell.scope_all"), Text.translatable("gui.aurelia.dwell.scope_all.count", MtrBridge.dashboardData().platforms.size())));
		if (!MtrBridge.dashboardData().stations.isEmpty()) {
			rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.rows.stations")));
			MtrBridge.dashboardData().stations.stream().sorted(Comparator.comparing(station -> MtrBridge.displayName(station.getName()).toLowerCase(Locale.ROOT)))
					.forEach(station -> rows.add(NetworkRows.station(station).as(station)));
		}
		if (!MtrBridge.dashboardData().routes.isEmpty()) {
			rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.rows.lines")));
			MtrBridge.dashboardData().routes.stream().sorted(Comparator.comparing(route -> MtrBridge.displayName(route.getName()).toLowerCase(Locale.ROOT)))
					.forEach(route -> rows.add(NetworkRows.route(route).as(route)));
		}
		return rows;
	}

	@Override
	protected Text emptyText() {
		return Text.empty();
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.dwell.pick_scope");
	}

	@Override
	protected void pickedAnother(@Nullable Object before) {
		scope.clear();
		ticked.clear();
		final Set<Platform> platforms = new LinkedHashSet<>();
		if (picked == ALL) {
			platforms.addAll(MtrBridge.dashboardData().platforms);
		} else if (picked instanceof Station station) {
			platforms.addAll(station.savedRails);
		} else if (picked instanceof Route route) {
			// Route order, each platform once.
			for (final RoutePlatformData data : route.getRoutePlatforms()) {
				if (data.platform != null) {
					platforms.add(data.platform);
				}
			}
		}
		// Cable cars never stop, so MTR ignores their dwell time (MTR issue #1375).
		platforms.removeIf(platform -> platform.getTransportMode().continuousMovement);
		scope.addAll(platforms);
		if (!(picked instanceof Route)) {
			scope.sort(Comparator.comparing(PlatformDwellScreen::stationName).thenComparing(platform -> platform));
		}
		ticked.addAll(scope);
	}

	@Override
	protected List<Option> options(Object source) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.dwell.wait"), dwell).help("gui.aurelia.dwell.invalid"));
		options.add(Option.action(() -> Text.translatable("gui.aurelia.dwell.set", ticked.size()), this::set).primary()
				.help("gui.aurelia.dwell.set.help").enabled(() -> editable() && DwellTime.parseMillis(dwell.getText()).isPresent()));
		options.add(Option.action("gui.aurelia.dwell.less", () -> apply(millis -> DwellTime.adjust(millis, -NUDGE_MILLIS), "-5 s")).tile().enabled(this::editable));
		options.add(Option.action("gui.aurelia.dwell.more", () -> apply(millis -> DwellTime.adjust(millis, NUDGE_MILLIS), "+5 s")).tile().enabled(this::editable));
		if (!depotsToRegenerate.isEmpty()) {
			options.add(Option.action("gui.aurelia.stops.regenerate", this::regenerate).help("gui.aurelia.stops.regenerate.tooltip").enabled(MtrBridge::canEdit));
		}
		options.add(Option.heading(() -> Text.translatable("gui.aurelia.dwell.ticked", ticked.size(), scope.size())));
		options.add(Option.action("gui.aurelia.dwell.all", () -> {
			ticked.addAll(scope);
			refreshDetails();
		}).tile());
		options.add(Option.action("gui.aurelia.dwell.none", () -> {
			ticked.clear();
			refreshDetails();
		}).tile());
		for (final Platform platform : scope) {
			// the platform and its time first: a long station name has its own line
			final Text label = Text.literal(Text.translatable("gui.aurelia.stops.platform", platform.getName()).getString() + " · " + DwellTime.format(platform.getDwellTime()));
			options.add(Option.toggle(label, () -> ticked.contains(platform), () -> {
				if (!ticked.remove(platform)) {
					ticked.add(platform);
				}
			}).detail(() -> Text.literal(stationName(platform))));
		}
		return options;
	}

	private boolean editable() {
		return MtrBridge.canEdit() && !ticked.isEmpty();
	}

	private void set() {
		final OptionalLong millis = DwellTime.parseMillis(dwell.getText());
		if (millis.isEmpty()) {
			say(Text.translatable("gui.aurelia.dwell.invalid"), PickList.State.FAULT);
		} else {
			apply(current -> millis.getAsLong(), DwellTime.format(millis.getAsLong()));
		}
	}

	private void apply(LongUnaryOperator change, String description) {
		if (!editable()) {
			return;
		}
		final List<Platform> changed = new ArrayList<>();
		for (final Platform platform : ticked) {
			final long newMillis = change.applyAsLong(platform.getDwellTime());
			if (newMillis != platform.getDwellTime()) {
				platform.setDwellTime(newMillis);
				changed.add(platform);
			}
		}
		if (changed.isEmpty()) {
			say(Text.translatable("gui.aurelia.dwell.unchanged"), PickList.State.NONE);
			return;
		}
		// One request for all platforms, like MTR's own screens send one per edit.
		MtrBridge.send(request -> changed.forEach(request::addPlatform));
		changed.forEach(platform -> platform.routes.forEach(route -> depotsToRegenerate.addAll(route.depots)));
		say(Text.translatable(depotsToRegenerate.isEmpty() ? "gui.aurelia.dwell.applied_no_depot" : "gui.aurelia.dwell.applied", changed.size(), description), PickList.State.OK);
		refreshDetails();
	}

	private void regenerate() {
		if (!MtrBridge.canEdit() || depotsToRegenerate.isEmpty()) {
			return;
		}
		say(Text.translatable("gui.aurelia.stops.regenerating", MtrBridge.regenerateDepots(depotsToRegenerate)), PickList.State.OK);
		depotsToRegenerate.clear();
		refreshDetails();
	}

	private static String stationName(Platform platform) {
		return platform.area == null ? Text.translatable("gui.aurelia.stops.no_station").getString() : MtrBridge.displayName(platform.area.getName());
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && picked != null ? Text.translatable(scope.isEmpty() ? "gui.aurelia.dwell.no_platforms" : "gui.aurelia.dwell.help") : said;
	}

	@Override
	protected int hintColour() {
		return super.hint().getString().isEmpty() ? AureliaPalette.TEXT_DIM : super.hintColour();
	}
}
