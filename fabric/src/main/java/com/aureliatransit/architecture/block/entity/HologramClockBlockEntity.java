package com.aureliatransit.architecture.block.entity;

import com.aureliatransit.architecture.registry.ModBlockEntities;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

/**
 * Look of a hologram clock. The time itself comes from the world.
 */
public class HologramClockBlockEntity extends BlockEntity {

	public static final float DEFAULT_SIZE = 6;
	public static final float DEFAULT_LIFT = 4;
	public static final int DEFAULT_COLOR = 0xC9A6FF;

	private float size = DEFAULT_SIZE;
	private float lift = DEFAULT_LIFT;
	private int color = DEFAULT_COLOR;
	private String caption = "";

	public HologramClockBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.HOLOGRAM_CLOCK, pos, state);
	}

	/** Height of the digits in blocks. */
	public float getSize() {
		return size;
	}

	/** Blocks from the projector to the bottom of the digits. */
	public float getLift() {
		return lift;
	}

	/** RGB of the digits. */
	public int getColor() {
		return color;
	}

	/** Small line under the time, empty for none. */
	public String getCaption() {
		return caption;
	}

	@Override
	public void readNbt(NbtCompound nbt) {
		super.readNbt(nbt);
		size = nbt.contains("Size") ? MathHelper.clamp(nbt.getFloat("Size"), 0.5F, 32) : DEFAULT_SIZE;
		lift = nbt.contains("Lift") ? MathHelper.clamp(nbt.getFloat("Lift"), 0, 64) : DEFAULT_LIFT;
		color = nbt.contains("Color") ? nbt.getInt("Color") & 0xFFFFFF : DEFAULT_COLOR;
		caption = nbt.getString("Caption");
	}

	@Override
	protected void writeNbt(NbtCompound nbt) {
		super.writeNbt(nbt);
		nbt.putFloat("Size", size);
		nbt.putFloat("Lift", lift);
		nbt.putInt("Color", color);
		nbt.putString("Caption", caption);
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
