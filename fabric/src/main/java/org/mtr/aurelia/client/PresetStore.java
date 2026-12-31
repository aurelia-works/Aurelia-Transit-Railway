package org.mtr.aurelia.client;

import org.mtr.aurelia.preset.PresetFile;
import org.mtr.aurelia.preset.PresetLibrary;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/** Loads the preset file once, on first use; writes it after every change. */
public final class PresetStore {

	private static PresetFile store;

	private PresetStore() {
	}

	private static PresetFile store() {
		if (store == null) {
			store = new PresetFile(file());
			final PresetLibrary library = store.library();
			AureliaClient.LOGGER.info("[ATR] Loaded {} train presets from {}", library.size(), file());
			if (store.lastError() != null) {
				AureliaClient.LOGGER.warn("[ATR] {}", store.lastError());
			}
		}
		return store;
	}

	public static PresetLibrary library() {
		return store().library();
	}

	/** The last load or save error, or null. Shown in the presets screen. */
	public static String lastError() {
		return store == null ? null : store.lastError();
	}

	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(AureliaClient.MOD_ID).resolve("train_presets.json");
	}

	public static boolean save() {
		final PresetFile presets = store();
		final boolean success = presets.save();
		if (!success) {
			AureliaClient.LOGGER.error("[ATR] {}", presets.lastError());
		}
		return success;
	}
}
