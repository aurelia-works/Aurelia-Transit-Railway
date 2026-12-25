package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.route.RouteControlStore;
import org.mtr.aurelia.route.StopOrder;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Puts a line's stops in another order by dragging them (or with Move up / Move down), then saves through MTR's update packet. */
public final class RouteStopsScreen extends AureliaListFrame<Route> {

	private DragListWidget stops;
	private AureliaButton save;
	private StopOrder order = new StopOrder(0);

	public RouteStopsScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.stops.title"), parent);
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
		return Text.translatable("gui.aurelia.stops.pick_route");
	}

	@Override
	protected int detailTop(Box detail) {
		return picked == null ? 0 : Math.max(70, detail.h() - 66);
	}

	@Override
	protected void buildDetail(Box top) {
		stops = new DragListWidget(top.x(), top.y(), top.w(), top.h());
		if (picked != null) {
			addDrawableChild(stops);
			show(order);
		}
	}

	@Override
	protected void buildFooter() {
		save = foot(Text.translatable("gui.aurelia.stops.save"), true, this::save);
		save.active = canSave();
	}

	@Override
	protected List<Option> options(Route route) {
		return List.of(
				Option.action("gui.aurelia.stops.up", () -> stops.moveSelected(-1)).enabled(() -> stops.canMove(-1)).tile(),
				Option.action("gui.aurelia.stops.down", () -> stops.moveSelected(1)).enabled(() -> stops.canMove(1)).tile(),
				Option.action("gui.aurelia.stops.reverse", () -> {
					order.reverse();
					changed();
				}).enabled(() -> order.size() > 1).tile(),
				Option.action("gui.aurelia.stops.revert", () -> {
					order.reset();
					changed();
				}).enabled(() -> order.isChanged()).tile(),
				Option.action("gui.aurelia.stops.regenerate", () -> say(Text.translatable("gui.aurelia.stops.regenerating", MtrBridge.regenerateDepots(route)), PickList.State.OK))
						.help("gui.aurelia.stops.regenerate.tooltip").enabled(() -> MtrBridge.canEdit() && !route.depots.isEmpty()));
	}

	@Override
	protected void pickedAnother(@Nullable Route before) {
		final boolean lost = before != null && order.isChanged();
		order = new StopOrder(picked == null ? 0 : picked.getRoutePlatforms().size());
		clearAndInit();
		if (lost) {
			say(Text.translatable("gui.aurelia.stops.discarded", MtrBridge.displayName(before.getName())), PickList.State.WARNING);
		}
	}

	/** Shows an order of the picked line's stops. */
	private void show(StopOrder next) {
		order = next;
		stops.setOrder(order, picked.getColor(), this::stopLabel, this::changed);
	}

	private void changed() {
		if (order.isChanged()) {
			say(Text.translatable("gui.aurelia.stops.unsaved"), PickList.State.WARNING);
		} else {
			say(Text.empty(), PickList.State.NONE);
		}
	}

	private boolean canSave() {
		return picked != null && MtrBridge.canEdit() && order.isChanged();
	}

	@Override
	public void tick() {
		super.tick();
		save.active = canSave();
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && picked != null ? Text.translatable("gui.aurelia.stops.hint") : said;
	}

	private Text stopLabel(int originalIndex) {
		if (picked == null || originalIndex >= picked.getRoutePlatforms().size()) {
			return Text.literal("?");
		}
		final RoutePlatformData routePlatformData = picked.getRoutePlatforms().get(originalIndex);
		final Platform platform = routePlatformData.platform;
		final StringBuilder label = new StringBuilder();
		if (platform == null) {
			label.append(Text.translatable("gui.aurelia.stops.missing_platform").getString());
		} else {
			final String stationName = platform.area == null ? "" : MtrBridge.displayName(platform.area.getName());
			label.append(stationName.isEmpty() ? Text.translatable("gui.aurelia.stops.no_station").getString() : stationName);
			label.append("  ").append(Text.translatable("gui.aurelia.stops.platform", platform.getName()).getString());
		}
		final String customDestination = routePlatformData.getCustomDestination();
		if (customDestination != null && !customDestination.isEmpty()) {
			label.append("  > ").append(MtrBridge.displayName(customDestination));
		}
		return Text.literal(label.toString());
	}
	private void save() {
		if (!canSave()) {
			return;
		}
		final List<RoutePlatformData> live = picked.getRoutePlatforms();
		final List<RoutePlatformData> reordered;
		try {
			reordered = order.apply(live);
		} catch (IllegalArgumentException e) {
			// The route was edited elsewhere since this screen read it: never write a guess.
			show(new StopOrder(live.size()));
			say(Text.translatable("gui.aurelia.stops.changed_elsewhere"), PickList.State.FAULT);
			return;
		}
		live.clear();
		live.addAll(reordered);
		MtrBridge.send(request -> request.addRoute(picked));
		org.mtr.aurelia.route.RouteControlStore.invalidateRoute(picked.getId());
		show(new StopOrder(live.size()));
		say(Text.translatable(picked.depots.isEmpty() ? "gui.aurelia.stops.saved_no_depot" : "gui.aurelia.stops.saved"), PickList.State.OK);
	}
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (getFocused() == stops && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && Screen.hasShiftDown()) {
			stops.moveSelected(keyCode == GLFW.GLFW_KEY_UP ? -1 : 1);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}
}
