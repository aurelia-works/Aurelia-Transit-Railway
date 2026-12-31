package com.aureliatransit.architecture.bridge.world;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedPlayerManager;
import net.minecraft.server.dedicated.MinecraftDedicatedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BridgeBuildJob.finish must only take over ownership of blocks it actually placed, not blocks it skipped.
 */
public class BridgeSkippedBlockUndoTest {

	private static final Unsafe UNSAFE = unsafe();

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@AfterEach
	void clear() {
		BridgeSessions.clear();
	}

	@Test
	void skippedBlockKeepsEarlierPlayersUndo() {
		final FakeWorld world = fakeWorld();
		final BlockPos chestPos = new BlockPos(1, 64, 1);
		final BlockPos stonePos = new BlockPos(2, 64, 1);

		final UUID first = UUID.randomUUID();
		final UUID second = UUID.randomUUID();

		// First player places a chest (a block entity) at chestPos and stone at stonePos
		final BridgeBuildJob firstBuild = new BridgeBuildJob(
				world, first, "minecraft:overworld|1|2",
				List.of(
						new BridgeStampPlan.Placement(chestPos.getX(), chestPos.getY(), chestPos.getZ(), 0, 0),
						new BridgeStampPlan.Placement(stonePos.getX(), stonePos.getY(), stonePos.getZ(), 1, 0)
				),
				List.of(
						BridgeStateCodec.encode(Blocks.CHEST.getDefaultState()),
						BridgeStateCodec.encode(Blocks.STONE.getDefaultState())
				),
				Map.of(), entries -> { });
		assertTrue(BridgeSessions.start(first, firstBuild), "first build starts and finishes");
		assertEquals(Blocks.CHEST.getDefaultState(), world.getBlockState(chestPos));
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(stonePos));

		// Second player plans bricks on both cells: chestPos is skipped (block entity), stonePos is replaced with bricks
		final BridgeBuildJob secondBuild = new BridgeBuildJob(
				world, second, "minecraft:overworld|3|4",
				List.of(
						new BridgeStampPlan.Placement(chestPos.getX(), chestPos.getY(), chestPos.getZ(), 0, 0),
						new BridgeStampPlan.Placement(stonePos.getX(), stonePos.getY(), stonePos.getZ(), 0, 0)
				),
				List.of(BridgeStateCodec.encode(Blocks.BRICKS.getDefaultState())),
				Map.of(), entries -> { });
		assertTrue(BridgeSessions.start(second, secondBuild), "second build starts and finishes");
		assertEquals(Blocks.CHEST.getDefaultState(), world.getBlockState(chestPos), "second build skipped the chest");
		assertEquals(Blocks.BRICKS.getDefaultState(), world.getBlockState(stonePos), "second build placed bricks on stonePos");

		// First player undoes: chestPos must still be undone (back to air), while stonePos stays bricks
		assertTrue(BridgeSessions.undo(world, first), "first player still has undo for the block the second build skipped");
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(chestPos), "skipped block is restored by first player's undo");
		assertEquals(Blocks.BRICKS.getDefaultState(), world.getBlockState(stonePos), "replaced block stays with second player's bridge");
	}

	private static FakeWorld fakeWorld() {
		final FakeWorld world = make(FakeWorld.class);
		world.blocks = new HashMap<>();
		final MinecraftDedicatedServer server = make(MinecraftDedicatedServer.class);
		set(MinecraftServer.class, server, "playerManager", make(SilentPlayerManager.class));
		set(World.class, world, "registryKey", World.OVERWORLD);
		set(ServerWorld.class, world, "server", server);
		return world;
	}

	private static final class FakeWorld extends ServerWorld {

		Map<BlockPos, BlockState> blocks;

		private FakeWorld() {
			super(null, null, null, null, null, null, null, false, 0, null, false, null);
		}

		@Override
		public BlockState getBlockState(BlockPos pos) {
			return blocks.getOrDefault(pos.toImmutable(), Blocks.AIR.getDefaultState());
		}

		@Override
		public boolean setBlockState(BlockPos pos, BlockState state) {
			blocks.put(pos.toImmutable(), state);
			return true;
		}
	}

	private static final class SilentPlayerManager extends DedicatedPlayerManager {

		private SilentPlayerManager() {
			super(null, null, null);
		}

		@Override
		public ServerPlayerEntity getPlayer(UUID uuid) {
			return null;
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
