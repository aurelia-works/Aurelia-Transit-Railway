package org.mtr.aurelia.sim;

import org.mtr.mapping.holder.MinecraftClient;

/**
 * Tracks whether the single-player client is currently paused or was paused recently.
 * Referenced only when {@code EnvType.CLIENT} so dedicated servers never load {@link MinecraftClient}.
 */
public final class ClientPauseState {

	private static volatile long lastPausedMillis;

	private ClientPauseState() {
	}

	public static boolean isPaused() {
		final MinecraftClient client = MinecraftClient.getInstance();
		return client != null && client.isPaused();
	}

	public static void onClientTick(long nowMillis) {
		if (isPaused()) {
			lastPausedMillis = nowMillis;
		}
	}

	public static void markPaused(long nowMillis) {
		lastPausedMillis = nowMillis;
	}

	public static long lastPausedMillis() {
		return lastPausedMillis;
	}
}
