package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * A traffic signal controller's roadside cabinet (traffic lights brief), as Siemens and Swarco cabinets stand at the back of
 * UK footways (US: an aluminium NEMA cabinet). It runs one junction or one crossing: its block entity keeps where its heads
 * are and which timing it runs, and sets what they show ({@link SignalControllerBlockEntity}). Only on the server.
 */
public class SignalControllerBlock extends SignalFacingBlock implements BlockEntityProvider {
    public SignalControllerBlock(Settings settings) {
        super(settings, new double[] {1.5, 0, 3.5, 14.5, 15, 12.5});
        setDefaultState(this.stateManager.getDefaultState().with(FACING, Direction.NORTH));
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SignalControllerBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        if (world.isClient || type != StratosBlocks.SIGNAL_CONTROLLER_ENTITY) {
            return null;
        }
        return (tickWorld, pos, tickState, entity) -> ((SignalControllerBlockEntity) entity).tick(tickWorld);
    }
}
