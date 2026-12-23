package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.WorldOp;
import com.aureliatransit.architecture.station.world.BlockStateResolver;
import com.aureliatransit.architecture.station.world.StationBuildJob;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.aureliatransit.architecture.station.world.UndoLog;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builds and undoes in a real world: several builds back, over a restart, with player edits and another player's build in between. */
public final class UndoHistoryGameTests implements FabricGameTest {

	private static List<WorldOp> ops(TestContext context, String block, int... xs) {
		final List<WorldOp> ops = new ArrayList<>();
		for (final int x : xs) {
			final BlockPos pos = context.getAbsolutePos(new BlockPos(x, 2, 1));
			ops.add(new WorldOp(WorldOp.Kind.PLACE, pos.getX(), pos.getY(), pos.getZ(), Role.WALL, block, Heading.NORTH, ""));
		}
		return ops;
	}

	private static void run(StationBuildJob job) {
		final boolean started = StationSessions.start(job);
		if (!started) {
			throw new IllegalStateException("a job is still running");
		}
		while (!job.finished()) {
			StationSessions.runBatches(List.of(job), Long.MAX_VALUE / 4, Integer.MAX_VALUE);
		}
		StationSessions.reapFinished();
	}

	private static StationBuildJob build(TestContext context, UUID owner, String block, int... xs) {
		final StationBuildJob job = StationBuildJob.build(context.getWorld(), owner, ops(context, block, xs), true, text -> { });
		run(job);
		return job;
	}

	/** What a restart leaves: the files, and nothing in memory. */
	private static void restart(TestContext context, UUID... owners) {
		StationSessions.flushUndo();
		for (final UUID owner : owners) {
			StationSessions.forgetUndo(owner);
		}
	}

	private static StationBuildJob undo(TestContext context, UUID owner) {
		final ServerWorld world = context.getWorld();
		final StationBuildJob[] job = {null};
		StationSessions.startUndo(world.getServer(), owner, (log, covered) -> job[0] = StationBuildJob.undo(world, owner, log, covered, text -> { }),
				() -> context.throwGameTestException("nothing to undo"));
		while (StationSessions.task(owner) != null) {
			StationSessions.task(owner).step(Long.MAX_VALUE);
			if (job[0] != null) {
				StationSessions.cancelTask(owner);
			}
		}
		run(job[0]);
		return job[0];
	}

	private static void row(TestContext context, Block... blocks) {
		for (int x = 0; x < blocks.length; x++) {
			context.expectBlock(blocks[x], new BlockPos(x, 2, 1));
		}
	}

	private static void ground(TestContext context) {
		for (int x = 0; x < 6; x++) {
			context.setBlockState(x, 2, 1, Blocks.AIR);
		}
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void severalBuildsUndoOneAfterAnotherAcrossRestarts(TestContext context) {
		final UUID me = UUID.randomUUID();
		ground(context);
		context.setBlockState(0, 2, 1, Blocks.CHEST);
		((ChestBlockEntity) context.getBlockEntity(new BlockPos(0, 2, 1))).setStack(3, new ItemStack(Items.DIAMOND, 5));
		build(context, me, "minecraft:stone", 0, 1, 2, 3);
		build(context, me, "minecraft:glass", 2, 3, 4);
		build(context, me, "minecraft:bricks", 4, 5);
		context.setBlockState(3, 2, 1, Blocks.GOLD_BLOCK);
		row(context, Blocks.STONE, Blocks.STONE, Blocks.GLASS, Blocks.GOLD_BLOCK, Blocks.BRICKS, Blocks.BRICKS);
		context.assertTrue(StationSessions.undoable(context.getWorld().getServer(), me) == 3, "expected 3 " + "builds in the history");

		restart(context, me);
		undo(context, me);
		row(context, Blocks.STONE, Blocks.STONE, Blocks.GLASS, Blocks.GOLD_BLOCK, Blocks.GLASS, Blocks.AIR);
		final StationBuildJob second = undo(context, me);
		row(context, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.GOLD_BLOCK, Blocks.AIR, Blocks.AIR);
		context.assertTrue(second.skipped() == 1, "expected 1 " + "the player's gold block, left alone");
		restart(context, me);
		undo(context, me);
		row(context, Blocks.CHEST, Blocks.AIR, Blocks.AIR, Blocks.GOLD_BLOCK, Blocks.AIR, Blocks.AIR);
		context.assertTrue(((ChestBlockEntity) context.getBlockEntity(new BlockPos(0, 2, 1))).getStack(3).getCount() == 5, "expected 5 " + "diamonds back in the chest");
		context.assertTrue(StationSessions.undoable(context.getWorld().getServer(), me) == 0, "expected 0 " + "builds in the history");
		context.complete();
	}

	/** Both builds write stone, so the world alone cannot say whose it is. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void undoLeavesAnotherPlayersNewerBuildStanding(TestContext context) {
		final UUID me = UUID.randomUUID();
		final UUID other = UUID.randomUUID();
		ground(context);
		build(context, me, "minecraft:stone", 0, 1, 2);
		build(context, other, "minecraft:stone", 2, 3);
		restart(context, me, other);
		final StationBuildJob undo = undo(context, me);
		row(context, Blocks.AIR, Blocks.AIR, Blocks.STONE, Blocks.STONE);
		context.assertTrue(undo.coveredLeft() == 1, "expected 1 " + "cells left to the other player");
		context.complete();
	}

	/** An undo stopped half way by a restart goes on, and what a player put in the freed cells stays. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void anUndoStoppedByARestartGoesOn(TestContext context) {
		final UUID me = UUID.randomUUID();
		ground(context);
		final UndoLog log = build(context, me, "minecraft:stone", 0, 1, 2, 3).undoLog();
		final StationBuildJob half = StationBuildJob.undo(context.getWorld(), me, log, text -> { });
		StationSessions.start(half);
		half.step(2);
		row(context, Blocks.STONE, Blocks.STONE, Blocks.AIR, Blocks.AIR);
		restart(context, me);
		StationSessions.cancelJob(me);
		StationSessions.forgetUndo(me);
		context.setBlockState(3, 2, 1, Blocks.STONE);
		undo(context, me);
		row(context, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.STONE);
		context.complete();
	}

	/** A cancelled rebuild left the old station's cells it had not reached out of the undo, and they stood for good. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void aCancelledRebuildUndoesTheOldStationToo(TestContext context) {
		final UUID me = UUID.randomUUID();
		ground(context);
		build(context, me, "minecraft:bricks", 5);
		final UndoLog last = build(context, me, "minecraft:stone", 0, 1, 2, 3).undoLog();
		final StationBuildJob rebuild = StationBuildJob.rebuild(context.getWorld(), me,
				BlockStateResolver.resolve(ops(context, "minecraft:glass", 0, 1, 2)), true, text -> { }, null, last);
		StationSessions.start(rebuild);
		rebuild.step(2);
		row(context, Blocks.GLASS, Blocks.STONE, Blocks.STONE, Blocks.AIR, Blocks.AIR, Blocks.BRICKS);
		StationSessions.cancelJob(me);
		restart(context, me);
		undo(context, me);
		row(context, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.BRICKS);
		undo(context, me);
		row(context, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.AIR);
		context.complete();
	}
}
