package org.mtr.aurelia.road.fabric.block;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;

/**
 * A piece of street furniture with a front (road furniture brief): a lit bollard's sign, a litter bin's label, a bus stop
 * flag. Its front looks towards {@code facing}: towards the player who placed it, or the traffic the road tools turn it to.
 * It is {@linkplain FurnitureBlock#SUNK sunk} on a one-layer block, as plain furniture is.
 */
public class FacingFurnitureBlock extends FixtureBlock {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final net.minecraft.state.property.BooleanProperty SUNK = FurnitureBlock.SUNK;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
    private final Map<Direction, VoxelShape> sunk = new EnumMap<>(Direction.class);

    /** A piece whose shape is {@code boxes} as drawn facing north ({@link #turned}). */
    public FacingFurnitureBlock(Settings settings, double[]... boxes) {
        super(settings);
        for (Direction facing : Direction.Type.HORIZONTAL) {
            this.shapes.put(facing, turned(facing, boxes));
            this.sunk.put(facing, turned(facing, FurnitureBlock.lowered(boxes)));
        }
        setDefaultState(this.stateManager.getDefaultState().with(SUNK, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, SUNK);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite()).with(SUNK, FurnitureBlock.sinksOn(context));
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return (state.get(SUNK) ? this.sunk : this.shapes).get(state.get(FACING));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState rotate(BlockState state, BlockRotation rotation) {
        return state.with(FACING, rotation.rotate(state.get(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        return state.with(FACING, mirror.apply(state.get(FACING)));
    }
}
