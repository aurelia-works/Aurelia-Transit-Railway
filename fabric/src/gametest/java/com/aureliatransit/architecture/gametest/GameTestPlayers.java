package com.aureliatransit.architecture.gametest;

import com.mojang.authlib.GameProfile;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.UUID;

/** Joined players without a client, whose packets go through the registered receivers. */
final class GameTestPlayers {

	private GameTestPlayers() {
	}

	/** Unlike {@code createMockCreativeServerPlayerInWorld}, this one is really in the game mode asked for. */
	static ServerPlayerEntity join(TestContext context, GameMode gameMode, BlockPos at) {
		final ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), new GameProfile(UUID.randomUUID(), "atr-test-player"));
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(new ClientConnection(NetworkSide.SERVERBOUND), player);
		player.changeGameMode(gameMode);
		player.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		return player;
	}

	static void send(ServerPlayerEntity player, Identifier channel, PacketByteBuf data) {
		player.networkHandler.onCustomPayload(new CustomPayloadC2SPacket(channel, data));
	}

	static void leave(ServerPlayerEntity... players) {
		for (final ServerPlayerEntity player : players) {
			player.getServer().getPlayerManager().remove(player);
		}
	}
}
