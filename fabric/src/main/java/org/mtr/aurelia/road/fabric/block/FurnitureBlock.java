package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;

/**
 * A piece of street furniture that looks the same from every side (road furniture brief): a traffic cone or a steel
 * bollard. Its shape is its model's body.
 *
 * <p>{@code sunk}: it stands on a thin top layer (a footway's or a kerb's one layer, or snow's), so its model and shape sit
 * 14/16 lower, on that layer instead of floating over it. Placed by hand it is sunk when the block below is one layer
 * thick; the road tools sink what they stand on a footway.
 */
public class FurnitureBlock extends FixtureBlock {
    public static final BooleanProperty SUNK = BooleanProperty.of("sunk");
    /** How far a sunk piece sits lower, in sixteenths: down to the top of a one-layer block below. */
    static final double SINK = 14;
    private final VoxelShape shape;
    private final VoxelShape sunk;

    /** A piece whose shape is {@code boxes} in sixteenths ({@link #turned}). */
    public FurnitureBlock(Settings settings, double[]... boxes) {
        super(settings);
        this.shape = turned(Direction.NORTH, boxes);
        this.sunk = turned(Direction.NORTH, lowered(boxes));
        setDefaultState(this.stateManager.getDefaultState().with(SUNK, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(SUNK);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(SUNK, sinksOn(context));
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return state.get(SUNK) ? this.sunk : this.shape;
    }

    /** Whether a piece placed by {@code context} stands on a one-layer block, and so is sunk. */
    static boolean sinksOn(ItemPlacementContext context) {
        BlockState below = context.getWorld().getBlockState(context.getBlockPos().down());
        return below.contains(Properties.LAYERS) && below.get(Properties.LAYERS) == 1;
    }

    /** {@code boxes} ({@code x1, y1, z1, x2, y2, z2}) {@link #SINK} lower. */
    static double[][] lowered(double[]... boxes) {
        double[][] out = new double[boxes.length][];
        for (int i = 0; i < boxes.length; i++) {
            double[] box = boxes[i].clone();
            box[1] -= SINK;
            box[4] -= SINK;
            out[i] = box;
        }
        return out;
    }
}
