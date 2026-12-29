package org.mtr.mod;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.depot.DepotPaths;
import org.mtr.core.Main;
import org.mtr.mapping.holder.MinecraftServer;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** "Start my trains" and the airport waited for good: MTR answers this request without data, and they only took an answer with data. */
class DepotPathsTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void theCallerHearsBackFromTheRealEngine(@TempDir Path folder) throws Exception {
		final Field engine = open(Init.class, "main");
		final Field client = open(MinecraftClient.class, "instance");
		final Object engineBefore = engine.get(null);
		final Object clientBefore = client.get(null);
		// ticked by hand; port 0 opens no web server
		final Main main = new Main(folder, 0, false, false, webserver -> {
		}, "minecraft/overworld");
		try {
			engine.set(null, main);
			// the engine's tick asks the game whether it is paused
			client.set(null, FakePlayers.make(MinecraftClient.class));
			final FakePlayers.Server server = FakePlayers.server();
			final int[] answers = {0};
			DepotPaths.generate(new MinecraftServer(server), null, 1, () -> answers[0]++);
			main.manualTick();
			server.runQueued();
			assertEquals(1, answers[0]);
		} finally {
			engine.set(null, engineBefore);
			client.set(null, clientBefore);
			main.stop();
		}
	}

	private static Field open(Class<?> owner, String name) throws NoSuchFieldException {
		final Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
