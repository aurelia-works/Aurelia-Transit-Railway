package org.mtr.mod.passenger;

import org.mtr.atr.compat.Compat;
import org.mtr.aurelia.Operators;
import org.mtr.mod.engine.EngineFeature;
import org.mtr.mod.engine.EngineSettings;
import org.mtr.mod.engine.MtrSimulators;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import org.mtr.core.data.Data;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.Vehicle;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs {@link PassengerNetwork} once a second on each dimension's simulation thread, keeps the caps in the overworld's
 * data folder ({@code atr_passengers.dat}), and tells every player the caps and the measured cost.
 * Only operators may change the caps: they decide how much work the server does.
 */
public final class PassengerService {

	public static final Identifier SYNC = new Identifier("mtr", "atr_passengers");
	public static final Identifier SET = new Identifier("mtr", "atr_passengers_set");
	private static final String FILE = "atr_passengers";
	private static final int INTERVAL_TICKS = 20;

	/** What every player sees on the panel. Cost is the average simulation-thread time per update, in microseconds. */
	public record Stats(int waiting, int riding, long boarded, long alighted, long costMicros) {
		public static final Stats NONE = new Stats(0, 0, 0, 0, 0);
	}

	/** What clients draw: people waiting per platform and riding per train, for one dimension. */
	public record Counts(Map<Long, Integer> waiting, Map<Long, Integer> riding) {
		public static final Counts NONE = new Counts(Map.of(), Map.of());
	}

	private static final Map<String, PassengerNetwork> NETWORKS = new ConcurrentHashMap<>();
	private static final Map<String, Counts> COUNTS = new ConcurrentHashMap<>();
	private static final Map<String, Stats> STATS = new ConcurrentHashMap<>();
	private static final Map<String, Long> LAST_MILLIS = new ConcurrentHashMap<>();
	/** Per dimension: where passengers can go, worked out again only when the routes change. */
	private static final Map<String, PassengerRouteCache> ROUTES = new ConcurrentHashMap<>();
	private static final Map<String, Double> COST = new ConcurrentHashMap<>();
	/** Per dimension: each line's last hour, fed on the simulation thread. */
	private static final Map<String, LineStats> LINE_STATS = new ConcurrentHashMap<>();
	/** Per dimension: the last hour as {@code /atr_lines} shows it, replaced once a second. */
	private static final Map<String, List<LineStats.Line>> LINES = new ConcurrentHashMap<>();
	@Nullable
	private static Field vehiclesField;
	@Nullable
	private static Field deviationField;
	private static volatile PassengerNetwork.Settings settings = PassengerNetwork.Settings.DEFAULT;
	private static int ticks;

	private PassengerService() {
	}

	public static void registerServer() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> PassengerCommand.register(dispatcher));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> settings = state(server).settings);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BoardingHold.clear();
			NETWORKS.clear();
			STATS.clear();
			COUNTS.clear();
			LAST_MILLIS.clear();
			ROUTES.clear();
			COST.clear();
			LINE_STATS.clear();
			LINES.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(PassengerService::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer()));
		ServerPlayNetworking.registerGlobalReceiver(SET, (server, player, handler, buf, response) -> {
			final PassengerNetwork.Settings requested = read(buf);
			server.execute(() -> set(server, player, requested));
		});
	}

	/** Client: asks the server for new caps. */
	public static PacketByteBuf request(PassengerNetwork.Settings requested) {
		final PacketByteBuf buf = PacketByteBufs.create();
		write(buf, requested);
		return buf;
	}

	public static void write(PacketByteBuf buf, PassengerNetwork.Settings value) {
		buf.writeBoolean(value.enabled());
		buf.writeVarInt(value.perPlatformPerMinute());
		buf.writeVarInt(value.maxWaitingPerPlatform());
		buf.writeVarInt(value.maxTotal());
		buf.writeVarInt(value.seatsPerCar());
	}

	public static PassengerNetwork.Settings read(PacketByteBuf buf) {
		return new PassengerNetwork.Settings(buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()).clamped();
	}

	private static void set(MinecraftServer server, ServerPlayerEntity player, PassengerNetwork.Settings requested) {
		if (!Operators.isOperatorOrCreative(player)) {
			return;
		}
		final State state = state(server);
		state.settings = requested;
		state.markDirty();
		settings = requested;
		if (!requested.enabled()) {
			// Networks belong to the simulation threads; clear each on its own thread
			final ObjectImmutableList<Simulator> simulators = simulators();
			if (simulators != null) {
				for (final Simulator simulator : simulators) {
					simulator.run(() -> {
						final PassengerNetwork network = NETWORKS.get(simulator.dimension);
						if (network != null) {
							network.clear();
						}
						STATS.remove(simulator.dimension);
						COUNTS.remove(simulator.dimension);
						LINE_STATS.remove(simulator.dimension);
						LINES.remove(simulator.dimension);
					});
				}
			}
		}
		server.getPlayerManager().getPlayerList().forEach(PassengerService::send);
	}

	private static void tick(MinecraftServer server) {
		if (++ticks % INTERVAL_TICKS != 0) {
			return;
		}
		final ObjectImmutableList<Simulator> simulators = simulators();
		if (simulators != null && settings.enabled()) {
			for (final Simulator simulator : simulators) {
				simulator.run(() -> update(simulator));
			}
		} else {
			BoardingHold.clear();
		}
		server.getPlayerManager().getPlayerList().forEach(PassengerService::send);
	}

	/** Simulation thread. */
	private static void update(Simulator simulator) {
		final long start = System.nanoTime();
		try {
			final String dimension = simulator.dimension;
			final PassengerNetwork network = NETWORKS.computeIfAbsent(dimension, key -> new PassengerNetwork());
			final PassengerNetwork.Settings current = settings;
			final long now = System.currentTimeMillis();
			final long last = LAST_MILLIS.getOrDefault(dimension, now);
			LAST_MILLIS.put(dimension, now);
			final double minutes = Math.min(1, (now - last) / 60_000D);

			final Map<Long, Long> stationOfPlatform = new HashMap<>();
			simulator.platforms.forEach(platform -> {
				if (platform.area != null) {
					stationOfPlatform.put(platform.getId(), platform.area.getId());
				}
			});
			final int maxChanges = EngineSettings.enabled(EngineFeature.PASSENGER_CHANGES) ? PassengerRoutes.MAX_CHANGES : 0;
			final PassengerRoutes routes = ROUTES.computeIfAbsent(dimension, key -> new PassengerRouteCache()).get(stationOfPlatform, destinationsByPlatform(simulator), maxChanges);
			final Random random = new Random();
			final PassengerDemand demand = demand(simulator, stationOfPlatform);
			routes.destinationsByPlatform().keySet().forEach(platformId -> network.spawn(platformId, routes, demand, minutes, current, now, random));
			network.expire(now);

			final Set<Long> vehicleIds = new HashSet<>();
			final Set<Long> stillBoarding = new HashSet<>();
			final LineStats lineStats = LINE_STATS.computeIfAbsent(dimension, key -> new LineStats());
			int riding = 0;
			for (final Vehicle vehicle : vehicles(simulator)) {
				vehicleIds.add(vehicle.getId());
				final long routeId = vehicle.vehicleExtraData.getThisRouteId();
				if (vehicle.getIsOnRoute()) {
					final int cars = Math.max(1, vehicle.vehicleExtraData.immutableVehicleCars.size());
					lineStats.sample(routeId, network.ridingOn(vehicle.getId()), cars * current.seatsPerCar(), deviation(vehicle), now);
				}
				if (!vehicle.isMoving() && vehicle.getIsOnRoute()) {
					final long platformId = vehicle.vehicleExtraData.getThisPlatformId();
					final Platform platform = simulator.platformIdMap.get(platformId);
					final Route route = simulator.routeIdMap.get(vehicle.vehicleExtraData.getThisRouteId());
					if (platform != null && platform.area != null && route != null) {
						final int cars = Math.max(1, vehicle.vehicleExtraData.immutableVehicleCars.size());
						// MTR keeps the door target open while a train is dwelling with its doors released
						final PassengerNetwork.Exchange exchange = network.exchange(vehicle.getId(), platformId, platform.area.getId(), upcomingStations(route, platformId, vehicle.vehicleExtraData.getStopIndex()), cars, current, vehicle.vehicleExtraData.getDoorMultiplier() > 0, routes, now);
						if (exchange.more()) {
							stillBoarding.add(vehicle.getId());
						}
						lineStats.boarded(routeId, exchange.boarded(), now);
					}
				}
				riding += network.ridingOn(vehicle.getId());
			}
			network.retain(vehicleIds, platformsToKeep(simulator));
			final Map<Long, String> lineNames = new HashMap<>();
			simulator.routes.forEach(route -> lineNames.put(route.getId(), lineName(route)));
			lineStats.retain(lineNames.keySet());
			LINES.put(dimension, List.copyOf(lineStats.lastHour(now, lineNames)));
			BoardingHold.set(dimension, stillBoarding);

			final double micros = (System.nanoTime() - start) / 1000D;
			final double cost = COST.getOrDefault(dimension, micros) * 0.9 + micros * 0.1;
			COST.put(dimension, cost);
			COUNTS.put(dimension, new Counts(network.waitingCounts(), network.ridingCounts()));
			STATS.put(dimension, new Stats(network.waitingTotal(), riding, network.boardedTotal(), network.alightedTotal(), Math.round(cost)));
		} catch (Exception e) {
			Init.LOGGER.error("Passengers could not update", e);
		}
	}

	/** Platforms whose waiting passengers stay: every platform that still exists, with a route or not. */
	public static Set<Long> platformsToKeep(Data data) {
		final Set<Long> platforms = new HashSet<>();
		data.platforms.forEach(platform -> platforms.add(platform.getId()));
		return platforms;
	}

	/** Every platform a route stops at, with the stations reachable from it by staying on that route. */
	public static Map<Long, long[]> destinationsByPlatform(Data simulator) {
		final Map<Long, Set<Long>> sets = new HashMap<>();
		for (final Route route : simulator.routes) {
			final List<RoutePlatformData> stops = route.getRoutePlatforms();
			for (int i = 0; i < stops.size(); i++) {
				final Platform platform = stops.get(i).platform;
				if (platform == null) {
					continue;
				}
				final Set<Long> reachable = sets.computeIfAbsent(platform.getId(), id -> new HashSet<>());
				final long here = platform.area == null ? 0 : platform.area.getId();
				for (int j = i + 1; j < stops.size(); j++) {
					final Platform later = stops.get(j).platform;
					if (later != null && later.area != null && later.area.getId() != here) {
						reachable.add(later.area.getId());
					}
				}
			}
		}
		final Map<Long, long[]> result = new HashMap<>();
		sets.forEach((platformId, stations) -> {
			if (!stations.isEmpty()) {
				result.put(platformId, stations.stream().mapToLong(Long::longValue).toArray());
			}
		});
		return result;
	}

	/** Each station's centre and size (its route calls), for {@link PassengerDemand}. */
	static PassengerDemand demand(Data data, Map<Long, Long> stationOfPlatform) {
		final Map<Long, Integer> calls = new HashMap<>();
		for (final Route route : data.routes) {
			for (final RoutePlatformData stop : route.getRoutePlatforms()) {
				if (stop.platform != null && stop.platform.area != null) {
					calls.merge(stop.platform.area.getId(), 1, Integer::sum);
				}
			}
		}
		final Map<Long, PassengerDemand.Place> places = new HashMap<>();
		for (final Station station : data.stations) {
			final Position center = station.getCenter();
			if (center != null) {
				places.put(station.getId(), new PassengerDemand.Place(center.getX(), center.getZ(), calls.getOrDefault(station.getId(), 1)));
			}
		}
		return new PassengerDemand(places, stationOfPlatform);
	}

	/** Stations after this platform on the route. The stop index picks the right visit when a route calls twice. */
	static Set<Long> upcomingStations(Route route, long platformId, int stopIndex) {
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		int index = -1;
		for (int i = Math.max(0, stopIndex - 1); i < stops.size() && index < 0; i++) {
			if (stops.get(i).platform != null && stops.get(i).platform.getId() == platformId) {
				index = i;
			}
		}
		for (int i = 0; i < stops.size() && index < 0; i++) {
			if (stops.get(i).platform != null && stops.get(i).platform.getId() == platformId) {
				index = i;
			}
		}
		final Set<Long> upcoming = new HashSet<>();
		for (int i = index + 1; index >= 0 && i < stops.size(); i++) {
			final Platform later = stops.get(i).platform;
			final Station station = later == null ? null : later.area;
			if (station != null) {
				upcoming.add(station.getId());
			}
		}
		return upcoming;
	}

	/** Each line's last hour in this world's dimension, busiest first; empty until passengers have run a while. */
	public static List<LineStats.Line> lines(ServerWorld world) {
		return LINES.getOrDefault(Init.getWorldId(new org.mtr.mapping.holder.World(world)), List.of());
	}

	/** MTR names hold every language split by {@code |}; the first is enough here. */
	private static String lineName(Route route) {
		final String number = route.getRouteNumber() == null ? "" : route.getRouteNumber().split("\\|")[0].trim();
		final String name = route.getName() == null ? "" : route.getName().split("\\|")[0].trim();
		return number.isEmpty() ? name : number + " " + name;
	}

	/** How late a train runs, in milliseconds (MTR keeps it private on the train). 0 when it cannot be read. */
	private static long deviation(Vehicle vehicle) {
		try {
			if (deviationField == null) {
				deviationField = Vehicle.class.getDeclaredField("deviation");
				deviationField.setAccessible(true);
			}
			return deviationField.getLong(vehicle);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	private static List<Vehicle> vehicles(Simulator simulator) {
		final List<Vehicle> result = new ArrayList<>();
		try {
			if (vehiclesField == null) {
				vehiclesField = Siding.class.getDeclaredField("vehicles");
				vehiclesField.setAccessible(true);
			}
			for (final Siding siding : simulator.sidings) {
				if (vehiclesField.get(siding) instanceof Collection<?> collection) {
					for (final Object object : collection) {
						if (object instanceof Vehicle vehicle) {
							result.add(vehicle);
						}
					}
				}
			}
		} catch (ReflectiveOperationException e) {
			Init.LOGGER.error("Passengers cannot read trains", e);
		}
		return result;
	}

	/**
	 * Turns passengers on, finds the nearest MTR platform to {@code near}, and fills it with waiting people through the
	 * normal network. The service's next second keeps them alive, boards them if a train stops, and sends new counts.
	 */
	public static void demo(MinecraftServer server, ServerWorld world, BlockPos near, int count, ServerPlayerEntity player) {
		final ObjectImmutableList<Simulator> simulators = simulators();
		if (simulators == null) {
			tell(player, "MTR is not ready yet; try again in a moment.", Formatting.RED);
			return;
		}
		final String dimension = Init.getWorldId(new org.mtr.mapping.holder.World(world));
		for (final Simulator simulator : simulators) {
			if (!simulator.dimension.equals(dimension)) {
				continue;
			}
			// Only the on switch is saved. The operator's caps stay; the demo's own numbers apply to this one fill.
			final State state = state(server);
			final PassengerNetwork.Settings saved = state.settings;
			final PassengerNetwork.Settings on = new PassengerNetwork.Settings(true, saved.perPlatformPerMinute(), saved.maxWaitingPerPlatform(), saved.maxTotal(), saved.seatsPerCar());
			state.settings = on;
			state.markDirty();
			settings = on;
			final PassengerNetwork.Settings demo = new PassengerNetwork.Settings(true, PassengerNetwork.Settings.MAX_PER_MINUTE, PassengerNetwork.Settings.MAX_WAITING, PassengerNetwork.Settings.MAX_TOTAL, on.seatsPerCar());
			simulator.run(() -> {
				final Platform platform = nearestPlatform(simulator, near);
				if (platform == null) {
					server.execute(() -> tell(player, "No MTR platform within 128 blocks; stand on or beside a platform.", Formatting.RED));
					return;
				}
				final PassengerNetwork network = NETWORKS.computeIfAbsent(dimension, key -> new PassengerNetwork());
				long[] destinations = destinationsByPlatform(simulator).get(platform.getId());
				final boolean served = destinations != null && destinations.length > 0;
				if (!served) {
					final long station = platform.area == null ? platform.getId() : platform.area.getId();
					destinations = new long[]{station == Long.MAX_VALUE ? station - 1 : station + 1};
				}
				network.spawn(platform.getId(), destinations, (count + 0.5) / PassengerNetwork.Settings.MAX_PER_MINUTE, demo, System.currentTimeMillis(), new Random());
				final int waiting = network.waitingTotal();
				final int riding = network.ridingCounts().values().stream().mapToInt(Integer::intValue).sum();
				final int here = network.waitingAt(platform.getId());
				final Position mid = platform.getMidPosition();
				final int away = (int) Math.round(Math.sqrt(near.getSquaredDistance(mid.getX(), mid.getY(), mid.getZ())));
				COUNTS.put(dimension, new Counts(network.waitingCounts(), network.ridingCounts()));
				STATS.put(dimension, new Stats(waiting, riding, network.boardedTotal(), network.alightedTotal(), 0));
				server.execute(() -> {
					server.getPlayerManager().getPlayerList().forEach(PassengerService::send);
					final String station = platform.getStationName().isBlank() ? platform.getName() : platform.getStationName();
					tell(player, "Passenger demo: " + here + " waiting at " + (station.isBlank() ? "the nearest platform" : station)
							+ ", " + away + " blocks from you at " + mid.getX() + " " + mid.getY() + " " + mid.getZ() + ".", Formatting.GREEN);
					tell(player, served ? "Figures show when you are near it, once /atr_passenger_draw on is set."
							: "No route stops here, so nobody will board. Add this platform to a route with a running train.", served ? Formatting.GRAY : Formatting.YELLOW);
				});
			});
			return;
		}
		tell(player, "No MTR simulator for this dimension.", Formatting.RED);
	}

	/** Clears the demo network, removes the counts and turns passengers off again. The caps stay. */
	public static void clearDemo(MinecraftServer server, ServerWorld world, ServerPlayerEntity player) {
		final ObjectImmutableList<Simulator> simulators = simulators();
		if (simulators == null) {
			tell(player, "MTR is not ready yet.", Formatting.RED);
			return;
		}
		final String dimension = Init.getWorldId(new org.mtr.mapping.holder.World(world));
		for (final Simulator simulator : simulators) {
			if (!simulator.dimension.equals(dimension)) {
				continue;
			}
			final State state = state(server);
			final PassengerNetwork.Settings saved = state.settings;
			final PassengerNetwork.Settings off = new PassengerNetwork.Settings(false, saved.perPlatformPerMinute(), saved.maxWaitingPerPlatform(), saved.maxTotal(), saved.seatsPerCar());
			state.settings = off;
			state.markDirty();
			settings = off;
			simulator.run(() -> {
				final PassengerNetwork network = NETWORKS.get(dimension);
				if (network != null) {
					network.clear();
				}
				COUNTS.remove(dimension);
				STATS.remove(dimension);
				server.execute(() -> {
					server.getPlayerManager().getPlayerList().forEach(PassengerService::send);
					tell(player, "Passenger demo cleared; passengers are off.", Formatting.GRAY);
				});
			});
			return;
		}
		tell(player, "No MTR simulator for this dimension.", Formatting.RED);
	}

	private static Platform nearestPlatform(Simulator simulator, BlockPos near) {
		Platform best = null;
		double bestDistance = 128 * 128;
		for (final Platform platform : simulator.platforms) {
			final Position mid = platform.getMidPosition();
			if (mid == null) {
				continue;
			}
			final double dx = mid.getX() - near.getX() - 0.5;
			final double dy = mid.getY() - near.getY();
			final double dz = mid.getZ() - near.getZ() - 0.5;
			final double distance = dx * dx + dy * dy + dz * dz;
			if (distance < bestDistance) {
				best = platform;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static void tell(ServerPlayerEntity player, String message, Formatting formatting) {
		if (!player.isRemoved()) {
			player.sendMessage(Text.literal(message).formatted(formatting), false);
		}
	}

	private static void send(ServerPlayerEntity player) {
		final PacketByteBuf buf = PacketByteBufs.create();
		write(buf, settings);
		final String dimension = Init.getWorldId(new org.mtr.mapping.holder.World(player.getServerWorld()));
		final Stats stats = STATS.getOrDefault(dimension, Stats.NONE);
		buf.writeVarInt(stats.waiting());
		buf.writeVarInt(stats.riding());
		buf.writeVarLong(stats.boarded());
		buf.writeVarLong(stats.alighted());
		buf.writeVarLong(stats.costMicros());
		final Counts counts = settings.enabled() ? COUNTS.getOrDefault(dimension, Counts.NONE) : Counts.NONE;
		writeCounts(buf, counts.waiting());
		writeCounts(buf, counts.riding());
		ServerPlayNetworking.send(player, SYNC, buf);
	}

	private static void writeCounts(PacketByteBuf buf, Map<Long, Integer> counts) {
		buf.writeVarInt(counts.size());
		counts.forEach((id, count) -> {
			buf.writeLong(id);
			buf.writeVarInt(count);
		});
	}

	public static Map<Long, Integer> readCounts(PacketByteBuf buf) {
		final int size = buf.readVarInt();
		final Map<Long, Integer> counts = new HashMap<>();
		for (int i = 0; i < size; i++) {
			counts.put(buf.readLong(), buf.readVarInt());
		}
		return counts;
	}

	@Nullable
	public static ObjectImmutableList<Simulator> simulators() {
		return MtrSimulators.get();
	}

	private static State state(MinecraftServer server) {
		return Compat.getOrCreate(server.getOverworld().getPersistentStateManager(), State::fromNbt, () -> {
			// saved straight away, so the choice made on first load sticks when the world is older next time
			final State state = new State(PassengerNetwork.Settings.forFirstLoad(server.getOverworld().getTime()));
			state.markDirty();
			return state;
		}, FILE);
	}

	private static final class State extends PersistentState {

		private PassengerNetwork.Settings settings;

		private State(PassengerNetwork.Settings settings) {
			this.settings = settings;
		}

		private static State fromNbt(NbtCompound nbt) {
			final PassengerNetwork.Settings fallback = PassengerNetwork.Settings.DEFAULT;
			return new State(new PassengerNetwork.Settings(
					nbt.getBoolean("enabled"),
					nbt.contains("per_minute") ? nbt.getInt("per_minute") : fallback.perPlatformPerMinute(),
					nbt.contains("max_waiting") ? nbt.getInt("max_waiting") : fallback.maxWaitingPerPlatform(),
					nbt.contains("max_total") ? nbt.getInt("max_total") : fallback.maxTotal(),
					nbt.contains("seats") ? nbt.getInt("seats") : fallback.seatsPerCar()
			).clamped());
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt) {
			nbt.putBoolean("enabled", settings.enabled());
			nbt.putInt("per_minute", settings.perPlatformPerMinute());
			nbt.putInt("max_waiting", settings.maxWaitingPerPlatform());
			nbt.putInt("max_total", settings.maxTotal());
			nbt.putInt("seats", settings.seatsPerCar());
			return nbt;
		}
	}
}
