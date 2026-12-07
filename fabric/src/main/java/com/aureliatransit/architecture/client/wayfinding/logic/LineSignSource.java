// Ported from StationSticker (github.com/rstr1nity/StationStickerMTR), MIT licence, Copyright (c) 2026 Tr1nity. See CREDITS.md.
package com.aureliatransit.architecture.client.wayfinding.logic;

import com.aureliatransit.architecture.live.NearestPlatformProvider;
import com.aureliatransit.architecture.live.cache.TimedLruCache;
import com.aureliatransit.architecture.terminal.LineDiagramBuilder;
import com.aureliatransit.architecture.transit.PlatformReference;
import com.aureliatransit.architecture.transit.ServiceSnapshot;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.transit.StationData;
import com.aureliatransit.architecture.transit.StationDataProvider;
import com.aureliatransit.architecture.transit.StationNames;
import com.aureliatransit.architecture.transit.StationSnapshot;
import com.aureliatransit.architecture.wayfinding.BadgeShape;
import com.aureliatransit.architecture.wayfinding.LineBadge;
import com.aureliatransit.architecture.wayfinding.LineBadges;
import net.minecraft.util.math.BlockPos;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.SimplifiedRoutePlatform;
import org.mtr.mod.client.MinecraftClientData;

import java.util.ArrayList;
import java.util.List;

/**
 * MTR's routes and platforms as the line signs need them (client only). The route list is read from MTR's synced simplified
 * routes at most every few seconds and shared by every sign; a platform's position is read when a sign rechecks (once a
 * second), never per frame. Anything MTR has not synced yet reads as no data, so a sign shows its empty face.
 */
public final class LineSignSource {

	private static final long ROUTES_REFRESH_MILLIS = 5_000;
	private static final TimedLruCache<Integer, List<LineDiagramBuilder.Route>> ROUTES =
			new TimedLruCache<>(1, ROUTES_REFRESH_MILLIS, 60_000, System::currentTimeMillis);

	private LineSignSource() {
	}

	/** Every visible route, in MTR's order. */
	public static List<LineDiagramBuilder.Route> routes() {
		return ROUTES.get(0, (key, previous) -> {
			final List<LineDiagramBuilder.Route> built = build();
			return built.equals(previous) ? previous : built;
		});
	}

	private static List<LineDiagramBuilder.Route> build() {
		try {
			final MinecraftClientData data = MinecraftClientData.getInstance();
			final List<LineDiagramBuilder.Route> out = new ArrayList<>();
			for (final SimplifiedRoute route : data.simplifiedRoutes) {
				final Route full = data.routeIdMap.get(route.getId());
				if (full != null && full.getHidden()) {
					continue;
				}
				final String label = LineBadges.label(full == null ? "" : full.getRouteNumber(), route.getName());
				final List<LineDiagramBuilder.RouteStop> stops = new ArrayList<>();
				for (final SimplifiedRoutePlatform platform : route.getPlatforms()) {
					stops.add(new LineDiagramBuilder.RouteStop(platform.getPlatformId(), platform.getStationId(), StationNames.display(platform.getStationName())));
				}
				out.add(new LineDiagramBuilder.Route(route.getId(), new LineBadge(label, route.getColor(), BadgeShape.ROUNDED), StationNames.display(route.getName()), stops));
			}
			return List.copyOf(out);
		} catch (RuntimeException unavailable) {
			return List.of();
		}
	}

	/** The middle of an MTR platform as {x, y, z}, or null when MTR does not know it. */
	public static double[] mid(long platformId) {
		if (platformId == 0) {
			return null;
		}
		try {
			final Platform platform = MinecraftClientData.getInstance().platformIdMap.get(platformId);
			if (platform == null) {
				return null;
			}
			final Position position = platform.getMidPosition();
			return new double[]{position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5};
		} catch (RuntimeException unavailable) {
			return null;
		}
	}

	/** The platforms a sign at {@code pos} stands over: its own, or both faces of its island, closest first. */
	public static List<Long> platformsHere(BlockPos pos) {
		final StationDataProvider provider = StationData.provider();
		return provider instanceof NearestPlatformProvider nearest ? nearest.platformIdsHere(pos, StationAssociation.AUTO) : List.of();
	}

	/** Every platform of the station a sign at {@code pos} belongs to. */
	public static List<PlatformReference> stationPlatforms(BlockPos pos) {
		return StationData.provider().resolve(pos, StationAssociation.AUTO, false).platforms();
	}

	/** The station a sign at {@code pos} belongs to: its id (0 when none) and name. */
	public static StationSnapshot station(BlockPos pos) {
		return StationData.provider().resolve(pos, StationAssociation.AUTO, false);
	}

	/**
	 * The next train at {@code platformId}, as MTR's own arrival boards choose: the first that has not left, a train running
	 * on before one terminating here (where trains only terminate, the next of those). Null when none is due.
	 */
	public static ServiceSnapshot nextTrain(BlockPos pos, long platformId, long nowMillis) {
		if (platformId == 0) {
			return null;
		}
		ServiceSnapshot next = null;
		ServiceSnapshot terminating = null;
		for (final ServiceSnapshot service : StationData.provider().resolve(pos, StationAssociation.AUTO, true).services()) {
			if (service.platformId() != platformId || service.departureMillis() < nowMillis) {
				continue;
			}
			if (service.terminating()) {
				if (terminating == null || service.arrivalMillis() < terminating.arrivalMillis()) {
					terminating = service;
				}
			} else if (next == null || service.arrivalMillis() < next.arrivalMillis()) {
				next = service;
			}
		}
		return next != null ? next : terminating;
	}
}
