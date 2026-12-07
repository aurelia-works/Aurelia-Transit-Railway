package com.aureliatransit.architecture.block.wayfinding;

import com.aureliatransit.architecture.block.FacingShapedBlock;
import com.aureliatransit.architecture.block.FreePlacement;
import com.aureliatransit.architecture.block.MtrBrush;
import com.aureliatransit.architecture.block.Placement;
import com.aureliatransit.architecture.block.entity.WayfindingSignBlockEntity;
import com.aureliatransit.architecture.wayfinding.WayfindingPanelKind;
import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.state.StateManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.function.Consumer;

/**
 * A single facing block that stores {@link com.aureliatransit.architecture.wayfinding.WayfindingData} and shows one
 * wayfinding panel (street blade, pictogram sign). {@link WayfindingSignBlock} and {@link EntrancePylonBlock} extend it.
 */
public class WayfindingPlateBlock extends FacingShapedBlock implements BlockEntityProvider {

	/**
	 * Set by the client initializer; opens the wayfinding editor for a block position. A no-op on dedicated servers.
	 */
	public static Consumer<BlockPos> openEditor = pos -> {
	};

	/**
	 * Set by the client initializer; opens the passenger terminal UI for a terminal/kiosk position.
	 */
	public static Consumer<BlockPos> openTerminal = pos -> {
	};

	private final WayfindingPanelSpec spec;

	public WayfindingPlateBlock(Settings settings, VoxelShape northOutline, WayfindingPanelSpec spec) {
		super(settings, Placement.TOWARD_PLAYER, northOutline);
		this.spec = spec;
	}

	public WayfindingPanelSpec spec() {
		return spec;
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		super.appendProperties(builder);
		FreePlacement.addNudge(builder);
	}

	/**
	 * Whether the block entity of this state draws the panel (joined rows: only the leftmost block).
	 */
	public boolean drawsPanel(BlockState state) {
		return true;
	}

	/**
	 * The position whose block entity holds the content a click on {@code pos} edits.
	 */
	public BlockPos editorPos(World world, BlockPos pos, BlockState state) {
		return pos;
	}

	@Override
	public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		final boolean brush = MtrBrush.held(player, hand) && player.canModifyBlocks();
		if (spec.kind().automatic() || !brush && (spec.kind() != WayfindingPanelKind.TERMINAL || player.getStackInHand(hand).getItem() instanceof BlockItem)) {
			return ActionResult.PASS;
		}
		if (world.isClient) {
			final BlockPos target = editorPos(world, pos, state);
			if (brush) {
				openEditor.accept(target);
			} else {
				openTerminal.accept(target);
			}
		}
		return ActionResult.success(world.isClient);
	}

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new WayfindingSignBlockEntity(pos, state);
	}
}
