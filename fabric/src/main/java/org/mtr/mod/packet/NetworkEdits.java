package org.mtr.mod.packet;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameMode;
import org.mtr.aurelia.dashboard.DashboardPackets;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;

/**
 * Who the server lets change the railway. MTR checks this only in its screens, so a changed client could send any edit.
 * <ul>
 * <li>Stations, platforms, sidings, routes and depots, and generating, clearing or deploying a depot:
 * {@link DashboardPackets#mayEdit}, as for ATR's own route and depot options. Every screen that sends these opens from the
 * dashboard.</li>
 * <li>Rails, signals and lifts: creative or survival, the game modes MTR's screens edit in. MTR's brush and add-on tools send
 * these without a dashboard, so the item is not checked.</li>
 * </ul>
 * Reading the data, riding, calling a lift and buying a ticket stay open to everyone.
 */
public final class NetworkEdits {

	private static final String[] NETWORK = {
			"stations", "platforms", "sidings", "routes", "depots",
			"stationIds", "platformIds", "sidingIds", "routeIds", "depotIds"
	};

	private NetworkEdits() {
	}

	static boolean allowed(String key, String content, ServerPlayerEntity player) {
		switch (key) {
			case OperationProcessor.UPDATE_DATA:
			case OperationProcessor.DELETE_DATA:
				return changesNetwork(Utilities.parseJson(content)) ? DashboardPackets.mayEdit(player) : mayBuild(player);
			case OperationProcessor.GENERATE_BY_DEPOT_IDS:
			case OperationProcessor.CLEAR_BY_DEPOT_IDS:
			case OperationProcessor.INSTANT_DEPLOY_BY_DEPOT_IDS:
				return DashboardPackets.mayEdit(player);
			default:
				return true;
		}
	}

	private static boolean changesNetwork(JsonObject content) {
		for (final String name : NETWORK) {
			final JsonElement list = content.get(name);
			// Anything but an empty list counts, so an odd shape cannot slip through as "only rails"
			if (list != null && !(list.isJsonArray() && list.getAsJsonArray().isEmpty())) {
				return true;
			}
		}
		return false;
	}

	/** Survival and creative players; adventure and spectator players change nothing. */
	public static boolean mayBuild(ServerPlayerEntity player) {
		final GameMode gameMode = player.interactionManager.getGameMode();
		return gameMode == GameMode.CREATIVE || gameMode == GameMode.SURVIVAL;
	}
}
