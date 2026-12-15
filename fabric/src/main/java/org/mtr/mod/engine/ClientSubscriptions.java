package org.mtr.mod.engine;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTask;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.packet.PacketRidePose;

import java.util.UUID;

/** Retire the old simulator's view of a client as soon as it leaves. Also retire its transient ride, never simulation saves. */
public final class ClientSubscriptions {

	private static final String FORGET_CLIENT = "atr:forget_client";

	private ClientSubscriptions() {
	}

	public static void registerServer() {
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> retire(player, origin, true));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			final var origin = oldPlayer.getServerWorld();
			retire(oldPlayer, origin, origin != newPlayer.getServerWorld());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			// A new connection starts dismounted and without its predecessor's client view.
			final var player = handler.getPlayer();
			Init.resetRidingEntityOnJoin(new org.mtr.mapping.holder.ServerPlayerEntity(player));
			PacketRidePose.resetOnJoin(player.getUuid());
			queueRetirement(player.getServerWorld(), player.getUuid(), true, true);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			// Fabric can deliver this on the connection's Netty loop. Run after requests accepted
			// by MTR in Minecraft's server queue, not before them in Core's queue. Unlike
			// execute/submit, send also enqueues if a listener is already on the server thread.
			server.send(new ServerTask(server.getTicks(), () -> {
				final var player = handler.getPlayer();
				final var origin = player.getServerWorld();
				final var current = server.getPlayerManager().getPlayer(player.getUuid());
				// A late close may observe its UUID already rejoined. Retire only
				// state owned by that native actor; do not delete the newer world visit.
				Init.retireRidingEntityOnDisconnect(new org.mtr.mapping.holder.ServerPlayerEntity(player), current == null || current == player);
				PacketRidePose.retire(player);
				if (current == null || current == player || current.getServerWorld() != origin) {
					queueRetirement(origin, player.getUuid(), true, true);
				}
			}));
		});
	}

	/** Packet dispatch runs here, not on Netty. A detached connection can still have a queued task. */
	public static boolean isCurrent(MinecraftServer server, ServerPlayerEntity player) {
		return server.getPlayerManager().getPlayer(player.getUuid()) == player;
	}

	private static void retire(ServerPlayerEntity player, ServerWorld origin, boolean dropView) {
		Init.retireRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(player));
		PacketRidePose.retire(player);
		queueRetirement(origin, player.getUuid(), dropView, true);
	}

	/** Presence recovery may retire the view, but is not an authoritative player lifecycle event. */
	public static void forget(ServerWorld origin, UUID uuid) {
		queueRetirement(origin, uuid, true, false);
	}

	/** Only call on the Minecraft server thread, which also queues client data requests. */
	private static void queueRetirement(ServerWorld origin, UUID uuid, boolean dropView, boolean dropRide) {
		final var simulators = MtrSimulators.get();
		if (simulators == null) {
			return;
		}
		final String dimension = Init.getWorldId(new World(origin));
		for (final var simulator : simulators) {
			if (simulator.dimension.equals(dimension)) {
				enqueueRetirement(simulator, uuid, dropView, dropRide);
				return;
			}
		}
	}

	static void enqueueForget(Simulator simulator, UUID uuid) {
		enqueueRetirement(simulator, uuid, true, false);
	}

	static void enqueueRetirement(Simulator simulator, UUID uuid, boolean dropView, boolean dropRide) {
		// queuedRuns drains before GET_DATA, so Simulator.run/PlayerPresentResponse.verify could
		// remove a client only for its last origin request to immediately recreate it. Core's C2S
		// query queue acknowledges even a no-result operation on the simulator thread. This private
		// marker stays behind old requests and ahead of requests from a subsequent visit.
		simulator.sendMessageC2S(new QueueObject(FORGET_CLIENT, EmptyRequest.INSTANCE,
				response -> {
					if (dropView) {
						simulator.clients.removeIf(client -> client.uuid.equals(uuid));
					}
					if (dropRide) {
						simulator.stopRiding(uuid);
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
