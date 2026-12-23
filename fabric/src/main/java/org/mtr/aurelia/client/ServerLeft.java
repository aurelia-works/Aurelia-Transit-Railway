package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Forgets what a server sent, on the client thread. When the connection is lost, Fabric fires DISCONNECT on the network
 * thread, while the tick and the renderer go through the same maps. A task handed to the client is no way out: the game
 * throws its waiting tasks away as it closes the world, so the next tick asks for itself.
 */
public final class ServerLeft {

	private static final List<Runnable> HANDLERS = new ArrayList<>();
	private static volatile boolean left;

	static {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			left = true;
			if (client.isOnThread()) {
				run();
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(client -> run());
	}

	private ServerLeft() {
	}

	/** Called while the game starts. */
	public static void register(Runnable forget) {
		HANDLERS.add(forget);
	}

	private static void run() {
		if (left) {
			left = false;
			HANDLERS.forEach(Runnable::run);
		}
	}
}
