package org.mtr.mod.gametest;

import com.aureliatransit.architecture.gametest.AirportMtrGameTests;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import org.mtr.core.data.Data;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.packet.PacketUpdateData;

/**
 * MTR #924: a rail node removed without a player breaking it (/setblock, /fill, a mod) left its rails in MTR.
 * Old worlds: a node saved by MTR 4.0.5 has no is_11_25 and must load at the angle it was saved with.
 */
public final class RailNodeGameTests implements FabricGameTest {

	private static final int WAIT_TICKS = 200;

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = WAIT_TICKS * 3)
	public void railsGoWhenANodeIsReplaced(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos node1 = context.getAbsolutePos(new BlockPos(1, 2, 1));
		final BlockPos node2 = context.getAbsolutePos(new BlockPos(1, 2, 7));
		context.setBlockState(1, 2, 1, org.mtr.mod.Blocks.RAIL_NODE.get().data);
		context.setBlockState(1, 2, 7, org.mtr.mod.Blocks.RAIL_NODE.get().data);
		final Position position1 = new Position(node1.getX(), node1.getY(), node1.getZ());
		final Position position2 = new Position(node2.getX(), node2.getY(), node2.getZ());
		PacketUpdateData.sendDirectlyToServerRail(new org.mtr.mapping.holder.ServerWorld(world), Rail.newRail(position1, Angle.S, position2, Angle.N, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN));

		final Simulator simulator = AirportMtrGameTests.simulator(world);
		final int[] ticks = {0};
		final int[] removedAt = {-1};
		context.runAtEveryTick(() -> {
			ticks[0]++;
			final boolean hasRail = Data.tryGet(simulator.positionsToRail, position1, position2) != null;
			if (removedAt[0] < 0) {
				if (hasRail) {
					// No player: the same path /setblock and /fill take
					world.setBlockState(node1, Blocks.AIR.getDefaultState());
					removedAt[0] = ticks[0];
				} else if (ticks[0] > WAIT_TICKS) {
					throw new GameTestException("the rail never reached MTR");
				}
			} else if (!hasRail) {
				context.complete();
			} else if (ticks[0] - removedAt[0] > WAIT_TICKS) {
				throw new GameTestException("the node is gone but its rail is still in MTR");
			}
		});
	}

	/**
	 * MTR 4.0.5 saved a node's facing, is_22_5, is_45 and is_connected but no is_11_25 (ATR's, added 7 November 2026).
	 * A property a save leaves out takes the block's default state value, and a default of true turned every old node 11.25 degrees.
	 */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void oldNodesKeepTheirAngle(TestContext context) {
		int nodeBlocks = 0;
		for (final Block block : Registries.BLOCK) {
			if (!(block instanceof BlockNode)) {
				continue;
			}
			nodeBlocks++;
			final String id = Registries.BLOCK.getId(block).toString();
			for (int i = 0; i < 8; i++) {
				final boolean facing = i < 4;
				final boolean is22 = i % 2 == 1;
				final boolean is45 = i % 4 >= 2;
				final NbtCompound properties = new NbtCompound();
				properties.putString("facing", String.valueOf(facing));
				properties.putString("is_22_5", String.valueOf(is22));
				properties.putString("is_45", String.valueOf(is45));
				properties.putString("is_connected", "false");
				properties.putString("waterlogged", "false");
				final NbtCompound saved = new NbtCompound();
				saved.putString("Name", id);
				saved.put("Properties", properties);
				final float expected = (facing ? 0 : 90) + (is22 ? 22.5F : 0) + (is45 ? 45 : 0);
				final String name = id + properties;
				// The chunk loader's codec, and the NbtHelper path structures and other saved block states take
				final BlockState fromCodec = BlockState.CODEC.parse(NbtOps.INSTANCE, saved).result().orElse(null);
				checkOldNodeAngle(fromCodec, block, expected, name + " (chunk codec)");
				checkOldNodeAngle(NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), saved), block, expected, name + " (NbtHelper)");
			}
		}
		if (nodeBlocks == 0) {
			throw new GameTestException("no BlockNode blocks in the registry");
		}
		context.complete();
	}

	private static void checkOldNodeAngle(BlockState state, Block block, float expected, String name) {
		if (state == null || state.getBlock() != block) {
			throw new GameTestException(name + " did not load as " + Registries.BLOCK.getId(block) + ": " + state);
		}
		final float angle = BlockNode.getAngle(new org.mtr.mapping.holder.BlockState(state));
		if (angle != expected) {
			throw new GameTestException(name + " loaded as " + state + " at " + angle + " degrees, saved at " + expected);
		}
	}
}
