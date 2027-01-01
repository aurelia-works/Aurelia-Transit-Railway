package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.station.Heading;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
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
import org.mtr.core.data.Data;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.engine.MtrSimulators;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/**
 * The line builder spreads a new line's trains by running through a day, so where they start depends on the clock. At about one moment in
 * eighteen two of them started on top of each other or nose to nose at the terminus, and no train of that line ever moved again.
 */
public final class LineTrainsKeepRunningGameTests implements FabricGameTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	private static final int MOMENTS = 120;
	private static final long SECONDS_APART = 6;
	private static final int PATIENCE_SECONDS = 300;
	private static final int STEPS_PER_SECOND = 4;

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 1_000_000, batchId = "line_trains_keep_running")
	public void trainsReachEveryStationWheneverTheLineIsBuilt(TestContext context) {
		final ServerWorld world = context.getWorld();
		// far from the other tests' track
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(-26_000, 0, 26_000);
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.CREATIVE, corner);
		player.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.LINE_BUILDER));
		final BlockPos[] clicks = {corner, corner.add(190, 0, 10), corner.add(290, 0, 210)};
		final int[] step = {0};
		final CompletableFuture<String> stuck = new CompletableFuture<>();

		context.runAtEveryTick(() -> {
			if (step[0] > clicks.length) {
				if (stuck.isDone()) {
					step[0] = Integer.MIN_VALUE;
					GameTestPlayers.leave(player);
					if (!stuck.join().isEmpty()) {
						throw new GameTestException("trains never reached every station when the line was built at " + stuck.join());
					}
					context.complete();
				}
			} else if (step[0] >= 0 && LineBuilder.idle(player)) {
				if (step[0] < clicks.length) {
					world.getChunk(clicks[step[0]]);
					final BlockPos at = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, clicks[step[0]]).down();
					player.refreshPositionAndAngles(at.getX() - 30, at.getY() + 2, at.getZ(), 0, 0);
					click(player, at);
				} else {
					final String id = Init.getWorldId(new World(world));
					final Simulator simulator = Objects.requireNonNull(MtrSimulators.get()).stream().filter(each -> each.dimension.equals(id)).findFirst().orElseThrow();
					simulator.run(() -> {
						try {
							stuck.complete(stuckMoments(simulator, corner));
						} catch (Throwable e) {
							stuck.complete(e.toString());
						}
					});
				}
				step[0]++;
			}
		});
	}

	/** Spreads the trains at many moments, runs each on by the clock of the simulation, and names the moments after which they never got round. */
	private static String stuckMoments(Simulator simulator, BlockPos corner) throws ReflectiveOperationException {
		final Depot depot = simulator.depots.stream().filter(each -> Math.abs(each.getCenter().getX() - corner.getX()) < 2000 && Math.abs(each.getCenter().getZ() - corner.getZ()) < 2000).findFirst().orElseThrow();
		final List<Platform> platforms = depot.routes.stream().flatMap(route -> route.getRoutePlatforms().stream()).map(stop -> stop.platform).distinct().toList();
		final long stations = platforms.stream().map(platform -> platform.area.getId()).distinct().count();
		if (stations != 3) {
			return "no moment: three clicks gave " + stations + " stations";
		}
		final Method tick = Simulator.class.getDeclaredMethod("tick", long.class);
		tick.setAccessible(true);
		final Method setCurrentMillis = Data.class.getDeclaredMethod("setCurrentMillis", long.class);
		setCurrentMillis.setAccessible(true);
		final Field vehicles = Siding.class.getDeclaredField("vehicles");
		vehicles.setAccessible(true);
		final long now = simulator.getCurrentMillis();
		final Siding siding = depot.savedRails.iterator().next();
		final StringBuilder stuck = new StringBuilder();

		for (int moment = 0; moment < MOMENTS; moment++) {
			siding.clearVehicles();
			setCurrentMillis.invoke(simulator, now + moment * SECONDS_APART * 1000);
			simulator.instantDeployDepots(ObjectArrayList.of(depot));
			final Set<Long> called = new TreeSet<>();
			for (int i = 0; i < PATIENCE_SECONDS * STEPS_PER_SECOND && called.size() < stations; i++) {
				tick.invoke(simulator, 1000L / STEPS_PER_SECOND);
				for (final Object each : (Set<?>) vehicles.get(siding)) {
					final Vehicle vehicle = (Vehicle) each;
					if (vehicle.getIsOnRoute() && !vehicle.isMoving()) {
						final Vector head = vehicle.getHeadPosition();
						platforms.stream().filter(platform -> Math.hypot(platform.getMidPosition().getX() - head.x, platform.getMidPosition().getZ() - head.z) <= 26).forEach(platform -> called.add(platform.area.getId()));
					}
				}
			}
			if (called.size() < stations) {
				stuck.append(stuck.isEmpty() ? "" : ", ").append("+").append(moment * SECONDS_APART).append(" s");
			}
		}
		setCurrentMillis.invoke(simulator, now);
		return stuck.toString();
	}

	private static void click(ServerPlayerEntity player, BlockPos at) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		LineStarter.writeTrains(buf, List.of(new LineStarter.Train(CAR, CAR, CAR)));
		GameTestPlayers.send(player, LineBuilder.CLICK, buf);
	}
}
