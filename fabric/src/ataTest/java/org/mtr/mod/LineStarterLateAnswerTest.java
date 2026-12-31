package org.mtr.mod;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.depot.LineStartTurns;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.core.Main;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * If MTR answers a "Start my trains" request after the 600-tick give-up, the player must not read "failed" and then "started".
 */
class LineStarterLateAnswerTest {

	private static final String DIMENSION = "minecraft/overworld";
	private static final VehicleCar CAR = new VehicleCar("test_car", 10, 2, -3, 3, 0, 0);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void lateDepotPathAnswerAfterGiveUpSendsNoSecondReply() throws Exception {
		assertSingleFailedAnswer(true);
	}

	@Test
	void lateUpdateDataAnswerAfterGiveUpSendsNoSecondReply() throws Exception {
		assertSingleFailedAnswer(false);
	}

	private static void assertSingleFailedAnswer(boolean updateDataAnsweredInTime) throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		final ServerWorld world = FakePlayers.make(ServerWorld.class);
		FakePlayers.set(World.class, world, "registryKey", World.OVERWORLD);
		FakePlayers.set(ServerWorld.class, world, "server", server);
		FakePlayers.set(ServerWorld.class, world, "players", new ArrayList<>());

		final ServerPlayerEntity player = FakePlayers.player(server, GameMode.CREATIVE, false);
		final List<LineStarter.Outcome> answers = new ArrayList<>();
		player.networkHandler = FakePlayers.handler(player);
		FakePlayers.set(ServerPlayNetworkHandler.class, player.networkHandler, "connection", new ClientConnection(NetworkSide.SERVERBOUND) {
			@Override
			public void send(Packet<?> packet, PacketCallbacks callbacks) {
				final PacketByteBuf buf = PacketByteBufs.create();
				try {
					packet.write(buf);
				} catch (Exception e) {
					throw new AssertionError(e);
				}
				assertEquals(LineStarter.ANSWER, buf.readIdentifier());
				answers.add(LineStarter.read(buf).outcome());
			}
		});

		final CapturingMain main = FakePlayers.make(CapturingMain.class);
		main.sent = new ArrayList<>();
		final Field mainField = Init.class.getDeclaredField("main");
		mainField.setAccessible(true);
		final Object previousMain = mainField.get(null);
		final Field worldsField = Init.class.getDeclaredField("WORLD_ID_LIST");
		worldsField.setAccessible(true);
		@SuppressWarnings("unchecked")
		final ObjectArrayList<String> worldIds = (ObjectArrayList<String>) worldsField.get(null);
		final List<String> previousWorldIds = new ArrayList<>(worldIds);

		final Field turnsField = LineStarter.class.getDeclaredField("TURNS");
		turnsField.setAccessible(true);
		final LineStartTurns turns = (LineStartTurns) turnsField.get(null);
		final Field currentField = LineStartTurns.class.getDeclaredField("current");
		currentField.setAccessible(true);
		final Field ticksField = LineStartTurns.class.getDeclaredField("ticks");
		ticksField.setAccessible(true);

		try {
			mainField.set(null, main);
			worldIds.clear();
			worldIds.add(DIMENSION);
			turns.clear();

			final Class<?> turnClass = Class.forName("org.mtr.aurelia.depot.LineStarter$Turn");
			final Constructor<?> turnCtor = turnClass.getDeclaredConstructor(ServerPlayerEntity.class, ServerWorld.class, List.class);
			turnCtor.setAccessible(true);
			final Object turn = turnCtor.newInstance(player, world, List.of(new LineStarter.Train(CAR, CAR, CAR)));

			currentField.set(turns, turn);
			ticksField.setInt(turns, 0);

			final MinecraftClientData clientData = new MinecraftClientData();
			final Siding siding = new Siding(new Position(0, 64, 0), new Position(30, 64, 0), 30, TransportMode.TRAIN, clientData);
			final Depot depot = new Depot(TransportMode.TRAIN, clientData);
			depot.setName("Test Depot");
			final JsonObject depotJson = Utilities.getJsonObjectFromData(depot);

			final Class<?> planClass = Class.forName("org.mtr.aurelia.depot.LineStarter$Plan");
			final Constructor<?> planCtor = planClass.getDeclaredConstructor(
					LineStarter.Answer.class, long.class, long.class, String.class, String.class,
					int.class, int.class, JsonObject.class, JsonObject.class, List.class);
			planCtor.setAccessible(true);
			final Object plan = planCtor.newInstance(null, 1L, 2L, "Station A", "Station B", 30, 1, null, depotJson, List.of());

			final Method lineMethod = LineStarter.class.getDeclaredMethod("line", turnClass, ServerWorld.class, planClass, Siding.class);
			lineMethod.setAccessible(true);
			lineMethod.invoke(null, turn, world, plan, siding);

			assertEquals(1, main.sent.size(), "update_data should be queued");
			assertEquals("update_data", main.sent.get(0).key);

			if (updateDataAnsweredInTime) {
				// update_data finishes before give-up, leaving DepotPaths.generate in flight
				main.sent.remove(0).runCallback(new UpdateDataResponse(clientData));
				server.runQueued();
				assertEquals(List.of(), answers, "still waiting for DepotPaths.generate");
				assertEquals(1, main.sent.size(), "DepotPaths.generate should be queued");
				assertEquals(OperationProcessor.GENERATE_BY_DEPOT_IDS, main.sent.get(0).key);
			}

			// 600 ticks pass without the final answer: LineStarter gives up
			for (int tick = 0; tick < LineStartTurns.MAX_TICKS; tick++) {
				turns.tick();
			}
			assertEquals(List.of(LineStarter.Outcome.FAILED), answers, "give-up sends FAILED");

			// MTR answers late
			while (!main.sent.isEmpty()) {
				final QueueObject next = main.sent.remove(0);
				final SerializedDataBase reply = "update_data".equals(next.key) ? new UpdateDataResponse(clientData) : null;
				next.runCallback(reply);
				server.runQueued();
			}

			assertEquals(List.of(LineStarter.Outcome.FAILED), answers, "late MTR answer must not send STARTED after FAILED");
		} finally {
			turns.clear();
			mainField.set(null, previousMain);
			worldIds.clear();
			worldIds.addAll(previousWorldIds);
		}
	}

	private static final class CapturingMain extends Main {

		List<QueueObject> sent;

		private CapturingMain() {
			super(null, -1, false, false, null);
		}

		@Override
		public void sendMessageC2S(@Nullable Integer simulatorIndex, QueueObject queueObject) {
			sent.add(queueObject);
		}
	}
}
