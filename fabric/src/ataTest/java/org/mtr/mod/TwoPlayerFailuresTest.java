package org.mtr.mod;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.dedicated.DedicatedPlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.depot.LineStartTurns;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.ride.SeatBookingSync;
import org.mtr.aurelia.ride.SeatBookings;
import org.mtr.aurelia.ride.SeatClaims;
import org.mtr.aurelia.track.BrushTools;
import org.mtr.aurelia.track.TrackRotatorItem;
import org.mtr.aurelia.track.TrackUndo;
import org.mtr.aurelia.vehicle.RoadVehicleSettings;
import org.mtr.core.data.VehicleCar;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What went wrong with a second player or on a dedicated server, where one player on their own never saw it. */
class TwoPlayerFailuresTest {

	private static ServerPlayNetworking.PlayChannelHandler seatRideReceiver;
	private static ServerPlayNetworking.PlayChannelHandler brushUndoReceiver;

	@BeforeAll
	static void register() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		SeatBookingSync.registerServer();
		seatRideReceiver = ServerPlayNetworking.unregisterGlobalReceiver(SeatBookingSync.RIDE);
		ServerPlayNetworking.unregisterGlobalReceiver(SeatBookingSync.BOOK);
		BrushTools.registerServer();
		brushUndoReceiver = ServerPlayNetworking.unregisterGlobalReceiver(BrushTools.UNDO);
		ServerPlayNetworking.unregisterGlobalReceiver(BrushTools.PASTE);
		ServerPlayNetworking.unregisterGlobalReceiver(BrushTools.STRETCH);
	}

	/** Player A is not riding any train; sending SeatBookingSync.RIDE(true, vehicleId) must not release Player B's seat. */
	@Test
	void nonRidingPlayerCannotBootAnotherPlayerFromSeat() throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		FakePlayers.set(MinecraftServer.class, server, "playerManager", FakePlayers.make(EmptyPlayerManager.class));
		final ServerPlayerEntity playerA = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final ServerPlayerEntity playerB = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final long vehicleId = 42L;
		final long now = System.currentTimeMillis();

		final Field activeField = SeatBookingSync.class.getDeclaredField("active");
		activeField.setAccessible(true);
		final SeatBookings bookings = new SeatBookings();
		bookings.set("express", true);
		assertEquals(SeatBookings.Result.BOOKED, bookings.book(playerA.getUuid(), vehicleId, 0, 3, "express", now));
		activeField.set(null, bookings);

		try {
			assertTrue(SeatClaims.SERVER.claim(playerB.getUuid(), vehicleId, 0, 3, now));
			assertFalse(Init.isRiding(playerA.getUuid()), "player A is not riding any vehicle");

			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeBoolean(true);
			buf.writeLong(vehicleId);
			seatRideReceiver.receive(server, playerA, FakePlayers.handler(playerA), buf, null);
			server.runQueued();
			ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);

			assertEquals(playerB.getUuid(), SeatClaims.SERVER.holder(vehicleId, 0, 3, System.currentTimeMillis()),
					"a player who is not riding must not bump another player out of their seat");
		} finally {
			// getting off ends the wait, so nothing is left for the next test
			final PacketByteBuf off = PacketByteBufs.create();
			off.writeBoolean(false);
			off.writeLong(vehicleId);
			seatRideReceiver.receive(server, playerA, FakePlayers.handler(playerA), off, null);
			server.runQueued();
			SeatClaims.SERVER.release(playerA.getUuid());
			SeatClaims.SERVER.release(playerB.getUuid());
			activeField.set(null, new SeatBookings());
		}
	}

	/** Spectator and adventure players holding a track tool must not undo track; the step stays for when they may build again. */
	@Test
	void onlyPlayersWhoMayBuildUndoTrack() {
		final Item rotator = new TrackRotatorItem(new Item.Settings());
		for (final GameMode mode : GameMode.values()) {
			final FakePlayers.Server server = FakePlayers.server();
			final ServerPlayerEntity player = FakePlayers.player(server, mode, false);
			hearNothing(player);
			player.getInventory().setStack(0, new ItemStack(rotator));
			TrackUndo.push(player, new TrackUndo.Step(World.OVERWORLD).block(BlockPos.ORIGIN, Blocks.STONE.getDefaultState(), Blocks.DIRT.getDefaultState()));
			brushUndoReceiver.receive(server, player, player.networkHandler, PacketByteBufs.empty(), null);
			server.runQueued();
			final boolean undone = TrackUndo.pop(player) == null;
			TrackUndo.forget(player.getUuid());
			assertEquals(mode == GameMode.SURVIVAL || mode == GameMode.CREATIVE, undone, mode + " player");
		}
	}

	/** On a dedicated server AureliaClient never runs; RoadVehicleSettings.save must still persist to settings.json. */
	@Test
	void dedicatedServerRoadVehicleSettingsPersistWithoutClientFlush(@TempDir Path configDir) throws Exception {
		RoadVehicleSettings.load(configDir);
		final RoadVehicleSettings updated = new RoadVehicleSettings(false, 0x112233, 120, 40, false, 0x445566);
		updated.save(configDir);

		try {
			final Path settingsFile = configDir.resolve("aurelia").resolve("settings.json");
			assertTrue(Files.isRegularFile(settingsFile), "settings.json should exist");
			final JsonObject root = JsonParser.parseString(Files.readString(settingsFile, StandardCharsets.UTF_8)).getAsJsonObject();
			assertTrue(root.has(AureliaSettings.ROAD_VEHICLES),
					"RoadVehicleSettings.save must write road_vehicles on a dedicated server without AureliaClient.flush");
			assertFalse(root.getAsJsonObject(AureliaSettings.ROAD_VEHICLES).get("enabled").getAsBoolean());
		} finally {
			AureliaSettings.flush();
		}
	}

	/** The seat message can arrive a moment before MTR's own message that the player boarded; the booking must still count. */
	@Test
	void aBookedSeatIsFreedOnceItsHolderIsAboard() throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		FakePlayers.set(MinecraftServer.class, server, "playerManager", FakePlayers.make(EmptyPlayerManager.class));
		final ServerPlayerEntity holder = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final ServerPlayerEntity sitter = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final long now = System.currentTimeMillis();
		final Field activeField = SeatBookingSync.class.getDeclaredField("active");
		activeField.setAccessible(true);
		final SeatBookings bookings = new SeatBookings();
		bookings.set("express", true);
		assertEquals(SeatBookings.Result.BOOKED, bookings.book(holder.getUuid(), 42, 0, 3, "express", now));
		activeField.set(null, bookings);
		try {
			assertTrue(SeatClaims.SERVER.claim(sitter.getUuid(), 42, 0, 3, now));
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeBoolean(true);
			buf.writeLong(42);
			seatRideReceiver.receive(server, holder, FakePlayers.handler(holder), buf, null);
			server.runQueued();
			Init.updateRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(holder), false);
			ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
			assertNull(SeatClaims.SERVER.holder(42, 0, 3, System.currentTimeMillis()), "the sitter is asked to move");
		} finally {
			final Field ridingField = Init.class.getDeclaredField("RIDING_PLAYERS");
			ridingField.setAccessible(true);
			((Map<?, ?>) ridingField.get(null)).remove(holder.getUuid());
			SeatClaims.SERVER.release(sitter.getUuid());
			activeField.set(null, new SeatBookings());
		}
	}

	/** A player who said they boarded one train and then rides another frees no seat on the first. */
	@Test
	void ridingAnotherTrainDoesNotFreeABookedSeat() throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		FakePlayers.set(MinecraftServer.class, server, "playerManager", FakePlayers.make(EmptyPlayerManager.class));
		final ServerPlayerEntity holder = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final ServerPlayerEntity sitter = FakePlayers.player(server, GameMode.SURVIVAL, false);
		final org.mtr.mapping.holder.ServerPlayerEntity mapped = new org.mtr.mapping.holder.ServerPlayerEntity(holder);
		final long now = System.currentTimeMillis();
		final Field activeField = SeatBookingSync.class.getDeclaredField("active");
		activeField.setAccessible(true);
		final SeatBookings bookings = new SeatBookings();
		bookings.set("express", true);
		assertEquals(SeatBookings.Result.BOOKED, bookings.book(holder.getUuid(), 11, 0, 3, "express", now));
		activeField.set(null, bookings);
		try {
			assertTrue(SeatClaims.SERVER.claim(sitter.getUuid(), 11, 0, 3, now));
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeBoolean(true);
			buf.writeLong(11);
			seatRideReceiver.receive(server, holder, FakePlayers.handler(holder), buf, null);
			server.runQueued();
			Init.updateRidingEntity(mapped, false, 22);
			ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
			assertEquals(sitter.getUuid(), SeatClaims.SERVER.holder(11, 0, 3, System.currentTimeMillis()), "riding train 22 freed a seat on train 11");

			Init.updateRidingEntity(mapped, false, 11);
			ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
			assertNull(SeatClaims.SERVER.holder(11, 0, 3, System.currentTimeMillis()), "once aboard train 11 the sitter is asked to move");
		} finally {
			final Field ridingField = Init.class.getDeclaredField("RIDING_PLAYERS");
			ridingField.setAccessible(true);
			((Map<?, ?>) ridingField.get(null)).remove(holder.getUuid());
			SeatClaims.SERVER.release(sitter.getUuid());
			activeField.set(null, new SeatBookings());
		}
	}

	/** A request that waited for its turn is refused when its player may no longer edit by then. */
	@Test
	void aWaitingLineStartEndsWhenItsPlayerMayNoLongerEdit() throws Exception {
		LineStarter.registerServer();
		final ServerPlayNetworking.PlayChannelHandler ask = ServerPlayNetworking.unregisterGlobalReceiver(LineStarter.ASK);
		final Field turnsField = LineStarter.class.getDeclaredField("TURNS");
		turnsField.setAccessible(true);
		final LineStartTurns turns = (LineStartTurns) turnsField.get(null);
		final Field currentField = LineStartTurns.class.getDeclaredField("current");
		currentField.setAccessible(true);
		final LineStartTurns.Request first = new LineStartTurns.Request() {
			@Override
			public void begin() {
			}

			@Override
			public void giveUp() {
			}
		};
		final FakePlayers.Server server = FakePlayers.server();
		final ServerPlayerEntity player = FakePlayers.player(server, GameMode.CREATIVE, false);
		hearNothing(player);
		final VehicleCar car = new VehicleCar("car", 20, 3, -5, 5, 0, 0);
		try {
			turns.ask(UUID.randomUUID(), first);
			ask.receive(server, player, player.networkHandler, LineStarter.request(List.of(new LineStarter.Train(car, car, car))), null);
			server.runQueued();
			assertTrue(turns.holds(first), "the request waits");
			FakePlayers.set(ServerPlayerInteractionManager.class, player.interactionManager, "gameMode", GameMode.SPECTATOR);
			turns.done(first);
			assertNull(currentField.get(turns), "a spectator's line was planned");
		} finally {
			turns.clear();
		}
	}

	/** A dedicated server has no Minecraft client, so loading AureliaClient to log a settings error ended in NoClassDefFoundError. */
	@Test
	void aSettingsErrorOnAServerDoesNotLoadTheClient() throws Exception {
		try (InputStream inputStream = AureliaSettings.class.getResourceAsStream("AureliaSettings.class")) {
			assertFalse(new String(inputStream.readAllBytes(), StandardCharsets.ISO_8859_1).contains("org/mtr/aurelia/client/AureliaClient"));
		}
	}

	/** A connection that takes the messages sent to the player and drops them. */
	private static void hearNothing(ServerPlayerEntity player) {
		player.networkHandler = FakePlayers.handler(player);
		FakePlayers.set(ServerPlayNetworkHandler.class, player.networkHandler, "connection", new ClientConnection(NetworkSide.SERVERBOUND) {
			@Override
			public void send(Packet<?> packet, PacketCallbacks callbacks) {
			}
		});
	}

	private static final class EmptyPlayerManager extends DedicatedPlayerManager {

		private EmptyPlayerManager() {
			super(null, null, null);
		}

		@Override
		public ServerPlayerEntity getPlayer(UUID uuid) {
			return null;
		}

		@Override
		public List<ServerPlayerEntity> getPlayerList() {
			return List.of();
		}
	}
}
