package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.announce.PlatformApproach;
import net.minecraft.client.MinecraftClient;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Utilities;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which trains are about to reach which platforms, from the trains' own positions on this client (the same MTR
 * vehicles {@code RenderVehicles} draws), so a train that passes without stopping is seen too: MTR's arrival list only
 * has stopping trains. Refreshed twice a second, and only while a display or the announcer has asked in the last few
 * seconds, so a world with no PIDS or speaker pays nothing.
 */
public final class PlatformApproaches {

	/**
	 * @param etaMillis 0 while the train runs alongside the platform
	 */
	public record Approach(long vehicleId, long platformId, boolean stops, long etaMillis) {
	}

	private static final int UPDATE_TICKS = 10;
	private static final long IDLE_MILLIS = 5_000;
	private static final long PLATFORM_MAP_MILLIS = 5_000;

	private static final Map<Long, List<Approach>> BY_PLATFORM = new HashMap<>();
	/** Platforms by the middle of their rail: a path segment on a platform's rail has the same middle. */
	private static final Map<Position, Platform> PLATFORMS_BY_MIDDLE = new HashMap<>();
	private static long platformsAt = Long.MIN_VALUE;
	private static long askedAt = Long.MIN_VALUE;
	private static int tick;

	private PlatformApproaches() {
	}

	/**
	 * The trains approaching {@code platformId}, soonest first. Empty until the first refresh after the first ask.
	 */
	public static List<Approach> at(long platformId) {
		askedAt = System.currentTimeMillis();
		return BY_PLATFORM.getOrDefault(platformId, List.of());
	}

	/**
	 * The soonest train approaching one of {@code platformIds} without stopping there, or null.
	 */
	public static Approach fastTrain(Collection<Long> platformIds) {
		Approach best = null;
		for (final long platformId : platformIds) {
			for (final Approach approach : at(platformId)) {
				if (!approach.stops() && (best == null || approach.etaMillis() < best.etaMillis())) {
					best = approach;
				}
			}
		}
		return best;
	}

	/**
	 * Whether a train that will stop at {@code platformId} is approaching it.
	 */
	public static boolean stoppingTrain(long platformId) {
		for (final Approach approach : at(platformId)) {
			if (approach.stops()) {
				return true;
			}
		}
		return false;
	}

	static void tick(MinecraftClient client) {
		if (++tick < UPDATE_TICKS) {
			return;
		}
		tick = 0;
		final long now = System.currentTimeMillis();
		if (client.world == null || now - askedAt > IDLE_MILLIS) {
			clear();
			return;
		}
		refresh(now);
	}

	static void clear() {
		BY_PLATFORM.clear();
		PLATFORMS_BY_MIDDLE.clear();
		platformsAt = Long.MIN_VALUE;
	}

	private static void refresh(long now) {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		if (now - platformsAt > PLATFORM_MAP_MILLIS) {
			platformsAt = now;
			PLATFORMS_BY_MIDDLE.clear();
			for (final Platform platform : data.platforms) {
				PLATFORMS_BY_MIDDLE.put(platform.getMidPosition(), platform);
			}
		}
		BY_PLATFORM.clear();
		if (PLATFORMS_BY_MIDDLE.isEmpty()) {
			return;
		}
		for (final VehicleExtension vehicle : data.vehicles) {
			final double speed = vehicle.getSpeed();
			if (!vehicle.getIsOnRoute() || speed < PlatformApproach.MIN_SPEED) {
				continue;
			}
			final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
			if (path.isEmpty()) {
				continue;
			}
			final double head = vehicle.getRailProgress();
			final double length = vehicle.vehicleExtraData.getTotalVehicleLength();
			final double limit = head + PlatformApproach.lookahead(speed);
			final long thisPlatform = vehicle.vehicleExtraData.getThisPlatformId();
			for (int i = Math.max(0, Utilities.getIndexFromConditionalList(path, head - length)); i < path.size(); i++) {
				final PathData pathData = path.get(i);
				if (pathData.getStartDistance() > limit) {
					break;
				}
				final long stopId = pathData.getSavedRailBaseId();
				final boolean stops = stopId != 0 && data.platformIdMap.containsKey(stopId);
				final long platformId;
				if (stops) {
					platformId = stopId;
				} else {
					final Platform platform = platformOf(pathData);
					if (platform == null) {
						continue;
					}
					platformId = platform.getId();
					// a train turning back at a terminus leaves along the other side of the rail it stopped on: that is
					// the platform it is leaving, not one it races through
					if (platformId == thisPlatform || i > 0 && path.get(i - 1).getSavedRailBaseId() == platformId) {
						continue;
					}
				}
				final long eta = PlatformApproach.eta(head, speed, length, pathData.getStartDistance(), pathData.getEndDistance(), stops);
				if (eta >= 0) {
					add(new Approach(vehicle.getId(), platformId, stops, eta));
				}
			}
		}
	}

	private static Platform platformOf(PathData pathData) {
		final Position a = pathData.getOrderedPosition1();
		final Position b = pathData.getOrderedPosition2();
		final Platform platform = PLATFORMS_BY_MIDDLE.get(new Position((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2));
		return platform != null && platform.containsPos(a) && platform.containsPos(b) ? platform : null;
	}

	private static void add(Approach approach) {
		final List<Approach> list = BY_PLATFORM.computeIfAbsent(approach.platformId(), k -> new ArrayList<>(2));
		// one entry per train and platform (a stop beats a pass, then the sooner)
		for (int i = 0; i < list.size(); i++) {
			final Approach other = list.get(i);
			if (other.vehicleId() == approach.vehicleId()) {
				if (approach.stops() && !other.stops() || approach.stops() == other.stops() && approach.etaMillis() < other.etaMillis()) {
					list.set(i, approach);
				}
				return;
			}
		}
		int index = 0;
		while (index < list.size() && list.get(index).etaMillis() <= approach.etaMillis()) {
			index++;
		}
		list.add(index, approach);
	}
}
