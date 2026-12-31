package org.mtr.aurelia.track;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.packet.PacketUpdateData;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/**
 * The track rotator: right-click a track node to turn it 11.25 degrees, sneak + right-click to turn it back. Every rail
 * joined to the node is rebuilt at the new angle and keeps everything else ({@link NodeTurn}); if one of them can't be
 * built at the new angle, nothing changes and the action bar says why. Server-side, with no more checks than MTR's rail
 * connectors have (anyone who can use one can use this). Each turn is one step of the track tools' undo ({@link TrackUndo}).
 */
public class TrackRotatorItem extends Item {

	private static final DecimalFormat DEGREES = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

	public TrackRotatorItem(Settings settings) {
		super(settings);
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context) {
		final World world = context.getWorld();
		final BlockPos pos = context.getBlockPos();
		final BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof BlockNode)) {
			return ActionResult.PASS;
		}
		if (world.isClient()) {
			return ActionResult.SUCCESS;
		}
		final PlayerEntity player = context.getPlayer();
		if (!(player instanceof ServerPlayerEntity) || !(world instanceof ServerWorld)) {
			return ActionResult.PASS;
		}
		turn((ServerWorld) world, (ServerPlayerEntity) player, pos, !player.isSneaking());
		return ActionResult.SUCCESS;
	}

	/** Turns the node at {@code pos} one step, clockwise or back, with its rails. Server thread. */
	public static void turn(ServerWorld world, ServerPlayerEntity player, BlockPos pos, boolean clockwise) {
		final BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof BlockNode)) {
			return;
		}
		if (state.getBlock() instanceof BlockNode.BlockContinuousMovementNode) {
			refuse(player, NodeTurn.Reason.CABLE_CAR);
			return;
		}

		final int newStep = NodeTurn.turn(NodeTurn.stepOf(BlockNode.getAngle(new org.mtr.mapping.holder.BlockState(state))), clockwise);
		final float newAngle = NodeTurn.degrees(newStep);
		final BlockState newState = withStep(state, newStep);
		final Position node = new Position(pos.getX(), pos.getY(), pos.getZ());
		final String dimension = Init.getWorldId(new org.mtr.mapping.holder.World(world));

		ServerRails.railsAt(world.getServer(), dimension, node, rails -> {
			if (rails == null) {
				refuse(player, NodeTurn.Reason.NO_ANSWER);
				return;
			}
			if (world.getBlockState(pos) != state) {
				// turned or broken while the core was answering; the next click starts from what is there now
				return;
			}
			final NodeTurn.Result result = NodeTurn.rebuild(rails, node, newAngle, other -> nodeAngle(world, other));
			if (result.refused != null) {
				refuse(player, result.refused);
				return;
			}

			final TrackUndo.Step step = new TrackUndo.Step(world.getRegistryKey()).block(pos, state, newState);
			for (final Rail after : result.rails) {
				rails.stream().filter(before -> before.getHexId().equals(after.getHexId())).findFirst().ifPresent(before -> step.rail(before, after));
			}
			world.setBlockState(pos, newState, Block.NOTIFY_ALL);
			final org.mtr.mapping.holder.ServerWorld holderWorld = new org.mtr.mapping.holder.ServerWorld(world);
			for (final Rail rail : result.rails) {
				PacketUpdateData.sendDirectlyToServerRail(holderWorld, rail);
			}
			TrackUndo.push(player, step);
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_rotator.angle", DEGREES.format(newAngle)).formatted(Formatting.GOLD), true);
		});
	}

	/** {@code state} turned to node step {@code step}, as MTR's node block stores it; joined or not stays as it was. */
	public static BlockState withStep(BlockState state, int step) {
		return state.with(BlockNode.FACING.data, step < 8)
				.with(BlockNode.IS_45.data, step % 8 >= 4)
				.with(BlockNode.IS_22_5.data, step % 4 >= 2)
				.with(BlockNode.IS_11_25.data, step % 2 == 1);
	}

	@Nullable
	private static Float nodeAngle(ServerWorld world, Position position) {
		final BlockState state = world.getBlockState(Init.positionToBlockPos(position).data);
		return state.getBlock() instanceof BlockNode ? BlockNode.getAngle(new org.mtr.mapping.holder.BlockState(state)) : null;
	}

	private static void refuse(ServerPlayerEntity player, NodeTurn.Reason reason) {
		player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_rotator.refused." + reason.name().toLowerCase(Locale.ROOT)).formatted(Formatting.RED), true);
	}

	@Override
	public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable("tooltip.aurelia_transit_architecture.track_rotator").formatted(Formatting.GRAY));
	}
}
