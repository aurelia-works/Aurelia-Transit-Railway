package org.mtr.mod;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.client.EngineClient;
import org.mtr.aurelia.client.RideSeats;
import org.mtr.mod.engine.EngineFeature;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Fabric fires the client's DISCONNECT on the network thread when the server closes the connection. The client tick and the
 * renderer go through these maps at the same time, and none of them is thread safe, so they are cleared on the client thread.
 * The game throws away the tasks waiting for that thread as it closes the world, so the clearing must not be one of them.
 */
class ClientDisconnectThreadTest {

	/** Queues what it is asked to run, as the real client does when another thread asks. */
	private static final class Client extends MinecraftClient {

		private Deque<Runnable> queued;

		private Client() {
			super(null);
		}

		@Override
		public void execute(Runnable task) {
			queued.add(task);
		}
	}

	@BeforeAll
	static void register() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		EngineClient.register();
		RideSeats.register();
	}

	@Test
	void whatTheServerSentIsForgottenOnTheClientThread() throws Exception {
		final Map<UUID, Object> seats = field(RideSeats.class, "OTHERS");
		seats.put(UUID.randomUUID(), null);
		final Field values = EngineClient.class.getDeclaredField("values");
		values.setAccessible(true);
		final EngineFeature feature = EngineFeature.values()[0];
		values.set(null, new EnumMap<>(Map.of(feature, false)));

		final Client client = FakePlayers.make(Client.class);
		client.queued = new ArrayDeque<>();
		final Thread network = new Thread(() -> ClientPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(null, client), "Netty (test)");
		network.start();
		network.join();
		assertEquals("seats 1, engine switch false", "seats " + seats.size() + ", engine switch " + EngineClient.enabled(feature), "the network thread changed what the client thread owns");

		// MinecraftClient.disconnect() calls cancelTasks() when the tick notices the closed connection
		client.queued.clear();
		ClientTickEvents.START_CLIENT_TICK.invoker().onStartTick(client);
		assertEquals("seats 0, engine switch true", "seats " + seats.size() + ", engine switch " + EngineClient.enabled(feature), "the client thread never forgot the server");
	}

	@SuppressWarnings("unchecked")
	private static <T> T field(Class<?> owner, String name) throws ReflectiveOperationException {
		final Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return (T) field.get(null);
	}
}
