package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * A speed limit sign whose number is part of its state (Jah 2026-11-30): the road tools set it to the speed of the
 * road's hidden MTR track, and a player changes it by hand: use it with an empty hand to go up a step, sneaking to go
 * down.
 */
public class SpeedSignBlock extends SignBlock {
    /** US limits: 5 to 85 mph by 5. */
    public static final SpeedProperty SPEED = new SpeedProperty("speed", 5, 85, 5);

    public SpeedSignBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(SPEED, 25));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(SPEED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!player.getStackInHand(hand).isEmpty()) {
            return ActionResult.PASS;
        }
        if (!world.isClient) {
            int speed = SPEED.next(state.get(SPEED), !player.isSneaking());
            world.setBlockState(pos, state.with(SPEED, speed), Block.NOTIFY_ALL);
            player.sendMessage(Text.translatable("block.stratos.us_speed_limit.set", speed), true);
        }
        return ActionResult.success(world.isClient);
    }
}
