package org.mtr.aurelia.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.PersistentVehicleData;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards {@link IndexedObject2ObjectArrayMap}, {@link MinecraftClientData#sync()} / {@code syncVehiclesAndLifts},
 * and {@link ClientAreaLookupCache} invalidation across world changes, disconnects, and in-place infrastructure edits.
 */
class ClientSyncAndCacheTest {

	@AfterEach
	void tearDown() {
		MinecraftClientData.reset();
	}

	@Test
	void indexedArrayMapHandlesCrudAndExternalIteratorRemoval() {
		final IndexedObject2ObjectArrayMap<String, Integer> map = new IndexedObject2ObjectArrayMap<>();
		for (int i = 0; i < 64; i++) {
			assertNull(map.put("k" + i, i));
		}
		assertEquals(64, map.size());
		assertEquals(0, map.get("k0"));
		assertEquals(63, map.get("k63"));
		assertEquals(10, map.put("k10", 100));
		assertEquals(100, map.get("k10"));

		// Remove first, middle, and last
		assertEquals(0, map.remove("k0"));
		assertEquals(32, map.remove("k32"));
		assertEquals(63, map.remove("k63"));
		assertNull(map.get("k0"));
		assertNull(map.get("k32"));
		assertNull(map.get("k63"));
		assertEquals(61, map.size());
		assertEquals(100, map.get("k10"));

		// Simulate an external caller mutating via entrySet iterator (bypasses IndexedObject2ObjectArrayMap.remove)
		final Iterator<Map.Entry<String, Integer>> it = map.entrySet().iterator();
		final String removedViaIterator = it.next().getKey();
		it.remove();
		assertEquals(60, map.size());
		assertFalse(map.containsKey(removedViaIterator));
		assertNull(map.get(removedViaIterator));
		assertEquals(100, map.get("k10"));
	}

	@Test
	void railSyncPreservesWrappersAndRemovesDeletedRails() {
		final MinecraftClientData data = new MinecraftClientData();
		final Rail r1 = Rail.newRail(new Position(0, 64, 0), Angle.E, new Position(20, 64, 0), Angle.W,
				Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, false, TransportMode.TRAIN);
		final Rail r2 = Rail.newRail(new Position(20, 64, 0), Angle.E, new Position(40, 64, 0), Angle.W,
				Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, false, TransportMode.TRAIN);
		data.rails.add(r1);
		data.rails.add(r2);
		data.sync();

		assertEquals(2, data.railWrapperList.size());
		final MinecraftClientData.RailWrapper w1 = data.railWrapperList.get(r1.getHexId());
		assertNotNull(w1);
		w1.shouldRender = true;

		// Re-sync with r2 removed: w1 must be preserved (including shouldRender) and r2 removed
		data.rails.remove(r2);
		data.sync();
		assertEquals(1, data.railWrapperList.size());
		assertSame(w1, data.railWrapperList.get(r1.getHexId()));
		assertTrue(w1.shouldRender);
		assertNull(data.railWrapperList.get(r2.getHexId()));

		// Incremental vehicle sync must prune orphaned persistent vehicle data without touching rails
		data.vehicleIdToPersistentVehicleData.put(999L, new PersistentVehicleData(ObjectImmutableList.of(), TransportMode.TRAIN));
		data.syncVehiclesAndLifts(true, false);
		assertTrue(data.vehicleIdToPersistentVehicleData.isEmpty());
		assertEquals(1, data.railWrapperList.size());
	}

	@Test
	void chunkWorkersCanGrowStationCacheTogether() throws Exception {
		MinecraftClientData.reset();
		final MinecraftClientData data = MinecraftClientData.getInstance();
		final Station station = new Station(data);
		station.setCorners(new Position(-1, 0, -1), new Position(256, 100, 4));
		data.stations.add(station);
		data.sync();

		// Indigo asks for station block colours concurrently while rebuilding nearby chunks.
		final var workers = Executors.newFixedThreadPool(4);
		final var start = new CountDownLatch(1);
		final var results = new ArrayList<Future<?>>();
		try {
			for (int z = 0; z < 4; z++) {
				final int row = z;
				results.add(workers.submit(() -> {
					start.await();
					for (int x = 0; x < 256; x++) {
						assertSame(station, ClientAreaLookupCache.findStation(new BlockPos(x, 64, row)));
					}
					return null;
				}));
			}
			start.countDown();
			for (final Future<?> result : results) {
				result.get(10, TimeUnit.SECONDS);
			}
			assertEquals(1024, ClientAreaLookupCache.stationCacheSize());
		} finally {
			workers.shutdownNow();
		}
	}

	@Test
	void areaCacheInvalidatesOnInPlaceInfrastructureEditAndWorldReset() {
		MinecraftClientData.reset();
		final MinecraftClientData data = MinecraftClientData.getInstance();

		final Station s1 = new Station(data);
		s1.setName("Alpha");
		s1.setCorners(new Position(0, 0, 0), new Position(20, 100, 20));
		data.stations.add(s1);
		data.sync();

		final BlockPos probe = new BlockPos(10, 64, 10);
		assertSame(s1, ClientAreaLookupCache.findStation(probe));
		assertEquals(1, ClientAreaLookupCache.stationCacheSize());

		// In-place infrastructure edit: stations.size() stays 1, but corners move away from probe
		s1.setCorners(new Position(100, 0, 100), new Position(120, 100, 120));
		data.sync();
		assertNull(ClientAreaLookupCache.findStation(probe), "in-place station corner edit must invalidate cache");

		// World change / disconnect via reset() must clear cache immediately
		assertEquals(1, ClientAreaLookupCache.stationCacheSize());
		MinecraftClientData.reset();
		assertEquals(0, ClientAreaLookupCache.stationCacheSize());
		assertEquals(0, ClientAreaLookupCache.platformCacheSize());
	}
}
