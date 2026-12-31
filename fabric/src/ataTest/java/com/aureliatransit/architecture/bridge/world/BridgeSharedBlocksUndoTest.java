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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Undoing one of two finished bridges that share identical blocks must leave the shared blocks in place while the other
 * bridge still needs them, and restore them once the other bridge is gone.
 */
public class BridgeSharedBlocksUndoTest {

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
	void undoingFirstBridgeKeepsSharedBlocksNeededBySecondFinishedBridge() {
		final FakeWorld world = fakeWorld();
		final BlockPos onlyFirst = new BlockPos(1, 64, 1);
		final BlockPos shared = new BlockPos(2, 64, 1);
		final BlockPos onlySecond = new BlockPos(3, 64, 1);

		final UUID first = UUID.randomUUID();
		final UUID second = UUID.randomUUID();

		assertTrue(BridgeSessions.start(first, build(world, first, "minecraft:overworld|1|2", Blocks.STONE, List.of(onlyFirst, shared), entries -> { })));
		assertTrue(BridgeSessions.start(second, build(world, second, "minecraft:overworld|3|4", Blocks.STONE, List.of(shared, onlySecond), entries -> { })));

		assertTrue(BridgeSessions.undo(world, first), "first player undoes their bridge");
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(onlyFirst), "exclusive block of first bridge is restored");
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(shared), "shared block stays because second bridge still needs it");
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(onlySecond), "second bridge stays intact");
	}

	@Test
	void restylingFirstBridgeKeepsSharedBlocksNeededBySecondFinishedBridge() {
		final FakeWorld world = fakeWorld();
		final BlockPos onlyFirst = new BlockPos(1, 64, 1);
		final BlockPos shared = new BlockPos(2, 64, 1);
		final BlockPos onlySecond = new BlockPos(3, 64, 1);

		final UUID first = UUID.randomUUID();
		final UUID second = UUID.randomUUID();
		final List<BridgeBuildJob.Entry> firstEntries = new ArrayList<>();

		assertTrue(BridgeSessions.start(first, build(world, first, "minecraft:overworld|1|2", Blocks.STONE, List.of(onlyFirst, shared), firstEntries::addAll)));
		assertTrue(BridgeSessions.start(second, build(world, second, "minecraft:overworld|3|4", Blocks.STONE, List.of(shared, onlySecond), entries -> { })));

		// Restyling rail 1 runs a BridgeUndoJob over rail 1's stored entries
		assertTrue(BridgeSessions.start(first, new BridgeUndoJob(world, first, "minecraft:overworld|1|2", firstEntries)));
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(onlyFirst), "exclusive block of rail 1 is removed");
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(shared), "shared block stays because rail 2 still needs it");
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(onlySecond), "rail 2 stays intact");
	}

	@Test
	void undoingSecondBridgeFirstFreesSharedBlockForFirstBridgesUndo() {
		final FakeWorld world = fakeWorld();
		final BlockPos onlyFirst = new BlockPos(1, 64, 1);
		final BlockPos shared = new BlockPos(2, 64, 1);
		final BlockPos onlySecond = new BlockPos(3, 64, 1);

		final UUID first = UUID.randomUUID();
		final UUID second = UUID.randomUUID();

		assertTrue(BridgeSessions.start(first, build(world, first, "minecraft:overworld|1|2", Blocks.STONE, List.of(onlyFirst, shared), entries -> { })));
		assertTrue(BridgeSessions.start(second, build(world, second, "minecraft:overworld|3|4", Blocks.STONE, List.of(shared, onlySecond), entries -> { })));

		// Second player undoes first: second bridge is gone, onlySecond returns to air, shared stays stone for first bridge
		assertTrue(BridgeSessions.undo(world, second));
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(onlySecond));
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(shared));

		// Now first player undoes: nobody needs shared anymore, so both onlyFirst and shared return to air
		assertTrue(BridgeSessions.undo(world, first));
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(onlyFirst));
		assertEquals(Blocks.AIR.getDefaultState(), world.getBlockState(shared), "shared block is restored once the second bridge is undone");
	}

	@Test
	void undoingDifferentBlockOverFirstBridgeRestoresFirstBridgesBlock() {
		final FakeWorld world = fakeWorld();
		final BlockPos shared = new BlockPos(2, 64, 1);

		final UUID first = UUID.randomUUID();
		final UUID second = UUID.randomUUID();

		assertTrue(BridgeSessions.start(first, build(world, first, "minecraft:overworld|1|2", Blocks.STONE, List.of(shared), entries -> { })));
		assertTrue(BridgeSessions.start(second, build(world, second, "minecraft:overworld|3|4", Blocks.BRICKS, List.of(shared), entries -> { })));
		assertEquals(Blocks.BRICKS.getDefaultState(), world.getBlockState(shared));

		// Second bridge replaced STONE with BRICKS; undoing second bridge must restore STONE
		assertTrue(BridgeSessions.undo(world, second));
		assertEquals(Blocks.STONE.getDefaultState(), world.getBlockState(shared));
	}

	private static BridgeBuildJob build(ServerWorld world, UUID owner, String rail, net.minecraft.block.Block block, List<BlockPos> positions,
			java.util.function.Consumer<List<BridgeBuildJob.Entry>> done) {
		final List<BridgeStampPlan.Placement> placements = positions.stream()
				.map(pos -> new BridgeStampPlan.Placement(pos.getX(), pos.getY(), pos.getZ(), 0, 0))
				.toList();
		return new BridgeBuildJob(world, owner, rail, placements, List.of(BridgeStateCodec.encode(block.getDefaultState())), Map.of(), done);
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
