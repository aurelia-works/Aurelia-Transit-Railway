/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.mtr.aurelia.road.fabric.net.EditorNetworking;

/**
 * A Stratos block that stands on the road rather than forming it: a part of a lighting column. Its shape is its model's
 * steelwork inside its own block, for outline and collision alike; it never changes with its neighbours, so a column
 * stays exactly as planned. Like every Stratos block it turns the world's mark for Stratos blocks on (UI-1c).
 */
public abstract class FixtureBlock extends Block {
    protected FixtureBlock(Settings settings) {
        super(settings);
    }

    /** The shape of {@code state}. */
    protected abstract VoxelShape shape(BlockState state);

    @Override
    @SuppressWarnings("deprecation")
    public void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onBlockAdded(state, world, pos, oldState, notify);
        if (!world.isClient && world.getServer() != null) {
            EditorNetworking.stratosBlockPlaced(world.getServer());
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shape(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shape(state);
    }

    /**
     * The union of {@code boxes} ({@code x1, y1, z1, x2, y2, z2} in sixteenths, as drawn facing north), turned to face
     * {@code facing} as the blockstates turn the models.
     */
    protected static VoxelShape turned(Direction facing, double[]... boxes) {
        VoxelShape shape = VoxelShapes.empty();
        for (double[] box : boxes) {
            double x1 = box[0], z1 = box[2], x2 = box[3], z2 = box[5];
            double[] corners = switch (facing) {
                case EAST -> new double[] {16 - z2, x1, 16 - z1, x2};
                case SOUTH -> new double[] {16 - x2, 16 - z2, 16 - x1, 16 - z1};
                case WEST -> new double[] {z1, 16 - x2, z2, 16 - x1};
                default -> new double[] {x1, z1, x2, z2};
            };
            shape = VoxelShapes.union(shape, Block.createCuboidShape(corners[0], box[1], corners[1], corners[2], box[4], corners[3]));
        }
        return shape;
    }
}
