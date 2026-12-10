package com.aureliatransit.architecture.live;

import com.aureliatransit.architecture.registry.LiveBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.util.math.BlockPos;

/**
 * Holds an ad screen's {@link AdScreenConfig}; synced to clients with the chunk and on every edit.
 */
public class AdScreenBlockEntity extends BlockEntity {

	private AdScreenConfig config = AdScreenConfig.DEFAULT;

	public AdScreenBlockEntity(BlockPos pos, BlockState state) {
		super(LiveBlocks.AD_SCREEN_ENTITY, pos, state);
	}

	public AdScreenConfig config() {
		return config;
	}

	public void setConfig(AdScreenConfig newConfig) {
		this.config = newConfig.sanitized();
		markDirty();
		if (world != null) {
			world.updateListeners(pos, getCachedState(), getCachedState(), 3);
		}
	}

	@Override
	public void readNbt(NbtCompound nbt) {
		super.readNbt(nbt);
		config = AdScreenConfig.readNbt(nbt);
	}

	@Override
	protected void writeNbt(NbtCompound nbt) {
		super.writeNbt(nbt);
		config.writeNbt(nbt);
	}

	@Override
	public Packet<ClientPlayPacketListener> toUpdatePacket() {
		return BlockEntityUpdateS2CPacket.create(this);
	}

	@Override
	public NbtCompound toInitialChunkDataNbt() {
		return createNbt();
	}
}
