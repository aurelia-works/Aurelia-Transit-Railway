package org.mtr.aurelia.client;

import com.aureliatransit.architecture.terminal.Terminals;
import com.aureliatransit.architecture.terminal.JourneyPlanner;
import com.aureliatransit.architecture.terminal.MapLine;
import com.aureliatransit.architecture.terminal.MapStop;
import com.aureliatransit.architecture.terminal.SystemMap;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.screen.FareZonesScreen;
import org.mtr.aurelia.fare.AtrFares;
import org.mtr.aurelia.fare.DistanceFare;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The fare rules the server last sent ({@link AtrFares}), and fare estimates from them: the passenger terminal's fare table
 * and, at a gate, the fare to the destination last picked on a terminal. Estimates measure straight between the stops of
 * the planned journey, so the fare charged on the actual ride is usually a little more; they say "about".
 */
public final class FareQuoteClient {

	@Nullable
	private static DistanceFare rules;
	private static boolean free;
	/** The destination last picked on a passenger terminal, or empty. */
	private static String goal = "";

	private FareQuoteClient() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(ClientCommandManager.literal("atr_fare_zones").executes(context -> {
			// after the chat screen has closed
			MinecraftClient.getInstance().send(() -> MinecraftClient.getInstance().setScreen(new FareZonesScreen()));
			return 1;
		})));
		ClientPlayNetworking.registerGlobalReceiver(AtrFares.RULES, (client, handler, buf, response) -> {
			final DistanceFare.Mode[] modes = DistanceFare.Mode.values();
			final int mode = buf.readVarInt();
			final DistanceFare read = new DistanceFare(mode >= 0 && mode < modes.length ? modes[mode] : DistanceFare.Mode.AUTO, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
			final boolean readFree = buf.readBoolean();
			client.execute(() -> {
				rules = read;
				free = readFree;
			});
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			rules = null;
			free = false;
			goal = "";
		}));
	}

	/** Null until the server says, and when it charges nothing at its barriers. */
	@Nullable
	public static DistanceFare rules() {
		return free ? null : rules;
	}

	/** Remembered for the next tap in. */
	public static void setGoal(String destination) {
		goal = destination == null ? "" : destination;
	}

	/**
	 * The tap-in line for the pop-up at {@code stationName}: the fare to the picked destination when one is known and on the
	 * network map, else null for the plain "max fare" line.
	 */
	@Nullable
	public static Text tapInLine(String stationName) {
		if (goal.isEmpty() || rules() == null) {
			return null;
		}
		final Station station = stationNamed(stationName);
		if (station == null) {
			return null;
		}
		final SystemMap map = Terminals.source().systemMap(station.getId());
		final int fare = estimate(map, here(map, stationName), goal);
		return fare < 0 ? null : Text.translatable("gui.aurelia.fare.to", goal, TapToast.money(String.valueOf(fare)));
	}

	/** The fare from {@code here} to {@code to} on {@code map}, or -1 when the planner finds no way or the rules aren't known. */
	public static int estimate(SystemMap map, String here, String to) {
		final DistanceFare current = rules();
		if (current == null) {
			return -1;
		}
		final JourneyPlanner.Journey journey = JourneyPlanner.plan(map, here, to, 0, 0);
		if (!journey.found()) {
			return -1;
		}
		final Map<String, Station> stations = stationsOn(map);
		final Station from = stations.get(key(here));
		final Station goalStation = stations.get(key(to));
		final boolean zonesSet = from != null && DistanceFare.zonesSet(from.getZone1(), from.getZone2(), from.getZone3())
				|| goalStation != null && DistanceFare.zonesSet(goalStation.getZone1(), goalStation.getZone2(), goalStation.getZone3());
		if (!current.byDistance(zonesSet)) {
			return from == null || goalStation == null ? -1 : DistanceFare.forZones(zones(from), zones(goalStation));
		}
		double blocks = 0;
		for (final JourneyPlanner.Leg leg : journey.legs()) {
			Position previous = null;
			for (final String stop : leg.stops()) {
				final Station station = stations.get(key(stop));
				if (station == null) {
					continue;
				}
				final Position centre = station.getCenter();
				if (previous != null) {
					blocks += Math.sqrt(Math.pow(centre.getX() - previous.getX(), 2) + Math.pow(centre.getY() - previous.getY(), 2) + Math.pow(centre.getZ() - previous.getZ(), 2));
				}
				previous = centre;
			}
		}
		return current.forBlocks(blocks);
	}

	/** One "destination: about $x" line for each station the map reaches from {@code here}, cheapest first. */
	public static List<String> table(SystemMap map, String here) {
		final List<String> lines = new ArrayList<>();
		if (rules() == null) {
			return lines;
		}
		final List<Map.Entry<String, Integer>> fares = new ArrayList<>();
		for (final String destination : JourneyPlanner.destinations(map, here)) {
			final int fare = estimate(map, here, destination);
			if (fare >= 0) {
				fares.add(Map.entry(destination, fare));
			}
		}
		fares.sort(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()));
		fares.forEach(entry -> lines.add(Text.translatable("gui.aurelia.fare.table_row", entry.getKey(), TapToast.money(String.valueOf(entry.getValue()))).getString()));
		return lines;
	}

	/** The terminal's own stop on the map, else {@code fallback}. */
	private static String here(SystemMap map, String fallback) {
		for (final MapLine line : map.lines()) {
			for (final MapStop stop : line.stops()) {
				if (stop.current()) {
					return stop.name();
				}
			}
		}
		return fallback;
	}

	private static Map<String, Station> stationsOn(SystemMap map) {
		final Map<String, Station> stations = new HashMap<>();
		for (final MapLine line : map.lines()) {
			for (final MapStop stop : line.stops()) {
				final Station station = MtrBridge.dashboardData().stationIdMap.get(stop.stationId());
				if (station != null) {
					stations.putIfAbsent(key(stop.name()), station);
				}
			}
		}
		return stations;
	}

	@Nullable
	private static Station stationNamed(String name) {
		final String wanted = key(name);
		for (final Station station : MtrBridge.dashboardData().stations) {
			if (key(station.getName().replace('|', ' ')).equals(wanted)) {
				return station;
			}
		}
		return null;
	}

	private static long[] zones(Station station) {
		return new long[]{station.getZone1(), station.getZone2(), station.getZone3()};
	}

	private static String key(String name) {
		return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
	}
}
