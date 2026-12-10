package com.aureliatransit.architecture.block;

import com.aureliatransit.architecture.block.entity.HologramClockBlockEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

import static com.aureliatransit.architecture.util.Shapes.box;

/**
 * A floor projector that shows the world time as a large floating hologram above itself. Its look (size, height,
 * colour, caption) lives in the block entity's NBT.
 */
public class HologramClockBlock extends Block implements BlockEntityProvider {

	private static final VoxelShape SHAPE = box(2, 0, 2, 14, 3, 14);

	public HologramClockBlock(Settings settings) {
		super(settings);
	}

	@Override
	public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new HologramClockBlockEntity(pos, state);
	}
}
