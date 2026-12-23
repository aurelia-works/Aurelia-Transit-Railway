package org.mtr.mod;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;

import java.util.function.BiConsumer;

/**
 * The player disconnect event fires on the connection's network thread, while the server thread goes through the same maps
 * every tick. A class of its own, because a lambda added to {@link Init} would renumber the ones add-ons hook.
 */
final class ServerThread {

	private ServerThread() {
	}

	/** The same handler, run on the server thread. */
	static BiConsumer<MinecraftServer, ServerPlayerEntity> run(BiConsumer<MinecraftServer, ServerPlayerEntity> handler) {
		return (minecraftServer, serverPlayerEntity) -> minecraftServer.data.execute(() -> handler.accept(minecraftServer, serverPlayerEntity));
	}
}
