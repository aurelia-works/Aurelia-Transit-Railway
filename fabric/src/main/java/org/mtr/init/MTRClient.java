package org.mtr.init;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.mtr.aurelia.render.FarView;
import org.mtr.aurelia.render.ViewCulling;
import org.mtr.mod.InitClient;
import org.mtr.mod.render.BlockEntityCounter;
import org.mtr.mod.render.MtrFrameStats;

public final class MTRClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		InitClient.init();
		ViewCulling.register();
		FarView.register();
		WorldRenderEvents.END.register(context -> {
			BlockEntityCounter.endFrame();
			MtrFrameStats.INSTANCE.frame(System.nanoTime());
		});
	}
}
