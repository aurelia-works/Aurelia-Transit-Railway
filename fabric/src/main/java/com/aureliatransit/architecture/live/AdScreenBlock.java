package com.aureliatransit.architecture.live;

import com.aureliatransit.architecture.block.FacingShapedBlock;
import com.aureliatransit.architecture.block.MtrBrush;
import com.aureliatransit.architecture.block.Placement;
import java.util.function.Consumer;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

/**
 * A thin panel that shows a slideshow of pictures. The picture grows from this block to the viewer's right and up,
 * so one block anchors a screen of up to {@link AdScreenConfig#MAX_SIZE} blocks each way.
 * Right-click with an empty hand or the MTR brush to edit.
 */
public class AdScreenBlock extends FacingShapedBlock implements BlockEntityProvider {

	/** Set by the client to open the editor; a no-op on a dedicated server. */
	public static Consumer<BlockPos> openEditor = pos -> {
	};

	private final float frontZPixels;

	public AdScreenBlock(Settings settings, float frontZPixels, VoxelShape northOutline) {
		super(settings, Placement.TOWARD_PLAYER, northOutline);
		this.frontZPixels = frontZPixels;
	}

	public float frontZPixels() {
		return frontZPixels;
	}

	@Override
	public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		final boolean tool = MtrBrush.held(player, hand) || player.getStackInHand(hand).isEmpty();
		if (!tool || hand != Hand.MAIN_HAND || !player.canModifyBlocks()) {
			return ActionResult.PASS;
		}
		if (world.isClient) {
			openEditor.accept(pos);
		}
		return ActionResult.success(world.isClient);
	}

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new AdScreenBlockEntity(pos, state);
	}
}
