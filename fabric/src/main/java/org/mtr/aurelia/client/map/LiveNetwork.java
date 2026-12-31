package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.mod.InitClient;
import org.mtr.mod.packet.PacketForwardClientRequest;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * What AureliaMap shows of the running railway, for the maps in the game: the way each line really runs along the rails and
 * every train of this dimension, also those far from the player. It asks the server for the same data AureliaMap asks for
 * ({@code /atr/api/map}), and only while a map is open. A server without it never answers, and the maps go on without.
 */
public final class LiveNetwork {

	/** A train, gliding from where it was to where the server last said it is. */
	public static final class Train {

		public final int colour;
		public final String number;
		public final boolean moving;
		private final double fromX;
		private final double fromZ;
		private final double toX;
		private final double toZ;
		private final long start = AureliaMotion.now();

		private Train(JsonObject json, @Nullable Train before) {
			final boolean suspended = json.get("suspended").getAsBoolean();
			colour = suspended ? 0xFF888888 : 0xFF000000 | Integer.parseInt(json.get("color").getAsString(), 16);
			number = json.get("routeNumber").getAsString();
			moving = json.get("moving").getAsBoolean();
			final JsonArray head = json.getAsJsonArray("head");
			toX = head.get(0).getAsDouble();
			toZ = head.get(2).getAsDouble();
			// one that turned up elsewhere does not fly there
			final boolean glide = before != null && Math.hypot(before.toX - toX, before.toZ - toZ) < 400;
			fromX = glide ? before.x() : toX;
			fromZ = glide ? before.z() : toZ;
		}

		public double x() {
			return fromX + (toX - fromX) * AureliaMotion.progress(start, TRAINS_MILLIS);
		}

		public double z() {
			return fromZ + (toZ - fromZ) * AureliaMotion.progress(start, TRAINS_MILLIS);
		}
	}

	private static final int SHAPES_MILLIS = 30_000;
	private static final int TRAINS_MILLIS = 1_000;
	/** After an edit the shapes are asked for again, no more often than this while edits keep coming. */
	private static final int CHANGED_MILLIS = 2_000;
	/** With no answer for this long the question is asked again, and trains heard of before are no longer shown. */
	private static final int LOST_MILLIS = 10_000;

	private static final Asked DIMENSIONS = new Asked(Integer.MAX_VALUE);
	private static final Asked SHAPES = new Asked(SHAPES_MILLIS);
	private static final Asked TRAINS = new Asked(TRAINS_MILLIS);

	@Nullable
	private static Object world;
	private static int dimension = -1;
	private static Map<String, double[]> shapes = Map.of();
	private static Map<String, Train> trains = Map.of();

	private LiveNetwork() {
	}

	/** Called for every frame a map is drawn: asks for what is due. */
	public static void ask() {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		if (world != client.world) {
			world = client.world;
			dimension = -1;
			shapes = Map.of();
			trains = Map.of();
			DIMENSIONS.reset();
			SHAPES.reset();
			TRAINS.reset();
		}
		if (dimension < 0) {
			final String here = client.world.getRegistryKey().getValue().toString().replace(':', '/');
			DIMENSIONS.ask("/mtr/api/map/stations-and-routes", data -> {
				final JsonArray names = data.getAsJsonArray("dimensions");
				for (int i = 0; i < names.size(); i++) {
					if (names.get(i).getAsString().equals(here)) {
						return i;
					}
				}
				return -1;
			}, index -> dimension = index);
			return;
		}
		SHAPES.ask("/atr/api/map/network?dimension=" + dimension, LiveNetwork::readShapes, read -> shapes = read);
		final Map<String, Train> before = trains;
		TRAINS.ask("/atr/api/map/vehicles?dimension=" + dimension, data -> readTrains(data, before), read -> trains = read);
	}

	/** The server passed on an edit of the railway. Nothing is asked until a map is drawn. */
	public static void changed() {
		SHAPES.changed = true;
	}

	/** Whether a question asked at {@code askedAt} (0: never) is asked again now. */
	static boolean due(long now, long askedAt, boolean waiting, boolean changed, int every) {
		if (askedAt == 0) {
			return true;
		}
		final int after = waiting ? Math.max(LOST_MILLIS, Math.min(every, SHAPES_MILLIS)) : changed ? Math.min(every, CHANGED_MILLIS) : every;
		return now - askedAt >= after;
	}

	/** The way along the rails from one platform to the next as x, z, x, z..., or null when it is not known. */
	@Nullable
	static double[] shape(String fromPlatform, String toPlatform) {
		return shapes.get(fromPlatform + ">" + toPlatform);
	}

	/** Every train on a line in this dimension, or null while the server has not said. */
	@Nullable
	static Collection<Train> trains() {
		return TRAINS.answered && AureliaMotion.now() - TRAINS.answeredAt < LOST_MILLIS ? trains.values() : null;
	}

	private static Map<String, double[]> readShapes(JsonObject data) {
		final Map<String, double[]> read = new HashMap<>();
		for (final JsonElement element : data.getAsJsonArray("routes")) {
			final JsonObject route = element.getAsJsonObject();
			final JsonArray platforms = route.getAsJsonArray("platforms");
			final JsonArray shape = route.getAsJsonArray("shape");
			// where in the shape the train calls; a server before 1.2.1 does not say
			final JsonArray calls = route.getAsJsonArray("calls");
			if (calls == null) {
				continue;
			}
			final List<Integer> guessed = route.getAsJsonArray("straight").asList().stream().map(range -> range.getAsJsonArray().get(0).getAsInt()).toList();
			for (int i = 0; i + 1 < calls.size(); i++) {
				final int first = calls.get(i).getAsInt();
				final int last = calls.get(i + 1).getAsInt();
				if (guessed.contains(first) || last <= first) {
					continue;
				}
				final double[] way = new double[(last - first + 1) * 2];
				for (int j = first; j <= last; j++) {
					final JsonArray point = shape.get(j).getAsJsonArray();
					way[(j - first) * 2] = point.get(0).getAsDouble();
					way[(j - first) * 2 + 1] = point.get(2).getAsDouble();
				}
				read.put(id(platforms, i) + ">" + id(platforms, i + 1), way);
			}
		}
		return read;
	}

	private static String id(JsonArray platforms, int index) {
		return platforms.get(index % platforms.size()).getAsJsonObject().get("id").getAsString();
	}

	private static Map<String, Train> readTrains(JsonObject data, Map<String, Train> before) {
		final Map<String, Train> read = new HashMap<>();
		for (final JsonElement element : data.getAsJsonArray("vehicles")) {
			final JsonObject json = element.getAsJsonObject();
			if (json.get("onRoute").getAsBoolean()) {
				final String id = json.get("id").getAsString();
				read.put(id, new Train(json, before.get(id)));
			}
		}
		return read;
	}

	/** One question to the server: never asked again before its answer, or before that is taken for lost. */
	private static final class Asked {

		private final int every;
		private boolean waiting;
		private boolean answered;
		private boolean changed;
		private long askedAt;
		private long answeredAt;

		private Asked(int every) {
			this.every = every;
		}

		private void reset() {
			waiting = false;
			answered = false;
			changed = false;
			askedAt = 0;
		}

		private <T> void ask(String path, Function<JsonObject, T> reader, Consumer<T> taker) {
			final long now = AureliaMotion.now();
			if (!due(now, askedAt, waiting, changed, every)) {
				return;
			}
			changed = false;
			askedAt = now;
			waiting = true;
			final Object askedIn = world;
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketForwardClientRequest(path, null, (response, sentFrom) -> Util.getMainWorkerExecutor().execute(() -> {
				final T read;
				try {
					read = reader.apply(JsonParser.parseString(response).getAsJsonObject().getAsJsonObject("data"));
				} catch (RuntimeException e) {
					// another mod's or an older server's page instead of the data: asked again later
					return;
				}
				MinecraftClient.getInstance().execute(() -> {
					if (askedIn == world) {
						waiting = false;
						answered = true;
						answeredAt = AureliaMotion.now();
						taker.accept(read);
					}
				});
			})));
		}
	}
}
