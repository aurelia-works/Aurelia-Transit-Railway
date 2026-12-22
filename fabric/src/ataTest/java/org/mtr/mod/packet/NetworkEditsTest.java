package org.mtr.mod.packet;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mtr.core.operation.DepotOperationByIds;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mod.FakePlayers;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** MTR checks who may edit only in its screens, so the server took any edit from any player with a changed client. */
class NetworkEditsTest {

	private static final String[] NETWORK = {"stations", "platforms", "sidings", "routes", "depots"};
	private static final String[] NETWORK_IDS = {"stationIds", "platformIds", "sidingIds", "routeIds", "depotIds"};
	private static Item dashboard;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		final Identifier id = new Identifier("mtr", "dashboard");
		dashboard = Registries.ITEM.containsId(id) ? Registries.ITEM.get(id) : Registry.register(Registries.ITEM, id, new Item(new Item.Settings()));
	}

	@Test
	void stationsRoutesAndDepotsNeedADashboard() {
		for (final String list : NETWORK) {
			assertEquals("no yes yes yes no no", who(OperationProcessor.UPDATE_DATA, "{\"" + list + "\":[{}]}"), list);
			assertEquals("no yes yes yes no no", who(OperationProcessor.UPDATE_DATA, "{\"rails\":[{}],\"" + list + "\":{\"0\":{}}}"), list + " in an odd shape next to a rail");
		}
		for (final String list : NETWORK_IDS) {
			assertEquals("no yes yes yes no no", who(OperationProcessor.DELETE_DATA, "{\"" + list + "\":[1]}"), list);
		}
	}

	@Test
	void depotButtonsNeedADashboard() {
		final DepotOperationByIds depots = new DepotOperationByIds();
		for (final PacketRequestResponseBase packet : new PacketRequestResponseBase[]{new PacketDepotGenerate(depots), new PacketDepotClear(depots), new PacketDepotInstantDeploy(depots)}) {
			assertEquals("no yes yes yes no no", who(packet.getKey(), "{}"), packet.getClass().getSimpleName());
		}
	}

	/** The brush and add-on rail tools work in survival without a dashboard. */
	@Test
	void railsAndLiftsNeedOnlyCreativeOrSurvival() {
		assertEquals("yes yes yes yes no no", who(OperationProcessor.UPDATE_DATA, "{\"stations\":[],\"rails\":[{}]}"));
		assertEquals("yes yes yes yes no no", who(OperationProcessor.UPDATE_DATA, "{\"lifts\":[{}],\"signalModifications\":[{}]}"));
		assertEquals("yes yes yes yes no no", who(OperationProcessor.DELETE_DATA, "{\"railIds\":[\"a\"]}"));
	}

	@Test
	void ridingReadingAndLiftsStayOpenToEveryone() {
		for (final String key : new String[]{OperationProcessor.GET_DATA, OperationProcessor.ARRIVALS, OperationProcessor.UPDATE_RIDING_ENTITIES, OperationProcessor.PRESS_LIFT}) {
			assertEquals("yes yes yes yes yes yes", who(key, "{}"), key);
		}
	}

	/** Survival without and with a dashboard, an operator in survival, creative, adventure with a dashboard, a spectating operator. */
	private static String who(String key, String content) {
		return String.join(" ", sent(key, content, GameMode.SURVIVAL, false, false), sent(key, content, GameMode.SURVIVAL, false, true), sent(key, content, GameMode.SURVIVAL, true, false),
				sent(key, content, GameMode.CREATIVE, false, false), sent(key, content, GameMode.ADVENTURE, false, true), sent(key, content, GameMode.SPECTATOR, true, true));
	}

	private static String sent(String key, String content, GameMode gameMode, boolean operator, boolean carriesDashboard) {
		final FakePlayers.Server server = FakePlayers.server();
		final net.minecraft.server.network.ServerPlayerEntity player = FakePlayers.player(server, gameMode, operator);
		if (carriesDashboard) {
			player.getInventory().setStack(20, new ItemStack(dashboard));
		}
		final Packet packet = new Packet(key, content);
		packet.runServer(new MinecraftServer(server), new ServerPlayerEntity(player));
		return packet.taken ? "yes" : "no";
	}

	/** Any edit packet, stopped where it would go to the engine. */
	private static final class Packet extends PacketRequestResponseBase {

		private final String key;
		private boolean taken;

		private Packet(String key, String content) {
			super(content);
			this.key = key;
		}

		@Override
		protected void runServerOutbound(ServerWorld serverWorld, ServerPlayerEntity serverPlayerEntity) {
			taken = true;
		}

		@Override
		protected PacketRequestResponseBase getInstance(String content) {
			return this;
		}

		@Override
		protected SerializedDataBase getDataInstance(JsonReader jsonReader) {
			throw new AssertionError();
		}

		@Override
		protected String getKey() {
			return key;
		}

		@Override
		protected ResponseType responseType() {
			return ResponseType.NONE;
		}
	}
}
