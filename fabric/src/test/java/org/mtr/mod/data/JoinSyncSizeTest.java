package org.mtr.mod.data;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.route.RouteControl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.2.0: every player who joins is sent all route control and all depot options in one packet each, and both are saved.
 * About 33 edits made the first larger than Minecraft lets a packet be, so nobody could join that world again.
 */
class JoinSyncSizeTest {

	/** About as many waypoints as fit in one packet from a client. */
	private static RouteControl largestEdit() {
		final List<RouteControl.Waypoint> waypoints = new ArrayList<>();
		for (int i = 0; i < 1200; i++) {
			waypoints.add(new RouteControl.Waypoint(i, 64, i, 1));
		}
		return new RouteControl(waypoints, Map.of(), false);
	}

	private static void assertPlayersCanJoin(Consumer<PacketByteBuf> sync) {
		final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
		sync.accept(buf);
		assertDoesNotThrow(() -> new CustomPayloadS2CPacket(new Identifier("mtr", "test"), buf), () -> "the join sync is " + buf.readableBytes() + " bytes");
	}

	@Test
	void routeControlEditsNeverOutgrowTheJoinPacket() {
		final RouteControlOptions options = new RouteControlOptions();
		final RouteControl edit = largestEdit();
		for (int routeId = 1; routeId <= 60; routeId++) {
			options.set(routeId, edit);
		}
		assertPlayersCanJoin(options::write);
		assertTrue(options.all().size() >= 25, "a large network still fits");
		assertFalse(options.set(1000, edit), "there is no room for another");
		assertTrue(options.set(1, RouteControl.EMPTY), "clearing makes room again");
		assertTrue(options.set(1000, edit));
	}

	@Test
	void aWorldSavedWithTooMuchRouteControlCanBeJoinedAndKeepsItsData() {
		final RouteControlOptions one = new RouteControlOptions();
		one.set(1, largestEdit());
		final NbtCompound entry = one.toNbt(new NbtCompound()).getList("routes", NbtElement.COMPOUND_TYPE).getCompound(0);
		final NbtList routes = new NbtList();
		for (int routeId = 1; routeId <= 60; routeId++) {
			final NbtCompound copy = entry.copy();
			copy.putLong("route", routeId);
			routes.add(copy);
		}
		final NbtCompound saved = new NbtCompound();
		saved.put("routes", routes);

		final RouteControlOptions loaded = RouteControlOptions.fromNbt(saved);
		assertPlayersCanJoin(loaded::write);
		final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
		loaded.write(buf);
		assertTrue(RouteControlOptions.read(buf).controls().size() >= 25, "what fits is still sent");
		assertEquals(0, buf.readableBytes(), "the count matches what was written");
		assertEquals(60, loaded.toNbt(new NbtCompound()).getList("routes", NbtElement.COMPOUND_TYPE).size(), "the saved data is left alone");
		assertTrue(loaded.set(1, RouteControl.EMPTY), "an oversized world can be tidied up");
	}

	@Test
	void depotOptionsNeverOutgrowTheJoinPacket() {
		final DepotOptions options = new DepotOptions();
		for (int depotId = 1; depotId <= 120_000; depotId++) {
			options.set(depotId, DepotOptions.Option.ALL_DOORS, true);
		}
		assertPlayersCanJoin(options::write);
		assertTrue(options.all().size() >= 50_000, "a large network still fits");
		assertTrue(options.set(1, DepotOptions.Option.ALL_DOORS, false), "an existing depot can still be changed");
	}
}
