package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.StationSessions;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LineBuilder;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.engine.MtrSimulators;

import java.util.ArrayList;
import java.util.List;

/** Taking back a click: one that stopped halfway, and one whose station another line has come to use. */
public final class LineTakeBackGameTests implements FabricGameTest {
	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 60_000, batchId = "line_stopped")
	public void aStoppedClickCanBeTakenBack(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos a = site(context, 52_000);
		final ServerPlayerEntity player = player(context, a);
		final int[] step = {0};
		final int[] wait = {0};
		context.runAtEveryTick(() -> {
			final boolean resting = LineBuilder.idle(player) && StationSessions.job(player.getUuid()) == null && StationSessions.task(player.getUuid()) == null;
			if (step[0] == 0) {
				click(player, a);
				step[0] = 1;
			} else if (step[0] == 1 && StationSessions.job(player.getUuid()) != null && built(world, a) > 0) {
				StationSessions.job(player.getUuid()).cancel();
				step[0] = 2;
			} else if (step[0] == 2 && resting) {
				check(built(world, a) > 0, "Nothing stood when it stopped, so this proves nothing");
				LineBuilder.undo(player);
				step[0] = 3;
			} else if (step[0] == 3 && resting && wait[0]++ > 40) {
				check(built(world, a) == 0, built(world, a) + " blocks of the stopped click still stand");
				step[0] = 4;
				context.complete();
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 60_000, batchId = "line_shared")
	public void theStationCommandLeavesAStationAnotherLineUses(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos a = site(context, 58_000);
		final ServerPlayerEntity player = player(context, a);
		final int[] step = {0};
		final int[] wait = {20};
		final int[] stood = {0};
		final Route other = new Route(TransportMode.TRAIN, simulator(world));
		context.runAtEveryTick(() -> {
			if (step[0] == 99 || !LineBuilder.idle(player) || StationSessions.job(player.getUuid()) != null || StationSessions.task(player.getUuid()) != null || wait[0]-- > 0) {
				return;
			}
			wait[0] = 40;
			final Simulator simulator = simulator(world);
			switch (step[0]++) {
				case 0 -> click(player, a);
				case 1 -> {
					stood[0] = built(world, a);
					final Station station = stations(world, a).get(0);
					other.setName("Another line");
					other.getRoutePlatforms().add(new RoutePlatformData(station.savedRails.iterator().next().getId()));
					simulator.run(() -> {
						simulator.routes.add(other);
						simulator.sync();
					});
				}
				case 2 -> undoByCommand(player);
				case 3 -> {
					check(stood[0] > 0 && built(world, a) == stood[0], "the command took " + (stood[0] - built(world, a)) + " blocks of a station another line uses");
					check(stations(world, a).size() == 1, "the station is gone from MTR");
					simulator.run(() -> {
						simulator.routes.remove(other);
						simulator.sync();
					});
				}
				case 4 -> undoByCommand(player);
				default -> {
					check(built(world, a) == 0 && stations(world, a).isEmpty(), "once nobody uses it, the command takes it back");
					step[0] = 99;
					context.complete();
				}
			}
		});
	}

	private static void undoByCommand(ServerPlayerEntity player) {
		player.getServer().getCommandManager().executeWithPrefix(player.getCommandSource().withLevel(4), "ata_station undo");
	}

	private static BlockPos site(TestContext context, int away) {
		final ServerWorld world = context.getWorld();
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(away, 0, 20_000);
		for (int cx = (corner.getX() - 128) >> 4; cx <= (corner.getX() + 128) >> 4; cx++) {
			for (int cz = (corner.getZ() - 96) >> 4; cz <= (corner.getZ() + 96) >> 4; cz++) {
				world.setChunkForced(cx, cz, true);
				world.getChunk(cx, cz);
			}
		}
		return world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).down();
	}

	private static ServerPlayerEntity player(TestContext context, BlockPos a) {
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, a.up());
		player.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.LINE_BUILDER));
		return player;
	}

	/** How many cells above the flat ground are not air. */
	private static int built(ServerWorld world, BlockPos at) {
		int found = 0;
		for (final BlockPos pos : BlockPos.iterate(at.add(-90, 1, -40), at.add(90, 24, 40))) {
			if (!world.getBlockState(pos).isAir()) {
				found++;
			}
		}
		return found;
	}

	private static void click(ServerPlayerEntity player, BlockPos at) {
		player.refreshPositionAndAngles(at.getX() - 30, at.getY() + 8, at.getZ(), 0, 0);
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		LineStarter.writeTrains(buf, List.of(new LineStarter.Train(CAR, CAR, CAR)));
		GameTestPlayers.send(player, LineBuilder.CLICK, buf);
	}

	private static Simulator simulator(ServerWorld world) {
		final String id = Init.getWorldId(new World(world));
		return MtrSimulators.get().stream().filter(simulator -> simulator.dimension.equals(id)).findFirst().orElseThrow();
	}

	private static List<Station> stations(ServerWorld world, BlockPos at) {
		return new ArrayList<>(simulator(world).stations).stream()
				.filter(station -> Math.abs(station.getCenter().getX() - at.getX()) < 300 && Math.abs(station.getCenter().getZ() - at.getZ()) < 300).toList();
	}

	private static void check(boolean ok, String reason) {
		if (!ok) {
			throw new IllegalStateException(reason);
		}
	}
}
