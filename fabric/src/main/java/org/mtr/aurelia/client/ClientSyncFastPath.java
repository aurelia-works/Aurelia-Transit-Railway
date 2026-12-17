package org.mtr.aurelia.client;

import org.mtr.core.data.ClientData;
import org.mtr.core.data.Lift;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Rail;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.operation.VehicleLiftResponse;
import org.mtr.core.operation.VehicleUpdate;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.RenderVehicles;

import java.util.UUID;

/**
 * Fast paths for client data sync and vehicle/lift packet handling:
 * <ul>
 *     <li>Replaces O(R²) rail wrapper synchronization with O(R) indexed sync over {@code rails}.</li>
 *     <li>Replaces full {@code MinecraftClientData.sync()} on vehicle/lift packets with incremental vehicle/lift sync.</li>
 *     <li>Caches {@link PathData#writePathCache} once per {@link VehicleExtension} using a shared empty {@link ClientData}
 *     instead of rebuilding every vehicle's path cache on every packet.</li>
 * </ul>
 * Kept out of MTR 4.0.5's methods so existing numbered lambdas keep their names and bodies for add-on compatibility.
 */
public final class ClientSyncFastPath {

	/** Shared empty Data for {@link PathData#writePathCache} (never mutated), replacing per-vehicle allocations. */
	public static final ClientData EMPTY_DATA = new ClientData();

	private ClientSyncFastPath() {
	}

	public static boolean isEnabled() {
		return true;
	}

	public static void runVehiclesLiftsInbound(JsonReader jsonReader) {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		final VehicleLiftResponse response = new VehicleLiftResponse(jsonReader, data);

		final boolean vehiclesUpdated = updateVehicles(data, response);
		final boolean liftsUpdated = updateLifts(data, response);

		response.iterateSignalBlockUpdates(signalBlockUpdate -> {
			data.railIdToPreBlockedSignalColors.put(signalBlockUpdate.getRailId(), signalBlockUpdate.getPreBlockedSignalColors());
			data.railIdToCurrentlyBlockedSignalColors.put(signalBlockUpdate.getRailId(), signalBlockUpdate.getCurrentlyBlockedSignalColors());
		});

		if (vehiclesUpdated || liftsUpdated) {
			if (vehiclesUpdated) {
				EntityHelper.HIDDEN_PLAYERS.clear();
				final ObjectOpenHashSet<UUID> hiddenSet = new ObjectOpenHashSet<>();
				for (final VehicleExtension vehicle : data.vehicles) {
					vehicle.ensurePathCache();
					vehicle.vehicleExtraData.iterateRidingEntities(ridingEntity -> {
						EntityHelper.HIDDEN_PLAYERS.add(ridingEntity.uuid);
						hiddenSet.add(ridingEntity.uuid);
					});
				}
				RenderVehicles.RIDING_PLAYER_INTERPOLATIONS.removeIf(interpolation -> !hiddenSet.contains(interpolation.uuid));
			}
			data.syncVehiclesAndLifts(vehiclesUpdated, liftsUpdated);
		}
	}

	public static void runUpdateData(JsonReader jsonReader) {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		new UpdateDataResponse(jsonReader, data).write();
		new UpdateDataResponse(jsonReader, MinecraftClientData.getDashboardInstance()).write();
		for (final VehicleExtension vehicle : data.vehicles) {
			vehicle.ensurePathCache();
		}
		DynamicTextureCache.instance.refresh();
	}

	private static boolean updateVehicles(MinecraftClientData data, VehicleLiftResponse response) {
		final LongOpenHashSet keepIds = new LongOpenHashSet();
		response.iterateVehiclesToKeep(keepIds::add);

		final LongOpenHashSet updateIds = new LongOpenHashSet();
		final ObjectArrayList<VehicleUpdate> updates = new ObjectArrayList<>();
		response.iterateVehiclesToUpdate(vehicleUpdate -> {
			updates.add(vehicleUpdate);
			updateIds.add(vehicleUpdate.getVehicle().getId());
		});

		final Long2ObjectOpenHashMap<VehicleExtension> removed = new Long2ObjectOpenHashMap<>();
		final boolean itemRemoved = data.vehicles.removeIf(vehicle -> {
			final long id = vehicle.getId();
			final boolean shouldBeRemoved = !keepIds.contains(id);
			if (shouldBeRemoved) {
				removed.put(id, vehicle);
			}
			return shouldBeRemoved || updateIds.contains(id);
		});
		for (final VehicleUpdate update : updates) {
			final VehicleExtension created = new VehicleExtension(update, data);
			created.ensurePathCache();
			data.vehicles.add(created);
		}
		for (final VehicleExtension vehicle : data.vehicles) {
			removed.remove(vehicle.getId());
		}
		for (final VehicleExtension disposed : removed.values()) {
			disposed.dispose();
		}
		return !updates.isEmpty() || itemRemoved;
	}

	private static boolean updateLifts(MinecraftClientData data, VehicleLiftResponse response) {
		final LongOpenHashSet keepIds = new LongOpenHashSet();
		response.iterateLiftsToKeep(keepIds::add);

		final LongOpenHashSet updateIds = new LongOpenHashSet();
		final ObjectArrayList<Lift> updates = new ObjectArrayList<>();
		response.iterateLiftsToUpdate(lift -> {
			updates.add(lift);
			updateIds.add(lift.getId());
		});

		final boolean itemRemoved = data.lifts.removeIf(lift -> {
			final long id = lift.getId();
			return !keepIds.contains(id) || updateIds.contains(id);
		});
		data.lifts.addAll(updates);
		return !updates.isEmpty() || itemRemoved;
	}

	public static void pruneLongMap(org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectMap<?> map, ObjectArraySet<? extends NameColorDataBase> dataSet) {
		if (map.isEmpty()) {
			return;
		}
		final LongOpenHashSet activeIds = new LongOpenHashSet(dataSet.size());
		for (final NameColorDataBase item : dataSet) {
			activeIds.add(item.getId());
		}
		final LongArrayList toRemove = new LongArrayList();
		for (final long id : map.keySet()) {
			if (!activeIds.contains(id)) {
				toRemove.add(id);
			}
		}
		for (int i = 0; i < toRemove.size(); i++) {
			map.remove(toRemove.getLong(i));
		}
	}

	public static void pruneRailWrappers(MinecraftClientData data) {
		if (data.railWrapperList.isEmpty()) {
			return;
		}
		final ObjectOpenHashSet<String> activeIds = new ObjectOpenHashSet<>(data.rails.size());
		for (final Rail rail : data.rails) {
			activeIds.add(rail.getHexId());
		}
		final ObjectArrayList<String> toRemove = new ObjectArrayList<>();
		for (final String id : data.railWrapperList.keySet()) {
			if (!activeIds.contains(id)) {
				toRemove.add(id);
			}
		}
		for (int i = 0; i < toRemove.size(); i++) {
			data.railWrapperList.remove(toRemove.get(i));
		}
	}

	public static void syncSimplifiedRoutes(MinecraftClientData data) {
		for (final SimplifiedRoute simplifiedRoute : data.simplifiedRoutes) {
			data.simplifiedRouteIdMap.put(simplifiedRoute.getId(), simplifiedRoute);
		}
	}
}
