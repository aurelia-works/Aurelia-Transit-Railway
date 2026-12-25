package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.route.RouteControl;
import org.mtr.aurelia.route.RouteControlSettings;
import org.mtr.aurelia.route.RouteControlStore;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Route control: per-stop platform choice, ordered waypoints, and the fallback switch. Every change is sent to the
 * server at once (like the depot switches); the cached path rebuilds on next read, never per frame.
 */
public final class RouteControlScreen extends AureliaListFrame<Route> {

	private static final double RAIL_SNAP_DISTANCE = 8;

	private final TextFieldWidget waypointField = field(Text.translatable("gui.aurelia.control.waypoint_hint"), 32);
	private RouteControl control = RouteControl.EMPTY;
	private Set<Long> occupied = Set.of();
	/** The stop a new waypoint comes after; -1 for the last one. */
	private int after = -1;
	private int selectedWaypoint = -1;

	public RouteControlScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.control.title"), parent);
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
		return Text.translatable("gui.aurelia.control.pick_route");
	}

	@Override
	protected void pickedAnother(@Nullable Route before) {
		control = picked == null ? RouteControl.EMPTY : MtrBridge.routeControl(picked.getId());
		occupied = picked == null ? Set.of() : MtrBridge.occupiedPlatforms();
		after = -1;
		selectedWaypoint = -1;
	}

	@Override
	protected List<Option> options(Route route) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.toggle("gui.aurelia.control.fallback", () -> control.fallback(), this::toggleFallback)
				.help("gui.aurelia.control.fallback_hint").enabled(this::editable));
		if (control.fallback()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.control.taken", takenCount(), stopCount())).colour(AureliaPalette.TEXT_DIM));
		} else if (!RouteControlSettings.fallbackMaster()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.control.master_off")).colour(AureliaPalette.CAUTION));
		}
		options.add(Option.heading("gui.aurelia.control.stops"));
		for (int i = 0; i < stopCount(); i++) {
			options.add(stop(i));
		}
		if (stopCount() > 0) {
			addWaypoints(options);
		}
		return options;
	}

	/** A stop; pressing it sends trains to the station's next platform. */
	private Option stop(int index) {
		final Platform platform = platform(index);
		final long planned = platform == null ? 0 : platform.getId();
		final long effective = control.platformForStop(index, planned);
		final boolean chosen = platform != null && effective != planned;
		final List<Long> platforms = stopOptions(index);
		final String station = stationName(index);
		final String detail = platform == null ? Text.translatable("gui.aurelia.stops.missing_platform").getString()
				: (chosen ? Text.translatable("gui.aurelia.control.instead", platformName(effective), platform.getName()).getString() : platformName(planned))
				+ (platforms.size() > 1 ? "  " + (Math.max(0, platforms.indexOf(effective)) + 1) + "/" + platforms.size() : "");
		return Option.action(() -> Text.literal((index + 1) + ". " + station), () -> cyclePlatform(index))
				.detail(() -> Text.literal(detail))
				.colour(platform == null ? AureliaPalette.DANGER : chosen ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT)
				.help(platforms.size() > 1 ? "gui.aurelia.control.cycle.tooltip" : "gui.aurelia.return.one_platform")
				.enabled(() -> MtrBridge.canEdit() && platforms.size() > 1);
	}

	/** Under "advanced" until the route has a waypoint of its own. */
	private void addWaypoints(List<Option> options) {
		final int stop = waypointStop();
		final List<Option> section = new ArrayList<>();
		section.add(Option.heading("gui.aurelia.control.waypoints"));
		section.add(Option.action(() -> Text.translatable("gui.aurelia.control.add_after", stop + 1), () -> {
			after = (stop + 1) % stopCount();
			refreshDetails();
		}).detail(() -> Text.literal(stationName(stop))).help("gui.aurelia.control.help"));
		section.add(Option.widget(() -> Text.translatable("gui.aurelia.control.block"), waypointField).help("gui.aurelia.control.help"));
		section.add(Option.action("gui.aurelia.control.add", this::addWaypoint).tile().help("gui.aurelia.control.help").enabled(MtrBridge::canEdit));
		section.add(Option.action("gui.aurelia.control.at_rail", this::addWaypointAtRail).tile().help("gui.aurelia.control.at_rail.tooltip").enabled(MtrBridge::canEdit));
		for (int i = 0; i < control.waypoints().size(); i++) {
			addWaypoint(section, i, control.waypoints().get(i));
		}
		options.addAll(control.waypoints().isEmpty() ? section.stream().map(Option::advanced).toList() : section);
	}

	/** A waypoint; the selected one shows what can be done with it. */
	private void addWaypoint(List<Option> options, int index, RouteControl.Waypoint waypoint) {
		options.add(Option.action(() -> Text.literal((index + 1) + ". (" + waypoint.x() + ", " + waypoint.y() + ", " + waypoint.z() + ")"), () -> {
			selectedWaypoint = selectedWaypoint == index ? -1 : index;
			refreshDetails();
		}).detail(() -> afterLabel(waypoint.afterStop())).colour(selectedWaypoint == index ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT));
		if (selectedWaypoint == index) {
			options.add(Option.action("gui.aurelia.stops.up", () -> moveWaypoint(-1)).tile().enabled(() -> MtrBridge.canEdit() && index > 0));
			options.add(Option.action("gui.aurelia.stops.down", () -> moveWaypoint(1)).tile().enabled(() -> MtrBridge.canEdit() && index < control.waypoints().size() - 1));
			options.add(Option.action("gui.aurelia.control.remove", this::removeWaypoint).tile().enabled(MtrBridge::canEdit));
		}
	}

	private int stopCount() {
		return picked == null ? 0 : picked.getRoutePlatforms().size();
	}

	@Nullable
	private Platform platform(int stop) {
		final RoutePlatformData data = picked.getRoutePlatforms().get(stop);
		return data == null ? null : data.platform;
	}

	private String stationName(int stop) {
		final Platform platform = platform(stop);
		return platform == null || platform.area == null ? Text.translatable("gui.aurelia.stops.no_station").getString() : MtrBridge.displayName(platform.area.getName());
	}

	private static String platformName(long platformId) {
		final Platform platform = MtrBridge.dashboardData().platformIdMap.get(platformId);
		return platform == null ? "#" + Long.toHexString(platformId) : Text.translatable("gui.aurelia.stops.platform", platform.getName()).getString();
	}

	private Text afterLabel(int afterStop) {
		return afterStop >= stopCount() ? Text.translatable("gui.aurelia.control.after_end") : Text.translatable("gui.aurelia.control.after_stop", afterStop + 1, stationName(afterStop));
	}

	private int waypointStop() {
		return after < 0 || after >= stopCount() ? stopCount() - 1 : after;
	}

	private List<Long> stopOptions(int stop) {
		return MtrBridge.sameStationPlatformIds(platform(stop), picked.getTransportMode());
	}

	private boolean editable() {
		return MtrBridge.canEdit() && stopCount() > 0;
	}

	private void toggleFallback() {
		if (!editable()) {
			return;
		}
		save(control.withFallback(!control.fallback()));
		say(Text.translatable(control.fallback() ? "gui.aurelia.control.fallback_on" : "gui.aurelia.control.fallback_off"), PickList.State.OK);
	}

	private void cyclePlatform(int stop) {
		final List<Long> platforms = stopOptions(stop);
		if (!MtrBridge.canEdit() || platforms.size() < 2) {
			return;
		}
		final Platform platform = platform(stop);
		final long planned = platform == null ? 0 : platform.getId();
		final int next = (platforms.indexOf(control.platformForStop(stop, planned)) + 1) % platforms.size();
		// Cycling back to the planned platform removes the choice instead of storing a no-op.
		save(control.withPlatformChoice(stop, platforms.get(next) == planned ? 0 : platforms.get(next)));
	}

	private void addWaypoint() {
		if (!MtrBridge.canEdit() || picked == null) {
			return;
		}
		final String[] parts = waypointField.getText().strip().split("[,;\\s]+");
		if (parts.length == 3) {
			try {
				final long x = Long.parseLong(parts[0]);
				final long y = Long.parseLong(parts[1]);
				final long z = Long.parseLong(parts[2]);
				waypointField.setText("");
				addWaypoint(x, y, z);
				return;
			} catch (NumberFormatException ignored) {
				// said below
			}
		}
		say(Text.translatable("gui.aurelia.control.bad_coords"), PickList.State.FAULT);
	}

	private void addWaypointAtRail() {
		if (!MtrBridge.canEdit() || picked == null || client.player == null) {
			return;
		}
		final long[] node = MtrBridge.nearestRailNode(client.player.getX(), client.player.getY(), client.player.getZ(), RAIL_SNAP_DISTANCE);
		if (node == null) {
			say(Text.translatable("gui.aurelia.control.no_rail", (int) RAIL_SNAP_DISTANCE), PickList.State.FAULT);
		} else {
			addWaypoint(node[0], node[1], node[2]);
		}
	}

	private void addWaypoint(long x, long y, long z) {
		save(control.withWaypoint(x, y, z, waypointStop()));
		say(Text.translatable("gui.aurelia.control.waypoint_added", x, y, z), PickList.State.OK);
	}

	private void moveWaypoint(int delta) {
		if (!MtrBridge.canEdit() || selectedWaypoint < 0) {
			return;
		}
		final RouteControl next = control.moveWaypoint(selectedWaypoint, selectedWaypoint + delta);
		if (!next.equals(control)) {
			selectedWaypoint += delta;
			save(next);
		}
	}

	private void removeWaypoint() {
		if (!MtrBridge.canEdit() || selectedWaypoint < 0) {
			return;
		}
		final int removed = selectedWaypoint;
		selectedWaypoint = -1;
		save(control.withoutWaypoint(removed));
		say(Text.translatable("gui.aurelia.control.waypoint_removed"), PickList.State.OK);
	}

	/** Stores the control server-side (dropping choices past the route's stops) and rebuilds the cached path. */
	private void save(RouteControl next) {
		if (picked == null) {
			return;
		}
		RouteControl kept = next;
		for (final int stop : next.platformChoices().keySet()) {
			if (stop >= stopCount()) {
				kept = kept.withPlatformChoice(stop, 0);
			}
		}
		control = kept;
		MtrBridge.sendRouteControl(picked.getId(), control);
		RouteControlStore.invalidateRoute(picked.getId());
		refreshDetails();
	}

	private int takenCount() {
		int taken = 0;
		for (int i = 0; i < stopCount(); i++) {
			final Platform platform = platform(i);
			if (platform != null && platform.getId() != 0 && occupied.contains(control.platformForStop(i, platform.getId()))) {
				taken++;
			}
		}
		return taken;
	}
}
