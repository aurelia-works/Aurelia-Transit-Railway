package org.mtr.aurelia.render.rail;

import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.libraries.com.google.gson.JsonObject;

/**
 * The fallback switch for {@link RailDrawCache}: with "per_frame" on, rails are drawn the old way, piece by piece every
 * frame. Stored in the {@code rail_draw} section of {@code config/aurelia/settings.json}; off when missing, so old
 * settings files load unchanged.
 */
public final class RailDrawSettings {

	private static final String PER_FRAME = "per_frame";

	private static boolean loaded;
	private static boolean perFrame;

	private RailDrawSettings() {
	}

	public static boolean perFrame() {
		load();
		return perFrame;
	}

	public static void togglePerFrame() {
		load();
		perFrame = !perFrame;
		final JsonObject json = AureliaSettings.section(AureliaSettings.RAIL_DRAW);
		json.addProperty(PER_FRAME, perFrame);
		AureliaSettings.put(AureliaSettings.RAIL_DRAW, json);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.RAIL_DRAW);
		try {
			if (json.has(PER_FRAME)) {
				perFrame = json.get(PER_FRAME).getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad rail_draw setting", e);
		}
	}
}
