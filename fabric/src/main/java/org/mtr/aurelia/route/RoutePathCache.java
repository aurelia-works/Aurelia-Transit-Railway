package org.mtr.aurelia.route;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * One cached path per route: the ordered visits from {@link RouteControl#visitOrder(List)} (stops with their
 * resolved platforms, waypoints as coordinates). A cached path is reused until the route changes: the caller passes a
 * new {@code routeVersion}, from {@link RouteControl#contentVersion()} plus the route's stop list. The path is only the
 * order of stops and waypoints, so rails do not enter into it. The cache is only read from explicit actions (editing,
 * regenerating depots); nothing calls it per frame or per tick, so route pathfinding never costs frame time.
 *
 * <p>Pure Java: no Minecraft or MTR classes, so unit tests cover it directly.
 */
public final class RoutePathCache {

	private record Entry(List<RouteControl.Visit> path, long routeVersion) {
	}

	private final Map<Long, Entry> entries = new HashMap<>();

	/**
	 * The cached path for {@code routeId}, computing and storing it on a route edit or first use. The supplier runs at
	 * most once per version; repeated calls with the same version never recompute.
	 */
	public synchronized List<RouteControl.Visit> resolve(long routeId, long routeVersion, Supplier<List<RouteControl.Visit>> compute) {
		final Entry entry = entries.get(routeId);
		if (entry != null && entry.routeVersion() == routeVersion) {
			return entry.path();
		}
		final List<RouteControl.Visit> path = List.copyOf(compute.get());
		entries.put(routeId, new Entry(path, routeVersion));
		return path;
	}

	/** The route was edited: its cached path is rebuilt on next use, other routes keep theirs. */
	public synchronized void invalidateRoute(long routeId) {
		entries.remove(routeId);
	}

	public synchronized void clear() {
		entries.clear();
	}

	public synchronized int size() {
		return entries.size();
	}
}
