package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.station.Heading;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LineBuilder;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.engine.MtrSimulators;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The promise of the line builder: on a superflat world three clicks, and nothing else, give three stations with trains calling
 * at each. The clicks go the way a client's do, and MTR's own engine drives the trains.
 */
public final class LineBuilderGameTests implements FabricGameTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	/** Trains keep real time, however fast the test server ticks. */
	private static final long PATIENCE_MILLIS = 170_000;

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 1_000_000, batchId = "line_builder")
	public void threeClicksGiveThreeStationsWithTrains(TestContext context) {
		final ServerWorld world = context.getWorld();
		// far from the other tests' track
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(14_000, 0, 14_000);
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, corner);
		player.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.LINE_BUILDER));
		final BlockPos[] clicks = {corner, corner.add(190, 0, 10), corner.add(290, 0, 210)};
		final Map<BlockPos, BlockState> before = new HashMap<>();
		final Set<String> called = ConcurrentHashMap.newKeySet();
		final long started = System.currentTimeMillis();
		final int[] step = {0};

		context.runAtEveryTick(() -> {
			if (step[0] > 100 || !LineBuilder.idle(player)) {
				check(System.currentTimeMillis() - started < PATIENCE_MILLIS, "still building after click " + step[0]);
				return;
			}
			if (step[0] < clicks.length) {
				check(stations(world, corner).size() == step[0], "click " + step[0] + " gave " + stations(world, corner).size() + " stations");
				final BlockPos at = ground(world, clicks[step[0]]);
				remember(world, at, before);
				player.refreshPositionAndAngles(at.getX() - 30, at.getY() + 2, at.getZ(), 0, 0);
				click(player, at);
				step[0]++;
			} else if (step[0] == clicks.length) {
				final Simulator simulator = simulator(world);
				final Set<String> stations = stations(world, corner);
				check(stations.size() == 3, "three clicks gave " + stations);
				simulator.run(() -> depot(simulator, corner).savedRails.forEach(siding -> trainsAt(siding).forEach(called::add)));
				if (called.containsAll(stations)) {
					System.out.println("Line builder: trains called at " + called + " " + (System.currentTimeMillis() - started) / 1000 + " s after the first click");
					step[0]++;
					command(player, LineBuilder.Command.UNDO);
				} else {
					check(System.currentTimeMillis() - started < PATIENCE_MILLIS, "trains called only at " + called + " of " + stations);
				}
			} else if (step[0] == 4) {
				check(stations(world, corner).size() == 2, "taking back one click left " + stations(world, corner));
				check(depot(simulator(world), corner).routes.stream().allMatch(route -> route.getRoutePlatforms().size() == 2), "the routes still have the stop that went");
				step[0]++;
				command(player, LineBuilder.Command.UNDO);
			} else if (step[0] == 5) {
				check(simulator(world).depots.stream().noneMatch(depot -> near(depot.getCenter().getX(), depot.getCenter().getZ(), corner)), "the trains' depot is still there");
				step[0]++;
				command(player, LineBuilder.Command.UNDO);
			} else {
				check(stations(world, corner).isEmpty(), "left after taking everything back: " + stations(world, corner));
				before.forEach((pos, state) -> check(world.getBlockState(pos).equals(state), "at " + pos.toShortString() + " " + world.getBlockState(pos) + " instead of " + state));
				step[0] = 101;
				GameTestPlayers.leave(player);
				context.complete();
			}
		});
	}

	private static void click(ServerPlayerEntity player, BlockPos at) {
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

	private static BlockPos ground(ServerWorld world, BlockPos at) {
		world.getChunk(at);
		return world.getTopPosition(Heightmap.Type.WORLD_SURFACE, at).down();
	}

	private static void remember(ServerWorld world, BlockPos at, Map<BlockPos, BlockState> blocks) {
		BlockPos.iterate(at.add(-40, -2, -40), at.add(40, 14, 40)).forEach(pos -> blocks.put(pos.toImmutable(), world.getBlockState(pos)));
	}

	private static boolean near(long x, long z, BlockPos corner) {
		return Math.abs(x - corner.getX()) < 2000 && Math.abs(z - corner.getZ()) < 2000;
	}

	private static Set<String> stations(ServerWorld world, BlockPos corner) {
		final Set<String> names = new TreeSet<>();
		for (final Station station : new ArrayList<>(simulator(world).stations)) {
			if (near(station.getCenter().getX(), station.getCenter().getZ(), corner)) {
				names.add(station.getName());
			}
		}
		return names;
	}

	private static Depot depot(Simulator simulator, BlockPos corner) {
		return simulator.depots.stream().filter(depot -> near(depot.getCenter().getX(), depot.getCenter().getZ(), corner)).findFirst().orElseThrow(() -> new GameTestException("no line was made"));
	}

	/** The stations whose platforms a train of this siding stands at now, on its way. */
	@SuppressWarnings("unchecked")
	private static List<String> trainsAt(Siding siding) {
		final List<String> names = new ArrayList<>();
		try {
			final Field field = Siding.class.getDeclaredField("vehicles");
			field.setAccessible(true);
			for (final Vehicle vehicle : (Set<Vehicle>) field.get(siding)) {
				if (!vehicle.getIsOnRoute() || vehicle.isMoving()) {
					continue;
				}
				final Vector head = vehicle.getHeadPosition();
				for (final Platform platform : siding.area.routes.stream().flatMap(route -> route.getRoutePlatforms().stream()).map(stop -> stop.platform).toList()) {
					if (Math.hypot(platform.getMidPosition().getX() - head.x, platform.getMidPosition().getZ() - head.z) <= 26) {
						names.add(platform.area.getName());
					}
				}
			}
		} catch (ReflectiveOperationException e) {
			throw new GameTestException("trains: " + e);
		}
		return names;
	}

	private static Simulator simulator(ServerWorld world) {
		final String id = Init.getWorldId(new World(world));
		return Objects.requireNonNull(MtrSimulators.get(), "simulation not started").stream().filter(simulator -> simulator.dimension.equals(id)).findFirst().orElseThrow();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
