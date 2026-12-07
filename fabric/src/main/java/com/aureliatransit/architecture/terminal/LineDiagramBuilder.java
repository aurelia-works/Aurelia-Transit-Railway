// Ported from StationSticker (github.com/rstr1nity/StationStickerMTR), MIT licence, Copyright (c) 2026 Tr1nity. See CREDITS.md.
package com.aureliatransit.architecture.terminal;

import com.aureliatransit.architecture.wayfinding.LineBadge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the line diagram over a platform, the next-stations sign and the network map show, built from plain route data (no
 * MTR types). Pure and deterministic.
 *
 * <p>Ported from StationSticker (MIT licence, Copyright (c) 2026 Tr1nity, {@code stationsticker}): the route a platform's
 * diagram shows is the one a passenger boards there (a route that only terminates at the platform counts only when nothing
 * else stops), and a side of the next-stations sign shows that route's terminus and the stops after this one, or "no
 * boarding" where trains only terminate. Restyled and rewritten for ATR's signs; the drawing is ATR's own.
 */
public final class LineDiagramBuilder {

	/** At most this many stops are kept from a route, as on the network map. */
	public static final int MAX_STOPS = SystemMap.MAX_STOPS;

	/** One stop of a route: the MTR platform the train calls at, its station and the station's display name. */
	public record RouteStop(long platformId, long stationId, String name) {
	}

	/** An MTR route: its line badge and its stops in running order. */
	public record Route(long id, LineBadge badge, String name, List<RouteStop> stops) {

		public Route {
			stops = List.copyOf(stops);
		}
	}

	/**
	 * A platform's line diagram: the route's stations in running order with this platform's station flagged {@code current},
	 * {@code here} its index, and whether trains only terminate here.
	 *
	 * @param nextPlatformId the platform of the stop after this one (or before it, where trains terminate), 0 if none: the
	 *                       renderer reads the way trains run from it
	 */
	public record Diagram(MapLine line, int here, boolean terminating, long nextPlatformId, boolean towardsNext) {

		public static final Diagram EMPTY = new Diagram(new MapLine(0, new LineBadge("", 0, null), "", List.of()), -1, false, 0, true);

		public boolean isEmpty() {
			return line.stops().isEmpty() || here < 0;
		}

		public String terminus() {
			return line.stops().isEmpty() ? "" : line.stops().get(line.stops().size() - 1).name();
		}
	}

	/**
	 * One side of the next-stations sign: the line, where its trains go and the stops on the way (the terminus not repeated),
	 * or {@code boarding == false} where they terminate here.
	 */
	public record Side(LineBadge badge, String terminus, List<MapStop> next, boolean boarding) {

		public Side {
			next = List.copyOf(next);
		}
	}

	private LineDiagramBuilder() {
	}

	/** The diagram of the route boarded at {@code platformId}, or {@link Diagram#EMPTY} when no route calls there. */
	public static Diagram diagram(List<Route> routes, long platformId) {
		final Route route = boardedAt(routes, platformId, null);
		if (route == null) {
			return Diagram.EMPTY;
		}
		final List<RouteStop> stops = cleaned(route.stops());
		final int here = indexOf(stops, platformId);
		if (here < 0) {
			return Diagram.EMPTY;
		}
		final Set<Long> transfers = transferStations(routes);
		final List<MapStop> mapStops = new ArrayList<>(stops.size());
		for (int i = 0; i < stops.size(); i++) {
			final RouteStop stop = stops.get(i);
			mapStops.add(new MapStop(stop.stationId(), stop.name(), i == here, transfers.contains(stop.stationId()) && i != here));
		}
		final boolean terminating = here == stops.size() - 1;
		final long next = terminating ? here > 0 ? stops.get(here - 1).platformId() : 0 : stops.get(here + 1).platformId();
		return new Diagram(new MapLine(route.id(), route.badge(), route.name(), mapStops), here, terminating, next, !terminating);
	}

	/**
	 * The side the sign shows for {@code platformId}; only routes of {@code rgb}'s line when it is not null (both sides of a
	 * sign show one line). Null when no route calls there.
	 */
	public static Side side(List<Route> routes, long platformId, Integer rgb) {
		final Route route = boardedAt(routes, platformId, rgb);
		if (route == null) {
			return null;
		}
		final List<RouteStop> stops = cleaned(route.stops());
		final int here = indexOf(stops, platformId);
		if (here < 0) {
			return null;
		}
		if (here == stops.size() - 1) {
			return new Side(route.badge(), stops.get(here).name(), List.of(), false);
		}
		final Set<Long> transfers = transferStations(routes);
		final List<MapStop> next = new ArrayList<>();
		for (int i = here + 1; i < stops.size() - 1; i++) {
			next.add(new MapStop(stops.get(i).stationId(), stops.get(i).name(), false, transfers.contains(stops.get(i).stationId())));
		}
		return new Side(route.badge(), stops.get(stops.size() - 1).name(), next, true);
	}

	/** True where a train is boarded at {@code platformId} (some route calling there runs on). */
	public static boolean boarding(List<Route> routes, long platformId) {
		final Route route = boardedAt(routes, platformId, null);
		if (route == null) {
			return false;
		}
		final List<RouteStop> stops = cleaned(route.stops());
		final int here = indexOf(stops, platformId);
		return here >= 0 && here < stops.size() - 1;
	}

	/**
	 * The route a passenger boards at the platform: one that runs on beats one that terminates there, then the one with more
	 * stops, then the lower id. Null when none calls there.
	 */
	static Route boardedAt(List<Route> routes, long platformId, Integer rgb) {
		Route best = null;
		boolean bestBoards = false;
		int bestStops = -1;
		for (final Route route : routes) {
			if (route.badge() == null || rgb != null && route.badge().rgb() != (rgb & 0xFFFFFF)) {
				continue;
			}
			final List<RouteStop> stops = cleaned(route.stops());
			final int index = indexOf(stops, platformId);
			if (index < 0) {
				continue;
			}
			final boolean boards = index < stops.size() - 1;
			if (best == null || boards != bestBoards ? best == null || boards
					: stops.size() != bestStops ? stops.size() > bestStops : route.id() < best.id()) {
				best = route;
				bestBoards = boards;
				bestStops = stops.size();
			}
		}
		return best;
	}

	/** Stations served by two or more lines (lines told apart by badge label and colour, as on the network map). */
	static Set<Long> transferStations(List<Route> routes) {
		final Map<Long, Set<String>> lines = new HashMap<>();
		for (final Route route : routes) {
			if (route.badge() == null) {
				continue;
			}
			final String key = route.badge().label() + "#" + route.badge().rgb();
			for (final RouteStop stop : cleaned(route.stops())) {
				lines.computeIfAbsent(stop.stationId(), id -> new HashSet<>()).add(key);
			}
		}
		final Set<Long> out = new HashSet<>();
		lines.forEach((station, keys) -> {
			if (keys.size() >= 2) {
				out.add(station);
			}
		});
		return out;
	}

	private static int indexOf(List<RouteStop> stops, long platformId) {
		for (int i = 0; i < stops.size(); i++) {
			if (stops.get(i).platformId() == platformId) {
				return i;
			}
		}
		return -1;
	}

	/** Stops with a station and a name, consecutive calls at one station merged, at most {@link #MAX_STOPS}. */
	static List<RouteStop> cleaned(List<RouteStop> stops) {
		final List<RouteStop> out = new ArrayList<>(Math.min(stops.size(), MAX_STOPS));
		long previous = Long.MIN_VALUE;
		for (final RouteStop stop : stops) {
			if (out.size() == MAX_STOPS) {
				break;
			}
			if (stop.stationId() <= 0 || stop.name() == null || stop.name().isBlank() || stop.stationId() == previous) {
				continue;
			}
			out.add(stop);
			previous = stop.stationId();
		}
		return out;
	}
}
