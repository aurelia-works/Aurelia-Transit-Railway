package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.StationSessions;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.Blocks;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LineBuilder;
import org.mtr.core.data.VehicleCar;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.engine.MtrSimulators;

import java.util.List;
import java.util.Objects;

/** A house on the short way that is too far off to be loaded does not stop a line that has another way, as one in sight does not. */
public final class LineFarHouseGameTests implements FabricGameTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	/** From the first station to the second. Track slants from one to the other, or goes straight on and turns at the end. */
	private static final int LENGTH = 440;
	private static final int ASIDE = 110;
	private static final int HOUSE = 195;
	private static final long PATIENCE_MILLIS = 90_000;

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 1_000_000, batchId = "line_far_house")
	public void theLineGoesRoundAHouseOutOfSight(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(-22_000, 0, 30_000);
		keepLoaded(world, corner, true);
		keepLoaded(world, corner.add(HOUSE, 0, 0), true);
		keepLoaded(world, corner.add(HOUSE, 0, 100), true);
		keepLoaded(world, corner.add(LENGTH, 0, ASIDE), true);
		final BlockPos ground = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).down();
		// across the slant, clear of the straight way
		final BlockPos house = ground.add(HOUSE, 1, 0);
		BlockPos.iterate(house.add(-5, 0, 22), house.add(5, 4, 90)).forEach(pos -> world.setBlockState(pos, Blocks.BRICKS.getDefaultState(), 2));
		keepLoaded(world, house, false);
		keepLoaded(world, house.add(0, 0, 100), false);
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, ground.up());

		final long started = System.currentTimeMillis();
		final int[] step = {0};
		context.runAtEveryTick(() -> {
			if (step[0] > 2) {
				return;
			}
			context.assertTrue(System.currentTimeMillis() - started < PATIENCE_MILLIS, "stuck in step " + step[0] + " with " + stations(world, ground) + " stations");
			if (!LineBuilder.idle(player) || StationSessions.job(player.getUuid()) != null) {
				return;
			}
			if (step[0] == 0) {
				click(player, ground);
				step[0]++;
			} else if (step[0] == 1 && stations(world, ground) == 1 && !world.isChunkLoaded(house.getX() >> 4, house.getZ() + 60 >> 4)) {
				final BlockPos far = ground.add(LENGTH, 0, ASIDE);
				player.refreshPositionAndAngles(far.getX() - 30, far.getY() + 2, far.getZ(), 0, 0);
				click(player, far);
				step[0]++;
			} else if (step[0] == 2) {
				context.assertTrue(stations(world, ground) == 2, "the second station was refused because of a house that the line can go round");
				BlockPos.iterate(house.add(-5, 0, 22), house.add(5, 4, 90)).forEach(pos ->
						context.assertTrue(world.getBlockState(pos).isOf(Blocks.BRICKS), "the line went through the house at " + pos.toShortString()));
				step[0]++;
				keepLoaded(world, corner, false);
				keepLoaded(world, corner.add(LENGTH, 0, ASIDE), false);
				GameTestPlayers.leave(player);
				context.complete();
			}
		});
	}

	private static long stations(ServerWorld world, BlockPos at) {
		return Objects.requireNonNull(MtrSimulators.get()).stream().filter(simulator -> simulator.dimension.equals(Init.getWorldId(new World(world)))).flatMap(simulator -> simulator.stations.stream())
				.filter(station -> Math.abs(station.getCenter().getX() - at.getX()) < 1000 && Math.abs(station.getCenter().getZ() - at.getZ()) < 1000).count();
	}

	private static void click(ServerPlayerEntity player, BlockPos at) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		LineStarter.writeTrains(buf, List.of(new LineStarter.Train(CAR, CAR, CAR)));
		GameTestPlayers.send(player, LineBuilder.CLICK, buf);
	}

	private static void keepLoaded(ServerWorld world, BlockPos middle, boolean on) {
		for (int x = -6; x <= 6; x++) {
			for (int z = -6; z <= 6; z++) {
				world.setChunkForced((middle.getX() >> 4) + x, (middle.getZ() >> 4) + z, on);
				if (on) {
					world.getChunk((middle.getX() >> 4) + x, (middle.getZ() >> 4) + z);
				}
			}
		}
	}
}
