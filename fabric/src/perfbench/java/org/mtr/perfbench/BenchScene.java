package org.mtr.perfbench;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.SavedRailBase;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.DepotOperationByIds;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;

/**
 * The trains-and-tracks bench scene (perfbench only, never shipped). Ten parallel east-west lines high above the ground, each
 * a siding, a long plain track, a platform and a short turn-back track, with one train of 12 cars that runs to its platform
 * and dwells there for an hour, so the trains stand still while the bench measures. Lines 0 to 5 lie in front of the first
 * camera, lines 6 and 7 behind it, and lines 8 and 9 behind a stone wall (the hill). The tracks run from 600 blocks west of
 * the camera to past the platforms, so long stretches lie behind the camera too.
 */
final class BenchScene {

	static final int LINES = 10;
	static final int CARS = 12;
	/** Height of the tracks: above any terrain, so nothing but the wall stands between the camera and the trains. */
	static final int TRACK_Y = 260;
	static final long SIDING_WEST = -600;
	static final long PLATFORM_CENTRE = 40;
	static final long TURN_BACK_LENGTH = 24;
	/** Keep the two platforms on distinct nodes. A shared endpoint produces an empty path in the bundled Core. */
	static final long PLATFORM_GAP = 16;
	/** The hill: a stone wall between the camera and lines 8 and 9, relative to the anchor. */
	static final long WALL_X1 = -100;
	static final long WALL_X2 = 150;
	static final long WALL_Z1 = 48;
	static final long WALL_Z2 = 52;
	static final long WALL_Y1 = -2;
	static final long WALL_Y2 = 12;
	private static final long DWELL_MILLIS = 60 * 60 * 1000;
	private static final long SPEED = 120;

	private static final Logger LOGGER = LoggerFactory.getLogger("ATR bench scene");

	private BenchScene() {
	}

	/** Track z of line {@code line}, relative to the anchor. */
	static long lineZ(int line) {
		if (line < 6) {
			return line * 6L;
		} else if (line < 8) {
			return -48 - (line - 6) * 6L;
		} else {
			return 58 + (line - 8) * 6L;
		}
	}

	/** Siding and platform length: the 12-car train and a margin. */
	static long trackLength(double trainLength) {
		return (long) Math.ceil(trainLength) + 16;
	}

	static long sidingEast(double trainLength) {
		return SIDING_WEST + trackLength(trainLength);
	}

	/**
	 * Lays the scene: rails first, then each line's siding (12 cars, one train), platform (an hour's dwell), route and depot,
	 * then generate_by_depot_ids. {@code done} gets null when the paths were asked for, or what failed.
	 */
	static void build(MinecraftServer server, long anchorX, long anchorZ, VehicleCar template, Consumer<String> done) {
		server.execute(() -> {
			try {
				send(server.getOverworld(), anchorX, anchorZ, template, done);
			} catch (RuntimeException | LinkageError e) {
				LOGGER.error("Bench scene failed", e);
				done.accept(e.toString());
			}
		});
	}

	private static void send(ServerWorld world, long anchorX, long anchorZ, VehicleCar template, Consumer<String> done) {
		final org.mtr.mapping.holder.MinecraftServer server = new org.mtr.mapping.holder.MinecraftServer(world.getServer());
		final org.mtr.mapping.holder.World mtrWorld = new org.mtr.mapping.holder.World(world);
		final org.mtr.mapping.holder.ServerWorld serverWorld = new org.mtr.mapping.holder.ServerWorld(world);
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		for (int i = 0; i < CARS; i++) {
			cars.add(new VehicleCar(new JsonReader(Utilities.getJsonObjectFromData(template))));
		}
		double trainLength = 0;
		for (final VehicleCar car : cars) {
			trainLength += car.getLength();
		}
		final long length = trackLength(trainLength);
		final long platformWest = PLATFORM_CENTRE - length / 2;

		final UpdateDataRequest rails = new UpdateDataRequest(new MinecraftClientData());
		for (int line = 0; line < LINES; line++) {
			final long z = anchorZ + lineZ(line);
			final long sidingWest = anchorX + SIDING_WEST;
			final long sidingEast = sidingWest + length;
			final long platformStart = anchorX + platformWest;
			final long platformEnd = platformStart + length;
			final long beyondStart = platformEnd + PLATFORM_GAP;
			final long beyondEnd = beyondStart + length;
			rails.addRail(speeds(Rail.newSidingRail(position(sidingWest, z), Angle.E, position(sidingEast, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			rails.addRail(Rail.newRail(position(sidingEast, z), Angle.E, position(platformStart, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), SPEED, SPEED, false, false, true, false, true, TransportMode.TRAIN));
			rails.addRail(speeds(Rail.newPlatformRail(position(platformStart, z), Angle.E, position(platformEnd, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			// A second platform past the first: MTR generates a path only between two different platforms
			rails.addRail(Rail.newRail(position(platformEnd, z), Angle.E, position(beyondStart, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), SPEED, SPEED, false, false, true, false, true, TransportMode.TRAIN));
			rails.addRail(speeds(Rail.newPlatformRail(position(beyondStart, z), Angle.E, position(beyondEnd, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			rails.addRail(speeds(Rail.newTurnBackRail(position(beyondEnd, z), Angle.E, position(beyondEnd + TURN_BACK_LENGTH, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), true));
		}
		if (Boolean.getBoolean("atr.perfbench.pictures")) {
			// Bare track for close pictures: two bends that climb, at different speeds, and a level one-way rail
			for (int i = 0; i < 2; i++) {
				rails.addRail(Rail.newRail(new Position(anchorX, TRACK_Y, anchorZ - 90 - i * 5), Angle.E, new Position(anchorX + 40 - i * 5, TRACK_Y + 8, anchorZ - 130), Angle.S, Rail.Shape.QUADRATIC, 0, styles(), i == 0 ? 40 : 200, i == 0 ? 40 : 200, false, false, true, false, true, TransportMode.TRAIN));
			}
			rails.addRail(Rail.newRail(position(anchorX, anchorZ - 84), Angle.E, position(anchorX + 40, anchorZ - 84), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), 80, 0, false, false, true, false, true, TransportMode.TRAIN));
		}
		LOGGER.info("Bench scene: sending {} rails, {} m trains", LINES * 6, trainLength);
		Init.sendMessageC2S("update_data", server, mtrWorld, rails, (UpdateDataResponse response) -> {
			PacketUpdateData.sendDirectlyToClientDepotUpdate(serverWorld, response);
			final List<Siding> sidings = list(response, "sidings");
			final List<Platform> platforms = list(response, "platforms");
			final UpdateDataRequest next = new UpdateDataRequest(new MinecraftClientData());
			final LongArrayList depotIds = new LongArrayList();
			for (int line = 0; line < LINES; line++) {
				final long z = anchorZ + lineZ(line);
				final Siding siding = onLine(sidings, z);
				final long platformEnd = anchorX + platformWest + length;
				final Platform platform = onLine(platforms, z, Long.MIN_VALUE, platformEnd);
				final Platform beyond = onLine(platforms, z, platformEnd, Long.MAX_VALUE);
				if (siding == null || platform == null || beyond == null) {
					done.accept("line " + line + ": siding " + (siding != null) + ", platforms " + (platform != null) + " " + (beyond != null));
					return;
				}
				siding.setVehicleCars(cars);
				siding.setMaxVehicles(1);
				next.addSiding(siding);
				platform.setDwellTime(DWELL_MILLIS);
				next.addPlatform(platform);
				final Route route = new Route(TransportMode.TRAIN, new MinecraftClientData());
				route.setName("Bench line " + line);
				route.setColor(0x3366CC + line * 0x101010);
				// The trains stand at the first platform for an hour; the second is only there so MTR generates the path
				route.getRoutePlatforms().add(new RoutePlatformData(platform.getId()));
				route.getRoutePlatforms().add(new RoutePlatformData(beyond.getId()));
				final Depot depot = new Depot(TransportMode.TRAIN, new MinecraftClientData());
				depot.setName("Bench depot " + line);
				depot.setCorners(new Position(anchorX + SIDING_WEST - 8, -64, z - 2), new Position(anchorX + SIDING_WEST + length + 8, 320, z + 2));
				depot.getRouteIds().add(route.getId());
				depot.setUseRealTime(false);
				depot.setRepeatInfinitely(true);
				for (int hour = 0; hour < 24; hour++) {
					depot.setFrequency(hour, 6);
				}
				next.addRoute(route).addDepot(depot);
				depotIds.add(depot.getId());
			}
			Init.sendMessageC2S("update_data", server, mtrWorld, next, (UpdateDataResponse named) -> {
				PacketUpdateData.sendDirectlyToClientDepotUpdate(serverWorld, named);
				final DepotOperationByIds generate = new DepotOperationByIds();
				depotIds.forEach(generate::addDepotId);
				// This command acknowledges submission with an empty payload. Status follows separately;
				// the bench must still observe the actual parked trains before measuring.
				Init.sendMessageC2S("generate_by_depot_ids", server, mtrWorld, generate, ignored -> {
					LOGGER.info("Bench scene: {} depots made, paths generating", depotIds.size());
					done.accept(null);
				}, SerializedDataBase.class);
			}, UpdateDataResponse.class);
		}, UpdateDataResponse.class);
	}

	/** The saved rail (siding or platform) whose middle lies on the track at {@code z}. */
	private static <T extends SavedRailBase<?, ?>> T onLine(List<T> savedRails, long z) {
		return onLine(savedRails, z, Long.MIN_VALUE, Long.MAX_VALUE);
	}

	/** The saved rail whose middle lies on the track at {@code z}, between {@code minX} and {@code maxX}. */
	private static <T extends SavedRailBase<?, ?>> T onLine(List<T> savedRails, long z, long minX, long maxX) {
		for (final T savedRail : savedRails) {
			final double x = savedRail.getMidPosition().getX();
			if (Math.abs(savedRail.getMidPosition().getZ() - z) <= 1 && x >= minX && x <= maxX) {
				return savedRail;
			}
		}
		return null;
	}

	private static ObjectArrayList<String> styles() {
		return ObjectArrayList.of("default");
	}

	private static Position position(long x, long z) {
		return new Position(x, TRACK_Y, z);
	}

	/** Speeds and turn-back set through the saved form: MTR's factories fix siding and platform speeds at 80 km/h (as FilmLine). */
	private static Rail speeds(Rail rail, boolean turnBack) {
		final org.mtr.libraries.com.google.gson.JsonObject json = Utilities.getJsonObjectFromData(rail);
		json.addProperty("speedLimit1", SPEED);
		json.addProperty("speedLimit2", SPEED);
		json.addProperty("canAccelerate", true);
		json.addProperty("canTurnBack", turnBack);
		return new Rail(new JsonReader(json));
	}

	@SuppressWarnings("unchecked")
	private static <T> List<T> list(UpdateDataResponse response, String name) {
		try {
			final Field field = org.mtr.core.generated.operation.UpdateDataResponseSchema.class.getDeclaredField(name);
			field.setAccessible(true);
			return (List<T>) field.get(response);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return List.of();
		}
	}
}
