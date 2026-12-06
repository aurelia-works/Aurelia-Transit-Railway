package org.mtr.aurelia.road.fabric.block;

import java.util.Locale;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.Hand;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * An internally lit keep-left bollard (road furniture brief), as UK splitter islands and refuges have: a white shell with
 * a blue sign whose white arrow points down to the side to pass on (TSRGD diagram 610; 611 for keep right). {@code keep}
 * is that side: the road tools set it from the road's driving side, and a player swaps it by using the bollard with an
 * empty hand. A mirror swaps it too, as it would the arrow.
 */
public class LitBollardBlock extends FacingFurnitureBlock {
    public static final EnumProperty<Keep> KEEP = EnumProperty.of("keep", Keep.class);

    public LitBollardBlock(Settings settings, double[]... boxes) {
        super(settings, boxes);
        setDefaultState(getDefaultState().with(KEEP, Keep.LEFT));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(KEEP);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!player.getStackInHand(hand).isEmpty()) {
            return ActionResult.PASS;
        }
        if (!world.isClient) {
            Keep keep = state.get(KEEP).other();
            world.setBlockState(pos, state.with(KEEP, keep), Block.NOTIFY_ALL);
            player.sendMessage(Text.translatable("block.stratos.lit_bollard." + keep.asString()), true);
        }
        return ActionResult.success(world.isClient);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        BlockState mirrored = super.mirror(state, mirror);
        return mirror == BlockMirror.NONE ? mirrored : mirrored.with(KEEP, state.get(KEEP).other());
    }

    /** The side traffic passes the bollard on. */
    public enum Keep implements StringIdentifiable {
        LEFT,
        RIGHT;

        Keep other() {
            return this == LEFT ? RIGHT : LEFT;
        }

        @Override
        public String asString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
