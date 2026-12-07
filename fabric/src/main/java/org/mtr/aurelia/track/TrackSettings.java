package org.mtr.aurelia.track;

import org.mtr.core.data.Position;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;

import javax.annotation.Nullable;

/**
 * The brush's copied track settings: styles, the speed limit each way (so one-way too), signal colours and the track
 * type (turn-back or plain, which with the speed limit is MTR's rail type). Speed limits are kept as "forward" and
 * "backward" from the node the player clicked, so a paste points the same way the player looks. Never copied: the ends,
 * shape, platform and siding (those carry saved platform data), and the transport mode. Copied from a platform or siding,
 * only the styles and signal colours are kept; pasted onto one, only those are changed. Works on the core's rail JSON
 * ({@link RailJson}), so the rail keeps its id and runs in plain tests.
 */
public final class TrackSettings {

	public static final String STYLES = "styles";
	public static final String SPEED_LIMIT_1 = "speedLimit1";
	public static final String SPEED_LIMIT_2 = "speedLimit2";
	public static final String SIGNAL_COLORS = "signalColors";
	public static final String CAN_ACCELERATE = "canAccelerate";
	public static final String CAN_TURN_BACK = "canTurnBack";
	public static final String IS_PLATFORM = "isPlatform";
	public static final String IS_SIDING = "isSiding";
	public static final String TRANSPORT_MODE = "transportMode";
	/** Clipboard only: the speed limit away from the clicked node and towards it, in km/h; missing when copied from a platform or siding. */
	public static final String SPEED_FORWARD = "speedForward";
	public static final String SPEED_BACKWARD = "speedBackward";

	private TrackSettings() {
	}

	/**
	 * The settings of {@code rail}, read as the player sees it from {@code clickedNode} (one of its ends): forward is
	 * away from that node.
	 */
	public static JsonObject copy(JsonObject rail, Position clickedNode) {
		final boolean forwardFrom1 = clickedNode.equals(RailJson.position(rail, RailJson.POSITION_1));
		final JsonObject settings = new JsonObject();
		copyKey(rail, settings, STYLES);
		copyKey(rail, settings, SIGNAL_COLORS);
		copyKey(rail, settings, TRANSPORT_MODE);
		if (!isSavedRail(rail)) {
			settings.addProperty(SPEED_FORWARD, getLong(rail, forwardFrom1 ? SPEED_LIMIT_1 : SPEED_LIMIT_2));
			settings.addProperty(SPEED_BACKWARD, getLong(rail, forwardFrom1 ? SPEED_LIMIT_2 : SPEED_LIMIT_1));
			copyKey(rail, settings, CAN_ACCELERATE);
			copyKey(rail, settings, CAN_TURN_BACK);
		}
		return settings;
	}

	/**
	 * {@code rail} with {@code settings} pasted on, forward being away from {@code fromNode} (one of its ends). Null when
	 * it is a different kind of track (a boat lane, a cable) or the speed limits would leave it closed both ways.
	 */
	@Nullable
	public static JsonObject paste(JsonObject rail, JsonObject settings, Position fromNode) {
		if (settings.has(TRANSPORT_MODE) && rail.has(TRANSPORT_MODE) && !settings.get(TRANSPORT_MODE).equals(rail.get(TRANSPORT_MODE))) {
			return null;
		}
		final boolean forwardFrom1 = fromNode.equals(RailJson.position(rail, RailJson.POSITION_1));
		final JsonObject result = rail.deepCopy();
		copyKey(settings, result, STYLES);
		copyKey(settings, result, SIGNAL_COLORS);
		if (!isSavedRail(rail) && settings.has(SPEED_FORWARD) && settings.has(SPEED_BACKWARD)) {
			final long forward = getLong(settings, SPEED_FORWARD);
			final long backward = getLong(settings, SPEED_BACKWARD);
			if (forward <= 0 && backward <= 0) {
				return null;
			}
			result.addProperty(forwardFrom1 ? SPEED_LIMIT_1 : SPEED_LIMIT_2, forward);
			result.addProperty(forwardFrom1 ? SPEED_LIMIT_2 : SPEED_LIMIT_1, backward);
			copyKey(settings, result, CAN_ACCELERATE);
			copyKey(settings, result, CAN_TURN_BACK);
		}
		return result;
	}

	/** Platforms and sidings: their speed and type belong to the platform or siding, so only looks are pasted on them. */
	public static boolean isSavedRail(JsonObject rail) {
		return getBoolean(rail, IS_PLATFORM) || getBoolean(rail, IS_SIDING);
	}

	public static boolean hasSpeeds(JsonObject settings) {
		return settings.has(SPEED_FORWARD) && settings.has(SPEED_BACKWARD);
	}

	public static long speedForward(JsonObject settings) {
		return getLong(settings, SPEED_FORWARD);
	}

	public static long speedBackward(JsonObject settings) {
		return getLong(settings, SPEED_BACKWARD);
	}

	public static int styleCount(JsonObject settings) {
		return settings.has(STYLES) && settings.get(STYLES).isJsonArray() ? settings.getAsJsonArray(STYLES).size() : 0;
	}

	private static void copyKey(JsonObject from, JsonObject to, String key) {
		final JsonElement element = from.get(key);
		if (element != null) {
			to.add(key, element.deepCopy());
		}
	}

	private static long getLong(JsonObject jsonObject, String key) {
		try {
			return jsonObject.has(key) ? jsonObject.get(key).getAsLong() : 0;
		} catch (RuntimeException e) {
			return 0;
		}
	}

	private static boolean getBoolean(JsonObject jsonObject, String key) {
		try {
			return jsonObject.has(key) && jsonObject.get(key).getAsBoolean();
		} catch (RuntimeException e) {
			return false;
		}
	}
}
