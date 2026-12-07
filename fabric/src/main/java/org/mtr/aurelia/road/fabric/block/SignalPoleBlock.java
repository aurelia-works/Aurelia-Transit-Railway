package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.util.shape.VoxelShape;

/**
 * A traffic signal pole (traffic lights brief): a 114 mm galvanised steel tube, as UK and US signal poles are. Its
 * {@code base} is the pole's lowest block, whose tube runs on down into the block below, so a pole stood on a footway's
 * thin top layer meets the paving instead of floating over it.
 */
public class SignalPoleBlock extends FixtureBlock {
    public static final BooleanProperty BASE = BooleanProperty.of("base");
    static final VoxelShape POLE = Block.createCuboidShape(7, 0, 7, 9, 16, 9);

    public SignalPoleBlock(Settings settings) {
        super(settings);
        setDefaultState(this.stateManager.getDefaultState().with(BASE, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(BASE);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        Block below = context.getWorld().getBlockState(context.getBlockPos().down()).getBlock();
        return getDefaultState().with(BASE, !(below instanceof SignalPoleBlock || below instanceof SignalFacingBlock));
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return POLE;
    }
}
