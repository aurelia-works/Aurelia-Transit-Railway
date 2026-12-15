package org.mtr.aurelia.client;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import static org.junit.jupiter.api.Assertions.*;

class DataRequestPacerTest {

	@Test
	void stopsWithoutAnotherChunkLoadReleaseTheExtraRadiusExactlyOnce() {
		final DataRequestPacer requests = new DataRequestPacer(200);
		assertEquals(0, requests.tick(0, position(0), 128, true, 0, 0));
		assertTrue(requests.tick(250, position(21), 128, true, 0, 0) >= 368);
		int corrections = 0;
		for (int time = 300; time <= 5000; time += 50) {
			final long radius = requests.tick(time, position(21), 128, true, 0, 0);
			if (radius != 0) {
				assertEquals(200, radius);
				assertTrue(time <= 1500);
				corrections++;
			}
		}
		assertEquals(1, corrections);
	}

	@Test
	void teleportAndDimensionChangesNeverGetAThirtyTwoChunkSpeedBoost() {
		final DataRequestPacer requests = new DataRequestPacer(200);
		requests.tick(0, position(0), 128, true, 0, 0);
		assertTrue(requests.tick(250, position(21), 128, true, 0, 0) > 200);
		assertEquals(200, requests.tick(550, position(3021), 128, true, 0, 0));
		requests.reset();
		assertEquals(0, requests.tick(600, position(-4000), 128, true, 0, 0));
		assertEquals(200, requests.tick(850, position(-4000), 128, true, 0, 0));
		assertEquals(0, requests.tick(0, position(0), 128, false, 0, 0));
		assertEquals(200, requests.tick(500, position(2), 128, false, 0, 0));
	}

	@Test
	void firstUnriddenCameraCorrectionDoesNotInflateTheSpawnRequest() {
		final DataRequestPacer requests = new DataRequestPacer(200);
		// A single three-block camera correction at spawn otherwise looks like a 43 km/h train.
		assertEquals(0, requests.tick(0, position(0), 96, false, 0, 0));
		assertEquals(0, requests.tick(250, position(3), 96, false, 0, 0));
		assertEquals(200, requests.tick(500, position(3), 96, false, 0, 0));
		assertEquals(0, requests.tick(1100, position(3), 96, false, 0, 0));
		// Moving cameras still earn the extra cover even without a riding flag.
		requests.reset();
		requests.tick(0, position(0), 96, false, 0, 0);
		requests.tick(250, position(21), 96, false, 0, 0);
		assertTrue(requests.tick(500, position(42), 96, false, 0, 0) >= 368);
	}

	@Test
	void highSpeedIncreasesCoverageWithoutARequestPerChunkBurst() {
		long previous = 200;
		for (final int kmh : new int[]{160, 300, 500, 900}) {
			final DataRequestPacer requests = new DataRequestPacer(200);
			long lastSent = -1000;
			long radius = 0;
			int count = 0;
			for (int time = 0; time <= 10000; time += 50) {
				final long next = requests.tick(time, position(Math.round(time * kmh / 3600.0)), 128, true, 1, 0);
				if (next != 0) {
					assertTrue(time - lastSent >= 600, "a chunk burst must not override the cooldown");
					assertTrue(next <= 128 + 512);
					lastSent = time;
					radius = next;
					count++;
				}
			}
			assertTrue(count >= 5 && count <= 17);
			assertTrue(radius > previous, "coverage failed to grow at " + kmh + " km/h");
			previous = radius;
		}
	}

	@Test
	void fastTrainsKeepReplyHeadroomWithoutPollingEveryEightyBlocks() {
		for (final int kmh : new int[]{160, 300, 500, 900}) {
			for (final int rails : new int[]{50, 1500}) {
				final DataRequestPacer requests = new DataRequestPacer(200);
				long centre = 0;
				long radius = 0;
				int count = 0;
				for (int time = 0; time <= 20000; time += 50) {
					final long x = Math.round(time * kmh / 3600.0);
					if (radius != 0) {
						// Even just before the next send, a 750 ms response delay must not expose missing data.
						assertTrue(x - centre + 128 + kmh * 750.0 / 3600 <= radius, "insufficient lead at " + kmh);
					}
					final long next = requests.tick(time, position(x), 128, true, 1, rails);
					if (next != 0) {
						radius = next;
						centre = x;
						count++;
					}
				}
				assertTrue(count > 0);
				if (kmh == 500) {
					assertTrue(count <= 23, "a 20s run previously sent 33 requests");
				}
			}
		}
	}

	@Test
	void walkingFloorIsBoundedAndNeverReplacesFarViewOrNightLights() {
		final DataRequestPacer requests = new DataRequestPacer(999);
		requests.tick(0, position(0), 128, false, 0, 0);
		assertEquals(256, requests.tick(500, position(2), 128, false, 0, 0));
		assertEquals(1024, requests.tick(1800, position(2), 1024, false, 0, 0));
		assertEquals(0, requests.tick(20000, position(9000), 1024, false, 0, 0));
		assertEquals(1024, requests.tick(20500, position(9000), 1024, false, 0, 0));
	}

	@Test
	void keepOnlyResponseTrimsOnlyTheConfirmedOutOfRangeRails() {
		final ClientData data = new ClientData();
		final Rail near = rail(10);
		final Rail other = rail(60);
		final Rail distant = rail(350);
		data.rails.add(near);
		data.rails.add(other);
		data.rails.add(distant);
		data.sync();
		final DataRequestPacer requests = new DataRequestPacer(200);
		requests.tick(0, position(0), 128, true, 0, 3);
		assertTrue(requests.tick(250, position(21), 128, true, 0, 3) >= 368);
		requests.tick(500, position(21), 128, true, 0, 3);
		assertEquals(200, requests.tick(850, position(21), 128, true, 0, 3));

		requests.trimAfterShrink(JsonReader.parse("{}"), data);
		requests.trimAfterShrink(keep(near), data);
		requests.trimAfterShrink(keep(near, distant), data);
		assertEquals(3, data.rails.size(), "missing, incomplete or stale replies must not evict anything");
		requests.trimAfterShrink(keep(near, other), data);
		assertEquals(2, data.rails.size());
		assertEquals(2, data.railIdMap.size());
		assertSame(near, data.railIdMap.get(near.getHexId()));
		assertSame(other, data.railIdMap.get(other.getHexId()));
	}

	private static JsonReader keep(Rail... rails) {
		final java.util.StringJoiner ids = new java.util.StringJoiner(",", "{\"railsToKeep\":[", "]}");
		for (final Rail rail : rails) {
			ids.add("\"" + rail.getHexId() + "\"");
		}
		return JsonReader.parse(ids.toString());
	}

	private static Rail rail(long x) {
		return Rail.newRail(position(x), Angle.E, position(x + 16), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
	}

	private static Position position(long x) {
		return new Position(x, 64, 0);
	}
}
