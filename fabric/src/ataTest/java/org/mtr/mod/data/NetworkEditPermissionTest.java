package org.mtr.mod.data;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.route.RouteControl;
import org.mtr.mod.FakePlayers;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * v1.2.0 took changes to routes and depots from any survival player, with or without a dashboard. The server must apply the rule
 * the screens show: creative, an operator, or carrying a dashboard. The world-wide switch is a server setting: creative or an operator.
 */
class NetworkEditPermissionTest {

	private static Item dashboard;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		final Identifier id = new Identifier("mtr", "dashboard");
		dashboard = Registries.ITEM.containsId(id) ? Registries.ITEM.get(id) : Registry.register(Registries.ITEM, id, new Item(new Item.Settings()));
	}

	private static final RouteControl CONTROL = new RouteControl(List.of(), Map.of(), true);

	@Test
	void routesAndDepotsNeedADashboard() throws Exception {
		assertEquals("route no, depot option no, depot schedule no", edits(GameMode.SURVIVAL, false, false), "a survival player without a dashboard");
		assertEquals("route yes, depot option yes, depot schedule yes", edits(GameMode.SURVIVAL, false, true), "a survival player with a dashboard");
		assertEquals("route yes, depot option yes, depot schedule yes", edits(GameMode.SURVIVAL, true, false), "an operator in survival");
		assertEquals("route yes, depot option yes, depot schedule yes", edits(GameMode.CREATIVE, false, false), "a creative player");
		assertEquals("route no, depot option no, depot schedule no", edits(GameMode.ADVENTURE, false, true), "adventure mode never could");
		assertEquals("route no, depot option no, depot schedule no", edits(GameMode.SPECTATOR, true, true), "spectators never could");
	}

	@Test
	void theWorldWideSwitchNeedsCreativeOrAnOperator() throws Exception {
		assertEquals("no", master(GameMode.SURVIVAL, false, false));
		assertEquals("no", master(GameMode.SURVIVAL, false, true));
		assertEquals("yes", master(GameMode.SURVIVAL, true, false));
		assertEquals("yes", master(GameMode.CREATIVE, false, false));
		assertEquals("yes", master(GameMode.SPECTATOR, true, false), "an operator in any mode, as for the panel's other server settings");
		assertEquals("no", master(GameMode.ADVENTURE, false, true));
	}

	private static String edits(GameMode gameMode, boolean operator, boolean carriesDashboard) throws Exception {
		return "route " + taken(RouteControlSync.class, "set", gameMode, operator, carriesDashboard, 1L, CONTROL)
				+ ", depot option " + taken(DepotOptionsSync.class, "set", gameMode, operator, carriesDashboard, 1L, 0, true)
				+ ", depot schedule " + taken(DepotSchedulesSync.class, "act", gameMode, operator, carriesDashboard, 1L, 0);
	}

	private static String master(GameMode gameMode, boolean operator, boolean carriesDashboard) throws Exception {
		return taken(RouteControlSync.class, "setMaster", gameMode, operator, carriesDashboard, false);
	}

	/** Whether the handler went on to the world's saved data for this player. */
	private static String taken(Class<?> sync, String name, GameMode gameMode, boolean operator, boolean carriesDashboard, Object... arguments) throws Exception {
		final FakePlayers.Server server = FakePlayers.server();
		final ServerPlayerEntity player = FakePlayers.player(server, gameMode, operator);
		if (carriesDashboard) {
			player.getInventory().setStack(20, new ItemStack(dashboard));
		}
		final Object[] all = new Object[arguments.length + 2];
		all[0] = server;
		all[1] = player;
		System.arraycopy(arguments, 0, all, 2, arguments.length);
		for (final Method method : sync.getDeclaredMethods()) {
			if (method.getName().equals(name) && method.getParameterCount() == all.length
					&& method.getParameterTypes()[0] == MinecraftServer.class && method.getParameterTypes()[1] == ServerPlayerEntity.class) {
				method.setAccessible(true);
				try {
					method.invoke(null, all);
					return "no";
				} catch (InvocationTargetException e) {
					if (e.getCause() instanceof FakePlayers.ReachedTheWorld) {
						return "yes";
					}
					throw e;
				}
			}
		}
		throw new AssertionError("no " + name + " in " + sync);
	}
}
