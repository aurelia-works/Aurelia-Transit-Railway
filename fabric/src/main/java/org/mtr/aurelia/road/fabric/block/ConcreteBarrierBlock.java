package org.mtr.aurelia.road.fabric.block;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.mtr.aurelia.road.fabric.net.EditorNetworking;

/**
 * A precast concrete safety barrier, the low sloped barrier down a motorway's central reserve (a New Jersey or UK step
 * barrier): 0.875 m tall, 0.625 m across the foot. Each block runs from its centre to each neighbour it joins, along a
 * side or corner to corner, so a line of them follows a curved road as one barrier; a block that joins one neighbour ends
 * in a taper. Roads get their joins from the planner ({@code BarrierJoins}). Placed by hand, a block joins the barriers
 * beside it, and they it; otherwise it never changes when its neighbours do, so a road stays exactly as planned.
 */
public class ConcreteBarrierBlock extends Block {
    public static final BooleanProperty NORTH = BooleanProperty.of("north");
    public static final BooleanProperty NORTH_EAST = BooleanProperty.of("north_east");
    public static final BooleanProperty EAST = BooleanProperty.of("east");
    public static final BooleanProperty SOUTH_EAST = BooleanProperty.of("south_east");
    public static final BooleanProperty SOUTH = BooleanProperty.of("south");
    public static final BooleanProperty SOUTH_WEST = BooleanProperty.of("south_west");
    public static final BooleanProperty WEST = BooleanProperty.of("west");
    public static final BooleanProperty NORTH_WEST = BooleanProperty.of("north_west");
    /** The joins clockwise from north, with each one's step in x and z. */
    private static final BooleanProperty[] JOINS = {NORTH, NORTH_EAST, EAST, SOUTH_EAST, SOUTH, SOUTH_WEST, WEST, NORTH_WEST};
    private static final int[][] STEPS = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};
    private static final double HEIGHT = 14;
    private static final VoxelShape CENTRE = Block.createCuboidShape(3, 0, 3, 13, HEIGHT, 13);
    /** Each join's part of the shape, in {@link #JOINS}' order: a side's to the block's edge, a corner's towards it. */
    private static final VoxelShape[] PARTS = {
            Block.createCuboidShape(3, 0, 0, 13, HEIGHT, 8),
            Block.createCuboidShape(9, 0, 1, 15, HEIGHT, 7),
            Block.createCuboidShape(8, 0, 3, 16, HEIGHT, 13),
            Block.createCuboidShape(9, 0, 9, 15, HEIGHT, 15),
            Block.createCuboidShape(3, 0, 8, 13, HEIGHT, 16),
            Block.createCuboidShape(1, 0, 9, 7, HEIGHT, 15),
            Block.createCuboidShape(0, 0, 3, 8, HEIGHT, 13),
            Block.createCuboidShape(1, 0, 1, 7, HEIGHT, 7)};
    private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

    public ConcreteBarrierBlock(Settings settings) {
        super(settings);
        BlockState state = getStateManager().getDefaultState();
        for (BooleanProperty join : JOINS) {
            state = state.with(join, false);
        }
        setDefaultState(state);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(JOINS);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onBlockAdded(state, world, pos, oldState, notify);
        // Like every Stratos block, it turns the world's mark for Stratos blocks on (UI-1c).
        if (!world.isClient && world.getServer() != null) {
            EditorNetworking.stratosBlockPlaced(world.getServer());
        }
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        return joined(getDefaultState(), context.getWorld(), context.getBlockPos());
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        // The barriers beside it join it too: only here, when a player places one, never on a neighbour's change.
        for (int[] step : STEPS) {
            BlockPos beside = pos.add(step[0], 0, step[1]);
            BlockState there = world.getBlockState(beside);
            if (there.isOf(this)) {
                BlockState rejoined = joined(there, world, beside);
                if (rejoined != there) {
                    world.setBlockState(beside, rejoined, Block.NOTIFY_LISTENERS);
                }
            }
        }
    }

    /**
     * {@code state} at {@code pos} joined to the barriers beside it at the same height: each side one, and each corner one
     * where neither side between them is a barrier, so a line at 45° runs corner to corner and never closes a triangle.
     */
    private BlockState joined(BlockState state, BlockView world, BlockPos pos) {
        boolean[] barrier = new boolean[JOINS.length];
        for (int i = 0; i < JOINS.length; i++) {
            barrier[i] = world.getBlockState(pos.add(STEPS[i][0], 0, STEPS[i][1])).isOf(this);
        }
        for (int i = 0; i < JOINS.length; i++) {
            boolean corner = i % 2 == 1;
            boolean join = barrier[i] && (!corner || !barrier[i - 1] && !barrier[(i + 1) % JOINS.length]);
            state = state.with(JOINS[i], join);
        }
        return state;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return this.shapes.computeIfAbsent(state, ConcreteBarrierBlock::shape);
    }

    private static VoxelShape shape(BlockState state) {
        VoxelShape shape = CENTRE;
        for (int i = 0; i < JOINS.length; i++) {
            if (state.get(JOINS[i])) {
                shape = VoxelShapes.union(shape, PARTS[i]);
            }
        }
        return shape;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState rotate(BlockState state, BlockRotation rotation) {
        int turns = switch (rotation) {
            case NONE -> 0;
            case CLOCKWISE_90 -> 2;
            case CLOCKWISE_180 -> 4;
            case COUNTERCLOCKWISE_90 -> 6;
        };
        BlockState rotated = state;
        for (int i = 0; i < JOINS.length; i++) {
            rotated = rotated.with(JOINS[(i + turns) % JOINS.length], state.get(JOINS[i]));
        }
        return rotated;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        if (mirror == BlockMirror.NONE) {
            return state;
        }
        BlockState mirrored = state;
        for (int i = 0; i < JOINS.length; i++) {
            // LEFT_RIGHT swaps north and south (join i with 4 - i); FRONT_BACK swaps east and west (join i with 8 - i).
            int to = Math.floorMod((mirror == BlockMirror.LEFT_RIGHT ? 4 : 8) - i, JOINS.length);
            mirrored = mirrored.with(JOINS[to], state.get(JOINS[i]));
        }
        return mirrored;
    }
}
