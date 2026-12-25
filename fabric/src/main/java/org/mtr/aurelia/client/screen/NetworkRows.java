package org.mtr.aurelia.client.screen;

import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** How a line, a station and a depot read in every list: the name, its own colour, and what tells it apart from others of that name. */
public final class NetworkRows {

	/** How many stations and depots have each name, counted at most once a second. */
	private static final Map<String, Integer> NAMES = new HashMap<>();
	private static long countedAt = Long.MIN_VALUE / 2;

	private NetworkRows() {
	}

	public static PickList.Row<Route> route(Route route) {
		return new PickList.Row<>(route, name(route.getName(), route.getRouteNumber()), stops(route), 0xFF000000 | route.getColor(), PickList.State.NONE);
	}

	/** "Alder > Birch · 3 stops"; the place it starts only where another line has the same name and ends. */
	private static Text stops(Route route) {
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		final Text count = Text.translatable(stops.size() == 1 ? "gui.aurelia.rows.stop" : "gui.aurelia.rows.stops", stops.size());
		final Platform first = stops.isEmpty() ? null : stops.get(0).platform;
		final Platform last = stops.isEmpty() ? null : stops.get(stops.size() - 1).platform;
		if (first == null || last == null) {
			return count;
		}
		if (first.area != null && last.area != null && first.area != last.area) {
			return Text.literal(MtrBridge.displayName(first.area.getName()) + " → " + MtrBridge.displayName(last.area.getName()) + " · ").append(count);
		}
		final Position at = first.getMidPosition();
		return Text.empty().append(count).append(" · ").append(first.area != null ? MtrBridge.displayName(first.area.getName()) : at.getX() + ", " + at.getZ());
	}

	/** The first line that calls there and how many more do; for a station none calls at, its platforms. */
	public static PickList.Row<Station> station(Station station) {
		final Map<String, Integer> lines = lines(station);
		final MutableText detail = lines.isEmpty() ? platforms(station).copy().append(" · ").append(Text.translatable("gui.aurelia.rows.no_line")) : Text.literal(lines.keySet().iterator().next() + (lines.size() > 1 ? " +" + (lines.size() - 1) : ""));
		return new PickList.Row<>(station, name(station.getName(), ""), placed(detail, station), 0xFF000000 | station.getColor(), PickList.State.NONE);
	}

	public static Text platforms(Station station) {
		return Text.translatable(station.savedRails.size() == 1 ? "gui.aurelia.rows.platform" : "gui.aurelia.rows.platforms", station.savedRails.size());
	}

	/** The names of the lines that call at a station, each once, with their colours. */
	public static Map<String, Integer> lines(Station station) {
		final Map<String, Integer> lines = new TreeMap<>();
		station.savedRails.forEach(platform -> platform.routes.forEach(route -> lines.put(MtrBridge.displayName(route.getName()), 0xFF000000 | route.getColor())));
		return lines;
	}

	public static PickList.Row<Depot> depot(Depot depot) {
		final MutableText detail = Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.rows.siding" : "gui.aurelia.rows.sidings", depot.savedRails.size());
		final Set<String> lines = new TreeSet<>();
		depot.routes.forEach(route -> lines.add(MtrBridge.displayName(route.getName())));
		if (!lines.isEmpty()) {
			detail.append(" · " + String.join(", ", lines));
		}
		return new PickList.Row<>(depot, name(depot.getName(), ""), placed(detail, depot), 0xFF000000 | depot.getColor(), PickList.State.NONE);
	}

	/** With the place in front when another one has the same name: twelve stations called Nottingham differ in nothing else. */
	private static Text placed(MutableText detail, AreaBase<?, ?> area) {
		return twins(area) ? Text.literal((area.getMinX() + area.getMaxX()) / 2 + ", " + (area.getMinZ() + area.getMaxZ()) / 2 + " · ").append(detail) : detail;
	}

	private static boolean twins(AreaBase<?, ?> area) {
		final long now = AureliaMotion.now();
		if (now - countedAt > 1000) {
			countedAt = now;
			NAMES.clear();
			MtrBridge.dashboardData().stations.forEach(station -> NAMES.merge("s" + station.getName(), 1, Integer::sum));
			MtrBridge.dashboardData().depots.forEach(depot -> NAMES.merge("d" + depot.getName(), 1, Integer::sum));
		}
		return NAMES.getOrDefault((area instanceof Station ? "s" : "d") + area.getName(), 0) > 1;
	}

	/** What a list or a card calls a station, line or depot. */
	public static Text title(NameColorDataBase data) {
		return name(data.getName(), data instanceof Route route ? route.getRouteNumber() : "");
	}

	private static Text name(String name, String number) {
		final String shown = MtrBridge.displayName(name);
		return shown.isBlank() ? Text.translatable("gui.aurelia.rows.no_name") : Text.literal(number == null || number.isBlank() ? shown : shown + " (" + number + ")");
	}
}
