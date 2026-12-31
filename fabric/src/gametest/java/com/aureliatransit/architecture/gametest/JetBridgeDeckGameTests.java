package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.registry.AirportBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.HashSet;
import java.util.Set;

/** Every client reports how far a jet bridge's cab is docked; the server's deck must not follow them all. */
public class JetBridgeDeckGameTests implements FabricGameTest {

	private static final BlockPos BRIDGE = new BlockPos(3, 4, 6);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void twoPlayersWhoDisagreeDoNotRebuildTheDeck(TestContext context) {
		final BlockPos bridge = bridge(context);
		final ServerPlayerEntity first = GameTestPlayers.join(context, GameMode.CREATIVE, bridge.add(2, 0, 0));
		final ServerPlayerEntity second = GameTestPlayers.join(context, GameMode.ADVENTURE, bridge.add(-2, 0, 0));
		final Set<BlockPos> laid = new HashSet<>();
		context.runAtTick(1, () -> report(first, bridge, 1));
		context.runAtTick(3, () -> {
			laid.addAll(deck(context, bridge));
			require(!laid.isEmpty(), "the first report laid no deck");
			report(second, bridge, 4);
		});
		context.runAtTick(5, () -> {
			require(deck(context, bridge).equals(laid), "a second player's different reach rebuilt the deck");
			report(first, bridge, 4);
		});
		context.runAtTick(7, () -> {
			require(!deck(context, bridge).equals(laid), "the player who laid the deck could not move it");
			GameTestPlayers.leave(first, second);
			context.complete();
		});
	}

	/** The player who laid the deck went away; those still aboard must not be left with a deck that no longer fits. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void whoeverIsStillThereTakesTheDeckOver(TestContext context) {
		final BlockPos bridge = bridge(context);
		final ServerPlayerEntity first = GameTestPlayers.join(context, GameMode.CREATIVE, bridge.add(2, 0, 0));
		final ServerPlayerEntity second = GameTestPlayers.join(context, GameMode.ADVENTURE, bridge.add(-2, 0, 0));
		final Set<BlockPos> laid = new HashSet<>();
		context.runAtTick(1, () -> report(first, bridge, 1));
		context.runAtTick(3, () -> {
			laid.addAll(deck(context, bridge));
			require(!laid.isEmpty(), "the first report laid no deck");
		});
		for (int tick = 5; tick <= 150; tick += 5) {
			context.runAtTick(tick, () -> report(second, bridge, 4));
		}
		context.runAtTick(153, () -> {
			require(!deck(context, bridge).isEmpty(), "the deck went while a player was still reporting it");
			require(!deck(context, bridge).equals(laid), "the deck still follows the player who left");
			GameTestPlayers.leave(first, second);
			context.complete();
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void aSpectatorCannotLayADeck(TestContext context) {
		refusedThenAccepted(context, GameMode.SPECTATOR, 2);
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void aDistantPlayerCannotLayADeck(TestContext context) {
		refusedThenAccepted(context, GameMode.CREATIVE, 80);
	}

	/** A report from {@code refused} lays nothing; an adventure mode passenger's beside the bridge does. */
	private static void refusedThenAccepted(TestContext context, GameMode refusedMode, int distance) {
		final BlockPos bridge = bridge(context);
		final ServerPlayerEntity refused = GameTestPlayers.join(context, refusedMode, bridge.add(distance, 0, 0));
		final ServerPlayerEntity passenger = GameTestPlayers.join(context, GameMode.ADVENTURE, bridge.add(2, 0, 0));
		context.runAtTick(1, () -> report(refused, bridge, 2));
		context.runAtTick(3, () -> {
			require(deck(context, bridge).isEmpty(), "a " + refusedMode.getName() + " player " + distance + " blocks away laid a deck");
			report(passenger, bridge, 2);
		});
		context.runAtTick(5, () -> {
			require(!deck(context, bridge).isEmpty(), "a passenger beside the bridge laid no deck");
			GameTestPlayers.leave(refused, passenger);
			context.complete();
		});
	}

	private static BlockPos bridge(TestContext context) {
		context.setBlockState(BRIDGE, AirportBlocks.JET_BRIDGE);
		return context.getAbsolutePos(BRIDGE);
	}

	private static void report(ServerPlayerEntity player, BlockPos bridge, float reach) {
		GameTestPlayers.send(player, ModPackets.JET_BRIDGE_DOCK, ModPackets.writeJetBridgeDock(bridge, reach));
	}

	private static Set<BlockPos> deck(TestContext context, BlockPos bridge) {
		final Set<BlockPos> found = new HashSet<>();
		for (final BlockPos pos : BlockPos.iterate(bridge.add(-6, -3, -12), bridge.add(6, 1, 1))) {
			if (context.getWorld().getBlockState(pos).isOf(AirportBlocks.JET_BRIDGE_DECK)) {
				found.add(pos.toImmutable());
			}
		}
		return found;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
