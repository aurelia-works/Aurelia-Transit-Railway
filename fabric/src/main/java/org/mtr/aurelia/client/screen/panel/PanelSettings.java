package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.MinecraftClient;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;

import java.time.LocalTime;

/**
 * The Aurelia panel's own switches, in the {@code panel} section of {@code config/aurelia/settings.json}: which clock the
 * greeting reads (the world's time of day, or the computer's), and whether a settings window pops in or just appears.
 * A missing section or key keeps the default, so old settings files load unchanged.
 */
public final class PanelSettings {

	private static final String REAL_CLOCK = "real_clock";
	private static final String POP_IN = "pop_in";
	private static final String HOME_SKIPPED = "home_skipped";

	private static boolean loaded;
	private static boolean realClock;
	private static boolean popIn = true;
	private static boolean homeSkipped;

	private PanelSettings() {
	}

	/** True when the player skipped the new-player welcome card to view the full Home screen. */
	public static boolean homeSkipped() {
		load();
		return homeSkipped;
	}

	public static void setHomeSkipped(boolean skipped) {
		load();
		if (homeSkipped != skipped) {
			homeSkipped = skipped;
			save();
		}
	}

	/** True: the greeting follows the computer's clock. False (default): Minecraft's time of day. */
	public static boolean realClock() {
		load();
		return realClock;
	}

	public static void toggleRealClock() {
		load();
		realClock = !realClock;
		save();
	}

	/** Whether a section's settings window grows in over the tiles (on by default). */
	public static boolean popIn() {
		load();
		return popIn;
	}

	public static void togglePopIn() {
		load();
		popIn = !popIn;
		save();
	}

	private static void save() {
		final JsonObject json = AureliaSettings.section(AureliaSettings.PANEL);
		json.addProperty(REAL_CLOCK, realClock);
		json.addProperty(POP_IN, popIn);
		json.addProperty(HOME_SKIPPED, homeSkipped);
		AureliaSettings.put(AureliaSettings.PANEL, json);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.PANEL);
		realClock = bool(json.get(REAL_CLOCK), false);
		popIn = bool(json.get(POP_IN), true);
		homeSkipped = bool(json.get(HOME_SKIPPED), false);
	}

	private static boolean bool(JsonElement element, boolean fallback) {
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean() ? element.getAsBoolean() : fallback;
	}

	/** Minutes since midnight: the world's time of day (tick 0 is 06:00), or the computer's clock. */
	public static int minutesOfDay(MinecraftClient client) {
		if (realClock() || client == null || client.world == null) {
			final LocalTime now = LocalTime.now();
			return now.getHour() * 60 + now.getMinute();
		}
		final long ticks = Math.floorMod(client.world.getTimeOfDay(), 24000L);
		return (int) ((ticks * 60 / 1000 + 6 * 60) % (24 * 60));
	}
}
