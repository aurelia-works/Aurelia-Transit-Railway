package org.mtr.mod.data;

import org.mtr.core.operation.ArrivalResponse;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2IntAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongCollection;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectList;

import java.util.function.Consumer;

public abstract class ArrivalsCache {

	private long nextRequest;
	private final Long2IntAVLTreeMap queuedPlatformIdsWithAge = new Long2IntAVLTreeMap();
	private final ObjectArrayList<ArrivalResponse> arrivalResponseCache = new ObjectArrayList<>();
	/** The same arrivals in the same order, by platform. Replaced, never changed in place. */
	private Long2ObjectOpenHashMap<ObjectArrayList<ArrivalResponse>> arrivalsByPlatform = new Long2ObjectOpenHashMap<>();
	private final int cachedMillis;
	private static final int PERSISTENT_AGE = 5;

	protected ArrivalsCache(int cachedMillis) {
		this.cachedMillis = cachedMillis;
	}

	public final ObjectArrayList<ArrivalResponse> requestArrivals(LongCollection platformIds) {
		if (queuedPlatformIdsWithAge.isEmpty() && canSendRequest()) {
			nextRequest = System.currentTimeMillis() + 100;
		}

		platformIds.forEach(platformId -> queuedPlatformIdsWithAge.put(platformId, 0));

		final ObjectArrayList<ArrivalResponse> arrivals = new ObjectArrayList<>();
		arrivalsToSearch(platformIds).forEach(arrivalResponse -> {
			if (platformIds.contains(arrivalResponse.getPlatformId())) {
				arrivals.add(arrivalResponse);
			}
		});

		return arrivals;
	}

	public final void tick() {
		if (!queuedPlatformIdsWithAge.isEmpty() && canSendRequest()) {
			final LongAVLTreeSet platformIds = new LongAVLTreeSet(queuedPlatformIdsWithAge.keySet());

			final Consumer<ObjectList<ArrivalResponse>> store = arrivalResponseList -> {
				arrivalResponseCache.clear();
				arrivalResponseCache.addAll(arrivalResponseList);
			};
			requestArrivalsFromServer(platformIds, store.andThen(this::groupByPlatform));

			platformIds.forEach(platformId -> queuedPlatformIdsWithAge.compute(platformId, (key, age) -> age > PERSISTENT_AGE ? null : age + 1));
			nextRequest = System.currentTimeMillis() + cachedMillis;
		}
	}

	/**
	 * Every departure board asks each frame, nearly always for one platform, so it gets that platform's arrivals only.
	 * With more platforms the arrivals have to stay in the server's order across them, so all are searched.
	 */
	private ObjectArrayList<ArrivalResponse> arrivalsToSearch(LongCollection platformIds) {
		if (platformIds.size() > 1) {
			return arrivalResponseCache;
		}
		final ObjectArrayList<ArrivalResponse> arrivals = platformIds.isEmpty() ? null : arrivalsByPlatform.get(platformIds.iterator().nextLong());
		return arrivals == null ? new ObjectArrayList<>() : arrivals;
	}

	private void groupByPlatform(ObjectList<ArrivalResponse> ignored) {
		final Long2ObjectOpenHashMap<ObjectArrayList<ArrivalResponse>> grouped = new Long2ObjectOpenHashMap<>();
		for (final ArrivalResponse arrivalResponse : arrivalResponseCache) {
			grouped.computeIfAbsent(arrivalResponse.getPlatformId(), platformId -> new ObjectArrayList<>()).add(arrivalResponse);
		}
		arrivalsByPlatform = grouped;
	}

	private boolean canSendRequest() {
		return System.currentTimeMillis() >= nextRequest;
	}

	public abstract long getMillisOffset();

	protected abstract void requestArrivalsFromServer(LongAVLTreeSet platformIds, Consumer<ObjectList<ArrivalResponse>> callback);
}
