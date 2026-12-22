package org.mtr.mod.packet;

import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonPrimitive;
import org.mtr.mod.client.MinecraftClientData;

/**
 * The bundled engine works out a depot's departures in a loop that never ends when an hour's frequency is negative or very
 * large, and the frequency is saved, so one packet from a client could stop the server for good. The engine's own fix (fork
 * PR #4) isn't in the bundled jar. This applies the same range to what clients send, and {@code ClockFaceTimetableMixin} to what
 * the engine reads, for worlds that were saved with such a value.
 */
public final class DepotFrequencyLimit {

	/** One departure a minute of the day, as in the engine's fix; the depot screens stop at 20. */
	private static final long MAX_FREQUENCY = 240;

	private DepotFrequencyLimit() {
	}

	public static long clamp(long frequency) {
		return Math.max(0, Math.min(MAX_FREQUENCY, frequency));
	}

	/** The request as sent, with every depot's frequencies brought into range. */
	static UpdateDataRequest read(JsonReader jsonReader) {
		final UpdateDataRequest request = new UpdateDataRequest(jsonReader, new MinecraftClientData());
		if (inRange(jsonReader)) {
			return request;
		}
		final JsonObject json = Utilities.getJsonObjectFromData(request);
		json.getAsJsonArray("depots").forEach(depot -> {
			final JsonArray frequencies = depot.getAsJsonObject().getAsJsonArray("frequencies");
			for (int i = 0; i < frequencies.size(); i++) {
				frequencies.set(i, new JsonPrimitive(clamp(frequencies.get(i).getAsLong())));
			}
		});
		return new UpdateDataRequest(new JsonReader(json), new MinecraftClientData());
	}

	private static boolean inRange(JsonReader jsonReader) {
		final boolean[] inRange = {true};
		jsonReader.iterateReaderArray("depots", () -> {
		}, depot -> depot.iterateLongArray("frequencies", () -> {
		}, frequency -> inRange[0] &= frequency == clamp(frequency)));
		return inRange[0];
	}
}
