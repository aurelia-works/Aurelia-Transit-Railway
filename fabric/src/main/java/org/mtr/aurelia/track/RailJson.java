package org.mtr.aurelia.track;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.JsonWriter;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;

import javax.annotation.Nullable;

/**
 * A rail as the core saves it, for editing a copy of it. {@link Rail} keeps its ends, shape and flags protected, so the
 * track tools read and change them through the rail's own JSON: a rail built back from it keeps everything not changed
 * (styles, speed limits each way, one-way, shape, vertical radius, signal colours, platform, siding and turn-back) and,
 * with the same two ends, the same id. No Minecraft here, so it runs in plain tests.
 */
public final class RailJson {

	public static final String POSITION_1 = "position1";
	public static final String POSITION_2 = "position2";
	public static final String ANGLE_1 = "angle1";
	public static final String ANGLE_2 = "angle2";

	private RailJson() {
	}

	public static JsonObject write(Rail rail) {
		final JsonObject jsonObject = new JsonObject();
		rail.serializeData(new JsonWriter(jsonObject));
		return jsonObject;
	}

	/** A rail read back from {@code jsonObject}; null when the core can't read it. */
	@Nullable
	public static Rail read(JsonObject jsonObject) {
		try {
			return new Rail(new JsonReader(jsonObject));
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** A detached copy of {@code rail}, safe to keep after the simulator has moved on. */
	@Nullable
	public static Rail copy(Rail rail) {
		return read(write(rail));
	}

	public static String toText(Rail rail) {
		return write(rail).toString();
	}

	@Nullable
	public static Rail fromText(String text) {
		try {
			return read(JsonParser.parseString(text).getAsJsonObject());
		} catch (RuntimeException e) {
			return null;
		}
	}

	public static Position position1(Rail rail) {
		return position(write(rail), POSITION_1);
	}

	public static Position position2(Rail rail) {
		return position(write(rail), POSITION_2);
	}

	public static Position position(JsonObject jsonObject, String key) {
		final JsonObject position = jsonObject.getAsJsonObject(key);
		return new Position(position.get("x").getAsLong(), position.get("y").getAsLong(), position.get("z").getAsLong());
	}

	public static Angle angle(JsonObject jsonObject, String key) {
		return Angle.valueOf(jsonObject.get(key).getAsString());
	}
}
