package org.mtr.aurelia.render;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.mapping.mapper.MinecraftClientHelper;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Far tracks follow the far land. A far land mod tells ATR how far its land reaches, and with "Far tracks: Auto" on, far
 * tracks reach that far (at most {@link #MAX_BLOCKS}). There is no compile dependency either way:
 * <ul>
 *   <li>Any mod can declare the Fabric entrypoint {@value #ENTRYPOINT} in its {@code fabric.mod.json}, of type
 *   {@link IntSupplier}, returning its far view distance in blocks (0 or less: not drawing far land now). The largest value
 *   of all providers wins.</li>
 *   <li>Distant Horizons is read through its public API ({@code DhApi.Delayed.configs.graphics().chunkRenderDistance()}, in
 *   chunks, and {@code renderingEnabled()}) by reflection, only when Fabric says it is loaded, so its classes are never
 *   touched otherwise.</li>
 *   <li>{@value #GROUND_ENTRYPOINT} ({@link java.util.function.IntBinaryOperator}, (x, z) to ground height) is reserved
 *   for far land mods that know their ground height. Nothing reads it yet.</li>
 * </ul>
 * Trains do not follow the far view distance: they keep their own distance ({@code TrainLod}). The value is read once a
 * client tick, so the render thread and hot paths only read a field.
 */
public final class FarView {

	public static final String ENTRYPOINT = "atr:far_view";
	public static final String GROUND_ENTRYPOINT = "atr:far_ground";
	/** Far tracks never reach past this, whatever the far land says. */
	public static final int MAX_BLOCKS = 2048;
	/** The old maximum of the rail view slider (64 chunks). Past it far tracks are drawn with wider spacing. */
	public static final int OLD_MAX_BLOCKS = 1024;

	private static final String DISTANT_HORIZONS = "distanthorizons";

	private static final List<Provider> PROVIDERS = new ArrayList<>();
	private static boolean loaded;
	@Nullable
	private static DistantHorizons distantHorizons;
	/** Largest far view distance any provider reported at the last client tick, in blocks; 0 when none. */
	private static volatile int detectedBlocks;

	private FarView() {
	}

	/** Called once from the client initialiser. */
	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> update());
	}

	/** The far view distance the far land reported, in blocks, uncapped; 0 when no far land mod reports one. */
	public static int detectedBlocks() {
		return detectedBlocks;
	}

	/**
	 * How far rails are drawn, in blocks: the far view distance (capped) with Auto on and a far land mod reporting one, else
	 * the rail view slider. 0 means the same as Minecraft's render distance, as the slider's 0 does.
	 */
	public static int railViewBlocks() {
		final Client client = Config.getClient();
		final int far = detectedBlocks;
		if (client.getFarTracksAuto() && far > 0) {
			// Never shorter than Minecraft's own render distance, so a short far land can't cut the near rails
			return Math.min(Math.max(far, MinecraftClientHelper.getRenderDistance() * 16), MAX_BLOCKS);
		}
		return client.getRailViewChunks() * 16;
	}

	/** {@link #railViewBlocks()} in whole chunks, rounded up, for the code that counts in chunks. */
	public static int railViewChunks() {
		return (railViewBlocks() + 15) / 16;
	}

	private static void update() {
		if (!loaded) {
			loaded = true;
			load();
		}
		int largest = 0;
		for (int i = 0; i < PROVIDERS.size(); i++) {
			final Provider provider = PROVIDERS.get(i);
			if (provider.failed) {
				continue;
			}
			try {
				largest = Math.max(largest, provider.supplier.getAsInt());
			} catch (RuntimeException | LinkageError e) {
				provider.failed = true;
				AureliaClient.LOGGER.warn("[ATR] Far view provider from {} failed; it is ignored from now on", provider.modId, e);
			}
		}
		if (distantHorizons != null) {
			largest = Math.max(largest, distantHorizons.blocks());
		}
		detectedBlocks = largest;
	}

	private static void load() {
		try {
			for (final EntrypointContainer<IntSupplier> container : FabricLoader.getInstance().getEntrypointContainers(ENTRYPOINT, IntSupplier.class)) {
				final String modId = container.getProvider().getMetadata().getId();
				try {
					PROVIDERS.add(new Provider(modId, container.getEntrypoint()));
					AureliaClient.LOGGER.info("[ATR] Far view provided by {}", modId);
				} catch (RuntimeException | LinkageError e) {
					AureliaClient.LOGGER.warn("[ATR] Far view entrypoint of {} could not be created", modId, e);
				}
			}
		} catch (RuntimeException | LinkageError e) {
			AureliaClient.LOGGER.warn("[ATR] Far view entrypoints could not be read", e);
		}
		if (FabricLoader.getInstance().isModLoaded(DISTANT_HORIZONS)) {
			distantHorizons = DistantHorizons.find();
		}
	}

	private static final class Provider {

		private final String modId;
		private final IntSupplier supplier;
		private boolean failed;

		private Provider(String modId, IntSupplier supplier) {
			this.modId = modId;
			this.supplier = supplier;
		}
	}

	/** Distant Horizons' public API by reflection: {@code DhApi.Delayed.configs} is null until DH has started. */
	private static final class DistantHorizons {

		private final Field configs;
		private final Method graphics;
		private final Method chunkRenderDistance;
		private final Method renderingEnabled;
		private final Method getValue;
		private boolean failed;

		private DistantHorizons(Field configs, Method graphics, Method chunkRenderDistance, Method renderingEnabled, Method getValue) {
			this.configs = configs;
			this.graphics = graphics;
			this.chunkRenderDistance = chunkRenderDistance;
			this.renderingEnabled = renderingEnabled;
			this.getValue = getValue;
		}

		@Nullable
		private static DistantHorizons find() {
			try {
				final Field configs = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed").getField("configs");
				final Method graphics = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig").getMethod("graphics");
				final Class<?> graphicsConfig = Class.forName("com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig");
				final Method getValue = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue").getMethod("getValue");
				AureliaClient.LOGGER.info("[ATR] Far view read from Distant Horizons");
				return new DistantHorizons(configs, graphics, graphicsConfig.getMethod("chunkRenderDistance"), graphicsConfig.getMethod("renderingEnabled"), getValue);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				AureliaClient.LOGGER.warn("[ATR] Distant Horizons is loaded but its API was not found; far tracks do not follow it", e);
				return null;
			}
		}

		/** DH's render distance in blocks, 0 while DH has not started, draws no far land, or its API failed. */
		private int blocks() {
			if (failed) {
				return 0;
			}
			try {
				final Object config = configs.get(null);
				if (config == null) {
					return 0;
				}
				final Object graphicsConfig = graphics.invoke(config);
				if (Boolean.FALSE.equals(getValue.invoke(renderingEnabled.invoke(graphicsConfig)))) {
					return 0;
				}
				final Object chunks = getValue.invoke(chunkRenderDistance.invoke(graphicsConfig));
				return chunks instanceof Integer value ? Math.max(0, value) * 16 : 0;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				failed = true;
				AureliaClient.LOGGER.warn("[ATR] Reading Distant Horizons' render distance failed; far tracks no longer follow it", e);
				return 0;
			}
		}
	}
}
