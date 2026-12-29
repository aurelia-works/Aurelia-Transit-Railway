package org.mtr.mod.servlet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.mtr.core.Main;
import org.mtr.core.servlet.HttpResponseStatus;
import org.mtr.core.servlet.ServletBase;
import org.mtr.core.servlet.Webserver;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.libraries.javax.servlet.AsyncContext;
import org.mtr.libraries.javax.servlet.http.HttpServlet;
import org.mtr.libraries.javax.servlet.http.HttpServletRequest;
import org.mtr.libraries.javax.servlet.http.HttpServletResponse;
import org.mtr.libraries.org.eclipse.jetty.servlet.ServletHolder;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * {@code /atr/api/map/network} (stations, routes and their shapes along the rails) and {@code /atr/api/map/vehicles} (live vehicle positions) for AureliaMap.
 * Responses are built on the simulation thread and cached (network 60 s or until the next edit, vehicles 1 s), so many viewers cost the server one build per period, and while people edit one every 2 s.
 * Pick a dimension with {@code ?dimension=<index>} like Core's {@code /mtr/api/map} endpoints.
 */
public final class MapLayerServlet extends HttpServlet {

	private static final Logger LOGGER = LogManager.getLogger("MinecraftTransitRailway");
	private static final long NETWORK_CACHE_MILLIS = 60_000;
	private static final long VEHICLES_CACHE_MILLIS = 1_000;
	/** While edits keep coming the lines are searched again no more often than this, however many are watching. */
	static final long REBUILD_MILLIS = 2_000;
	/** Edits of the railway seen so far, by dimension; a response cached before the latest one is built again. */
	private static final Map<String, AtomicLong> EDITS = new ConcurrentHashMap<>();
	private static final AtomicLong ALL_EDITS = new AtomicLong();

	private final Supplier<Main> mainSupplier;
	private final Map<String, Cached> networkCache = new ConcurrentHashMap<>();
	private final Map<String, Cached> vehiclesCache = new ConcurrentHashMap<>();
	private final Map<String, MapLayerJson.ShapeCache> shapeCaches = new ConcurrentHashMap<>();
	@Nullable
	private volatile ObjectImmutableList<Simulator> simulators;

	private MapLayerServlet(Supplier<Main> mainSupplier) {
		this.mainSupplier = mainSupplier;
	}

	@Override
	protected void doGet(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
		final AsyncContext asyncContext = httpServletRequest.startAsync();
		asyncContext.setTimeout(0);
		final String path = httpServletRequest.getPathInfo() == null ? "" : httpServletRequest.getPathInfo().replace("/", "");
		final ObjectImmutableList<Simulator> simulators = getSimulators();
		int dimension = 0;
		try {
			final String dimensionParameter = httpServletRequest.getParameter("dimension");
			dimension = dimensionParameter == null ? 0 : Integer.parseInt(dimensionParameter);
		} catch (NumberFormatException ignored) {
		}

		if (simulators == null) {
			send(httpServletResponse, asyncContext, HttpResponseStatus.INTERNAL_SERVER_ERROR, null);
		} else if (dimension < 0 || dimension >= simulators.size()) {
			send(httpServletResponse, asyncContext, HttpResponseStatus.BAD_REQUEST, null);
		} else {
			final Simulator simulator = simulators.get(dimension);
			switch (path) {
				case "network":
					sendFromSimulator(simulator, httpServletResponse, asyncContext, networkCache.computeIfAbsent(simulator.dimension, key -> new Cached(NETWORK_CACHE_MILLIS, edits(key)::get)), () -> MapLayerJson.network(simulator, shapeCaches.computeIfAbsent(simulator.dimension, key -> new MapLayerJson.ShapeCache())), System.currentTimeMillis());
					break;
				case "vehicles":
					sendFromSimulator(simulator, httpServletResponse, asyncContext, vehiclesCache.computeIfAbsent(simulator.dimension, key -> new Cached(VEHICLES_CACHE_MILLIS, () -> 0)), () -> MapLayerJson.vehicles(simulator), System.currentTimeMillis());
					break;
				default:
					send(httpServletResponse, asyncContext, HttpResponseStatus.NOT_FOUND, null);
			}
		}
	}

	/** Called once the simulation has taken an edit of the railway. */
	public static void networkChanged(@Nullable ServerWorld world) {
		ALL_EDITS.incrementAndGet();
		if (world != null) {
			edits(Init.getWorldId(new World(world.data))).incrementAndGet();
		}
	}

	private static AtomicLong edits(String dimension) {
		return EDITS.computeIfAbsent(dimension, key -> new AtomicLong());
	}

	/**
	 * Core keeps its simulators private and builds the webserver before {@link Main} is returned, so they are looked up on the first request.
	 */
	@Nullable
	@SuppressWarnings("unchecked")
	private ObjectImmutableList<Simulator> getSimulators() {
		if (simulators == null) {
			final Main main = mainSupplier.get();
			if (main != null) {
				try {
					final Field field = Main.class.getDeclaredField("simulators");
					field.setAccessible(true);
					simulators = (ObjectImmutableList<Simulator>) field.get(main);
				} catch (Exception e) {
					LOGGER.error("Map layer cannot reach the simulators", e);
				}
			}
		}
		return simulators;
	}

	/**
	 * Builds the data on the simulation thread and sends it. A failure still answers, because the request has no timeout and would otherwise hang.
	 */
	private static void sendFromSimulator(Simulator simulator, HttpServletResponse httpServletResponse, AsyncContext asyncContext, Cached cached, Supplier<JsonObject> builder, long askedMillis) {
		simulator.run(() -> {
			final long wait = cached.waitMillis(askedMillis, System.currentTimeMillis());
			if (wait > 0) {
				CompletableFuture.delayedExecutor(wait, TimeUnit.MILLISECONDS).execute(() -> sendFromSimulator(simulator, httpServletResponse, asyncContext, cached, builder, askedMillis));
				return;
			}
			final JsonObject data;
			try {
				data = cached.get(askedMillis, builder);
			} catch (Exception e) {
				LOGGER.error("Map layer failed to build a response", e);
				send(httpServletResponse, asyncContext, HttpResponseStatus.INTERNAL_SERVER_ERROR, null);
				return;
			}
			send(httpServletResponse, asyncContext, HttpResponseStatus.OK, data);
		});
	}

	private static void send(HttpServletResponse httpServletResponse, AsyncContext asyncContext, HttpResponseStatus httpResponseStatus, @Nullable JsonObject data) {
		final JsonObject jsonObject = new JsonObject();
		jsonObject.addProperty("code", httpResponseStatus.code);
		jsonObject.addProperty("currentTime", System.currentTimeMillis());
		if (data != null) {
			jsonObject.add("data", data);
		}
		ServletBase.sendResponse(httpServletResponse, asyncContext, jsonObject.toString(), ServletBase.getMimeType("json"), httpResponseStatus);
	}

	public static void setup(Webserver webserver, Supplier<Main> mainSupplier) {
		webserver.addServlet(new ServletHolder(new MapLayerServlet(mainSupplier)), "/atr/api/map/*");
	}

	/**
	 * One cached response. Only touched on its simulator's thread.
	 */
	static final class Cached {

		private final long lifetimeMillis;
		private final LongSupplier edits;
		private long builtMillis;
		private long builtEdits;
		@Nullable
		private JsonObject jsonObject;

		private Cached(long lifetimeMillis) {
			this(lifetimeMillis, ALL_EDITS::get);
		}

		Cached(long lifetimeMillis, LongSupplier edits) {
			this.lifetimeMillis = lifetimeMillis;
			this.edits = edits;
		}

		/** How long a request from {@code askedMillis} waits for the next build; 0 when it can be answered now. */
		long waitMillis(long askedMillis, long now) {
			return jsonObject == null || current(askedMillis, now) ? 0 : Math.max(0, Math.min(lifetimeMillis, REBUILD_MILLIS) - (now - builtMillis));
		}

		/** Built after the question was asked, or nothing was edited since and it is not too old. */
		private boolean current(long askedMillis, long now) {
			return builtMillis > askedMillis || edits.getAsLong() == builtEdits && now - builtMillis < lifetimeMillis;
		}

		private JsonObject get(Supplier<JsonObject> builder) {
			return get(System.currentTimeMillis(), builder);
		}

		JsonObject get(long askedMillis, Supplier<JsonObject> builder) {
			final long now = System.currentTimeMillis();
			if (jsonObject == null || !current(askedMillis, now)) {
				final long seen = edits.getAsLong();
				jsonObject = builder.get();
				// only now: a build that failed is tried again
				builtEdits = seen;
				builtMillis = now;
			}
			return jsonObject;
		}
	}
}
