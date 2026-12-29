package org.mtr.mod;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.depot.LineStartTurns;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Start my trains" said "Starting..." for good when the server refused without an answer, and it replaced the train, or the
 * manual mode, a player had set on a siding without a route.
 */
class LineStarterTest {

	private static final String[] DIMENSIONS = {"minecraft/overworld"};
	private static final VehicleCar CAR = new VehicleCar("test_car", 10, 2, -3, 3, 0, 0);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void everyRefusalIsAnswered() {
		LineStarter.registerServer();
		final ServerPlayNetworking.PlayChannelHandler receiver = ServerPlayNetworking.unregisterGlobalReceiver(LineStarter.ASK);
		assertEquals(List.of(LineStarter.Outcome.FAILED), answers(receiver, GameMode.SURVIVAL, List.of(new LineStarter.Train(CAR, CAR, CAR))), "a survival player without a dashboard");
		assertEquals(List.of(LineStarter.Outcome.FAILED), answers(receiver, GameMode.CREATIVE, List.of()), "a request without trains");
	}

	@Test
	void oneRequestHasTheTurnAndOneThatNeverEndsIsGivenUp() {
		final LineStartTurns turns = new LineStartTurns();
		final List<String> events = new ArrayList<>();
		final LineStartTurns.Request first = request(events, "first");
		final LineStartTurns.Request again = request(events, "again");
		final UUID second = UUID.randomUUID();
		turns.ask(UUID.randomUUID(), first);
		turns.ask(second, request(events, "second"));
		turns.ask(second, again);
		for (int tick = 1; tick < LineStartTurns.MAX_TICKS; tick++) {
			turns.tick();
		}
		assertEquals(List.of("begin first"), events, "the others wait");

		turns.tick();
		assertEquals(List.of("begin first", "give up first", "begin again"), events, "a player's newer request replaces the waiting one");
		turns.done(first);
		assertFalse(turns.holds(first));
		assertTrue(turns.holds(again), "a late end of a given-up request took the turn from the next one");
		turns.done(again);
		assertFalse(turns.holds(again));
	}

	private static LineStartTurns.Request request(List<String> events, String name) {
		return new LineStartTurns.Request() {
			@Override
			public void begin() {
				events.add("begin " + name);
			}

			@Override
			public void giveUp() {
				events.add("give up " + name);
			}
		};
	}

	@Test
	void aSidingThePlayerSetUpIsLeftAlone(@TempDir Path folder) throws Exception {
		final Simulator simulator = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		final Siding free = siding(simulator, 0, "free");
		// both nearer to the platform than the free one
		siding(simulator, 30, "manual").setIsManual(true);
		siding(simulator, 60, "with a train").setVehicleCars(ObjectArrayList.of(CAR));
		track(simulator, 90, 110);
		station(simulator, 110);
		track(simulator, 140, 200);
		station(simulator, 200);

		simulator.sync();
		assertEquals("free", chosenSiding(simulator));

		free.setVehicleCars(ObjectArrayList.of(CAR));
		assertEquals("none", chosenSiding(simulator), "every siding is set up");
	}

	/** A depot has one timetable, and generating it sends out the trains of all its sidings. */
	@Test
	void aDepotWithASidingThePlayerSetUpIsLeftAlone(@TempDir Path folder) throws Exception {
		final Simulator simulator = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		siding(simulator, 0, "free");
		final Siding neighbour = siding(simulator, 30, "neighbour");
		track(simulator, 60, 110);
		station(simulator, 110);
		track(simulator, 140, 200);
		station(simulator, 200);
		final Depot depot = new Depot(TransportMode.TRAIN, simulator);
		depot.setCorners(new Position(-2, 0, -2), new Position(62, 100, 2));
		simulator.depots.add(depot);

		simulator.sync();
		assertEquals(2, depot.savedRails.size());
		assertEquals("neighbour", chosenSiding(simulator), "nobody set up this depot");

		neighbour.setVehicleCars(ObjectArrayList.of(CAR));
		assertEquals("none", chosenSiding(simulator), "a train");

		neighbour.setVehicleCars(new ObjectArrayList<>());
		neighbour.setIsManual(true);
		assertEquals("none", chosenSiding(simulator), "manual mode");
	}

	/** MTR gives a siding to the depot around its middle, so one laid inside another depot would leave the new line without a train. */
	@Test
	void aNewSidingIsNotLaidInsideAnotherDepot(@TempDir Path folder) throws Exception {
		final Simulator simulator = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		track(simulator, 90, 110);
		station(simulator, 110);
		track(simulator, 140, 200);
		station(simulator, 200);
		simulator.sync();
		assertEquals(Set.of(90L, 230L), newSidingsFrom(simulator), "both ends of the track");

		final Depot depot = new Depot(TransportMode.TRAIN, simulator);
		depot.setCorners(new Position(40, 0, -2), new Position(80, 100, 2));
		simulator.depots.add(depot);
		simulator.sync();
		assertEquals(Set.of(230L), newSidingsFrom(simulator), "only the end away from the depot");

		// far enough off for a shorter siding: 86 blocks from x = 90 have their middle at 47, 65 blocks at 57
		depot.setCorners(new Position(40, 0, -2), new Position(50, 100, 2));
		simulator.sync();
		assertEquals(Set.of(90L, 230L), newSidingsFrom(simulator), "a shorter siding still fits");
	}

	/** What the server sends back for a request that arrives from this player. */
	private static List<LineStarter.Outcome> answers(ServerPlayNetworking.PlayChannelHandler receiver, GameMode gameMode, List<LineStarter.Train> trains) {
		final List<LineStarter.Outcome> answers = new ArrayList<>();
		final FakePlayers.Server server = FakePlayers.server();
		final ServerPlayerEntity player = FakePlayers.player(server, gameMode, false);
		player.networkHandler = FakePlayers.handler(player);
		FakePlayers.set(ServerPlayNetworkHandler.class, player.networkHandler, "connection", new ClientConnection(NetworkSide.SERVERBOUND) {
			@Override
			public void send(Packet<?> packet, PacketCallbacks callbacks) {
				final PacketByteBuf buf = PacketByteBufs.create();
				try {
					packet.write(buf);
				} catch (Exception e) {
					throw new AssertionError(e);
				}
				assertEquals(LineStarter.ANSWER, buf.readIdentifier());
				answers.add(LineStarter.read(buf).outcome());
			}
		});
		receiver.receive(server, player, player.networkHandler, LineStarter.request(trains), null);
		server.runQueued();
		return answers;
	}

	/** The name of the siding the starter would put its train on. */
	private static String chosenSiding(Simulator simulator) throws ReflectiveOperationException {
		final JsonObject siding = (JsonObject) read(plan(simulator), "siding");
		return siding == null ? "none" : siding.get("name").getAsString();
	}

	/** The x of every track end from which the starter may lay a siding. */
	private static Set<Long> newSidingsFrom(Simulator simulator) throws ReflectiveOperationException {
		final Set<Long> from = new HashSet<>();
		for (final Object end : (List<?>) read(plan(simulator), "ends")) {
			from.add(((Position) read(end, "from")).getX());
		}
		return from;
	}

	private static Object plan(Simulator simulator) throws ReflectiveOperationException {
		final Method plan = LineStarter.class.getDeclaredMethod("plan", Simulator.class, Position.class);
		plan.setAccessible(true);
		final Object made = plan.invoke(null, simulator, new Position(100, 64, 0));
		assertNull(read(made, "refusal"), "the two stations are joined");
		return made;
	}

	private static Object read(Object plan, String component) throws ReflectiveOperationException {
		final Method accessor = plan.getClass().getDeclaredMethod(component);
		accessor.setAccessible(true);
		return accessor.invoke(plan);
	}

	private static Siding siding(Simulator simulator, int x, String name) {
		final Position start = new Position(x, 64, 0);
		final Position end = new Position(x + 30, 64, 0);
		simulator.rails.add(Rail.newSidingRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
		final Siding siding = new Siding(start, end, 30, TransportMode.TRAIN, simulator);
		siding.setName(name);
		simulator.sidings.add(siding);
		return siding;
	}

	private static void track(Simulator simulator, int from, int to) {
		simulator.rails.add(Rail.newRail(new Position(from, 64, 0), Angle.E, new Position(to, 64, 0), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, false, TransportMode.TRAIN));
	}

	private static void station(Simulator simulator, int x) {
		final Position start = new Position(x, 64, 0);
		final Position end = new Position(x + 30, 64, 0);
		simulator.rails.add(Rail.newPlatformRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN));
		simulator.platforms.add(new Platform(start, end, TransportMode.TRAIN, simulator));
		final Station station = new Station(simulator);
		station.setCorners(new Position(x - 2, 0, -2), new Position(x + 32, 100, 2));
		simulator.stations.add(station);
	}
}
