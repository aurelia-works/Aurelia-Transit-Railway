package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.WorldOp;
import com.aureliatransit.architecture.station.world.BlockStateResolver;
import com.aureliatransit.architecture.station.world.StationBuildJob;
import com.aureliatransit.architecture.station.world.StationSessions;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.GameMode;
import org.mtr.aurelia.linebuilder.LineBuilder;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LineHistoryGameTests implements FabricGameTest {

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


	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "line_history")
	public void otherToolIsOffLimits(TestContext context) {
		final BlockPos pos = context.getAbsolutePos(new BlockPos(0, 2, 1));
		final var player = GameTestPlayers.join(context, GameMode.CREATIVE, pos.up());
		build(context, player.getUuid(), "minecraft:stone", 0);
		LineBuilder.undo(player);
		context.runAtTick(20, () -> {
			if (!context.getWorld().getBlockState(pos).isOf(Blocks.STONE)) throw new IllegalStateException("Undid Station Studio");
			context.complete();
		});
	}
}
