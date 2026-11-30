/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.block;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;

/**
 * A lighting column's top: the column in its sleeve and the bracket's arm, a 60 mm tube leaving it level, out to the
 * block's {@code facing} side, where a {@link LightingLanternBlock} carries it on. {@code twin} (a central reserve's
 * column) has a second arm out the other way. Placed by hand it points where the player looks.
 */
public class LightingBracketBlock extends FixtureBlock {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final BooleanProperty TWIN = BooleanProperty.of("twin");
    private static final double[] SHAFT = {6, 0, 6, 10, 12.5, 10};
    private static final Map<BlockState, VoxelShape> SHAPES = new HashMap<>();

    public LightingBracketBlock(Settings settings) {
        super(settings);
        setDefaultState(this.stateManager.getDefaultState().with(FACING, Direction.NORTH).with(TWIN, true));
        for (BlockState state : this.stateManager.getStates()) {
            double[] arm = {7.25, 10, 0, 8.75, 11.5, state.get(TWIN) ? 16 : 8};
            SHAPES.put(state, turned(state.get(FACING), SHAFT, arm));
        }
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, TWIN);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing());
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return SHAPES.get(state);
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
