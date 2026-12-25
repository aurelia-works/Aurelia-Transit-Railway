package org.mtr.perfbench;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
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
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.DepotOperationByIds;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.resource.VehicleResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pictures of trains for comparing two builds (perfbench only, never shipped): {@code -Datr.vehicleshots=true} with the trains
 * bench. Every type of {@link #TYPES} stands twice, as three cars: at a platform with its doors open, and in a siding with its
 * doors closed. The cameras are placed from the cars themselves, by day and by night. Saves veh-*.png and closes the game.
 */
final class VehicleShots {

	static final boolean ACTIVE = Boolean.getBoolean("atr.vehicleshots");
	private static final Logger LOGGER = LoggerFactory.getLogger("ATR vehicle shots");
	private static final String[] TYPES = System.getProperty("atr.vehicleshots.types",
			"class_802_gwr,class_345_1,sp1900,br_423,london_underground_d78,eidan_9000,r211,light_rail_1_rht").split(",");
	private static final long Y = 260;
	private static final long SPACING = 14;
	private static final long LENGTH = 100;
	private static final long SIDING = -180;
	private static final int SETTLE = 14;

	private record Shot(String name, boolean night, Vector eye, Vector look) {
	}

	private final List<Shot> shots = new ArrayList<>();
	private final List<String> results = new ArrayList<>();
	private long anchorX;
	private long anchorZ;
	private int ticks;
	private int still;
	private int phase;
	private int shot;
	private int wait;
	private volatile String failure;

	void register() {
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			return;
		}
		ticks++;
		if (phase == 0 && ticks == 240) {
			client.options.getViewDistance().setValue(12);
			client.options.hudHidden = true;
			client.options.getFov().setValue(70);
			anchorX = client.world.getLevelProperties().getSpawnX();
			anchorZ = client.world.getLevelProperties().getSpawnZ() + 6000L;
			command(client, "gamemode spectator");
			command(client, "weather clear 1000000");
			command(client, "gamerule doDaylightCycle false");
			command(client, "time set 6000");
			command(client, String.format(Locale.ROOT, "tp @s %d %d %d", anchorX, Y + 10, anchorZ + TYPES.length * SPACING));
			final List<ObjectArrayList<VehicleCar>> trains = new ArrayList<>();
			for (final String type : TYPES) {
				trains.add(train(type));
			}
			final MinecraftServer server = client.getServer();
			server.execute(() -> {
				try {
					build(server.getOverworld(), trains);
				} catch (RuntimeException | LinkageError e) {
					LOGGER.error("Scene failed", e);
					failure = e.toString();
				}
			});
			phase = 1;
		} else if (phase == 1 && ticks % 20 == 0) {
			int parked = 0;
			for (int line = 0; line < TYPES.length * 2; line++) {
				if (cars(line) != null) {
					parked++;
				}
			}
			still = parked == TYPES.length * 2 ? still + 1 : 0;
			if (still >= 6 || ticks > 20 * 60 * 3 || failure != null) {
				results.add(parked + " of " + TYPES.length * 2 + " trains standing, " + failure);
				plan();
				phase = 2;
				begin(client);
			}
		} else if (phase == 2 && --wait <= 0) {
			ScreenshotRecorder.saveScreenshot(client.runDirectory, "veh-" + shots.get(shot).name() + ".png", client.getFramebuffer(), message -> {
			});
			shot++;
			if (shot >= shots.size()) {
				phase = 3;
				try {
					Files.write(Path.of("perfbench.txt"), results, StandardCharsets.UTF_8);
				} catch (IOException e) {
					LOGGER.error("Could not write perfbench.txt", e);
				}
				client.scheduleStop();
			} else {
				begin(client);
			}
		}
	}

	private void begin(MinecraftClient client) {
		if (shots.isEmpty()) {
			phase = 3;
			client.scheduleStop();
			return;
		}
		final Shot next = shots.get(shot);
		final double dx = next.look().x - next.eye().x;
		final double dy = next.look().y - next.eye().y;
		final double dz = next.look().z - next.eye().z;
		command(client, "time set " + (next.night() ? 18000 : 6000));
		command(client, String.format(Locale.ROOT, "tp @s %.3f %.3f %.3f %.2f %.2f", next.eye().x, next.eye().y - 1.62, next.eye().z,
				Math.toDegrees(Math.atan2(-dx, dz)), -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))));
		wait = shot == 0 || shots.get(shot - 1).night() != next.night() || shots.get(shot - 1).eye().distanceTo(next.eye()) > 100 ? 60 : SETTLE;
	}

	private void plan() {
		for (final boolean night : new boolean[]{false, true}) {
			for (int line = 0; line < TYPES.length * 2; line++) {
				final boolean open = line % 2 == 0;
				final List<Vector> cars = cars(line);
				if (cars == null) {
					results.add(TYPES[line / 2] + (open ? " open" : " closed") + ": not standing");
					continue;
				}
				final String name = TYPES[line / 2] + (open ? "-open-" : "-closed-");
				final String time = night ? "-night" : "-day";
				final Vector east = cars.stream().max(java.util.Comparator.comparingDouble(Vector::x)).orElseThrow();
				final Vector west = cars.stream().min(java.util.Comparator.comparingDouble(Vector::x)).orElseThrow();
				final Vector middle = cars.get(cars.size() / 2);
				if (!night) {
					results.add(name + String.format(Locale.ROOT, "%.2f %.2f %.2f", middle.x, middle.y, middle.z));
				}
				final double half = Math.max(4, Math.abs(east.x - middle.x) / 2);
				add(name + "side" + time, night, middle.add(3, 2.6, -6), middle.add(-1, 1.7, 0));
				add(name + "front" + time, night, east.add(half + 7, 2.8, -4), east.add(half - 2, 1.8, 0));
				if (night || open) {
					add(name + "back" + time, night, west.add(-half - 7, 2.8, -4), west.add(-half + 2, 1.8, 0));
				}
				if (open) {
					add(name + "inside" + time, night, middle.add(-2, 2.7, 0), middle.add(6, 2.6, 0));
					add(name + "door" + time, night, middle.add(0, 2.7, 0.4), middle.add(2.5, 2.9, -1.2));
				}
			}
			for (final int distance : new int[]{40, 100, 180}) {
				add("all-open-" + distance + (night ? "-night" : "-day"), night, new Vector(anchorX + 50, Y + distance / 4D, anchorZ - distance), new Vector(anchorX + 50, Y, anchorZ + 60));
			}
		}
	}

	private void add(String name, boolean night, Vector eye, Vector look) {
		shots.add(new Shot(name, night, eye, look));
	}

	/** The car centres of the train standing on a line, first car first; null when it is not there or still moves. */
	private List<Vector> cars(int line) {
		final long z = anchorZ + line * SPACING;
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			final var cars = vehicle.getVehicleCarsAndPositions();
			if (cars.isEmpty() || cars.get(0).right().isEmpty() || vehicle.getSpeed() != 0) {
				continue;
			}
			final Vector first = cars.get(0).right().get(0).left();
			if (Math.abs(first.z - z) > 3 || Math.abs(first.y - Y) > 4 || line % 2 == 0 != first.x > anchorX - 60) {
				continue;
			}
			final List<Vector> centres = new ArrayList<>();
			for (final var car : cars) {
				Vector sum = new Vector(0, 0, 0);
				for (final var bogie : car.right()) {
					sum = sum.add(bogie.left()).add(bogie.right());
				}
				centres.add(sum.multiply(0.5 / car.right().size(), 0.5 / car.right().size(), 0.5 / car.right().size()));
			}
			return centres;
		}
		return null;
	}

	private ObjectArrayList<VehicleCar> train(String type) {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		for (final String end : new String[]{"_cab_1", "_trailer", "_cab_2"}) {
			final VehicleResource[] found = new VehicleResource[1];
			for (final String id : new String[]{type + end, type.replaceFirst("_1$", "") + end, type}) {
				if (found[0] == null) {
					CustomResourceLoader.getVehicleById(TransportMode.TRAIN, id, pair -> found[0] = pair.left());
				}
			}
			if (found[0] == null) {
				results.add("No vehicle " + type + end);
				continue;
			}
			final VehicleResource r = found[0];
			cars.add(new VehicleCar(r.getId(), r.getLength(), r.getWidth(), r.getBogie1Position(), r.getBogie2Position(), r.getCouplingPadding1(), r.getCouplingPadding2()));
		}
		return cars;
	}

	private void build(ServerWorld world, List<ObjectArrayList<VehicleCar>> trains) {
		final org.mtr.mapping.holder.MinecraftServer server = new org.mtr.mapping.holder.MinecraftServer(world.getServer());
		final org.mtr.mapping.holder.World mtrWorld = new org.mtr.mapping.holder.World(world);
		final org.mtr.mapping.holder.ServerWorld serverWorld = new org.mtr.mapping.holder.ServerWorld(world);
		final int lines = trains.size() * 2;
		final UpdateDataRequest rails = new UpdateDataRequest(new MinecraftClientData());
		// Doors only open beside platform blocks
		final net.minecraft.block.BlockState platformBlock = net.minecraft.registry.Registries.BLOCK.get(new net.minecraft.util.Identifier("mtr", "platform")).getDefaultState();
		for (int line = 0; line < lines; line += 2) {
			for (long x = 0; x <= LENGTH; x++) {
				for (long z = -4; z <= -2; z++) {
					world.setBlockState(new net.minecraft.util.math.BlockPos((int) (anchorX + x), (int) Y, (int) (anchorZ + line * SPACING + z)), platformBlock, 2);
				}
			}
		}
		for (int line = 0; line < lines; line++) {
			final long z = anchorZ + line * SPACING;
			final Position a = position(SIDING, z);
			final Position b = position(SIDING + LENGTH, z);
			final Position c = position(0, z);
			final Position d = position(LENGTH, z);
			// Plain track between the platforms: the path finder may start and end at the end they would share
			final Position gap = position(LENGTH + 40, z);
			final Position e = position(LENGTH * 2 + 40, z);
			rails.addRail(speeds(Rail.newSidingRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			rails.addRail(Rail.newRail(b, Angle.E, c, Angle.W, Rail.Shape.QUADRATIC, 0, styles(), 120, 120, false, false, true, false, true, TransportMode.TRAIN));
			rails.addRail(speeds(Rail.newPlatformRail(c, Angle.E, d, Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			rails.addRail(Rail.newRail(d, Angle.E, gap, Angle.W, Rail.Shape.QUADRATIC, 0, styles(), 120, 120, false, false, true, false, true, TransportMode.TRAIN));
			rails.addRail(speeds(Rail.newPlatformRail(gap, Angle.E, e, Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), false));
			rails.addRail(speeds(Rail.newTurnBackRail(e, Angle.E, position(LENGTH * 2 + 64, z), Angle.W, Rail.Shape.QUADRATIC, 0, styles(), TransportMode.TRAIN), true));
		}
		Init.sendMessageC2S("update_data", server, mtrWorld, rails, (UpdateDataResponse response) -> {
			PacketUpdateData.sendDirectlyToClientDepotUpdate(serverWorld, response);
			final List<Siding> sidings = list(response, "sidings");
			final List<Platform> platforms = list(response, "platforms");
			final UpdateDataRequest next = new UpdateDataRequest(new MinecraftClientData());
			final DepotOperationByIds generate = new DepotOperationByIds();
			for (int i = 0; i < 2; i++) {
				final Station station = new Station(new MinecraftClientData());
				station.setName(i == 0 ? "Aurelia Central" : "Harbour Road");
				station.setColor(i == 0 ? 0x3366CC : 0xCC6633);
				station.setCorners(new Position(anchorX + LENGTH * i + 2, -64, anchorZ - 5), new Position(anchorX + LENGTH * (i + 1) - 2 + 40 * i, 320, anchorZ + lines * SPACING));
				next.addStation(station);
			}
			for (int line = 0; line < lines; line++) {
				final long z = anchorZ + line * SPACING;
				final Siding siding = onLine(sidings, z, Long.MIN_VALUE, Long.MAX_VALUE);
				final Platform platform = onLine(platforms, z, Long.MIN_VALUE, anchorX + LENGTH);
				final Platform beyond = onLine(platforms, z, anchorX + LENGTH, Long.MAX_VALUE);
				if (siding == null || platform == null || beyond == null) {
					failure = "line " + line + " has no siding or platform";
					return;
				}
				siding.setVehicleCars(trains.get(line / 2));
				siding.setMaxVehicles(1);
				next.addSiding(siding);
				platform.setDwellTime(60 * 60 * 1000);
				platform.setName(String.valueOf(line + 1));
				next.addPlatform(platform);
				final Route route = new Route(TransportMode.TRAIN, new MinecraftClientData());
				route.setName("Shot line " + line + "||" + line);
				route.setColor(0x3366CC + line * 0x080808);
				route.getRoutePlatforms().add(new RoutePlatformData(platform.getId()));
				route.getRoutePlatforms().add(new RoutePlatformData(beyond.getId()));
				final Depot depot = new Depot(TransportMode.TRAIN, new MinecraftClientData());
				depot.setName("Shot depot " + line);
				depot.setCorners(new Position(anchorX + SIDING - 8, -64, z - 2), new Position(anchorX + SIDING + LENGTH + 8, 320, z + 2));
				depot.getRouteIds().add(route.getId());
				depot.setUseRealTime(false);
				depot.setRepeatInfinitely(true);
				for (int hour = 0; hour < 24; hour++) {
					depot.setFrequency(hour, line % 2 == 0 ? 60 : 0);
				}
				next.addRoute(route).addDepot(depot);
				generate.addDepotId(depot.getId());
			}
			Init.sendMessageC2S("update_data", server, mtrWorld, next, (UpdateDataResponse named) -> {
				PacketUpdateData.sendDirectlyToClientDepotUpdate(serverWorld, named);
				Init.sendMessageC2S("generate_by_depot_ids", server, mtrWorld, generate,
						(UpdateDataResponse generated) -> PacketUpdateData.sendDirectlyToClientDepotUpdate(serverWorld, generated), UpdateDataResponse.class);
			}, UpdateDataResponse.class);
		}, UpdateDataResponse.class);
	}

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

	private Position position(long x, long z) {
		return new Position(anchorX + x, Y, z);
	}

	private static Rail speeds(Rail rail, boolean turnBack) {
		final org.mtr.libraries.com.google.gson.JsonObject json = Utilities.getJsonObjectFromData(rail);
		json.addProperty("speedLimit1", 120);
		json.addProperty("speedLimit2", 120);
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

	private static void command(MinecraftClient client, String command) {
		client.player.networkHandler.sendCommand(command);
	}
}
