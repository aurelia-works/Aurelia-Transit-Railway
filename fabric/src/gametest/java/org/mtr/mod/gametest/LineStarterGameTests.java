package org.mtr.mod.gametest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.engine.MtrSimulators;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Queue;

/**
 * "Start my trains" from the request to the answer, with MTR's own engine on a dedicated server, where Minecraft's client
 * classes can't be loaded.
 */
public final class LineStarterGameTests implements FabricGameTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 10, 2, -3, 3, 0, 0);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void aStartedLineIsBuiltAndThePlayerIsTold(TestContext context) {
		final ServerWorld world = context.getWorld();
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		// far from the other tests' tracks
		final long x = player.getBlockX() + 5000;
		final long z = player.getBlockZ() + 5000;
		final UpdateDataRequest request = twoStations(x, z);
		final boolean[] asked = {false};
		Init.sendMessageC2S("update_data", new MinecraftServer(world.getServer()), new World(world), request, (UpdateDataResponse response) -> {
			player.setPosition(x + 60, 64, z);
			start(player);
			asked[0] = true;
		}, UpdateDataResponse.class);

		final List<LineStarter.Answer> answers = new ArrayList<>();
		context.addInstantFinalTask(() -> {
			check(asked[0], "MTR did not take the track");
			answers.addAll(answers(player));
			check(!answers.isEmpty(), "still waiting for an answer");
			check(answers.get(0).outcome() == LineStarter.Outcome.STARTED, "answered " + answers.get(0));
			final Simulator simulator = simulator(world);
			final Siding siding = simulator.sidings.stream().filter(each -> each.containsPos(at(x, z))).findFirst().orElseThrow();
			// 30 blocks take two of these cars, with a block to spare
			check(siding.getVehicleCars().size() == 2, siding.getVehicleCars().size() + " cars on the siding");
			check(siding.area != null && siding.area.routes.size() == 2, "the depot does not have both directions");
			world.getServer().getPlayerManager().remove(player);
		});
	}

	/** Both were planned before either was built, so both took the one siding and both were told "Line N" started. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400, batchId = "line_start_race")
	public void twoPlayersPressingStartAtOnceGetOneLine(TestContext context) {
		final ServerWorld world = context.getWorld();
		final ServerPlayerEntity first = context.createMockCreativeServerPlayerInWorld();
		final ServerPlayerEntity second = context.createMockCreativeServerPlayerInWorld();
		final long x = first.getBlockX() + 9000;
		final long z = first.getBlockZ() + 9000;
		final boolean[] asked = {false};
		Init.sendMessageC2S("update_data", new MinecraftServer(world.getServer()), new World(world), twoStations(x, z), (UpdateDataResponse response) -> {
			first.setPosition(x + 60, 64, z);
			second.setPosition(x + 60, 64, z);
			start(first);
			start(second);
			asked[0] = true;
		}, UpdateDataResponse.class);

		final List<LineStarter.Answer> firstAnswers = new ArrayList<>();
		final List<LineStarter.Answer> secondAnswers = new ArrayList<>();
		context.addInstantFinalTask(() -> {
			check(asked[0], "MTR did not take the track");
			firstAnswers.addAll(answers(first));
			secondAnswers.addAll(answers(second));
			check(!firstAnswers.isEmpty() && !secondAnswers.isEmpty(), "still waiting for an answer");
			check(firstAnswers.get(0).outcome() == LineStarter.Outcome.STARTED, "the first player was told " + firstAnswers.get(0));
			check(secondAnswers.get(0).outcome() == LineStarter.Outcome.ALREADY, "the second player was told " + secondAnswers.get(0));
			world.getServer().getPlayerManager().remove(first);
			world.getServer().getPlayerManager().remove(second);
		});
	}

	/** A siding, then two stations joined by track. */
	private static UpdateDataRequest twoStations(long x, long z) {
		return new UpdateDataRequest(new MinecraftClientData())
				.addRail(Rail.newSidingRail(at(x, z), Angle.E, at(x + 30, z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN))
				.addRail(track(x + 30, x + 50, z))
				.addRail(platform(x + 50, z))
				.addRail(track(x + 80, x + 140, z))
				.addRail(platform(x + 140, z))
				.addStation(station("West", x + 50, z))
				.addStation(station("East", x + 140, z));
	}

	private static void start(ServerPlayerEntity player) {
		try {
			final Method start = LineStarter.class.getDeclaredMethod("start", ServerPlayerEntity.class, List.class);
			start.setAccessible(true);
			start.invoke(null, player, List.of(new LineStarter.Train(CAR, CAR, CAR)));
		} catch (ReflectiveOperationException e) {
			throw new GameTestException("start: " + e.getCause());
		}
	}

	/** The answers sent to the player. The mock connection keeps what it can't send. */
	private static List<LineStarter.Answer> answers(ServerPlayerEntity player) {
		final List<LineStarter.Answer> answers = new ArrayList<>();
		try {
			final Field connection = ServerPlayNetworkHandler.class.getDeclaredField("connection");
			connection.setAccessible(true);
			final Field queued = ClientConnection.class.getDeclaredField("packetQueue");
			queued.setAccessible(true);
			final Queue<?> queue = (Queue<?>) queued.get(connection.get(player.networkHandler));
			for (Object entry = queue.poll(); entry != null; entry = queue.poll()) {
				final Field packet = entry.getClass().getDeclaredField("packet");
				packet.setAccessible(true);
				if (packet.get(entry) instanceof CustomPayloadS2CPacket payload && payload.getChannel().equals(LineStarter.ANSWER)) {
					answers.add(LineStarter.read(payload.getData()));
				}
			}
		} catch (ReflectiveOperationException e) {
			throw new GameTestException("mock connection: " + e);
		}
		return answers;
	}

	private static Simulator simulator(ServerWorld world) {
		final String id = Init.getWorldId(new World(world));
		return Objects.requireNonNull(MtrSimulators.get(), "simulation not started").stream().filter(simulator -> simulator.dimension.equals(id)).findFirst().orElseThrow();
	}

	private static Position at(long x, long z) {
		return new Position(x, 64, z);
	}

	private static Rail track(long from, long to, long z) {
		return Rail.newRail(at(from, z), Angle.E, at(to, z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, false, TransportMode.TRAIN);
	}

	private static Rail platform(long x, long z) {
		return Rail.newPlatformRail(at(x, z), Angle.E, at(x + 30, z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
	}

	private static Station station(String name, long x, long z) {
		final Station station = new Station(new MinecraftClientData());
		station.setName(name);
		station.setCorners(new Position(x - 2, 0, z - 2), new Position(x + 32, 100, z + 2));
		return station;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
