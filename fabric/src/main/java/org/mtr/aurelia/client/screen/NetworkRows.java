package org.mtr.aurelia.client.screen;

import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;

import java.util.List;

/** How a line, a station and a depot read in every list: the name, its own colour, and what tells it apart from others of that name. */
public final class NetworkRows {

	private NetworkRows() {
	}

	public static PickList.Row<Route> route(Route route) {
		return new PickList.Row<>(route, name(route.getName(), route.getRouteNumber()), stops(route), 0xFF000000 | route.getColor(), PickList.State.NONE);
	}

	/** "3 stops · Alder > Birch"; without station names, where the line starts. */
	private static Text stops(Route route) {
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		final Text count = Text.translatable(stops.size() == 1 ? "gui.aurelia.rows.stop" : "gui.aurelia.rows.stops", stops.size());
		final Platform first = stops.isEmpty() ? null : stops.get(0).platform;
		final Platform last = stops.isEmpty() ? null : stops.get(stops.size() - 1).platform;
		if (first == null || last == null) {
			return count;
		}
		final Position at = first.getMidPosition();
		final String way = first.area == null || last.area == null || first.area == last.area ? " · " + at.getX() + ", " + at.getZ()
				: " · " + MtrBridge.displayName(first.area.getName()) + " > " + MtrBridge.displayName(last.area.getName());
		return Text.empty().append(count).append(way);
	}

	public static PickList.Row<Station> station(Station station) {
		return new PickList.Row<>(station, name(station.getName(), ""), Text.translatable(station.savedRails.size() == 1 ? "gui.aurelia.rows.platform" : "gui.aurelia.rows.platforms", station.savedRails.size(), where(station)), 0xFF000000 | station.getColor(), PickList.State.NONE);
	}

	public static PickList.Row<Depot> depot(Depot depot) {
		return new PickList.Row<>(depot, name(depot.getName(), ""), Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.rows.siding" : "gui.aurelia.rows.sidings", depot.savedRails.size(), where(depot)), 0xFF000000 | depot.getColor(), PickList.State.NONE);
	}

	/** What a list or a card calls a station, line or depot. */
	public static Text title(NameColorDataBase data) {
		return name(data.getName(), data instanceof Route route ? route.getRouteNumber() : "");
	}

	private static Text name(String name, String number) {
		final String shown = MtrBridge.displayName(name);
		return shown.isBlank() ? Text.translatable("gui.aurelia.rows.no_name") : Text.literal(number == null || number.isBlank() ? shown : shown + " (" + number + ")");
	}

	/** The middle of an area, for telling twelve stations called Nottingham apart. */
	private static String where(AreaBase<?, ?> area) {
		return (area.getMinX() + area.getMaxX()) / 2 + ", " + (area.getMinZ() + area.getMaxZ()) / 2;
	}
}
