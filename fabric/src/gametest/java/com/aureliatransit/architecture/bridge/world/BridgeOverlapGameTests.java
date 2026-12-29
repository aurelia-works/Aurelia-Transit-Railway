package com.aureliatransit.architecture.bridge.world;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The real build, restyle and undo tasks name the blocks they write, so they wait for another bridge that writes one. */
public final class BridgeOverlapGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void bridgeTasksWaitForABlockInUse(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos shared = context.getAbsolutePos(new BlockPos(1, 2, 1));
		final Running running = new Running(world, shared);
		check(BridgeSessions.start(UUID.randomUUID(), running), "the first bridge did not start");

		final UUID owner = UUID.randomUUID();
		check(!BridgeSessions.start(owner, build(world, owner, shared)), "a build wrote a block another bridge is working on");
		check(!BridgeSessions.start(owner, new ChainTask(List.of(build(world, owner, shared)))), "a restyle did");
		BridgeSessions.rememberUndo(owner, world.getRegistryKey(), "overlap|undone",
				List.of(new BridgeBuildJob.Entry(shared, Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState())));
		check(!BridgeSessions.undo(world, owner), "an undo did");

		running.done = true;
		BridgeSessions.tick(world.getServer());
		check(BridgeSessions.start(owner, build(world, owner, shared)), "the block is free once the first task ends");
		check(world.getBlockState(shared).isOf(Blocks.STONE), "nothing was built");
		check(BridgeSessions.undo(world, owner), "undo did not start");
		check(world.getBlockState(shared).isAir(), "undo did not put the air back");
		context.complete();
	}

	/** Whoever built last keeps their blocks when the player before them undoes theirs, whether they were laid again or already there. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void anEarlierBuildersUndoLeavesALaterBridgeWhole(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos rebuilt = context.getAbsolutePos(new BlockPos(1, 2, 1));
		final BlockPos shared = context.getAbsolutePos(new BlockPos(3, 2, 1));
		for (final boolean restyle : new boolean[]{true, false}) {
			final BlockPos pos = restyle ? rebuilt : shared;
			final UUID first = UUID.randomUUID();
			final UUID second = UUID.randomUUID();
			check(BridgeSessions.start(first, build(world, first, pos)), "the first bridge did not start");
			final List<BridgeTask> tasks = new java.util.ArrayList<>();
			if (restyle) {
				tasks.add(new BridgeUndoJob(world, second, "overlap|built",
						List.of(new BridgeBuildJob.Entry(pos, Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState()))));
			}
			tasks.add(build(world, second, pos));
			check(BridgeSessions.start(second, new ChainTask(tasks)), "the second bridge did not start");
			BridgeSessions.undo(world, first);
			check(world.getBlockState(pos).isOf(Blocks.STONE), "the first player's undo took a block out of the second one's bridge, restyle " + restyle);
		}
		context.complete();
	}

	private static BridgeBuildJob build(ServerWorld world, UUID owner, BlockPos pos) {
		return new BridgeBuildJob(world, owner, "overlap|built", List.of(new BridgeStampPlan.Placement(pos.getX(), pos.getY(), pos.getZ(), 0, 0)),
				List.of(BridgeStateCodec.encode(Blocks.STONE.getDefaultState())), Map.of(), entries -> { });
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}

	/** Another player's bridge, still at work. No @Override: the test compiles, and fails, where tasks name no blocks. */
	private static final class Running implements BridgeTask {

		private final ServerWorld world;
		private final BlockPos pos;
		private boolean done;

		private Running(ServerWorld world, BlockPos pos) {
			this.world = world;
			this.pos = pos;
		}

		public LongSet cells() {
			return LongSets.singleton(pos.asLong());
		}

		public String dimension() {
			return world.getRegistryKey().getValue().toString();
		}

		@Override
		public boolean step(long deadline) {
			return done;
		}

		@Override
		public void finish() {
		}
	}
}
