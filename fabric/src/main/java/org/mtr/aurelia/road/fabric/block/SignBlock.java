package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;

/**
 * A road sign on its post (Jah 2026-11-30): the plate faces {@code facing}, towards the player who placed it, as the
 * road tools turn it to face the traffic that reads it. Its post runs through the block, so it stacks on a sign post.
 */
public class SignBlock extends Block {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    private static final VoxelShape POST = Block.createCuboidShape(7, 0, 7, 9, 16, 9);
    private static final VoxelShape NORTH = VoxelShapes.union(POST, Block.createCuboidShape(3, 3, 7, 13, 15, 8));
    private static final VoxelShape SOUTH = VoxelShapes.union(POST, Block.createCuboidShape(3, 3, 8, 13, 15, 9));
    private static final VoxelShape WEST = VoxelShapes.union(POST, Block.createCuboidShape(7, 3, 3, 8, 15, 13));
    private static final VoxelShape EAST = VoxelShapes.union(POST, Block.createCuboidShape(8, 3, 3, 9, 15, 13));

    public SignBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(FACING, Direction.NORTH));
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
    @SuppressWarnings("deprecation")
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return switch (state.get(FACING)) {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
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

    /** A bare sign post, which signs stand on. */
    public static class Post extends Block {
        public Post(Settings settings) {
            super(settings);
        }

        @Override
        @SuppressWarnings("deprecation")
        public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
            return POST;
        }
    }
}
