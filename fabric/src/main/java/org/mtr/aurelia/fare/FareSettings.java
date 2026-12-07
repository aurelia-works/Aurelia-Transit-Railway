package org.mtr.aurelia.fare;

import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * The server's fare settings, in their own file {@code config/atr_fares.json}, written with the defaults the first time so
 * there is something to edit. Re-read when the file changes, so an edit applies without a restart. A missing or broken
 * file means the defaults.
 */
public final class FareSettings {

	public static final String FILE = "atr_fares.json";

	private static Path file;
	private static long readModified = Long.MIN_VALUE;
	private static DistanceFare current = DistanceFare.DEFAULT;

	private FareSettings() {
	}

	public static synchronized void init(Path configDir) {
		file = configDir.resolve(FILE);
		if (!Files.exists(file)) {
			try {
				Files.writeString(file, toJson(DistanceFare.DEFAULT).toString(), StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// the defaults still apply
			}
		}
		readModified = Long.MIN_VALUE;
		refresh();
	}

	public static synchronized DistanceFare get() {
		return current;
	}

	/** Re-reads the file if it changed; true when the settings did. */
	public static synchronized boolean refresh() {
		if (file == null) {
			return false;
		}
		long modified;
		try {
			modified = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : -1;
		} catch (IOException e) {
			modified = -1;
		}
		if (modified == readModified) {
			return false;
		}
		readModified = modified;
		DistanceFare read = DistanceFare.DEFAULT;
		if (modified >= 0) {
			try {
				read = fromJson(JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject());
			} catch (IOException | RuntimeException ignored) {
				read = DistanceFare.DEFAULT;
			}
		}
		final boolean changed = !read.equals(current);
		current = read;
		return changed;
	}

	public static DistanceFare fromJson(JsonObject json) {
		final DistanceFare d = DistanceFare.DEFAULT;
		DistanceFare.Mode mode = d.mode();
		if (json.has("mode")) {
			try {
				mode = DistanceFare.Mode.valueOf(json.get("mode").getAsString().trim().toUpperCase(Locale.ROOT));
			} catch (RuntimeException ignored) {
				// an unknown mode keeps the default
			}
		}
		return new DistanceFare(mode, integer(json, "base", d.base()), integer(json, "perKm", d.perKm()), integer(json, "maxFare", d.maxFare()), integer(json, "dailyCap", d.dailyCap()));
	}

	public static JsonObject toJson(DistanceFare fare) {
		final JsonObject json = new JsonObject();
		json.addProperty("mode", fare.mode().name().toLowerCase(Locale.ROOT));
		json.addProperty("base", fare.base());
		json.addProperty("perKm", fare.perKm());
		json.addProperty("maxFare", fare.maxFare());
		json.addProperty("dailyCap", fare.dailyCap());
		return json;
	}

	private static int integer(JsonObject json, String key, int fallback) {
		try {
			return json.has(key) ? json.get(key).getAsInt() : fallback;
		} catch (RuntimeException e) {
			return fallback;
		}
	}
}
