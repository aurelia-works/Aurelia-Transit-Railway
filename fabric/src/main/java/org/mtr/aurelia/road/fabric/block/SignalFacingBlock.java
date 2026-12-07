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
 * A part of a traffic signal that faces one way on its pole (traffic lights brief): a head, a push-button box or the
 * controller's cabinet. Its face looks towards {@code facing}, towards the player who placed it, as the road tools turn it
 * to face whoever reads it. The pole runs on through every part but the cabinet, so they stack on a signal pole.
 */
public abstract class SignalFacingBlock extends FixtureBlock {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    /** A part whose shape is {@code boxes} as drawn facing north ({@link #turned}). */
    protected SignalFacingBlock(Settings settings, double[]... boxes) {
        super(settings);
        for (Direction facing : Direction.Type.HORIZONTAL) {
            this.shapes.put(facing, turned(facing, boxes));
        }
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return this.shapes.get(state.get(FACING));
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
