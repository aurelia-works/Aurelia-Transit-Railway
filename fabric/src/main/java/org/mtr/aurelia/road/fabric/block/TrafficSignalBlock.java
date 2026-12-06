package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.state.StateManager;

/**
 * A three-aspect vehicle signal head on its pole (traffic lights brief), modelled on the UK's 200 mm Siemens Helios and
 * US 12-inch polycarbonate heads in street photos: UK black with a white-bordered backboard, US yellow on a black
 * backboard, each lens under its hood. Its {@code aspect} is what its controller sets; it shows red until one does.
 */
public class TrafficSignalBlock extends SignalFacingBlock {
    public TrafficSignalBlock(Settings settings) {
        super(settings, new double[] {7, 0, 7, 9, 16, 9}, new double[] {4, 0.5, 0.5, 12, 15.5, 6.5}, new double[] {2, 0, 6.5, 14, 16, 7});
        setDefaultState(this.stateManager.getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH)
                .with(SignalParts.REGION, SignalParts.Region.UK).with(SignalParts.VEHICLE_ASPECT, SignalParts.VehicleAspect.RED));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(SignalParts.REGION, SignalParts.VEHICLE_ASPECT);
    }
}
