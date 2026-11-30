/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.block;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/**
 * A metre of a motorway lighting column: a stepped galvanised steel tube, 0.31 m across at the base (on a flange plate
 * that sits on the barrier's top, 2 px down), 0.25 m in its lower stage and 0.19 m in its upper. A
 * {@link LightingBracketBlock} tops it. Roads get theirs from core's {@code StripLights}; placed by hand, the section
 * follows from the column blocks under it, as core stacks them.
 */
public class LightingColumnBlock extends FixtureBlock {
    public static final EnumProperty<ColumnSection> SECTION = EnumProperty.of("section", ColumnSection.class);
    /** Column blocks of the lower stage above the base (core's {@code StripLights.LOWER}). */
    private static final int LOWER = 5;
    private static final Map<ColumnSection, VoxelShape> SHAPES = new EnumMap<>(ColumnSection.class);

    static {
        SHAPES.put(ColumnSection.BASE, turned(Direction.NORTH, new double[] {4.5, 0, 4.5, 11.5, 0.5, 11.5}, new double[] {5.5, 0, 5.5, 10.5, 16, 10.5}));
        SHAPES.put(ColumnSection.LOWER, turned(Direction.NORTH, new double[] {6, 0, 6, 10, 16, 10}));
        SHAPES.put(ColumnSection.UPPER, turned(Direction.NORTH, new double[] {6.5, 0, 6.5, 9.5, 16, 9.5}));
    }

    public LightingColumnBlock(Settings settings) {
        super(settings);
        setDefaultState(this.stateManager.getDefaultState().with(SECTION, ColumnSection.LOWER));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(SECTION);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext context) {
        BlockView world = context.getWorld();
        BlockPos below = context.getBlockPos().down();
        int under = 0;
        while (under <= LOWER && world.getBlockState(below).isOf(this)) {
            under++;
            below = below.down();
        }
        return getDefaultState().with(SECTION, under == 0 ? ColumnSection.BASE : under <= LOWER ? ColumnSection.LOWER : ColumnSection.UPPER);
    }

    @Override
    protected VoxelShape shape(BlockState state) {
        return SHAPES.get(state.get(SECTION));
    }
}
