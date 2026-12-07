package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;

/**
 * A crossing's push-button box on its pole (traffic lights brief): UK the grey box with its lit WAIT panel and the tactile
 * cone underneath, US a yellow accessible pedestrian signal button with its arrow sign. {@code wait} is lit until the
 * people may cross, as its controller sets it.
 */
public class PushButtonBlock extends SignalFacingBlock {
    public static final BooleanProperty WAIT = BooleanProperty.of("wait");

    public PushButtonBlock(Settings settings) {
        super(settings, new double[] {7, 0, 7, 9, 16, 9}, new double[] {5, 4, 4, 11, 14.5, 7});
        setDefaultState(this.stateManager.getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH)
                .with(SignalParts.REGION, SignalParts.Region.UK).with(WAIT, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(SignalParts.REGION, WAIT);
    }
}
