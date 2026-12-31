package org.mtr.aurelia.track;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.core.Main;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.FakePlayers;
import org.mtr.mod.Init;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * When the MTR core has no simulator for the step's world, TrackUndo.read must restore the popped step and free undo.
 */
public class TrackUndoMissingWorldTest {

	private static final Unsafe UNSAFE = unsafe();

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void missingWorldInCoreRestoresStepAndFreesUndo() throws Exception {
		assertRestoredAndFree(true);
	}

	@Test
	void stoppedCoreRestoresStepAndFreesUndo() throws Exception {
		assertRestoredAndFree(false);
	}

	@SuppressWarnings("unchecked")
	private static void assertRestoredAndFree(boolean coreHasOtherWorldOnly) throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		final ServerWorld world = make(ServerWorld.class);
		set(World.class, world, "registryKey", World.OVERWORLD);
		set(ServerWorld.class, world, "server", server);
		final Map<Object, ServerWorld> worlds = new HashMap<>();
		worlds.put(World.OVERWORLD, world);
		set(MinecraftServer.class, server, "worlds", worlds);

		final ServerPlayerEntity player = FakePlayers.player(server, GameMode.CREATIVE, false);
		set(net.minecraft.entity.Entity.class, player, "world", world);
		player.networkHandler = FakePlayers.handler(player);
		set(ServerPlayNetworkHandler.class, player.networkHandler, "connection", new ClientConnection(NetworkSide.SERVERBOUND) {
			@Override
			public void send(Packet<?> packet, PacketCallbacks callbacks) {
			}
		});

		final Field mainField = Init.class.getDeclaredField("main");
		mainField.setAccessible(true);
		final Object previousMain = mainField.get(null);
		final Field worldsField = Init.class.getDeclaredField("WORLD_ID_LIST");
		worldsField.setAccessible(true);
		final ObjectArrayList<String> worldIds = (ObjectArrayList<String>) worldsField.get(null);
		final List<String> previousWorldIds = new ArrayList<>(worldIds);
		final Field undoingField = TrackUndo.class.getDeclaredField("UNDOING");
		undoingField.setAccessible(true);
		final Set<UUID> undoing = (Set<UUID>) undoingField.get(null);

		try {
			worldIds.clear();
			if (coreHasOtherWorldOnly) {
				mainField.set(null, make(Main.class));
				worldIds.add("minecraft/the_nether");
			} else {
				mainField.set(null, null);
			}

			final TrackUndo.Step step = new TrackUndo.Step(World.OVERWORLD)
					.block(BlockPos.ORIGIN, Blocks.STONE.getDefaultState(), Blocks.DIRT.getDefaultState());
			TrackUndo.push(player, step);

			TrackUndo.undo(player);

			assertFalse(undoing.contains(player.getUuid()), "undo must not stay busy when the core has no such world");
			assertSame(step, TrackUndo.pop(player), "the popped step must be pushed back when the core drops the request");
		} finally {
			TrackUndo.forget(player.getUuid());
			mainField.set(null, previousMain);
			worldIds.clear();
			worldIds.addAll(previousWorldIds);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T make(Class<T> type) {
		try {
			return (T) UNSAFE.allocateInstance(type);
		} catch (InstantiationException e) {
			throw new AssertionError(e);
		}
	}

	private static void set(Class<?> owner, Object target, String name, Object value) {
		try {
			UNSAFE.putObject(target, UNSAFE.objectFieldOffset(owner.getDeclaredField(name)), value);
		} catch (NoSuchFieldException e) {
			throw new AssertionError(e);
		}
	}

	private static Unsafe unsafe() {
		try {
			final Field field = Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			return (Unsafe) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
