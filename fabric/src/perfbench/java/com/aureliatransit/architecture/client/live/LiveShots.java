package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.AdScreenBlockEntity;
import com.aureliatransit.architecture.live.PidsBlockEntity;
import com.aureliatransit.architecture.live.SpeakerBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.math.BlockPos;

/** Dev only: builds the package-private live screens for PanelShots. */
public final class LiveShots {

	public static Screen pids(BlockPos pos, BlockState state) {
		// three blocks wide, on this client only
		final var world = net.minecraft.client.MinecraftClient.getInstance().world;
		final var right = com.aureliatransit.architecture.live.PidsBlock.viewerRight(state.get(com.aureliatransit.architecture.live.PidsBlock.FACING));
		for (int i = 0; i < 3; i++) {
			world.setBlockState(pos.offset(right, i), state.with(com.aureliatransit.architecture.live.PidsBlock.LEFT, i > 0), 0);
		}
		return new PidsScreen(pos, new PidsBlockEntity(pos, state));
	}

	public static Screen speaker(BlockPos pos, BlockState state) {
		return new SpeakerScreen(pos, new SpeakerBlockEntity(pos, state));
	}

	public static Screen ads(BlockPos pos, BlockState state) {
		return new AdScreenScreen(pos, new AdScreenBlockEntity(pos, state));
	}
}
