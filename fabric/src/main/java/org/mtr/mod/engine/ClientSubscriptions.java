package org.mtr.mod.engine;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.mtr.aurelia.ride.SeatClaims;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;
import org.mtr.mod.Init;
import org.mtr.mod.packet.PacketRidePose;

import java.util.UUID;

/**
 * When a player leaves, respawns or changes dimension, ends what the server still holds for them: their ride and data
 * subscription in the simulator of the world they were in (MTR keeps both until something else happens to replace them),
 * their seat, and the sitting pose other players were told. Nothing here is saved data.
 */
public final class ClientSubscriptions {

	private ClientSubscriptions() {
	}

	public static void registerServer() {
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
			Init.retireRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(player));
			retire(player, origin, true);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			Init.retireRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(newPlayer));
			// In the same world the client keeps its trains, so the subscription stays
			retire(newPlayer, oldPlayer.getServerWorld(), oldPlayer.getServerWorld() != newPlayer.getServerWorld());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> retire(handler.getPlayer(), handler.getPlayer().getServerWorld(), true));
		// Fires on the connection's network thread. execute() queues behind the requests that connection already sent
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> disconnected(server, handler.getPlayer())));
	}

	private static void disconnected(MinecraftServer server, ServerPlayerEntity player) {
		final ServerPlayerEntity current = server.getPlayerManager().getPlayer(player.getUuid());
		// A close that arrives after the same player is back must not end the new visit; joining already cleared the old one
		if (current == null || current == player) {
			retire(player, player.getServerWorld(), true);
		}
	}

	private static void retire(ServerPlayerEntity player, ServerWorld origin, boolean dropView) {
		final UUID uuid = player.getUuid();
		SeatClaims.SERVER.release(uuid);
		final PacketRidePose standing = new PacketRidePose(uuid, false);
		for (final ServerPlayerEntity other : origin.getServer().getPlayerManager().getPlayerList()) {
			if (!other.getUuid().equals(uuid)) {
				Init.REGISTRY.sendPacketToClient(new org.mtr.mapping.holder.ServerPlayerEntity(other), standing);
			}
		}

		final var simulators = MtrSimulators.get();
		if (simulators != null) {
			final String dimension = Init.getWorldId(new org.mtr.mapping.holder.World(origin));
			for (final Simulator simulator : simulators) {
				if (simulator.dimension.equals(dimension)) {
					enqueueRetirement(simulator, uuid, dropView);
				}
			}
		}
	}

	/**
	 * Goes through the same queue as client requests, so that one sent before the player left cannot bring the ride or the
	 * subscription back afterwards, and one sent on their return is kept. {@link Simulator#run} would run too early.
	 */
	static void enqueueRetirement(Simulator simulator, UUID uuid, boolean dropView) {
		simulator.sendMessageC2S(new QueueObject("atr:forget_client", EmptyRequest.INSTANCE, response -> {
			simulator.stopRiding(uuid);
			if (dropView) {
				simulator.clients.removeIf(client -> client.uuid.equals(uuid));
			}
		}, SerializedDataBase.class));
	}

	private enum EmptyRequest implements SerializedDataBase {
		INSTANCE;

		@Override
		public void updateData(ReaderBase readerBase) {
		}

		@Override
		public void serializeData(WriterBase writerBase) {
		}
	}
}
