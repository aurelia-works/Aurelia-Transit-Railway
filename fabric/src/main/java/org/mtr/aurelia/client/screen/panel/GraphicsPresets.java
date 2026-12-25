package org.mtr.aurelia.client.screen.panel;

import org.mtr.aurelia.client.PassengerDrawSettings;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;

/**
 * Curated Fast / Balanced / Fancy graphics presets for the Home screen. Never overwrites hand-tuned settings on its own:
 * {@link #detect(Client)} returns {@link Preset#CUSTOM} whenever any tracked setting differs from the three profiles,
 * and {@link #apply(Preset, Client)} runs only when the player clicks a preset button.
 */
public final class GraphicsPresets {

	public enum Preset {
		FAST("fast", 8, 6, true, true, true, true, false),
		BALANCED("balanced", 12, 10, true, true, true, true, true),
		FANCY("fancy", 0, 0, false, false, true, false, true),
		CUSTOM("custom", -1, -1, false, false, false, false, false);

		public final String key;
		final int railChunks;
		final int trainChunks;
		final boolean railLod;
		final boolean trainLod;
		final boolean cullOffScreen;
		final boolean cheapShadows;
		final boolean drawPassengers;

		Preset(String key, int railChunks, int trainChunks, boolean railLod, boolean trainLod,
				boolean cullOffScreen, boolean cheapShadows, boolean drawPassengers) {
			this.key = key;
			this.railChunks = railChunks;
			this.trainChunks = trainChunks;
			this.railLod = railLod;
			this.trainLod = trainLod;
			this.cullOffScreen = cullOffScreen;
			this.cheapShadows = cheapShadows;
			this.drawPassengers = drawPassengers;
		}
	}

	private GraphicsPresets() {
	}

	/** Matches the player's current settings to a preset, or {@link Preset#CUSTOM} when hand-tuned. */
	public static Preset detect(Client client) {
		final boolean drawPassengers = PassengerDrawSettings.get().draw();
		for (final Preset preset : new Preset[]{Preset.FAST, Preset.BALANCED, Preset.FANCY}) {
			if (matches(preset, client, drawPassengers)) {
				return preset;
			}
		}
		return Preset.CUSTOM;
	}

	private static boolean matches(Preset preset, Client client, boolean drawPassengers) {
		return client.getRailViewChunks() == preset.railChunks
				&& client.getTrainViewChunks() == preset.trainChunks
				&& client.getRailLod() == preset.railLod
				&& client.getTrainLod() == preset.trainLod
				&& client.getCullOffScreen() == preset.cullOffScreen
				&& client.getCheapShadows() == preset.cheapShadows
				&& drawPassengers == preset.drawPassengers;
	}

	/** Applies one of the three named presets explicitly when the player clicks it. */
	public static void apply(Preset preset, Client client) {
		if (preset == Preset.CUSTOM) {
			return;
		}
		client.setRailViewChunks(preset.railChunks);
		client.setTrainViewChunks(preset.trainChunks);
		if (client.getRailLod() != preset.railLod) {
			client.toggleRailLod();
		}
		if (client.getTrainLod() != preset.trainLod) {
			client.toggleTrainLod();
		}
		if (client.getCullOffScreen() != preset.cullOffScreen) {
			client.toggleCullOffScreen();
		}
		if (client.getCheapShadows() != preset.cheapShadows) {
			client.toggleCheapShadows();
		}
		if (PassengerDrawSettings.get().draw() != preset.drawPassengers) {
			PassengerDrawSettings.setDraw(preset.drawPassengers);
		}
		Config.save();
	}
}
