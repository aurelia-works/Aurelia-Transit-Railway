package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4f;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.road.fabric.client.compat.IrisCompat;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lights on trains near the camera: white headlights at the leading end and red tail lights at the trailing end, which
 * swap when the train reverses because the leading end is read from MTR's head position; and a warm ceiling strip in
 * every car that glows at night and in tunnels (low sky light at the car) and is off in daylight. Glow only: flat lit
 * quads at full brightness, no light blocks and no lighting of the world. Drawn in the world pass, skipped in a shader
 * pack's shadow pass. Switched by "Head and tail lights" and "Cabin glow" on the panel's Rendering page. Trains too far to
 * draw are not handled here.
 */
public final class TrainLamps {

	/** Trains farther than this from the camera get no lights here. */
	private static final double DRAW_DISTANCE = 128;
	/** How often a car's sky light is read again. */
	private static final long DARK_REFRESH_MILLIS = 1000;
	/** A car whose sky light, less the time of day's darkness, is at most this glows inside. */
	private static final int DARK_SKY = 7;

	/** Lamp centres: this high above the rail, this far in from the car's side, this far out from its end. */
	private static final double LAMP_HEIGHT = 1.15;
	private static final double LAMP_IN_FROM_SIDE = 0.4;
	private static final double LAMP_OUT = 0.03;
	private static final double LAMP_HALF_WIDTH = 0.12;
	private static final double LAMP_HALF_HEIGHT = 0.07;
	/** The soft halo round a lamp after dark. */
	private static final double HALO_HALF_WIDTH = 0.34;
	private static final double HALO_HALF_HEIGHT = 0.22;
	private static final int HALO_ALPHA = 0x48;
	private static final int HEAD_RGB = 0xFFF4E0;
	private static final int TAIL_RGB = 0xFF2010;

	/** The ceiling strip: this high above the rail, this wide, stopping this short of each end of the car. */
	private static final double CABIN_HEIGHT = 3.0;
	private static final double CABIN_HALF_WIDTH = 0.22;
	private static final double CABIN_END_GAP = 0.8;
	private static final int CABIN_RGB = 0xFFF0D0;
	private static final int CABIN_ALPHA = 0xF0;

	private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;

	private static boolean loaded;
	private static boolean lamps = true;
	private static boolean cabin = true;

	private final Map<Long, Dark> dark = new HashMap<>();

	/** Whether each car of a train is dark enough to glow, read at most every {@link #DARK_REFRESH_MILLIS}. */
	private record Dark(boolean[] cars, long millis) {
	}

	private TrainLamps() {
	}

	public static void register() {
		final TrainLamps trainLamps = new TrainLamps();
		WorldRenderEvents.BEFORE_DEBUG_RENDER.register(trainLamps::render);
	}

	public static boolean lamps() {
		load();
		return lamps;
	}

	public static void toggleLamps() {
		load();
		lamps = !lamps;
		save();
	}

	public static boolean cabin() {
		load();
		return cabin;
	}

	public static void toggleCabin() {
		load();
		cabin = !cabin;
		save();
	}

	private void render(WorldRenderContext context) {
		if (!lamps() && !cabin() || context.consumers() == null || context.camera() == null || context.matrixStack() == null || context.world() == null
				|| IrisCompat.renderingShadowPass()) {
			dark.clear();
			return;
		}
		final Vec3d camera = context.camera().getPos();
		final Vector cameraVector = new Vector(camera.x, camera.y, camera.z);
		final Matrix4f view = context.matrixStack().peek().getPositionMatrix();
		final VertexConsumerProvider consumers = context.consumers();
		final ClientWorld world = context.world();
		final long now = System.currentTimeMillis();
		final List<Long> seen = new ArrayList<>();
		VertexConsumer quads = null;
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (vehicle.getTransportMode() != TransportMode.TRAIN) {
				continue;
			}
			final Vector head = vehicle.getHeadPosition();
			if (head == null || Math.abs(head.x - camera.x) > DRAW_DISTANCE * 2 || Math.abs(head.z - camera.z) > DRAW_DISTANCE * 2) {
				continue;
			}
			final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars;
			try {
				cars = vehicle.getVehicleCarsAndPositions();
			} catch (Exception e) {
				continue;
			}
			if (cars == null || cars.isEmpty()) {
				continue;
			}
			seen.add(vehicle.getId());
			final boolean[] carDark = cabin() ? dark(vehicle.getId(), cars, world, now) : null;
			for (int car = 0; car < cars.size(); car++) {
				final boolean first = car == 0;
				final boolean last = car == cars.size() - 1;
				final boolean glow = carDark != null && car < carDark.length && carDark[car];
				if (!glow && !(lamps() && (first || last))) {
					continue;
				}
				final PositionAndRotation pose = pose(cars.get(car));
				if (pose == null || pose.position.distanceTo(cameraVector) > DRAW_DISTANCE) {
					continue;
				}
				if (quads == null) {
					quads = consumers.getBuffer(RenderLayer.getTextBackground());
				}
				final VehicleCar vehicleCar = cars.get(car).left();
				final double halfLength = vehicleCar.getLength() / 2;
				final double halfWidth = vehicleCar.getWidth() / 2;
				if (glow) {
					final double halfStrip = Math.max(0.5, halfLength - CABIN_END_GAP);
					quad(quads, view, camera, pose, 0, CABIN_HEIGHT, 0, 1, 0, 0, 0, 0, 1, CABIN_HALF_WIDTH, halfStrip, CABIN_RGB, CABIN_ALPHA);
				}
				if (lamps() && (first || last)) {
					// which end of this car is the train's leading end: the one nearer MTR's head position
					final double front = world(pose, 0, 0, halfLength).distanceTo(head) <= world(pose, 0, 0, -halfLength).distanceTo(head) ? 1 : -1;
					if (first) {
						lampPair(quads, view, camera, pose, front * (halfLength + LAMP_OUT), front, halfWidth, HEAD_RGB, carDark != null && carDark[car]);
					}
					if (last) {
						// a one-car train: its tail is the end away from the head
						lampPair(quads, view, camera, pose, -front * (halfLength + LAMP_OUT), -front, halfWidth, TAIL_RGB, carDark != null && carDark[car]);
					}
				}
			}
		}
		dark.keySet().retainAll(seen);
		if (quads != null && consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	/** Two lamps on one end of a car, at car z {@code endZ}, facing out along {@code facing} (+1 or -1); halos after dark. */
	private static void lampPair(VertexConsumer quads, Matrix4f view, Vec3d camera, PositionAndRotation pose, double endZ, double facing, double halfWidth, int rgb, boolean darkOut) {
		final double x = Math.max(0.1, halfWidth - LAMP_IN_FROM_SIDE);
		for (final double side : new double[]{-1, 1}) {
			quad(quads, view, camera, pose, side * x, LAMP_HEIGHT, endZ, 0, 0, facing, 1, 0, 0, LAMP_HALF_HEIGHT, LAMP_HALF_WIDTH, rgb, 0xFF);
			if (darkOut) {
				quad(quads, view, camera, pose, side * x, LAMP_HEIGHT, endZ + facing * 0.01, 0, 0, facing, 1, 0, 0, HALO_HALF_HEIGHT, HALO_HALF_WIDTH, rgb, HALO_ALPHA);
			}
		}
	}

	/**
	 * A flat rectangle in the car's coordinates, drawn from both sides: centred at (x, y, z), lying across {@code (ax, ay,
	 * az)} (half size {@code halfA}) and {@code (bx, by, bz)} (half size {@code halfB}); the normal is only for reading.
	 */
	private static void quad(VertexConsumer quads, Matrix4f view, Vec3d camera, PositionAndRotation pose, double x, double y, double z,
							 double nx, double ny, double nz, double ax, double ay, double az, double halfA, double halfB, int rgb, int alpha) {
		// the second axis is the normal crossed with the first, so the rectangle lies in the plane facing the normal
		final double bx = ny * az - nz * ay;
		final double by = nz * ax - nx * az;
		final double bz = nx * ay - ny * ax;
		final float[] corners = new float[12];
		final int[][] signs = {{-1, -1}, {-1, 1}, {1, 1}, {1, -1}};
		for (int i = 0; i < 4; i++) {
			final Vector corner = world(pose, x + ax * halfA * signs[i][0] + bx * halfB * signs[i][1], y + ay * halfA * signs[i][0] + by * halfB * signs[i][1],
					z + az * halfA * signs[i][0] + bz * halfB * signs[i][1]);
			corners[i * 3] = (float) (corner.x - camera.x);
			corners[i * 3 + 1] = (float) (corner.y - camera.y);
			corners[i * 3 + 2] = (float) (corner.z - camera.z);
		}
		final int r = (rgb >> 16) & 0xFF;
		final int g = (rgb >> 8) & 0xFF;
		final int b = rgb & 0xFF;
		for (final int i : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) {
			quads.vertex(view, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).color(r, g, b, alpha).light(LIGHT).next();
		}
	}

	/** Which cars of the train are dark enough to glow: night, or little sky above them (a tunnel, a covered station). */
	private boolean[] dark(long id, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, ClientWorld world,
						   long now) {
		final Dark cached = dark.get(id);
		if (cached != null && cached.cars().length == cars.size() && now - cached.millis() <= DARK_REFRESH_MILLIS) {
			return cached.cars();
		}
		final boolean[] read = new boolean[cars.size()];
		final int timeDarkness = world.getAmbientDarkness();
		for (int car = 0; car < cars.size(); car++) {
			final PositionAndRotation pose = pose(cars.get(car));
			if (pose == null) {
				continue;
			}
			final BlockPos pos = BlockPos.ofFloored(pose.position.x, pose.position.y + 2, pose.position.z);
			read[car] = world.getLightLevel(LightType.SKY, pos) - timeDarkness <= DARK_SKY;
		}
		dark.put(id, new Dark(read, now));
		return read;
	}

	@Nullable
	private static PositionAndRotation pose(ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car) {
		final ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>> bogies = car.right();
		if (bogies == null || bogies.isEmpty() || bogies.size() > 2) {
			return null;
		}
		final ObjectArrayList<PositionAndRotation> bogiePoses = new ObjectArrayList<>(bogies.size());
		for (final ObjectObjectImmutablePair<Vector, Vector> bogie : bogies) {
			if (bogie.left() == null || bogie.right() == null) {
				return null;
			}
			bogiePoses.add(new PositionAndRotation(bogie.left(), bogie.right(), true));
		}
		return new PositionAndRotation(bogiePoses, car.left(), true);
	}

	/** A point in the car's coordinates, in the world: MTR's own car transform (pitch, then yaw, then the car's position). */
	private static Vector world(PositionAndRotation pose, double x, double y, double z) {
		return new Vector(x, y, z).rotateX(pose.pitch).rotateY(pose.yaw).add(pose.position);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.TRAIN_LIGHTS);
		try {
			if (json.has("lamps")) {
				lamps = json.get("lamps").getAsBoolean();
			}
			if (json.has("cabin")) {
				cabin = json.get("cabin").getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad train_lights setting", e);
		}
	}

	private static void save() {
		final JsonObject json = new JsonObject();
		json.addProperty("lamps", lamps);
		json.addProperty("cabin", cabin);
		AureliaSettings.put(AureliaSettings.TRAIN_LIGHTS, json);
	}
}
