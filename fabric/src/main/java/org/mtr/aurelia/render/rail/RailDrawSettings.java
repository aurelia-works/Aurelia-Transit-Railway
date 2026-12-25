package org.mtr.aurelia.render.rail;

import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.libraries.com.google.gson.JsonObject;

/**
 * The switch for GPU instancing of trains, and the fallback switch for {@link RailDrawCache}: with "per_frame" on, rails are drawn the old way, piece by piece every
 * frame. Stored in the {@code rail_draw} section of {@code config/aurelia/settings.json}; off when missing, so old
 * settings files load unchanged.
 */
public final class RailDrawSettings {

	private static final String PER_FRAME = "per_frame";
	private static final String INSTANCING = "instancing";

	private static boolean loaded;
	private static boolean perFrame;
	private static boolean instancing = !"false".equals(System.getProperty("atr.vehicleInstancing"));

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

	/** Whether equal parts of many train cars are handed to the graphics card in one call; on when nothing was saved. */
	public static boolean instancing() {
		load();
		return instancing;
	}

	public static void toggleInstancing() {
		load();
		instancing = !instancing;
		final JsonObject json = AureliaSettings.section(AureliaSettings.RAIL_DRAW);
		json.addProperty(INSTANCING, instancing);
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
			if (json.has(INSTANCING)) {
				instancing = json.get(INSTANCING).getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad rail_draw setting", e);
		}
	}
}
