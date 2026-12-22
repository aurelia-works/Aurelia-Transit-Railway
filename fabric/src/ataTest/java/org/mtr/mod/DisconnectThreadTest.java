package org.mtr.mod;

import com.aureliatransit.architecture.earthworks.world.EarthworksCommand;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.aureliatransit.architecture.station.world.StationSystems;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.fare.AtrFares;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fabric fires DISCONNECT on the connection's network thread. The server thread goes through these maps every tick, and
 * none of them is thread safe, so what a leaving player had must be let go of on the server thread.
 */
class DisconnectThreadTest {

	@BeforeAll
	static void register() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		StationSystems.init();
		AtrFares.registerServer();
		Init.init();
	}

	@Test
	void whatAPlayerHadIsForgottenOnTheServerThread() throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		final ServerPlayerEntity player = FakePlayers.player(server, GameMode.CREATIVE, false);
		final UUID id = player.getUuid();

		StationSessions.setParticlePreview(id, true);
		final Map<UUID, Object> points = map(EarthworksCommand.class, "POINTS");
		points.put(id, null);
		final Map<UUID, Object> riding = map(Init.class, "RIDING_PLAYERS");
		riding.put(id, (Runnable) () -> {
		});
		final Class<?> odometerClass = Class.forName("org.mtr.aurelia.fare.AtrFares$Odometer");
		final Constructor<?> constructor = odometerClass.getDeclaredConstructor();
		constructor.setAccessible(true);
		final Object odometer = constructor.newInstance();
		final Field placed = odometerClass.getDeclaredField("placed");
		placed.setAccessible(true);
		placed.setBoolean(odometer, true);
		final Map<UUID, Object> odometers = map(AtrFares.class, "ODOMETERS");
		odometers.put(id, odometer);

		final Thread network = new Thread(() -> ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(FakePlayers.handler(player), server), "Netty (test)");
		network.start();
		network.join();
		assertEquals("station true, earthworks true, riding true, fare true",
				"station " + StationSessions.particlePreview(id) + ", earthworks " + points.containsKey(id) + ", riding " + riding.containsKey(id) + ", fare " + placed.getBoolean(odometer),
				"the network thread changed what the server thread owns");

		server.runQueued();
		assertEquals("station false, earthworks false, riding false, fare false",
				"station " + StationSessions.particlePreview(id) + ", earthworks " + points.containsKey(id) + ", riding " + riding.containsKey(id) + ", fare " + placed.getBoolean(odometer),
				"the server thread still lets go of it");
		assertTrue(odometers.containsKey(id), "the distance ridden is kept for a relog");
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, Object> map(Class<?> owner, String name) throws ReflectiveOperationException {
		final Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return (Map<UUID, Object>) field.get(null);
	}
}
