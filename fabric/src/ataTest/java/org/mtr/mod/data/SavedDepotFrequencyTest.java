package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.Depot;
import org.mtr.core.data.TransportMode;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A world saved by v1.2.0 or MTR can hold a depot frequency that makes the bundled engine's departure loop run until the server is out
 * of memory, as soon as the world loads. Such a world must open. Needs the mixins, so it runs inside Fabric Loader.
 */
class SavedDepotFrequencyTest {

	private static final String[] DIMENSIONS = {"minecraft/overworld"};

	@Test
	void aWorldWithBrokenDepotFrequenciesOpens(@TempDir Path folder) {
		final Simulator before = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		final Depot saved = new Depot(TransportMode.TRAIN, before);
		saved.setName("Depot");
		final JsonObject json = Utilities.getJsonObjectFromData(saved);
		final JsonArray frequencies = new JsonArray();
		for (final long frequency : new long[]{20, -1, 99_999_999_999L}) {
			frequencies.add(frequency);
		}
		json.add("frequencies", frequencies);
		final Depot broken = new Depot(new JsonReader(json), before);
		// Checked before anything works out departures: without the cap this fails here instead of filling the memory
		assertEquals("20 0 240 0", broken.getFrequency(0) + " " + broken.getFrequency(1) + " " + broken.getFrequency(2) + " " + broken.getFrequency(3));
		before.depots.add(broken);
		before.stop();

		final Simulator after = new Simulator(DIMENSIONS[0], DIMENSIONS, folder, false);
		after.setGameTime(0, 1_200_000, true);
		assertEquals(1, after.depots.size());
		final Depot loaded = after.depots.iterator().next();
		assertEquals("Depot 20 0 240", loaded.getName() + " " + loaded.getFrequency(0) + " " + loaded.getFrequency(1) + " " + loaded.getFrequency(2));
	}
}
