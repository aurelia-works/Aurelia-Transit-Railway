package org.mtr.aurelia.depot;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.dashboard.DashboardPackets;
import org.mtr.aurelia.track.ServerRails;
import org.mtr.core.data.Data;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.generated.operation.UpdateDataResponseSchema;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Turns two stations joined by track into a running line with one request: finds a siding or lays one at the end of the
 * track, puts a train on it, and makes the two routes, the depot and the timetable a player would otherwise set up in five
 * dashboard screens. Everything it makes is ordinary MTR data, so it can be changed or deleted in the dashboard.
 */
public final class LineStarter {

	public static final Identifier ASK = new Identifier("mtr", "atr_line_start");
	public static final Identifier ANSWER = new Identifier("mtr", "atr_line_started");

	/** Lengths tried for a new siding, longest first: four, three and two small cars, then two of the shortest. */
	private static final int[] SIDING_LENGTHS = {86, 65, 44, 28};
	private static final int MIN_SIDING_LENGTH = 28;
	/** Free space a siding needs: a block to each side and four up. */
	private static final int CLEAR_SIDE = 1;
	private static final int CLEAR_HEIGHT = 4;
	/** Stations looked at, nearest the player first, and how long the simulator may be kept busy. */
	private static final int MAX_STATIONS = 6;
	private static final long MAX_NANOS = 100_000_000;
	private static final int MAX_MIDDLE_CARS = 4;
	private static final int MAX_TRAINS_SENT = 8;
	/** The colours new lines get, one after the other. */
	public static final int[] COLORS = {0x2F6BFF, 0xE4002B, 0x00A651, 0xF58220, 0x8E44AD, 0x00A3AD};
	private static final LineStartTurns TURNS = new LineStartTurns();

	private LineStarter() {
	}

	/** The order is sent to clients; add new ones at the end. */
	public enum Outcome {
		/** Trains are on their way. {@code name} is the line. */
		STARTED,
		/** Fewer than two stations with platforms. */
		TWO_STATIONS,
		/** The stations are not joined; {@code gap} says where the track stops. */
		NOT_JOINED,
		/** No siding, and no free track end with room for one. */
		NO_SIDING,
		/** Every pair of joined stations nearby has a line already. */
		ALREADY,
		/** The player may not edit, sent no train, or MTR did not take it; the log has MTR's reason. */
		FAILED
	}

	/** @param gap only with {@link Outcome#NOT_JOINED} */
	public record Answer(Outcome outcome, String name, @Nullable TrackGap.Result gap) {
		private Answer(Outcome outcome) {
			this(outcome, "", null);
		}
	}

	/** One kind of train as the client's resources describe it: its front, middle and rear car. */
	public record Train(VehicleCar front, VehicleCar middle, VehicleCar rear) {
	}

	/** Where a siding can go: from the track's end {@code from}, straight on in {@code angle} for one of {@code lengths}; or in place of the turn-back rail there. */
	private record End(Position from, Angle angle, @Nullable Position replaces, List<Integer> lengths) {
	}

	/** @param siding a free siding as JSON, null to lay one at one of {@code ends}; @param depot its depot without routes, if any */
	private record Plan(Answer refusal, long platform1, long platform2, String station1, String station2, int platformLength, int lineNumber,
						@Nullable JsonObject siding, @Nullable JsonObject depot, List<End> ends) {
		private static Plan refuse(Answer answer) {
			return new Plan(answer, 0, 0, "", "", 0, 0, null, null, List.of());
		}
	}

	public static void registerServer() {
		ServerTickEvents.END_SERVER_TICK.register(server -> TURNS.tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TURNS.clear());
		ServerPlayNetworking.registerGlobalReceiver(ASK, (server, player, handler, buf, response) -> {
			final List<Train> trains = readTrains(buf);
			server.execute(() -> start(player, trains));
		});
	}

	/** Client: asks for a line, with the trains it may use, best first. */
	public static PacketByteBuf request(List<Train> trains) {
		final PacketByteBuf buf = PacketByteBufs.create();
		writeTrains(buf, trains);
		return buf;
	}

	public static void writeTrains(PacketByteBuf buf, List<Train> trains) {
		buf.writeVarInt(trains.size());
		trains.forEach(train -> {
			writeCar(buf, train.front);
			writeCar(buf, train.middle);
			writeCar(buf, train.rear);
		});
	}

	public static List<Train> readTrains(PacketByteBuf buf) {
		final List<Train> trains = new ArrayList<>();
		final int count = Math.min(MAX_TRAINS_SENT, buf.readVarInt());
		for (int i = 0; i < count; i++) {
			trains.add(new Train(readCar(buf), readCar(buf), readCar(buf)));
		}
		return trains;
	}

	/** Client: reads the server's answer. */
	public static Answer read(PacketByteBuf buf) {
		final Outcome outcome = buf.readEnumConstant(Outcome.class);
		final String name = buf.readString();
		return new Answer(outcome, name, buf.readBoolean() ? TrackGapSync.readGap(buf) : null);
	}

	private static void answer(ServerPlayerEntity player, Answer answer) {
		if (!player.isDisconnected()) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeEnumConstant(answer.outcome);
			buf.writeString(answer.name);
			buf.writeBoolean(answer.gap != null);
			if (answer.gap != null) {
				TrackGapSync.writeGap(buf, answer.gap);
			}
			ServerPlayNetworking.send(player, ANSWER, buf);
		}
	}

	private static void start(ServerPlayerEntity player, List<Train> trains) {
		if (!DashboardPackets.mayEdit(player) || trains.isEmpty()) {
			answer(player, new Answer(Outcome.FAILED));
			return;
		}
		TURNS.ask(player.getUuid(), new Turn(player, player.getServerWorld(), trains));
	}

	/** A player's request, planned only once the one before it has its answer. */
	private record Turn(ServerPlayerEntity player, ServerWorld world, List<Train> trains) implements LineStartTurns.Request {
		@Override
		public void begin() {
			if (player.isDisconnected()) {
				TURNS.done(this);
				return;
			}
			if (!stillMay()) {
				reply(new Answer(Outcome.FAILED));
				return;
			}
			final Position here = new Position(player.getBlockX(), player.getBlockY(), player.getBlockZ());
			ServerRails.withSimulator(player.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(world)), simulator -> plan(simulator, here), plan -> {
				if (!TURNS.holds(this)) {
					return;
				}
				if (plan == null || !stillMay()) {
					reply(new Answer(Outcome.FAILED));
				} else if (plan.refusal != null) {
					reply(plan.refusal);
				} else {
					try {
						build(this, world, plan);
					} catch (RuntimeException e) {
						Init.LOGGER.error("[ATR] A new line could not be built", e);
						reply(new Answer(Outcome.FAILED));
					}
				}
			});
		}

		/** Not when they died, changed world or lost the right to edit while waiting. */
		private boolean stillMay() {
			return !player.isRemoved() && player.getServerWorld() == world && DashboardPackets.mayEdit(player);
		}

		@Override
		public void giveUp() {
			Init.LOGGER.warn("[ATR] No answer from MTR about a new line; taking the next request");
			reply(new Answer(Outcome.FAILED));
		}

		private void reply(Answer answer) {
			if (!TURNS.holds(this)) {
				return;
			}
			answer(player, answer);
			TURNS.done(this);
		}
	}

	// The simulator's thread: which stations, and where a train can be kept

	private static Plan plan(Simulator simulator, Position here) {
		final long deadline = System.nanoTime() + MAX_NANOS;
		final List<Station> stations = new ArrayList<>();
		for (final Station station : simulator.stations) {
			if (!platforms(station).isEmpty()) {
				stations.add(station);
			}
		}
		stations.sort(Comparator.comparingLong(station -> distance(station, here)));
		if (stations.size() < 2) {
			return Plan.refuse(new Answer(Outcome.TWO_STATIONS));
		}
		final int count = Math.min(MAX_STATIONS, stations.size());
		TrackGap.Result firstGap = null;
		boolean joined = false;
		for (int far = 1; far < count; far++) {
			for (int near = 0; near < far; near++) {
				if (hasLine(simulator, stations.get(near), stations.get(far))) {
					joined = true;
					continue;
				}
				for (final Platform platform1 : platforms(stations.get(near))) {
					for (final Platform platform2 : platforms(stations.get(far))) {
						if (System.nanoTime() > deadline) {
							return refusal(firstGap, joined);
						}
						final TrackGap.Result there = TrackGap.find(simulator, platform1.getRandomPosition(), platform2.getRandomPosition());
						final TrackGap.Result back = there.kind() == TrackGap.Kind.OPEN ? TrackGap.find(simulator, platform2.getRandomPosition(), platform1.getRandomPosition()) : there;
						if (back.kind() == TrackGap.Kind.OPEN) {
							return plan(simulator, platform1, platform2);
						} else if (firstGap == null || better(back, firstGap)) {
							firstGap = back;
						}
					}
				}
			}
		}
		return refusal(firstGap, joined);
	}

	private static Plan refusal(@Nullable TrackGap.Result gap, boolean joined) {
		return Plan.refuse(gap == null || joined && gap.kind() == TrackGap.Kind.NOT_JOINED ? new Answer(joined ? Outcome.ALREADY : Outcome.FAILED) : new Answer(Outcome.NOT_JOINED, "", gap));
	}

	/** Track that is joined but not usable comes first, then the shortest gap. */
	private static boolean better(TrackGap.Result gap, TrackGap.Result than) {
		if (gap.kind() != than.kind()) {
			return than.kind() == TrackGap.Kind.NOT_JOINED;
		}
		return gap.from().manhattanDistance(gap.to()) < than.from().manhattanDistance(than.to());
	}

	private static Plan plan(Simulator simulator, Platform platform1, Platform platform2) {
		final Position stop = platform1.getRandomPosition();
		Siding siding = null;
		for (final Siding each : simulator.sidings) {
			if (each.getTransportMode() == TransportMode.TRAIN && unused(each) && each.getRailLength() >= MIN_SIDING_LENGTH - 2
					&& (siding == null || each.getMidPosition().manhattanDistance(stop) < siding.getMidPosition().manhattanDistance(stop))
					&& TrackGap.find(simulator, each.getRandomPosition(), stop).kind() == TrackGap.Kind.OPEN) {
				siding = each;
			}
		}
		final List<End> ends = siding == null ? ends(simulator, stop, platform2.getRandomPosition()) : List.of();
		final long lines = simulator.routes.stream().map(route -> route.getName().split("\\|\\|")[0]).distinct().count();
		return new Plan(null, platform1.getId(), platform2.getId(), platform1.area.getName(), platform2.area.getName(), Math.min(length(platform1), length(platform2)), (int) lines + 1,
				siding == null ? null : Utilities.getJsonObjectFromData(siding), siding == null || siding.area == null ? null : Utilities.getJsonObjectFromData(siding.area), ends);
	}

	/** Building a line replaces the siding's train and the timetable of its whole depot, so neither may be set up already. */
	private static boolean unused(Siding siding) {
		return empty(siding) && (siding.area == null || siding.area.routes.isEmpty() && siding.area.savedRails.stream().allMatch(LineStarter::empty));
	}

	private static boolean empty(Siding siding) {
		return siding.getVehicleCars().isEmpty() && !siding.getIsManual();
	}

	/** Every end of the joined track from which a train could set off to {@code stop}, nearest either stop first. */
	private static List<End> ends(Simulator simulator, Position stop, Position otherStop) {
		final List<End> ends = new ArrayList<>();
		for (final Position position : TrackGap.looseEnds(simulator.positionsToRail, stop)) {
			final Object2ObjectOpenHashMap<Position, Rail> connected = simulator.positionsToRail.get(position);
			if (connected == null || connected.size() != 1) {
				continue;
			}
			final Position next = connected.keySet().iterator().next();
			final Rail rail = connected.get(next);
			if (rail.isSiding() || TrackGap.find(simulator, position, stop).kind() != TrackGap.Kind.OPEN) {
				continue;
			}
			final boolean straight = position.getY() == next.getY() && (position.getX() == next.getX() || position.getZ() == next.getZ());
			if (rail.canTurnBack() && straight && position.manhattanDistance(next) >= MIN_SIDING_LENGTH && !inDepot(simulator, position, next)) {
				ends.add(new End(next, rail.getStartAngle(next), position, List.of()));
			}
			final Angle angle = rail.getStartAngle(position).getOpposite();
			final List<Integer> lengths = Arrays.stream(SIDING_LENGTHS).filter(length -> !inDepot(simulator, position, far(position, angle, length))).boxed().toList();
			if (!lengths.isEmpty()) {
				ends.add(new End(position, angle, null, lengths));
			}
		}
		ends.sort(Comparator.comparingLong(end -> Math.min(end.from.manhattanDistance(stop), end.from.manhattanDistance(otherStop))));
		return ends;
	}

	/** MTR gives a siding to the depot its middle is in, so a new line's siding must not have its middle in another depot. */
	private static boolean inDepot(Simulator simulator, Position end1, Position end2) {
		// halved the way MTR does it
		final Position middle = new Position((end1.getX() + end2.getX()) / 2, (end1.getY() + end2.getY()) / 2, (end1.getZ() + end2.getZ()) / 2);
		return simulator.depots.stream().anyMatch(depot -> depot.getTransportMode() == TransportMode.TRAIN && depot.inArea(middle));
	}

	/** The other end of a siding laid straight on from {@code from}. */
	private static Position far(Position from, Angle angle, int length) {
		return new Position(from.getX() + Math.round(angle.cos) * length, from.getY(), from.getZ() + Math.round(angle.sin) * length);
	}

	private static List<Platform> platforms(Station station) {
		final List<Platform> platforms = new ArrayList<>();
		for (final Platform platform : station.savedRails) {
			if (platform.getTransportMode() == TransportMode.TRAIN) {
				platforms.add(platform);
			}
		}
		return platforms;
	}

	private static long distance(Station station, Position here) {
		return platforms(station).stream().mapToLong(platform -> platform.getMidPosition().manhattanDistance(here)).min().orElse(Long.MAX_VALUE);
	}

	private static int length(Platform platform) {
		final Position position = platform.getRandomPosition();
		return (int) position.manhattanDistance(platform.getOtherPosition(position));
	}

	private static boolean hasLine(Simulator simulator, Station station1, Station station2) {
		for (final Route route : simulator.routes) {
			boolean first = false;
			boolean second = false;
			for (final RoutePlatformData stop : route.getRoutePlatforms()) {
				first |= stop.platform != null && stop.platform.area == station1;
				second |= stop.platform != null && stop.platform.area == station2;
			}
			if (first && second) {
				return true;
			}
		}
		return false;
	}

	// The server's thread: the siding's blocks, then MTR's data

	private static void build(Turn turn, ServerWorld world, Plan plan) {
		if (plan.siding != null) {
			line(turn, world, plan, new Siding(new JsonReader(plan.siding), new MinecraftClientData()));
			return;
		}
		final Position[] ends = layable(world, plan.ends);
		if (ends == null) {
			turn.reply(new Answer(Outcome.NO_SIDING));
			return;
		}
		final Angle angle = Angle.fromAngle((float) Math.toDegrees(Math.atan2(ends[1].getZ() - ends[0].getZ(), ends[1].getX() - ends[0].getX())));
		final Rail rail = Rail.newSidingRail(ends[0], angle, ends[1], angle.getOpposite(), Rail.Shape.QUADRATIC, 0, ObjectArrayList.of("default"), TransportMode.TRAIN);
		send(world, new UpdateDataRequest(new MinecraftClientData()).addRail(rail), response -> {
			if (!TURNS.holds(turn)) {
				return;
			}
			final Siding siding = sidings(response).stream().filter(each -> each.containsPos(ends[0]) && each.containsPos(ends[1])).findFirst().orElse(null);
			if (siding == null) {
				Init.LOGGER.warn("[ATR] MTR formed no siding on the rail laid for a new line");
				turn.reply(new Answer(Outcome.FAILED));
			} else {
				line(turn, world, plan, siding);
			}
		});
	}

	/** Places the node at the far end of the first spot with room, and returns where the siding starts and ends. */
	@Nullable
	private static Position[] layable(ServerWorld world, List<End> ends) {
		for (final End end : ends) {
			final BlockPos from = block(end.from);
			final BlockState node = node(world, from);
			if (node == null) {
				continue;
			}
			if (end.replaces != null) {
				return new Position[]{end.from, end.replaces};
			}
			final int dx = (int) Math.round(end.angle.cos);
			final int dz = (int) Math.round(end.angle.sin);
			if (Math.abs(end.angle.cos - dx) > 0.01 || Math.abs(end.angle.sin - dz) > 0.01) {
				continue;
			}
			final int room = room(world, from, dx, dz);
			for (final int length : end.lengths) {
				if (length <= room) {
					final Position to = far(end.from, end.angle, length);
					world.setBlockState(from, connected(node));
					world.setBlockState(block(to), connected(node));
					return new Position[]{end.from, to};
				}
			}
		}
		return null;
	}

	/** How many blocks on from the node are free for a train, up to the longest siding. Never loads a chunk. */
	private static int room(ServerWorld world, BlockPos from, int dx, int dz) {
		final BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int along = 1; along <= SIDING_LENGTHS[0]; along++) {
			for (int side = -CLEAR_SIDE; side <= CLEAR_SIDE; side++) {
				final int x = from.getX() + dx * along + dz * side;
				final int z = from.getZ() + dz * along + dx * side;
				if (!world.isChunkLoaded(x >> 4, z >> 4)) {
					return along - 1;
				}
				for (int up = 0; up < CLEAR_HEIGHT; up++) {
					final BlockState state = world.getBlockState(pos.set(x, from.getY() + up, z));
					if (!state.isReplaceable() || !state.getFluidState().isEmpty()) {
						return along - 1;
					}
				}
			}
		}
		return SIDING_LENGTHS[0];
	}

	private static void line(Turn turn, ServerWorld world, Plan plan, Siding siding) {
		final ObjectArrayList<VehicleCar> cars = cars(turn.trains, siding.getRailLength(), plan.platformLength);
		if (cars == null) {
			turn.reply(new Answer(Outcome.NO_SIDING));
			return;
		}
		siding.setVehicleCars(cars);
		siding.setMaxVehicles(1);
		final String name = "Line " + plan.lineNumber;
		final int color = COLORS[(plan.lineNumber - 1) % COLORS.length];
		final Route there = route(name + "||" + plan.station2, color, plan.platform1, plan.platform2);
		final Route back = route(name + "||" + plan.station1, color, plan.platform2, plan.platform1);
		final Depot depot = plan.depot == null ? depot(new MinecraftClientData(), name, siding, world.getBottomY(), world.getTopY()) : new Depot(new JsonReader(plan.depot), new MinecraftClientData());
		toAndFro(depot, there, back, 4);
		send(world, new UpdateDataRequest(new MinecraftClientData()).addSiding(siding).addRoute(there).addRoute(back).addDepot(depot), made -> {
			if (!TURNS.holds(turn)) {
				return;
			}
			DepotPaths.generate(new org.mtr.mapping.holder.MinecraftServer(world.getServer()), new org.mtr.mapping.holder.World(world), depot.getId(),
					() -> turn.reply(new Answer(Outcome.STARTED, name, null)));
		});
	}

	/** A depot round a siding. */
	public static Depot depot(Data data, String name, Siding siding, long bottom, long top) {
		final Depot depot = new Depot(TransportMode.TRAIN, data);
		depot.setName(name);
		final Position end1 = siding.getRandomPosition();
		final Position end2 = siding.getOtherPosition(end1);
		depot.setCorners(new Position(Math.min(end1.getX(), end2.getX()) - 2, bottom, Math.min(end1.getZ(), end2.getZ()) - 2),
				new Position(Math.max(end1.getX(), end2.getX()) + 2, top, Math.max(end1.getZ(), end2.getZ()) + 2));
		return depot;
	}

	/** Sends the depot's trains there and back all day, {@code frequency} of them an hour in MTR's count. */
	public static void toAndFro(Depot depot, Route there, Route back, int frequency) {
		depot.getRouteIds().add(there.getId());
		depot.getRouteIds().add(back.getId());
		depot.setUseRealTime(false);
		// the train goes to and fro for good; without this it would go back to its siding after each round
		depot.setRepeatInfinitely(true);
		for (int hour = 0; hour < 24; hour++) {
			depot.setFrequency(hour, frequency);
		}
	}

	private static Route route(String name, int color, long from, long to) {
		return route(new MinecraftClientData(), name, color, from, to);
	}

	/** A route that calls at {@code platforms} in turn. */
	public static Route route(Data data, String name, int color, long... platforms) {
		final Route route = new Route(TransportMode.TRAIN, data);
		route.setName(name);
		route.setColor(color);
		for (final long platform : platforms) {
			route.getRoutePlatforms().add(new RoutePlatformData(platform));
		}
		return route;
	}

	/** The first train that fits the siding, as long as the platform lets it be; null when none fits. */
	@Nullable
	public static ObjectArrayList<VehicleCar> cars(List<Train> trains, double sidingLength, int platformLength) {
		for (final int room : new int[]{(int) Math.min(sidingLength, platformLength), (int) sidingLength}) {
			for (final Train train : trains) {
				final double ends = train.front.getLength() + train.rear.getLength();
				if (ends + 1 <= room) {
					final int middle = train.middle.getLength() <= 0 ? 0 : (int) Math.min(MAX_MIDDLE_CARS, (room - 1 - ends) / train.middle.getLength());
					final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
					cars.add(train.front);
					for (int i = 0; i < middle; i++) {
						cars.add(train.middle);
					}
					cars.add(train.rear);
					return cars;
				}
			}
		}
		return null;
	}

	private static void send(ServerWorld world, UpdateDataRequest request, java.util.function.Consumer<UpdateDataResponse> then) {
		Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(world.getServer()), new org.mtr.mapping.holder.World(world), request, (UpdateDataResponse response) -> {
			PacketUpdateData.sendDirectlyToClientDepotUpdate(new org.mtr.mapping.holder.ServerWorld(world), response);
			then.accept(response);
		}, UpdateDataResponse.class);
	}

	/** The sidings MTR formed ({@code getSidings()} is package private; its schema field is protected). */
	@SuppressWarnings("unchecked")
	private static List<Siding> sidings(UpdateDataResponse response) {
		try {
			final java.lang.reflect.Field field = UpdateDataResponseSchema.class.getDeclaredField("sidings");
			field.setAccessible(true);
			return (List<Siding>) field.get(response);
		} catch (ReflectiveOperationException | RuntimeException e) {
			Init.LOGGER.error("[ATR] Cannot read the sidings MTR formed", e);
			return List.of();
		}
	}

	private static BlockPos block(Position position) {
		return new BlockPos((int) position.getX(), (int) position.getY(), (int) position.getZ());
	}

	/** The rail node at {@code pos}, or null when its chunk is not loaded or there is none. */
	@Nullable
	private static BlockState node(ServerWorld world, BlockPos pos) {
		final BlockState state = world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4) ? world.getBlockState(pos) : null;
		return state != null && state.getBlock() instanceof BlockNode ? state : null;
	}

	private static BlockState connected(BlockState state) {
		return state.getBlock().getStateManager().getProperty("is_connected") instanceof BooleanProperty property ? state.with(property, true) : state;
	}

	private static void writeCar(PacketByteBuf buf, VehicleCar car) {
		buf.writeString(Utilities.getJsonObjectFromData(car).toString());
	}

	private static VehicleCar readCar(PacketByteBuf buf) {
		return new VehicleCar(new JsonReader(Utilities.parseJson(buf.readString(1024))));
	}
}
