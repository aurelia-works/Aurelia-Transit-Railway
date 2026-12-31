package org.mtr.aurelia.linebuilder;

import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LinePlan.Action;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.data.SignalModification;
import org.mtr.core.data.Station;
import org.mtr.core.data.TwoPositionsBase;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.DeleteDataRequest;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Puts a planned line into MTR's data and takes it out again: station areas, rails, signals, routes, the depot and its siding.
 * All of it is ordinary MTR data. Runs on the simulator's thread, in one go, so trains never see half a line.
 */
public final class LineData {

	/** One more train for each stop, up to this many. */
	private static final int MAX_TRAINS = 10;
	/** Seconds a train takes over a stop, and blocks it covers in a second, for how far apart trains are sent. */
	private static final double STOP_SECONDS = 25;
	private static final double BLOCKS_PER_SECOND = 15;
	/** MTR sends one train in this many seconds at frequency 1. */
	private static final double FREQUENCY_SECONDS = 200;

	private LineData() {
	}

	/**
	 * What changed, for the players' copies of the data and for undo.
	 *
	 * @param line    the line's name, empty when there is none yet
	 * @param depot   its depot, 0 without a line; {@code station} the station at the click
	 * @param before  when MTR last worked out the way of the depot's trains, to know when it has done so again
	 * @param undo    what {@link #restore} needs
	 * @param updates MTR's answers to its update and {@code deletes} to its delete requests, as JSON for the clients
	 */
	public record Changed(String line, long depot, long station, int stops, long before, String undo, List<String> updates, List<String> deletes, List<Position> freedNodes, @Nullable String refusedStation, @Nullable String refusedLine) {
		public Changed(String line, long depot, long station, int stops, long before, String undo, List<String> updates, List<String> deletes) {
			this(line, depot, station, stops, before, undo, updates, deletes, List.of(), null, null);
		}

		public Changed(String line, long depot, long station, int stops, long before, String undo, List<String> updates, List<String> deletes, List<Position> freedNodes) {
			this(line, depot, station, stops, before, undo, updates, deletes, freedNodes, null, null);
		}

		public boolean refused() {
			return refusedStation != null;
		}
	}

	/** @param bottom the lowest and {@code top} the highest level of the world, for the depot's area */
	public static Changed apply(Simulator simulator, LinePlan plan, List<LineStarter.Train> trains, long bottom, long top) {
		final Undo undo = new Undo();
		final List<String> updates = new ArrayList<>();
		final List<String> deletes = new ArrayList<>();
		final Network.Leg leg = plan.leg();
		if (leg != null) {
			for (final String id : List.of(leg.there(), leg.back())) {
				undo.keep("rails", simulator.railIdMap.get(id));
			}
			deletes.add(json(new DeleteDataRequest().addRailId(leg.there()).addRailId(leg.back()).delete(simulator)));
		}

		final UpdateDataRequest request = new UpdateDataRequest(simulator);
		Station station = simulator.stationIdMap.get(plan.station());
		if (plan.stop() != null && plan.area() != null) {
			final Station previousStation = station;
			if (station == null) {
				station = new Station(simulator);
				station.setName(plan.name());
			} else {
				station = new Station(reader(station), simulator);
			}
			station.setCorners(new Position(plan.area().minX(), Long.MIN_VALUE, plan.area().minZ()), new Position(plan.area().maxX(), Long.MAX_VALUE, plan.area().maxZ()));
			if (previousStation == null) {
				undo.remove("stations", station.getId());
				undo.createdStation(station);
			} else {
				undo.station(previousStation, station);
			}
			request.addStation(station);
		}
		for (final Track track : plan.tracks()) {
			final Rail rail = track.rail();
			request.addRail(rail);
			if (!simulator.railIdMap.containsKey(rail.getHexId())) {
				undo.removeRail(rail.getHexId());
			}
			undo.node(track.from());
			undo.node(track.to());
			if (track.signal()) {
				request.addSignalModification(signal(track.from(), track.to(), true));
			}
		}
		for (final Position[] platform : plan.signals()) {
			final Rail rail = simulator.railIdMap.get(TwoPositionsBase.getHexId(platform[0], platform[1]));
			if (rail != null && !rail.getSignalColors().contains(Track.SIGNAL_COLOR)) {
				undo.signal(platform);
				request.addSignalModification(signal(platform[0], platform[1], true));
			}
		}
		// nodes that were there before keep their other rails
		undo.nodes.removeIf(node -> simulator.positionsToRail.containsKey(node));
		updates.add(json(request.update()));
		if (station == null) {
			return new Changed("", 0, plan.station(), 0, 0, undo.json(), updates, deletes);
		}

		final UpdateDataRequest line = new UpdateDataRequest(simulator);
		if (plan.stop() != null) {
			int next = 1;
			for (final Position[] ends : plan.stop().tracks()) {
				final Platform platform = platform(simulator, ends[0], ends[1]);
				if (platform != null) {
					final Platform named = new Platform(reader(platform), simulator);
					named.setName(Long.toString(simulator.stationIdMap.get(station.getId()).savedRails.stream().filter(each -> plan.stop().tracks().stream().noneMatch(track -> each.containsPos(track[0]))).count() + next++));
					line.addPlatform(named);
				}
			}
		}
		final Depot depot = switch (plan.action()) {
			case LINE -> begin(simulator, plan, trains, line, undo, bottom, top);
			case GROW, INSERT -> change(simulator, plan, line, undo);
			default -> null;
		};
		updates.add(json(line.update()));
		if (depot == null) {
			return new Changed("", 0, station.getId(), 0, 0, undo.json(), updates, deletes);
		}
		final long before = generate(simulator, depot.getId());
		return new Changed(depot.getName(), depot.getId(), station.getId(), simulator.depotIdMap.get(depot.getId()).routes.get(0).getRoutePlatforms().size(), before, undo.json(), updates, deletes);
	}

	/** Works out the trains' way again; they start anew from their siding. */
	private static long generate(Simulator simulator, long depot) {
		final Depot current = simulator.depotIdMap.get(depot);
		if (current == null) {
			return 0;
		}
		final long before = current.getLastGeneratedMillis();
		Depot.generateDepots(simulator, ObjectArrayList.of(current));
		return before;
	}

	/**
	 * Once MTR has worked out the way of a depot's trains, spreads them over the line, instead of leaving the player to wait for
	 * the timetable.
	 *
	 * @return null while MTR is still at it, else whether there is a way
	 */
	@Nullable
	static Boolean deploy(Simulator simulator, long id, long before) {
		final Depot depot = simulator.depotIdMap.get(id);
		if (depot != null && depot.getLastGeneratedMillis() == before) {
			return null;
		}
		if (depot == null || depot.getLastGeneratedStatus() != Depot.GeneratedStatus.SUCCESSFUL) {
			return false;
		}
		simulator.instantDeployDepots(ObjectArrayList.of(depot));
		return true;
	}

	/** Two routes, a depot and the first train. */
	@Nullable
	private static Depot begin(Simulator simulator, LinePlan plan, List<LineStarter.Train> trains, UpdateDataRequest request, Undo undo, long bottom, long top) {
		final Track track = plan.tracks().stream().filter(each -> each.kind() == Track.Kind.SIDING).findFirst().orElseThrow();
		final Siding laid = simulator.sidings.stream().filter(each -> each.containsPos(track.from()) && each.containsPos(track.to())).findFirst().orElse(null);
		final Gate from = plan.source().gate();
		final Platform first = platform(simulator, from.arrive());
		final Platform last = target(simulator, plan);
		if (laid == null || first == null || last == null) {
			return null;
		}
		final int platforms = (int) Math.min(first.getRandomPosition().manhattanDistance(first.getOtherPosition(first.getRandomPosition())), last.getRandomPosition().manhattanDistance(last.getOtherPosition(last.getRandomPosition())));
		final ObjectArrayList<VehicleCar> cars = LineStarter.cars(trains, laid.getRailLength(), platforms);
		if (cars == null) {
			return null;
		}
		final Siding siding = new Siding(reader(laid), simulator);
		siding.setVehicleCars(cars);
		siding.setMaxVehicles(1);
		int number = 1;
		while (named(simulator, "Line " + number)) {
			number++;
		}
		final String name = "Line " + number;
		final int color = LineStarter.COLORS[(number - 1) % LineStarter.COLORS.length];
		final Route there = LineStarter.route(simulator, name + "||" + last.area.getName(), color, first.getId(), last.getId());
		final Route back = LineStarter.route(simulator, name + "||" + first.area.getName(), color, last.getId(), first.getId());
		final Depot depot = LineStarter.depot(simulator, name, siding, bottom, top);
		LineStarter.toAndFro(depot, there, back, frequency(1, List.of(first, last)));
		undo.remove("routes", there.getId());
		undo.remove("routes", back.getId());
		undo.remove("depots", depot.getId());
		request.addSiding(siding).addRoute(there).addRoute(back).addDepot(depot);
		return depot;
	}

	private static boolean named(Simulator simulator, String name) {
		return simulator.routes.stream().anyMatch(route -> route.getName().split("\\|\\|")[0].equals(name)) || simulator.depots.stream().anyMatch(depot -> depot.getName().equals(name));
	}

	/** One more stop for both routes, and trains to go with it. */
	@Nullable
	private static Depot change(Simulator simulator, LinePlan plan, UpdateDataRequest request, Undo undo) {
		final Depot depot = simulator.depotIdMap.get(plan.leg() != null ? plan.leg().depot() : plan.source().depot());
		if (depot == null || depot.routes.size() != 2) {
			return null;
		}
		final Route there = new Route(reader(depot.routes.get(0)), simulator);
		final Route back = new Route(reader(depot.routes.get(1)), simulator);
		if (plan.leg() != null) {
			final Gate ahead = plan.target().gate(plan.leg().heading());
			final Platform onward = platform(simulator, ahead.leave());
			final Platform homeward = platform(simulator, ahead.arrive());
			if (onward == null || homeward == null) {
				return null;
			}
			there.getRoutePlatforms().add(plan.leg().after() + 1, new RoutePlatformData(onward.getId()));
			back.getRoutePlatforms().add(back.getRoutePlatforms().size() - 1 - plan.leg().after(), new RoutePlatformData(homeward.getId()));
		} else {
			final Platform end = target(simulator, plan);
			final Platform passing = platform(simulator, plan.source().gate().arrive());
			if (end == null || passing == null) {
				return null;
			}
			final Route towards = plan.atLast() ? there : back;
			final Route away = plan.atLast() ? back : there;
			// trains no longer turn back at the old end: the ones that come back use its other platform
			towards.getRoutePlatforms().add(new RoutePlatformData(end.getId()));
			away.getRoutePlatforms().set(0, new RoutePlatformData(passing.getId()));
			away.getRoutePlatforms().add(0, new RoutePlatformData(end.getId()));
		}
		towards(simulator, there);
		towards(simulator, back);
		undo.route(depot.routes.get(0), there);
		undo.route(depot.routes.get(1), back);
		request.addRoute(there).addRoute(back);

		final int stops = there.getRoutePlatforms().size();
		final int trains = Math.max(1, Math.min(MAX_TRAINS, stops - 1));
		// a timetable somebody set stays
		boolean ours = !depot.getUseRealTime() && depot.savedRails.size() == 1;
		for (int hour = 1; hour < 24; hour++) {
			ours &= depot.getFrequency(hour) == depot.getFrequency(0);
		}
		if (ours) {
			final Siding old = depot.savedRails.iterator().next();
			if (old.getMaxVehicles() == Math.max(1, Math.min(MAX_TRAINS, stops - 2))) {
				final Siding siding = new Siding(reader(old), simulator);
				siding.setMaxVehicles(trains);
				undo.siding(old, siding);
				request.addSiding(siding);
				final Depot busier = new Depot(reader(depot), simulator);
				final int frequency = frequency(trains, there.getRoutePlatforms().stream().map(stop -> simulator.platformIdMap.get(platformId(stop))).toList());
				for (int hour = 0; hour < 24; hour++) {
					busier.setFrequency(hour, frequency);
				}
				undo.depot(depot, busier);
				request.addDepot(busier);
			} else {
				undo.depotId(depot.getId());
			}
		} else {
			undo.depotId(depot.getId());
		}
		return depot;
	}

	/** The last stop's name behind the line's, unless somebody named the route otherwise. */
	private static void towards(Simulator simulator, Route route) {
		final String[] name = route.getName().split("\\|\\|");
		final Platform last = simulator.platformIdMap.get(platformId(route.getRoutePlatforms().get(route.getRoutePlatforms().size() - 1)));
		if (name.length == 2 && last != null && last.area != null) {
			route.setName(name[0] + "||" + last.area.getName());
		}
	}

	/** So that the trains are spread evenly over the round trip. */
	private static int frequency(int trains, List<Platform> stops) {
		double seconds = 2 * STOP_SECONDS * Math.max(1, stops.size() - 1);
		for (int i = 1; i < stops.size(); i++) {
			seconds += 2 * stops.get(i - 1).getMidPosition().manhattanDistance(stops.get(i).getMidPosition()) / BLOCKS_PER_SECOND;
		}
		return Math.max(1, (int) Math.ceil(FREQUENCY_SECONDS * trains / seconds));
	}

	/** The platform at the click where trains of the {@code there} direction come in. */
	@Nullable
	private static Platform target(Simulator simulator, LinePlan plan) {
		// the last lead of the way there ends at the platform
		final Track in = plan.tracks().stream().filter(track -> track.kind() == Track.Kind.RUN && track.signal() && track.back() == 0
				&& (track.to().equals(plan.target().a1()) || track.to().equals(plan.target().a2()) || track.to().equals(plan.target().b1()) || track.to().equals(plan.target().b2()))).findFirst().orElse(null);
		return in == null ? null : platform(simulator, in.to());
	}

	@Nullable
	private static Platform platform(Simulator simulator, Position... ends) {
		return simulator.platforms.stream().filter(platform -> java.util.Arrays.stream(ends).allMatch(platform::containsPos)).findFirst().orElse(null);
	}

	/** The platform a stop of a route names, also before MTR has looked it up. */
	private static long platformId(RoutePlatformData stop) {
		return Utilities.getJsonObjectFromData(stop).get("platformId").getAsLong();
	}

	private static SignalModification signal(Position from, Position to, boolean add) {
		final SignalModification signal = new SignalModification(from, to, false);
		if (add) {
			signal.putColorToAdd(Track.SIGNAL_COLOR);
		} else {
			signal.putColorToRemove(Track.SIGNAL_COLOR);
		}
		return signal;
	}

	private static String json(SerializedDataBase data) {
		return Utilities.getJsonObjectFromData(data).toString();
	}

	private static JsonReader reader(SerializedDataBase data) {
		return new JsonReader(Utilities.getJsonObjectFromData(data));
	}

	// ---- undo ---------------------------------------------------------------------------------------------------------

	/** What a click added to MTR's data and what it changed, as it was before. */
	private static final class Undo {

		private final JsonObject json = new JsonObject();
		private final List<Position> nodes = new ArrayList<>();

		private void remove(String what, long id) {
			list("remove_" + what).add(id);
		}

		private void removeRail(String id) {
			list("remove_rails").add(id);
		}

		private void keep(String what, @Nullable SerializedDataBase data) {
			if (data != null) {
				list(what).add(Utilities.getJsonObjectFromData(data));
			}
		}

		/** A route goes back only while it still has the stops the click left it with, preserving dashboard edits. */
		private void route(Route before, Route after) {
			final JsonObject route = new JsonObject();
			route.add("before", Utilities.getJsonObjectFromData(before));
			route.addProperty("after_name", after.getName());
			route.add("stops", stops(after));
			list("routes").add(route);
		}

		private void createdStation(Station station) {
			final JsonObject snap = new JsonObject();
			snap.addProperty("id", station.getId());
			snap.addProperty("name", station.getName());
			snap.addProperty("color", station.getColor());
			snap.addProperty("minX", station.getMinX());
			snap.addProperty("maxX", station.getMaxX());
			snap.addProperty("minZ", station.getMinZ());
			snap.addProperty("maxZ", station.getMaxZ());
			list("created_stations").add(snap);
		}

		private void station(Station before, Station after) {
			final JsonObject diff = new JsonObject();
			diff.add("before", Utilities.getJsonObjectFromData(before));
			diff.add("after", Utilities.getJsonObjectFromData(after));
			list("stations").add(diff);
		}

		private void depot(Depot before, Depot after) {
			final JsonObject diff = new JsonObject();
			diff.addProperty("id", before.getId());
			diff.add("before_freq", frequencies(before));
			diff.add("after_freq", frequencies(after));
			list("depots").add(diff);
		}

		private void depotId(long id) {
			final JsonObject ref = new JsonObject();
			ref.addProperty("id", id);
			list("depots").add(ref);
		}

		private void siding(Siding before, Siding after) {
			final JsonObject diff = new JsonObject();
			diff.addProperty("id", before.getId());
			diff.addProperty("before_max", before.getMaxVehicles());
			diff.addProperty("after_max", after.getMaxVehicles());
			list("sidings").add(diff);
		}

		private static JsonArray frequencies(Depot depot) {
			final JsonArray freqs = new JsonArray();
			for (int hour = 0; hour < 24; hour++) {
				freqs.add(depot.getFrequency(hour));
			}
			return freqs;
		}

		private void node(Position position) {
			if (!nodes.contains(position)) {
				nodes.add(position);
			}
		}

		private void signal(Position[] rail) {
			final JsonArray ends = new JsonArray();
			ends.add(Utilities.getJsonObjectFromData(rail[0]));
			ends.add(Utilities.getJsonObjectFromData(rail[1]));
			list("signals").add(ends);
		}

		private JsonArray list(String key) {
			if (!json.has(key)) {
				json.add(key, new JsonArray());
			}
			return json.getAsJsonArray(key);
		}

		private String json() {
			nodes.forEach(node -> list("nodes").add(Utilities.getJsonObjectFromData(node)));
			return json.toString();
		}
	}

	private static JsonArray stops(Route route) {
		final JsonArray stops = new JsonArray();
		route.getRoutePlatforms().forEach(stop -> stops.add(platformId(stop)));
		return stops;
	}

	/** Takes back what {@link #apply} did. Refuses if another line now uses a station or platform this click made; preserves dashboard edits. */
	public static Changed restore(Simulator simulator, String undo) {
		final JsonObject json = Utilities.parseJson(undo);
		final Set<Long> removingStations = new HashSet<>();
		list(json, "remove_stations").forEach(id -> removingStations.add(id.getAsLong()));
		final Set<String> removingRails = new HashSet<>();
		list(json, "remove_rails").forEach(id -> removingRails.add(id.getAsString()));
		final Set<Long> removingRoutes = new HashSet<>();
		list(json, "remove_routes").forEach(id -> removingRoutes.add(id.getAsLong()));
		final Set<Long> revertingRoutes = new HashSet<>();
		for (final JsonElement each : list(json, "routes")) {
			final JsonObject before = each.getAsJsonObject().getAsJsonObject("before");
			revertingRoutes.add(new Route(new JsonReader(before), simulator).getId());
		}

		// refuse if another line now serves a station or platform rail this click created
		for (final Route route : simulator.routes) {
			if (removingRoutes.contains(route.getId()) || revertingRoutes.contains(route.getId())) {
				continue;
			}
			for (final RoutePlatformData stop : route.getRoutePlatforms()) {
				final Platform platform = stop.platform != null ? stop.platform : simulator.platformIdMap.get(platformId(stop));
				if (platform == null) {
					continue;
				}
				if (platform.area != null && removingStations.contains(platform.area.getId())) {
					return new Changed("", 0, 0, 0, 0, "", List.of(), List.of(), List.of(), platform.area.getName(), route.getName().split("\\|\\|")[0]);
				}
				if (removingRails.contains(platform.getHexId())) {
					return new Changed("", 0, 0, 0, 0, "", List.of(), List.of(), List.of(),
							platform.area != null ? platform.area.getName() : "this station", route.getName().split("\\|\\|")[0]);
				}
			}
		}

		final List<Route> restoredRoutes = new ArrayList<>();
		boolean routesUntouched = true;
		for (final JsonElement each : list(json, "routes")) {
			final JsonObject obj = each.getAsJsonObject();
			final Route before = new Route(new JsonReader(obj.getAsJsonObject("before")), simulator);
			final Route current = simulator.routeIdMap.get(before.getId());
			if (current != null && stops(current).equals(obj.getAsJsonArray("stops"))) {
				final Route updated = new Route(reader(current), simulator);
				updated.getRoutePlatforms().clear();
				updated.getRoutePlatforms().addAll(before.getRoutePlatforms());
				if (obj.has("after_name") && current.getName().equals(obj.get("after_name").getAsString())) {
					updated.setName(before.getName());
				}
				restoredRoutes.add(updated);
			} else {
				routesUntouched = false;
			}
		}

		final Map<Long, JsonObject> createdStations = new HashMap<>();
		for (final JsonElement each : list(json, "created_stations")) {
			final JsonObject snap = each.getAsJsonObject();
			createdStations.put(snap.get("id").getAsLong(), snap);
		}

		final DeleteDataRequest delete = new DeleteDataRequest();
		if (json.has("remove_rails")) {
			list(json, "remove_rails").forEach(id -> delete.addRailId(id.getAsString()));
		} else {
			list(json, "nodes").forEach(node -> delete.addRailNodePosition(new Position(new JsonReader(node))));
		}
		for (final long id : removingStations) {
			final Station current = simulator.stationIdMap.get(id);
			final JsonObject snap = createdStations.get(id);
			if (current == null || snap == null || sameStation(current, snap)) {
				delete.addStationId(id);
			}
		}
		list(json, "remove_routes").forEach(id -> delete.addRouteId(id.getAsLong()));
		list(json, "remove_depots").forEach(id -> delete.addDepotId(id.getAsLong()));
		final List<String> deletes = List.of(json(delete.delete(simulator)));

		final UpdateDataRequest request = new UpdateDataRequest(simulator);
		list(json, "rails").forEach(rail -> request.addRail(new Rail(new JsonReader(rail))));
		for (final JsonElement element : list(json, "stations")) {
			final JsonObject obj = element.getAsJsonObject();
			if (obj.has("before") && obj.has("after")) {
				final Station before = new Station(new JsonReader(obj.getAsJsonObject("before")), simulator);
				final Station after = new Station(new JsonReader(obj.getAsJsonObject("after")), simulator);
				final Station current = simulator.stationIdMap.get(before.getId());
				if (current != null) {
					final Station updated = new Station(reader(current), simulator);
					boolean changed = false;
					if (current.getMinX() == after.getMinX() && current.getMaxX() == after.getMaxX()
							&& current.getMinZ() == after.getMinZ() && current.getMaxZ() == after.getMaxZ()) {
						updated.setCorners(new Position(before.getMinX(), Long.MIN_VALUE, before.getMinZ()), new Position(before.getMaxX(), Long.MAX_VALUE, before.getMaxZ()));
						changed = true;
					}
					if (current.getName().equals(after.getName()) && !before.getName().equals(after.getName())) {
						updated.setName(before.getName());
						changed = true;
					}
					if (current.getColor() == after.getColor() && before.getColor() != after.getColor()) {
						updated.setColor(before.getColor());
						changed = true;
					}
					if (changed) {
						request.addStation(updated);
					}
				}
			} else {
				final Station station = new Station(new JsonReader(obj), simulator);
				if (simulator.stationIdMap.containsKey(station.getId())) {
					request.addStation(station);
				}
			}
		}
		for (final JsonElement ends : list(json, "signals")) {
			request.addSignalModification(signal(new Position(new JsonReader(ends.getAsJsonArray().get(0))), new Position(new JsonReader(ends.getAsJsonArray().get(1))), false));
		}

		restoredRoutes.forEach(request::addRoute);

		long depotId = 0;
		String depotName = "";
		for (final JsonElement each : list(json, "depots")) {
			final JsonObject obj = each.getAsJsonObject();
			if (obj.has("id") && !obj.has("name")) {
				final long id = obj.get("id").getAsLong();
				final Depot current = simulator.depotIdMap.get(id);
				if (current != null) {
					if (depotId == 0) {
						depotId = id;
						depotName = current.getName();
					}
					if (routesUntouched && obj.has("before_freq") && obj.has("after_freq") && !current.getUseRealTime()
							&& sameFrequencies(current, obj.getAsJsonArray("after_freq"))) {
						final Depot updated = new Depot(reader(current), simulator);
						final JsonArray beforeFreq = obj.getAsJsonArray("before_freq");
						for (int hour = 0; hour < 24 && hour < beforeFreq.size(); hour++) {
							updated.setFrequency(hour, beforeFreq.get(hour).getAsInt());
						}
						request.addDepot(updated);
					}
				}
			} else {
				final Depot legacy = new Depot(new JsonReader(obj), simulator);
				if (simulator.depotIdMap.containsKey(legacy.getId())) {
					if (depotId == 0) {
						depotId = legacy.getId();
						depotName = legacy.getName();
					}
					if (routesUntouched) {
						request.addDepot(legacy);
					}
				}
			}
		}

		if (routesUntouched) {
			for (final JsonElement each : list(json, "sidings")) {
				final JsonObject obj = each.getAsJsonObject();
				if (obj.has("before_max") && obj.has("after_max")) {
					final Siding current = simulator.sidingIdMap.get(obj.get("id").getAsLong());
					if (current != null && current.getMaxVehicles() == obj.get("after_max").getAsInt()) {
						final Siding updated = new Siding(reader(current), simulator);
						updated.setMaxVehicles(obj.get("before_max").getAsInt());
						request.addSiding(updated);
					}
				} else {
					final Siding legacy = new Siding(new JsonReader(obj), simulator);
					if (simulator.sidingIdMap.containsKey(legacy.getId())) {
						request.addSiding(legacy);
					}
				}
			}
		}

		final List<String> updates = List.of(json(request.update()));
		final List<Position> freedNodes = new ArrayList<>();
		for (final JsonElement node : list(json, "nodes")) {
			final Position pos = new Position(new JsonReader(node));
			final var remaining = simulator.positionsToRail.get(pos);
			if (remaining == null || remaining.isEmpty()) {
				freedNodes.add(pos);
			}
		}
		return new Changed(depotName, depotId, 0, 0, generate(simulator, depotId), "", updates, deletes, freedNodes);
	}

	private static boolean sameStation(Station current, JsonObject snap) {
		return current.getName().equals(snap.get("name").getAsString())
				&& current.getColor() == snap.get("color").getAsInt()
				&& current.getMinX() == snap.get("minX").getAsLong()
				&& current.getMaxX() == snap.get("maxX").getAsLong()
				&& current.getMinZ() == snap.get("minZ").getAsLong()
				&& current.getMaxZ() == snap.get("maxZ").getAsLong();
	}

	private static boolean sameFrequencies(Depot current, JsonArray expected) {
		for (int hour = 0; hour < 24 && hour < expected.size(); hour++) {
			if (current.getFrequency(hour) != expected.get(hour).getAsInt()) {
				return false;
			}
		}
		return true;
	}

	private static JsonArray list(JsonObject json, String key) {
		return json.has(key) ? json.getAsJsonArray(key) : new JsonArray();
	}

	private static <T> List<T> each(JsonObject json, String key, java.util.function.Function<JsonElement, T> read, Predicate<T> stillThere) {
		final List<T> found = new ArrayList<>();
		list(json, key).forEach(element -> {
			final T data = read.apply(element);
			if (stillThere.test(data)) {
				found.add(data);
			}
		});
		return found;
	}

	/** What {@link Action}s change a line's stops. */
	static boolean runsTrains(Action action) {
		return action == Action.LINE || action == Action.GROW || action == Action.INSERT;
	}
}
