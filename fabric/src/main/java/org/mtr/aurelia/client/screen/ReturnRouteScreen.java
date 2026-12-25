package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.route.ReturnRoute;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Builds the opposite direction of a route in one go: stops reversed, each moved to the other platform of its
 * station (ends keep theirs). Every stop can be switched to another platform of the same station before saving.
 */
public final class ReturnRouteScreen extends AureliaListFrame<Route> {

	private final TextFieldWidget name = field(Text.translatable("gui.aurelia.return.name"), 256);
	private List<ReturnRoute.Choice> plan = List.of();
	private boolean addToDepots = true;
	private final List<Depot> depotsToRegenerate = new ArrayList<>();

	public ReturnRouteScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.return.title"), parent);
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
		return Text.translatable("gui.aurelia.return.pick_route");
	}

	@Override
	protected void pickedAnother(@Nullable Route before) {
		depotsToRegenerate.clear();
		final List<ReturnRoute.Choice> next = picked == null ? null : MtrBridge.returnRoutePlan(picked);
		plan = next == null ? List.of() : next;
		if (picked != null) {
			name.setText(picked.getName());
		}
		if (picked != null && next == null) {
			say(Text.translatable("gui.aurelia.return.deleted_platform"), PickList.State.FAULT);
		}
	}

	@Override
	protected List<Option> options(Route route) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.return.name"), name).wide());
		options.add(Option.action("gui.aurelia.return.create", this::create).primary().enabled(() -> canCreate()));
		if (!depotsToRegenerate.isEmpty()) {
			options.add(Option.action("gui.aurelia.stops.regenerate", this::regenerate).help("gui.aurelia.stops.regenerate.tooltip").enabled(MtrBridge::canEdit));
		}
		options.add(Option.toggle("gui.aurelia.return.depots", () -> addToDepots, () -> addToDepots = !addToDepots)
				.help("gui.aurelia.return.depots.tooltip").enabled(() -> !route.depots.isEmpty()));
		options.add(Option.heading("gui.aurelia.return.stops"));
		for (int i = 0; i < plan.size(); i++) {
			options.add(stop(i, plan.get(i)));
		}
		return options;
	}

	/** A stop of the new route; pressing it moves it to the station's next platform. */
	private Option stop(int index, ReturnRoute.Choice choice) {
		final Platform platform = MtrBridge.dashboardData().platformIdMap.get(choice.platformId());
		final String station = platform == null || platform.area == null ? "?" : MtrBridge.displayName(platform.area.getName());
		final StringBuilder detail = new StringBuilder(Text.translatable("gui.aurelia.stops.platform", platform == null ? "?" : platform.getName()).getString());
		if (choice.moved()) {
			final Platform original = MtrBridge.dashboardData().platformIdMap.get(choice.originalPlatformId());
			detail.append(' ').append(Text.translatable("gui.aurelia.return.was", original == null ? "?" : original.getName()).getString());
		}
		final boolean others = choice.options().size() > 1;
		if (others) {
			detail.append("  ").append(choice.options().indexOf(choice.platformId()) + 1).append('/').append(choice.options().size());
		}
		return Option.action(() -> Text.literal((index + 1) + ". " + station), () -> {
			final List<ReturnRoute.Choice> next = new ArrayList<>(plan);
			next.set(index, choice.cycle());
			plan = next;
			refreshDetails();
		}).detail(() -> Text.literal(detail.toString())).enabled(() -> others)
				.colour(choice.moved() ? AureliaPalette.SUCCESS : AureliaPalette.TEXT)
				.help(others ? "gui.aurelia.return.cycle.tooltip" : "gui.aurelia.return.one_platform");
	}

	private boolean canCreate() {
		return MtrBridge.canEdit() && picked != null && plan.size() >= 2 && !name.getText().isBlank();
	}

	private void create() {
		if (!canCreate()) {
			return;
		}
		final List<Long> platformIds = plan.stream().map(ReturnRoute.Choice::platformId).toList();
		final boolean joinDepots = addToDepots && !picked.depots.isEmpty();
		MtrBridge.createReturnRoute(picked, name.getText().strip(), platformIds, joinDepots);
		depotsToRegenerate.clear();
		if (joinDepots) {
			depotsToRegenerate.addAll(picked.depots);
			say(Text.translatable("gui.aurelia.return.created_depots", name.getText().strip(), platformIds.size(), depotsToRegenerate.size()), PickList.State.OK);
		} else {
			say(Text.translatable("gui.aurelia.return.created", name.getText().strip(), platformIds.size()), PickList.State.OK);
		}
		refresh();
	}

	private void regenerate() {
		if (MtrBridge.canEdit()) {
			say(Text.translatable("gui.aurelia.depots.regenerating", MtrBridge.regenerateDepots(depotsToRegenerate)), PickList.State.OK);
		}
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && picked != null ? Text.translatable(plan.size() < 2 ? "gui.aurelia.return.too_short" : "gui.aurelia.return.help") : said;
	}
}
