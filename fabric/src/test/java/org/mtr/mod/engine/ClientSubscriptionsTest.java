package org.mtr.mod.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.Client;
import org.mtr.core.data.Position;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ClientSubscriptionsTest {

	private static final UUID HOST = new UUID(1, 1);
	private static final UUID PEER = new UUID(2, 2);
	private static final String[] DIMENSIONS = {"minecraft/overworld", "minecraft/the_nether"};

	@Test
	void departureCannotBeResurrectedByAnAlreadyQueuedRequest(@TempDir Path saves) {
		final Simulator origin = simulator(saves, 0);
		final Simulator destination = simulator(saves, 1);
		request(origin, HOST);
		request(origin, PEER);
		request(destination, HOST);
		origin.tick();
		destination.tick();
		final Client original = client(origin, HOST);
		final Client peer = client(origin, PEER);
		final Client otherDimension = client(destination, HOST);

		final AtomicReference<Client> beforeRemoval = request(origin, HOST);
		ClientSubscriptions.enqueueForget(origin, HOST);
		origin.tick();
		assertNotNull(original);
		assertSame(original, beforeRemoval.get(), "an earlier request must still run before departure");
		assertNull(client(origin, HOST), "a pending request must not revive a departed subscriber");
		origin.tick();
		assertNull(client(origin, HOST), "an idle origin must not retain the departed UUID");
		assertNotNull(peer);
		assertSame(peer, client(origin, PEER));
		assertNotNull(otherDimension);
		assertSame(otherDimension, client(destination, HOST));
	}

	@Test
	void immediateReturnKeepsTheNewSubscriptionEvenOnTheSameTick(@TempDir Path saves) {
		final Simulator origin = simulator(saves, 0);
		request(origin, HOST);
		request(origin, PEER);
		origin.tick();
		final Client old = client(origin, HOST);
		final Client peer = client(origin, PEER);
		assertNotNull(old);
		assertNotNull(peer);

		final AtomicReference<Client> beforeRemoval = request(origin, HOST);
		ClientSubscriptions.enqueueForget(origin, HOST);
		ClientSubscriptions.enqueueForget(origin, HOST);
		final AtomicReference<Client> afterReturn = request(origin, HOST);
		origin.tick();

		assertSame(old, beforeRemoval.get());
		assertNotNull(afterReturn.get(), "the returning request must register");
		assertNotSame(old, afterReturn.get(), "the old subscription belongs to the previous visit");
		assertSame(afterReturn.get(), client(origin, HOST), "cleanup must not remove the fresh registration");
		assertSame(peer, client(origin, PEER));
	}

	@Test
	void acceptedOldRideUpdateCannotSurviveDepartureOrEraseThePeer(@TempDir Path saves) {
		final Simulator origin = simulator(saves, 0);
		final Simulator destination = simulator(saves, 1);
		request(origin, HOST);
		queueRideUpdate(destination, HOST, 52);
		queueRideUpdate(origin, PEER, 73);
		queueRideUpdate(origin, HOST, 17);
		ClientSubscriptions.enqueueRetirement(origin, HOST, true, true);
		origin.tick();
		destination.tick();

		assertNull(client(origin, HOST));
		assertFalse(origin.isRiding(HOST, 17), "the finally accepted ride update must precede cleanup");
		assertTrue(origin.isRiding(PEER, 73));
		assertTrue(destination.isRiding(HOST, 52));
	}

	@Test
	void sameWorldRespawnKeepsViewButOnlyLaterRideUpdatesMayReboard(@TempDir Path saves) {
		final Simulator world = simulator(saves, 0);
		request(world, HOST);
		queueRideUpdate(world, PEER, 73);
		queueRideUpdate(world, HOST, 17);
		world.tick();
		final Client subscription = client(world, HOST);
		assertNotNull(subscription);
		assertTrue(world.isRiding(HOST, 17));

		ClientSubscriptions.enqueueRetirement(world, HOST, false, true);
		final AtomicReference<Client> afterRespawn = request(world, HOST);
		queueRideUpdate(world, HOST, 52);
		world.tick();

		assertSame(subscription, afterRespawn.get());
		assertFalse(world.isRiding(HOST, 17));
		assertTrue(world.isRiding(HOST, 52));
		assertTrue(world.isRiding(PEER, 73));
	}

	@Test
	void absentClientViewDoesNotActAsAPhysicalDismount(@TempDir Path saves) {
		final Simulator world = simulator(saves, 0);
		request(world, HOST);
		queueRideUpdate(world, HOST, 17);
		ClientSubscriptions.enqueueForget(world, HOST);
		world.tick();

		assertNull(client(world, HOST));
		assertTrue(world.isRiding(HOST, 17), "only authenticated lifecycle events may clear a ride");
	}

	private static void queueRideUpdate(Simulator simulator, UUID rider, long vehicle) {
		// Use the real pinned Core inbox as the schedule boundary. There is no track
		// fixture in JUnit; the GameTest and client/server replay cover actual riders.
		simulator.sendMessageC2S(new QueueObject(OperationProcessor.GET_DATA, new DataRequest(rider, new Position(0, 64, 0), 64),
				response -> simulator.ride(rider, vehicle), DataResponse.class));
	}

	private static Simulator simulator(Path saves, int dimension) {
		return new Simulator(DIMENSIONS[dimension], DIMENSIONS, saves, false);
	}

	private static Client client(Simulator simulator, UUID uuid) {
		return simulator.clients.stream().filter(client -> client.uuid.equals(uuid)).findFirst().orElse(null);
	}

	private static AtomicReference<Client> request(Simulator simulator, UUID uuid) {
		final AtomicReference<Client> observed = new AtomicReference<>();
		simulator.sendMessageC2S(new QueueObject(OperationProcessor.GET_DATA, new DataRequest(uuid, new Position(0, 64, 0), 64),
				response -> observed.set(client(simulator, uuid)), DataResponse.class));
		return observed;
	}
}
