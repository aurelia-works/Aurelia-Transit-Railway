package org.mtr.aurelia.client.screen;

import org.mtr.mapping.holder.BlockEntity;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.MinecraftClient;

import javax.annotation.Nullable;

/** What the block screens read their settings from. */
final class BlockScreens {

	private BlockScreens() {
	}

	/** The block entity's data when it is of {@code type}, or null when the block is gone. */
	@Nullable
	static <T> T data(BlockPos pos, Class<T> type) {
		final ClientWorld world = MinecraftClient.getInstance().getWorldMapped();
		final BlockEntity blockEntity = world == null ? null : world.getBlockEntity(pos);
		return blockEntity != null && type.isInstance(blockEntity.data) ? type.cast(blockEntity.data) : null;
	}
}
