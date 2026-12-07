package org.mtr.aurelia.road.gametest;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.OperatorEntry;
import net.minecraft.server.OperatorList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import org.mtr.aurelia.road.fabric.net.StratosPermissions;
import org.mtr.aurelia.road.proto.EditorServer;
import org.mtr.aurelia.road.road.RoadsModule;

import java.util.List;

/**
 * Who may use Stratos, asked of a real server player (Jah, 2026-12-03): only the singleplayer world's host and operators.
 * A creative player who isn't an operator holds no node; operator level 2 holds the editing nodes, level 4 every node.
 * The host's side of the rule is in {@code WorldTasksTest}: a game test server has no host.
 */
public final class StratosPermissionGameTests implements FabricGameTest {

	/** Every node the server asks for: building, rebuilding and deleting, MTR nodes, undo, world tasks and the limits. */
	private static final List<String> NODES = List.of(EditorServer.NODE_USE, RoadsModule.NODE_APPLY, RoadsModule.NODE_EDIT, RoadsModule.NODE_PREORIENTED,
			EditorServer.NODE_UNDO, EditorServer.NODE_ADMIN, EditorServer.NODE_LIMITS_BYPASS);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void stratosNeedsAnOperatorNotCreative(TestContext context) {
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		final MinecraftServer server = context.getWorld().getServer();
		final GameProfile profile = player.getGameProfile();
		final OperatorList ops = server.getPlayerManager().getOpList();
		try {
			check(player.isCreative(), "the player isn't in creative");
			check(!server.isHost(profile), "a game test server has a host");
			for (final String node : NODES) {
				check(!StratosPermissions.has(player, node), "a creative player who isn't an operator holds " + node);
			}
			ops.add(new OperatorEntry(profile, StratosPermissions.EDIT_LEVEL, false));
			for (final String node : NODES) {
				final boolean admin = node.equals(EditorServer.NODE_ADMIN) || node.equals(EditorServer.NODE_LIMITS_BYPASS);
				check(StratosPermissions.has(player, node) != admin, "a level-2 operator " + (admin ? "holds " : "lacks ") + node);
			}
			ops.add(new OperatorEntry(profile, StratosPermissions.ADMIN_LEVEL, false));
			for (final String node : NODES) {
				check(StratosPermissions.has(player, node), "a level-4 operator lacks " + node);
			}
			ops.remove(profile);
			for (final String node : NODES) {
				check(!StratosPermissions.has(player, node), "a deopped player still holds " + node);
			}
		} finally {
			ops.remove(profile);
			server.getPlayerManager().remove(player);
		}
		context.complete();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
