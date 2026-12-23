package org.mtr.mod.packet;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Depot;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mod.client.MinecraftClientData;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A depot frequency below 0 or above 14,400,000 makes the bundled engine's departure loop run until the server is out of memory,
 * and it is saved. No screen sends one, but a modified client can: what reaches the engine must be in range.
 */
class DepotFrequencyPacketTest {

	@Test
	void frequenciesThatWouldFreezeTheServerAreBroughtIntoRange() {
		assertEquals("[4,0,240,240,0]", sentToTheEngine(4, -1, 99_999_999_999L, 14_400_001, Long.MIN_VALUE));
	}

	@Test
	void frequenciesFromTheDepotScreensAreUnchanged() {
		assertEquals("[0,1,10,20,240]", sentToTheEngine(0, 1, 10, 20, 240));
	}

	private static String sentToTheEngine(long... frequencies) {
		final Depot depot = new Depot(TransportMode.TRAIN, new MinecraftClientData());
		depot.setName("Depot");
		final JsonObject sent = Utilities.getJsonObjectFromData(new UpdateDataRequest(new MinecraftClientData()).addDepot(depot));
		final JsonArray array = new JsonArray();
		for (final long frequency : frequencies) {
			array.add(frequency);
		}
		sent.getAsJsonArray("depots").get(0).getAsJsonObject().add("frequencies", array);

		final SerializedDataBase request = new PacketUpdateData(new UpdateDataRequest(new MinecraftClientData())).getDataInstance(new JsonReader(sent));
		final JsonObject received = Utilities.getJsonObjectFromData(request).getAsJsonArray("depots").get(0).getAsJsonObject();
		assertEquals("Depot", received.get("name").getAsString());
		assertEquals(depot.getHexId(), new Depot(new JsonReader(received), new MinecraftClientData()).getHexId(), "still the same depot");
		return received.getAsJsonArray("frequencies").toString();
	}
}
