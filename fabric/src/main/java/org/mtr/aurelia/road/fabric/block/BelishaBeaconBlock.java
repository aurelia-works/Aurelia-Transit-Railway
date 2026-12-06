package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

/**
 * A Belisha beacon (road markings brief): the flashing amber globe on a black and white banded pole that stands at each
 * end of a UK zebra crossing (TSRGD 2016, schedule 14, diagram 4001: a globe about 330 mm across, flashing 60 to 90 times a
 * minute, on a pole banded black and white). Two blocks tall like a door: the pole's lower half, and the upper half with
 * the rest of the pole and the globe, which gives light and whose texture flashes. Breaking either half takes the other.
 *
 * <p>{@code sunk}: it stands on a thin top layer (a footway's one layer), so both halves sit 14/16 lower, on that layer
 * instead of floating over it. Placed by hand it is sunk when the block below is one layer thick; the road tools sink it
 * on a footway.
 */
public class BelishaBeaconBlock extends FixtureBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = Properties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty SUNK = BooleanProperty.of("sunk");
    /** How far a sunk beacon sits lower, in sixteenths: down to the top of a one-layer block below. */
    private static final double SINK = 14;
    /** The pole, two sixteenths square (about 125 mm, as the real ones' 100 to 150 mm). */
    private static final double[] POLE = {7, 0, 7, 9, 16, 9};
    /** The upper half: the pole to the globe, then the globe, six sixteenths across (375 mm). */
    private static final double[] UPPER_POLE = {7, 0, 7, 9, 8, 9};
    private static final double[] GLOBE = {5, 8, 5, 11, 14, 11};
    private static final VoxelShape LOWER = turned(Direction.NORTH, POLE);
    private static final VoxelShape UPPER = turned(Direction.NORTH, UPPER_POLE, GLOBE);
    private static final VoxelShape SUNK_LOWER = turned(Direction.NORTH, lowered(POLE));
    private static final VoxelShape SUNK_UPPER = turned(Direction.NORTH, lowered(UPPER_POLE), lowered(GLOBE));

    public BelishaBeaconBlock(Settings settings) {
        super(settings);
        setDefaultState(this.stateManager.getDefaultState().with(HALF, DoubleBlockHalf.LOWER).with(SUNK, false));
    }

    /** The light a beacon's {@code state} gives: its globe's, in the upper half. */
    public static int light(BlockState state) {
        return state.get(HALF) == DoubleBlockHalf.UPPER ? 10 : 0;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(HALF, SUNK);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        BlockPos pos = context.getBlockPos();
        World world = context.getWorld();
        if (pos.getY() >= world.getTopY() - 1 || !world.getBlockState(pos.up()).canReplace(context)) {
            return null;
        }
        BlockState below = world.getBlockState(pos.down());
        boolean sunk = below.contains(Properties.LAYERS) && below.get(Properties.LAYERS) == 1;
        return getDefaultState().with(SUNK, sunk);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        world.setBlockState(pos.up(), state.with(HALF, DoubleBlockHalf.UPPER), Block.NOTIFY_ALL);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos,
            BlockPos neighborPos) {
        DoubleBlockHalf half = state.get(HALF);
        if (direction.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (direction == Direction.UP)) {
            if (!neighborState.isOf(this) || neighborState.get(HALF) == half) {
                return Blocks.AIR.getDefaultState();
            }
            return state.with(SUNK, neighborState.get(SUNK));
        }
        return super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        boolean upper = state.get(HALF) == DoubleBlockHalf.UPPER;
        if (state.get(SUNK)) {
            return upper ? SUNK_UPPER : SUNK_LOWER;
        }
        return upper ? UPPER : LOWER;
    }

    /** {@code box} ({@code x1, y1, z1, x2, y2, z2}) {@link #SINK} lower. */
    private static double[] lowered(double[] box) {
        double[] out = box.clone();
        out[1] -= SINK;
        out[4] -= SINK;
        return out;
    }
}
