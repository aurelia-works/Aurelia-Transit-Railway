package org.mtr.aurelia.road.fabric.block;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

/**
 * A bus stop flag on its pole (road furniture brief), two blocks tall like a door: the pole's lower half, and the upper
 * half with the flag at about 2.2 m, as UK and US bus stops have it, its face towards {@code facing} (the buses coming).
 * The flags are generic, no operator's: a UK one (a bus on white under a red band) or a US one (a bus on white with a
 * green band); a player swaps them by using the flag with an empty hand. Breaking either half takes the other. Sunk on a
 * one-layer block, both halves sit lower together.
 */
public class BusStopFlagBlock extends FacingFurnitureBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = Properties.DOUBLE_BLOCK_HALF;
    public static final EnumProperty<Region> REGION = EnumProperty.of("region", Region.class);
    private final Map<Direction, VoxelShape> uppers = new EnumMap<>(Direction.class);
    private final Map<Direction, VoxelShape> sunkUppers = new EnumMap<>(Direction.class);

    /** A flag whose pole is {@code pole} and whose upper half adds {@code flag}, drawn facing north. */
    public BusStopFlagBlock(Settings settings, double[] pole, double[] flag) {
        super(settings, pole);
        for (Direction facing : Direction.Type.HORIZONTAL) {
            this.uppers.put(facing, turned(facing, pole, flag));
            this.sunkUppers.put(facing, turned(facing, FurnitureBlock.lowered(pole, flag)));
        }
        setDefaultState(getDefaultState().with(HALF, DoubleBlockHalf.LOWER).with(REGION, Region.UK));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(HALF, REGION);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        BlockPos pos = context.getBlockPos();
        World world = context.getWorld();
        if (pos.getY() >= world.getTopY() - 1 || !world.getBlockState(pos.up()).canReplace(context)) {
            return null;
        }
        return super.getPlacementState(context);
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
            return state.with(FACING, neighborState.get(FACING)).with(REGION, neighborState.get(REGION)).with(SUNK, neighborState.get(SUNK));
        }
        return super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!player.getStackInHand(hand).isEmpty()) {
            return ActionResult.PASS;
        }
        if (!world.isClient) {
            Region region = state.get(REGION) == Region.UK ? Region.US : Region.UK;
            world.setBlockState(pos, state.with(REGION, region), Block.NOTIFY_ALL);
            player.sendMessage(Text.translatable("block.stratos.bus_stop_flag." + region.asString()), true);
        }
        return ActionResult.success(world.isClient);
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        if (state.get(HALF) == DoubleBlockHalf.UPPER) {
            return (state.get(SUNK) ? this.sunkUppers : this.uppers).get(state.get(FACING));
        }
        return super.shape(state);
    }

    /** Which country's flag. */
    public enum Region implements StringIdentifiable {
        UK,
        US;

        @Override
        public String asString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
