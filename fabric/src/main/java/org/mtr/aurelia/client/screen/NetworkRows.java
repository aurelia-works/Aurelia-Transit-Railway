package org.mtr.aurelia.client.screen;

import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;

/** How a line, a station and a depot read in every list: the name, its own colour, and what tells it apart from others of that name. */
final class NetworkRows {

	private NetworkRows() {
	}

	static PickList.Row<Route> route(Route route) {
		return new PickList.Row<>(route, name(route.getName(), route.getRouteNumber()), Text.translatable(route.getRoutePlatforms().size() == 1 ? "gui.aurelia.rows.stop" : "gui.aurelia.rows.stops", route.getRoutePlatforms().size()), 0xFF000000 | route.getColor(), PickList.State.NONE);
	}

	static PickList.Row<Station> station(Station station) {
		return new PickList.Row<>(station, name(station.getName(), ""), Text.translatable(station.savedRails.size() == 1 ? "gui.aurelia.rows.platform" : "gui.aurelia.rows.platforms", station.savedRails.size(), where(station)), 0xFF000000 | station.getColor(), PickList.State.NONE);
	}

	static PickList.Row<Depot> depot(Depot depot) {
		return new PickList.Row<>(depot, name(depot.getName(), ""), Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.rows.siding" : "gui.aurelia.rows.sidings", depot.savedRails.size(), where(depot)), 0xFF000000 | depot.getColor(), PickList.State.NONE);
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
