package org.mtr.init;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import org.mtr.aurelia.render.FarView;
import org.mtr.aurelia.render.FramePacer;
import org.mtr.aurelia.render.ViewCulling;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.render.BlockEntityCounter;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.MtrFrameStats;

public final class MTRClient implements ClientModInitializer {

	private long lastRefreshCheck;
	private int refreshRate;

	@Override
	public void onInitializeClient() {
		// Register before MTR's join callback replaces the cache. Keep its numbered lambdas unchanged.
		InitClient.REGISTRY_CLIENT.eventRegistryClient.registerClientJoin(DynamicTextureCache::retireCurrent);
		InitClient.REGISTRY_CLIENT.eventRegistryClient.registerClientDisconnect(DynamicTextureCache::retireCurrent);

		InitClient.init();
		ViewCulling.register();
		WorldRenderEvents.BEFORE_ENTITIES.register(MainRenderer::beforeEntities);
		WorldRenderEvents.AFTER_ENTITIES.register(MainRenderer::afterEntities);
		FarView.register();
		WorldRenderEvents.END.register(context -> {
			BlockEntityCounter.endFrame();
			final long now = System.nanoTime();
			final MinecraftClient client = MinecraftClient.getInstance();
			final int cap = client.options.getMaxFps().getValue();
			final boolean vsync = client.options.getEnableVsync().getValue();
			if (vsync && (lastRefreshCheck == 0 || now - lastRefreshCheck >= 1_000_000_000L)) {
				refreshRate = client.getWindow().getRefreshRate();
				lastRefreshCheck = now;
			}
			FramePacer.INSTANCE.frame(now, cap == GameOptions.MAX_FRAMERATE ? 0 : cap, vsync ? refreshRate : 0, client.isWindowFocused() && !client.isPaused());
			DynamicTextureCache.instance.uploadFrame();
			// Uploads used to run inside render(). Keep them in the MTR CPU statistic after moving them here.
			final long end = System.nanoTime();
			MtrFrameStats.INSTANCE.mtrRender(end - now);
			MtrFrameStats.INSTANCE.frame(end);
		});
	}
}
