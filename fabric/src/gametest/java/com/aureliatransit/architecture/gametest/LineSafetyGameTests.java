package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.StationSessions;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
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
import org.mtr.core.data.Station;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.engine.MtrSimulators;

import java.util.ArrayList;
import java.util.List;

public final class LineSafetyGameTests implements FabricGameTest {
	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200_000, batchId = "line_safety")
	public void protectsWholeClick(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(22_000, 0, 22_000);
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, corner);
		player.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.LINE_BUILDER));
		force(world, corner, 500);
		world.getChunk(corner);
		final int y = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).getY();
		final BlockPos a = new BlockPos(corner.getX(), y - 1, corner.getZ());
		final BlockPos b = a.add(200, 0, 0);

		final BlockPos chest = a.up();
		final BlockPos rail = a.add(130, 1, 3);
		final BlockPos shed = a.add(90, 1, 4);
		final int[] step = {0};
		final int[] wait = {20};
		context.runAtEveryTick(() -> {
			if (!LineBuilder.idle(player) || StationSessions.job(player.getUuid()) != null || wait[0]-- > 0) return;
			wait[0] = 12;
			switch (step[0]++) {
				case 0 -> look(player, a, y);
				case 1 -> {
					world.setBlockState(chest, Blocks.CHEST.getDefaultState());
					((ChestBlockEntity) world.getBlockEntity(chest)).setStack(0, new ItemStack(Items.DIAMOND, 64));
					click(player, a);
				}
				case 2 -> {
					check(stations(world, a, 600).isEmpty() && world.getBlockEntity(chest) instanceof ChestBlockEntity box
							&& box.getStack(0).getCount() == 64, "Click after hover destroyed the chest or built a station");
					world.setBlockState(chest, Blocks.AIR.getDefaultState());
					click(player, a);
				}
				case 3 -> {
					check(stations(world, a, 600).size() == 1, "First stop missing");
					world.setBlockState(rail, Blocks.RAIL.getDefaultState());
					click(player, b);
				}
				case 4 -> {
					check(stations(world, a, 600).size() == 1 && world.getBlockState(rail).isOf(Blocks.RAIL), "Rail lost");
					world.setBlockState(rail, Blocks.AIR.getDefaultState());
					house(world, shed, 4, Blocks.OAK_PLANKS.getDefaultState());
					click(player, b);
				}
				case 5 -> {
					check(stations(world, a, 600).size() == 1 && world.getBlockState(shed).isOf(Blocks.OAK_PLANKS), "Shed lost");
					for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int h = 0; h < 4; h++) world.setBlockState(shed.add(x, h, z), Blocks.AIR.getDefaultState(), 2);
					house(world, shed, 4, Blocks.OAK_LOG.getDefaultState());
					click(player, b);
				}
				case 6 -> {
					check(stations(world, a, 600).size() == 1 && world.getBlockState(shed).isOf(Blocks.OAK_LOG), "Log cabin lost");
					for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int h = 0; h < 4; h++) world.setBlockState(shed.add(x, h, z), Blocks.AIR.getDefaultState(), 2);
					world.setBlockState(rail.down(), Blocks.FARMLAND.getDefaultState(), 2);
					world.setBlockState(rail, Blocks.WHEAT.getDefaultState(), 2);
					click(player, b);
				}
				case 7 -> {
					check(stations(world, a, 600).size() == 1 && world.getBlockState(rail).isOf(Blocks.WHEAT), "Wheat crop lost");
					context.complete();
				}
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 10000, batchId = "line_terrain")
	public void crossesWildLandAndRestoresPlants(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(22_000, 0, 28_000);
		force(world, corner, 360);
		final BlockPos a = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).down();
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, a.up());
		player.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.LINE_BUILDER));
		final BlockPos grass = a.add(75, 1, 3);
		net.minecraft.block.TallPlantBlock.placeAt(world, Blocks.TALL_GRASS.getDefaultState(), grass, 2);
		for (int x = 90; x < 170; x++) {
			final int h = Math.min(18, Math.min(x - 89, 170 - x));
			for (int z = -24; z <= 24; z++) {
				for (int up = 1; up <= h; up++) world.setBlockState(a.add(x, up, z), Blocks.STONE.getDefaultState(), 2);
			}
		}
		for (int x = 186; x < 200; x++) {
			for (int z = -24; z <= 24; z++) world.setBlockState(a.add(x, 0, z), Blocks.WATER.getDefaultState(), 2);
		}
		for (int z = -12; z <= 12; z += 4) {
			for (int h = 1; h <= 4; h++) world.setBlockState(a.add(82, h, z), Blocks.OAK_LOG.getDefaultState(), 2);
			world.setBlockState(a.add(82, 5, z), Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.DISTANCE, 1), 2);
		}
		final int[] step = {0};
		final int[] wait = {20};
		context.runAtEveryTick(() -> {
			if (!LineBuilder.idle(player) || StationSessions.job(player.getUuid()) != null || wait[0]-- > 0) return;
			wait[0] = 20;
			switch (step[0]++) {
				case 0 -> click(player, a);
				case 1 -> click(player, a.add(260, 0, 0));
				case 2 -> {
					check(stations(world, a, 400).size() == 2 && world.getBlockState(grass).isAir()
							&& world.getBlockState(a.add(120, 2, 3)).isAir(), "Natural crossing blocked");
					command(player, LineBuilder.Command.UNDO);
				}
				case 3 -> {
					check(world.getBlockState(grass).isOf(Blocks.TALL_GRASS) && world.getBlockState(grass.up()).isOf(Blocks.TALL_GRASS),
							"Lost tall grass when replacing its support");
					context.complete();
				}
			}
		});
	}

	private static void check(boolean ok, String reason) {
		if (!ok) throw new IllegalStateException(reason);
	}

	private static void force(ServerWorld world, BlockPos from, int length) {
		for (int cx = (from.getX() - 96) >> 4; cx <= (from.getX() + length) >> 4; cx++) {
			for (int cz = (from.getZ() - 96) >> 4; cz <= (from.getZ() + 96) >> 4; cz++) {
				world.setChunkForced(cx, cz, true);
				world.getChunk(cx, cz);
			}
		}
	}

	/** Walls three high and a flat roof. */
	private static List<BlockPos> house(ServerWorld world, BlockPos at, int size, BlockState material) {
		final List<BlockPos> blocks = new ArrayList<>();
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				for (int h = 0; h < 4; h++) {
					if (h == 3 || x == 0 || x == size - 1 || z == 0 || z == size - 1) {
						world.setBlockState(at.add(x, h, z), material, 2);
						blocks.add(at.add(x, h, z));
					}
				}
			}
		}
		return blocks;
	}

	private static void look(ServerPlayerEntity player, BlockPos at, int y) {
		player.refreshPositionAndAngles(at.getX() - 30, y + 6, at.getZ(), 0, 0);
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBoolean(true);
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		GameTestPlayers.send(player, LineBuilder.LOOK, buf);
	}

	private static void click(ServerPlayerEntity player, BlockPos at) {
		player.refreshPositionAndAngles(at.getX() - 30, at.getY() + 8, at.getZ(), 0, 0);
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		LineStarter.writeTrains(buf, List.of(new LineStarter.Train(CAR, CAR, CAR)));
		GameTestPlayers.send(player, LineBuilder.CLICK, buf);
	}

	private static void command(ServerPlayerEntity player, LineBuilder.Command command) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeEnumConstant(command);
		GameTestPlayers.send(player, LineBuilder.COMMAND, buf);
	}

	private static Simulator simulator(ServerWorld world) {
		final String id = Init.getWorldId(new World(world));
		return MtrSimulators.get().stream().filter(simulator -> simulator.dimension.equals(id)).findFirst().orElseThrow();
	}

	private static List<String> stations(ServerWorld world, BlockPos at, int reach) {
		final List<String> found = new ArrayList<>();
		for (final Station station : new ArrayList<>(simulator(world).stations)) {
			if (Math.abs(station.getCenter().getX() - at.getX()) < reach && Math.abs(station.getCenter().getZ() - at.getZ()) < 600) {
				found.add(station.getName() + "@" + (station.getCenter().getX() - at.getX()) + "," + (station.getCenter().getZ() - at.getZ()));
			}
		}
		return found;
	}

}
