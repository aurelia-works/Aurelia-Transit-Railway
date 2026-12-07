package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.state.StateManager;

/**
 * A pedestrian signal head on its pole (traffic lights brief): UK a puffin's near-side red and green man in one black box,
 * US a countdown-style box with the hand and the walking person. Its {@code aspect} is what its controller sets.
 */
public class PedestrianSignalBlock extends SignalFacingBlock {
    public PedestrianSignalBlock(Settings settings) {
        super(settings, new double[] {7, 0, 7, 9, 16, 9}, new double[] {3.5, 3, 0.5, 12.5, 13.5, 7});
        setDefaultState(this.stateManager.getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH)
                .with(SignalParts.REGION, SignalParts.Region.UK).with(SignalParts.WALK_ASPECT, SignalParts.WalkAspect.STOP));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(SignalParts.REGION, SignalParts.WALK_ASPECT);
    }
}
