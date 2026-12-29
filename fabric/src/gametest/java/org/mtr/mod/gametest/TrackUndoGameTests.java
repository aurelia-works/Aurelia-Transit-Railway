package org.mtr.mod.gametest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.track.RailJson;
import org.mtr.aurelia.track.ServerRails;
import org.mtr.aurelia.track.TrackRotatorItem;
import org.mtr.aurelia.track.TrackUndo;
import org.mtr.core.data.Data;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;
import org.mtr.mod.packet.PacketUpdateData;

/** Ctrl+Z with the track rotator, with a second player and against MTR's real core. */
public final class TrackUndoGameTests implements FabricGameTest {

	/** Long enough for the core to answer and take a change; the core runs on its own thread. */
	private static final int SETTLE_TICKS = 40;

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = SETTLE_TICKS * 8)
	public void undoLeavesAnotherPlayersTurnAlone(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos node = placeNode(context, 1);
		final ServerPlayerEntity first = context.createMockCreativeServerPlayerInWorld();
		final ServerPlayerEntity second = context.createMockCreativeServerPlayerInWorld();
		final BlockState untouched = world.getBlockState(node);
		final BlockState[] theirs = new BlockState[2];
		context.runAtTick(SETTLE_TICKS, () -> TrackRotatorItem.turn(world, first, node, true));
		context.runAtTick(SETTLE_TICKS * 2, () -> {
			theirs[1] = world.getBlockState(node);
			check(theirs[1] != untouched, "the first player's turn did nothing");
			TrackRotatorItem.turn(world, second, node, true);
		});
		context.runAtTick(SETTLE_TICKS * 3, () -> {
			theirs[0] = world.getBlockState(node);
			check(theirs[0] != theirs[1], "the second player's turn did nothing");
			TrackUndo.undo(first);
		});
		context.runAtTick(SETTLE_TICKS * 4, () -> {
			final BlockState now = world.getBlockState(node);
			remove(world, first, second);
			check(now == theirs[0], "the first player's undo overwrote the second player's turn: " + now);
			context.complete();
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = SETTLE_TICKS * 8)
	public void yourOwnTurnsUndoNewestFirst(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos node1 = placeNode(context, 1);
		final BlockPos node2 = placeNode(context, 7);
		final Position position1 = new Position(node1.getX(), node1.getY(), node1.getZ());
		final Position position2 = new Position(node2.getX(), node2.getY(), node2.getZ());
		PacketUpdateData.sendDirectlyToServerRail(new org.mtr.mapping.holder.ServerWorld(world), Rail.newRail(position1, Angle.S, position2, Angle.N, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN));
		final Simulator simulator = RailNodeGameTests.simulator(world);
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		final BlockState[] nodes = {world.getBlockState(node1), world.getBlockState(node2)};
		final String[] rails = new String[2];
		context.runAtTick(SETTLE_TICKS, () -> {
			rails[0] = rail(simulator, position1, position2);
			TrackRotatorItem.turn(world, player, node1, true);
		});
		context.runAtTick(SETTLE_TICKS * 2, () -> {
			rails[1] = rail(simulator, position1, position2);
			TrackRotatorItem.turn(world, player, node2, true);
		});
		context.runAtTick(SETTLE_TICKS * 3, () -> {
			check(!same(rail(simulator, position1, position2), rails[1]), "the second turn never reached the rail");
			TrackUndo.undo(player);
		});
		context.runAtTick(SETTLE_TICKS * 4, () -> {
			check(world.getBlockState(node2) == nodes[1], "the second node was not turned back");
			check(same(rail(simulator, position1, position2), rails[1]), "the rail was not put back after the second turn");
			TrackUndo.undo(player);
		});
		context.runAtTick(SETTLE_TICKS * 5, () -> {
			check(world.getBlockState(node1) == nodes[0], "the first node was not turned back");
			check(same(rail(simulator, position1, position2), rails[0]), "the rail was not put back after the first turn");
			remove(world, player);
			context.complete();
		});
	}

	/** An edit sent while the undo is reading the rails was not in what it read, and was overwritten. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = SETTLE_TICKS * 8)
	public void undoLeavesAnEditSentMeanwhileAlone(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos node1 = placeNode(context, 1);
		final BlockPos node2 = placeNode(context, 7);
		final Position position1 = new Position(node1.getX(), node1.getY(), node1.getZ());
		final Position position2 = new Position(node2.getX(), node2.getY(), node2.getZ());
		final Simulator simulator = RailNodeGameTests.simulator(world);
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		sendRail(world, position1, position2, 60);
		context.runAtTick(SETTLE_TICKS, () -> {
			TrackUndo.push(player, new TrackUndo.Step(world.getRegistryKey()).rail(rail(position1, position2, 40), rail(position1, position2, 60)));
			TrackUndo.undo(player);
			// answered right after the undo's own first question, so this edit is sent while its second one is on the way
			ServerRails.withSimulator(world.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(world)), asked -> true, ready -> sendRail(world, position1, position2, 80));
		});
		context.runAtTick(SETTLE_TICKS * 3, () -> {
			final Rail now = Data.tryGet(simulator.positionsToRail, position1, position2);
			remove(world, player);
			check(now != null && now.getSpeedLimitKilometersPerHour(false) == 80, "the undo overwrote an edit made meanwhile: " + (now == null ? "no rail" : now.getSpeedLimitKilometersPerHour(false)));
			context.complete();
		});
	}

	private static Rail rail(Position position1, Position position2, int speed) {
		return Rail.newRail(position1, Angle.S, position2, Angle.N, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), speed, speed, false, false, true, false, false, TransportMode.TRAIN);
	}

	private static void sendRail(ServerWorld world, Position position1, Position position2, int speed) {
		PacketUpdateData.sendDirectlyToServerRail(new org.mtr.mapping.holder.ServerWorld(world), rail(position1, position2, speed));
	}

	private static BlockPos placeNode(TestContext context, int z) {
		context.setBlockState(1, 2, z, TrackRotatorItem.withStep(org.mtr.mod.Blocks.RAIL_NODE.get().data.getDefaultState(), 8));
		return context.getAbsolutePos(new BlockPos(1, 2, z));
	}

	private static String rail(Simulator simulator, Position position1, Position position2) {
		final Rail rail = Data.tryGet(simulator.positionsToRail, position1, position2);
		check(rail != null, "the rail is not in MTR");
		return RailJson.toText(rail);
	}

	private static boolean same(String a, String b) {
		return JsonParser.parseString(a).equals(JsonParser.parseString(b));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}

	private static void remove(ServerWorld world, ServerPlayerEntity... players) {
		for (final ServerPlayerEntity player : players) {
			world.getServer().getPlayerManager().remove(player);
		}
	}
}
