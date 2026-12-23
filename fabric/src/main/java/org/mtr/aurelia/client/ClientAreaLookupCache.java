package org.mtr.aurelia.client;

import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.Init;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;

/**
 * Cache for {@code InitClient.findStation} and {@code InitClient.findClosePlatform}, which block-entity renderers
 * (PSD tops, PIDS, signs, station names) call every frame. Invalidated immediately on {@link MinecraftClientData#sync()}
 * (any infrastructure edit, including in-place edits that preserve collection sizes) and {@link MinecraftClientData#reset()}
 * (world changes and disconnects). Holds {@link MinecraftClientData} weakly so disconnects never retain stale data.
 * Indigo chunk workers also query station colours. The class monitor guards both maps and their shared invalidation state.
 */
public final class ClientAreaLookupCache {

	private static final long CACHE_MILLIS = 500;
	private static final int MAX_ENTRIES = 4096;

	private static WeakReference<MinecraftClientData> cachedData = new WeakReference<>(null);
	private static int cachedStationCount = -1;
	private static int cachedPlatformCount = -1;
	private static long cachedGeneration = -1;
	private static long generation = 0;
	private static final Long2ObjectOpenHashMap<StationEntry> STATION_CACHE = new Long2ObjectOpenHashMap<>();
	private static final Long2ObjectOpenHashMap<PlatformEntry> PLATFORM_CACHE = new Long2ObjectOpenHashMap<>();

	private ClientAreaLookupCache() {
	}

	private static final class StationEntry {
		final long time;
		final long posLong;
		@Nullable
		final Station station;

		StationEntry(long time, long posLong, @Nullable Station station) {
			this.time = time;
			this.posLong = posLong;
			this.station = station;
		}
	}

	private static final class PlatformEntry {
		final long time;
		final long posLong;
		final int radius;
		@Nullable
		final Platform platform;

		PlatformEntry(long time, long posLong, int radius, @Nullable Platform platform) {
			this.time = time;
			this.posLong = posLong;
			this.radius = radius;
			this.platform = platform;
		}
	}

	public static boolean isActive() {
		return true;
	}

	/** Called whenever client infrastructure data is synced or reset (world change, disconnect, station/platform edit). */
	public static synchronized void invalidate() {
		generation++;
		STATION_CACHE.clear();
		PLATFORM_CACHE.clear();
		cachedData = new WeakReference<>(null);
		cachedStationCount = -1;
		cachedPlatformCount = -1;
		cachedGeneration = generation;
	}

	private static void validateCache(MinecraftClientData data) {
		final int stationCount = data.stations.size();
		final int platformCount = data.platforms.size();
		if (cachedData.get() != data || stationCount != cachedStationCount || platformCount != cachedPlatformCount || cachedGeneration != generation) {
			STATION_CACHE.clear();
			PLATFORM_CACHE.clear();
			cachedData = new WeakReference<>(data);
			cachedStationCount = stationCount;
			cachedPlatformCount = platformCount;
			cachedGeneration = generation;
		}
	}

	@Nullable
	public static synchronized Station findStation(BlockPos blockPos) {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		validateCache(data);
		final long posLong = blockPos.asLong();
		final long now = System.currentTimeMillis();
		final StationEntry cached = STATION_CACHE.get(posLong);
		if (cached != null && now - cached.time < CACHE_MILLIS && cached.posLong == posLong) {
			return cached.station;
		}

		final Position position = Init.blockPosToPosition(blockPos);
		Station found = null;
		for (final Station station : data.stations) {
			if (station.inArea(position)) {
				found = station;
				break;
			}
		}
		if (STATION_CACHE.size() >= MAX_ENTRIES) {
			STATION_CACHE.clear();
		}
		STATION_CACHE.put(posLong, new StationEntry(now, posLong, found));
		return found;
	}

	public static void findClosePlatform(BlockPos blockPos, int radius, Consumer<Platform> consumer) {
		final Platform platform = lookupPlatform(blockPos, radius);
		if (platform != null) {
			consumer.accept(platform);
		}
	}

	@Nullable
	private static synchronized Platform lookupPlatform(BlockPos blockPos, int radius) {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		validateCache(data);
		final long posLong = blockPos.asLong();
		final long key = posLong * 31 + radius;
		final long now = System.currentTimeMillis();
		final PlatformEntry cached = PLATFORM_CACHE.get(key);
		if (cached != null && now - cached.time < CACHE_MILLIS && cached.posLong == posLong && cached.radius == radius) {
			return cached.platform;
		}

		final Position position = Init.blockPosToPosition(blockPos);
		Platform best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (final Platform platform : data.platforms) {
			if (platform.closeTo(position, radius)) {
				final double distance = platform.getApproximateClosestDistance(position, data);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = platform;
				}
			}
		}
		if (PLATFORM_CACHE.size() >= MAX_ENTRIES) {
			PLATFORM_CACHE.clear();
		}
		PLATFORM_CACHE.put(key, new PlatformEntry(now, posLong, radius, best));
		return best;
	}

	public static void clear() {
		invalidate();
	}

	public static synchronized int stationCacheSize() {
		return STATION_CACHE.size();
	}

	public static synchronized int platformCacheSize() {
		return PLATFORM_CACHE.size();
	}
}
