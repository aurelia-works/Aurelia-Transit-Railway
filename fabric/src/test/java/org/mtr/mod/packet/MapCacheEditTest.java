package org.mtr.mod.packet;

import org.junit.jupiter.api.Test;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mod.servlet.MapLayerServlet;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The map's network answer was cached for 60 s whatever was edited meanwhile. */
class MapCacheEditTest {

	@Test
	void anEditTheSimulationTookBuildsTheCachedMapAgain() throws ReflectiveOperationException {
		final Class<?> cachedClass = Class.forName(MapLayerServlet.class.getName() + "$Cached");
		final Constructor<?> constructor = cachedClass.getDeclaredConstructor(long.class);
		constructor.setAccessible(true);
		final Object cached = constructor.newInstance(60_000L);
		final Method get = cachedClass.getDeclaredMethod("get", Supplier.class);
		get.setAccessible(true);
		final AtomicInteger builds = new AtomicInteger();
		final Supplier<JsonObject> builder = () -> {
			builds.incrementAndGet();
			return new JsonObject();
		};

		get.invoke(cached, builder);
		get.invoke(cached, builder);
		assertEquals(1, builds.get(), "nothing changed: one build");

		packet(PacketUpdateData.class).runServerInbound(null, new JsonObject());
		get.invoke(cached, builder);
		assertEquals(2, builds.get(), "after an update");

		packet(PacketDeleteData.class).runServerInbound(null, new JsonObject());
		get.invoke(cached, builder);
		get.invoke(cached, builder);
		assertEquals(3, builds.get(), "after a delete, once");
	}

	private static PacketRequestResponseBase packet(Class<? extends PacketRequestResponseBase> type) throws ReflectiveOperationException {
		final Constructor<? extends PacketRequestResponseBase> constructor = type.getDeclaredConstructor(String.class);
		constructor.setAccessible(true);
		return constructor.newInstance("{}");
	}
}
