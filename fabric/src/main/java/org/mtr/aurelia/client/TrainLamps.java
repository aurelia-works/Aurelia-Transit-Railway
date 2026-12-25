package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.road.fabric.client.compat.IrisCompat;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.Box;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;
import org.mtr.mod.resource.PartCondition;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.resource.VehicleResourceCache;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lights on trains near the camera: a soft glow after dark round each train model's own lit head and tail lamps (the lamps
 * themselves are part of the model; {@link LampSpots} reads where they are); and a warm ceiling strip in
 * every car that glows at night and in tunnels (low sky light at the car) and is off in daylight. The strip is for people
 * looking in: from inside the train it would hide the ceiling and its own lights, so it is not drawn there. Glow only: flat lit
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
	/** The lamps' glow is full at this light and gone at {@link #GLOW_NO_LIGHT}, so it comes up through dusk. */
	private static final int GLOW_FULL_LIGHT = 5;
	private static final int GLOW_NO_LIGHT = 13;

	/** The glow round a lamp after dark: this many times the lamp's own radius, plus a fixed part so small lamps show too. */
	private static final double GLOW_SCALE = 2.2;
	private static final double GLOW_EXTRA = 0.16;
	/** The glow stands this far in front of the lamp, towards the camera, so the train's skin does not cut through it. */
	private static final double GLOW_LIFT = 0.25;
	private static final int GLOW_ALPHA = 0xB0;
	private static final int HEAD_RGB = 0xFFF4E0;
	private static final int TAIL_RGB = 0xFF2010;
	private static final Identifier GLOW_TEXTURE = new Identifier("aurelia", "textures/effect/lamp_glow.png");
	private static final int MAX_CACHED_CARS = 512;
	/** How often a car without lamps is read again. */
	private static final long SPOTLESS_REFRESH_MILLIS = 2000;

	/** The ceiling strip: this high above the rail, this wide, stopping this short of each end of the car. */
	private static final double CABIN_HEIGHT = 3.0;
	private static final double CABIN_HALF_WIDTH = 0.22;
	private static final double CABIN_END_GAP = 0.8;
	/** At the front and the back of the train the strip ends this far past the last doorway, so it stays out of the driver's windscreen. */
	private static final double CABIN_PAST_DOOR = 1;
	/** The same end when the doorways are not known: this far from the end of the car. */
	private static final double CABIN_CAB_GAP = 5;
	private static final int CABIN_RGB = 0xFFF0D0;
	private static final int CABIN_ALPHA = 0xF0;
	/** A car's inside reaches this high above the rail, and this far past its ends into the gangway. */
	private static final double CAR_HEIGHT = 4;
	private static final double COUPLING = 0.5;

	private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;

	private static boolean loaded;
	private static boolean lamps = true;
	private static boolean cabin = true;

	private final Map<Long, Dark> dark = new HashMap<>();

	private final Map<String, List<LampSpots.Spot>> spots = new HashMap<>();
	/** When cars without lamps were last read: their models may still be loading, or have no lamps at all. */
	private final Map<String, Long> spotless = new HashMap<>();

	/** A lit lamp in the world: where it is and which way its end of the train faces, and how strong its glow is (0 to 1). */
	private record Glow(Vector position, Vector outward, LampSpots.Spot spot, double strength) {
	}

	/** The sky light left at each car of a train, read at most every {@link #DARK_REFRESH_MILLIS}. */
	private record Dark(int[] cars, long millis) {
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
		final List<Glow> glows = new ArrayList<>();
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
			final int[] carLight = light(vehicle.getId(), cars, world, now);
			final boolean cabinGlow = cabin() && !inside(cars, cameraVector);
			for (int car = 0; car < cars.size(); car++) {
				final boolean first = car == 0;
				final boolean last = car == cars.size() - 1;
				final boolean glowInside = cabinGlow && carLight[car] <= DARK_SKY;
				final double lampStrength = lamps() && (first || last) ? Math.min(1, (GLOW_NO_LIGHT - carLight[car]) / (double) (GLOW_NO_LIGHT - GLOW_FULL_LIGHT)) : 0;
				if (!glowInside && lampStrength <= 0) {
					continue;
				}
				final PositionAndRotation pose = pose(cars.get(car));
				if (pose == null || pose.position.distanceTo(cameraVector) > DRAW_DISTANCE) {
					continue;
				}
				if (glowInside && quads == null) {
					quads = consumers.getBuffer(RenderLayer.getTextBackground());
				}
				final VehicleCar vehicleCar = cars.get(car).left();
				final double halfLength = vehicleCar.getLength() / 2;
				if (glowInside) {
					final double[] ends = {CABIN_END_GAP - halfLength, halfLength - CABIN_END_GAP};
					if (first || last) {
						keepOutOfCab(ends, vehicle, vehicleCar, car, cars.size(), halfLength);
					}
					if (ends[1] > ends[0]) {
						quad(quads, view, camera, pose, 0, CABIN_HEIGHT, (ends[0] + ends[1]) / 2, 0, 1, 0, 1, 0, 0, CABIN_HALF_WIDTH, (ends[1] - ends[0]) / 2, CABIN_RGB, CABIN_ALPHA);
					}
				}
				if (lampStrength > 0) {
					for (final LampSpots.Spot spot : spots(vehicle, vehicleCar, car, cars.size())) {
						if (VehicleResource.matchesCondition(vehicle, spot.forwards() ? PartCondition.ON_ROUTE_FORWARDS : PartCondition.ON_ROUTE_BACKWARDS, true)) {
							glows.add(new Glow(world(pose, spot.x(), spot.y(), spot.z()), new Vector(0, 0, Math.signum(spot.z())).rotateX(pose.pitch).rotateY(pose.yaw), spot, lampStrength));
						}
					}
				}
			}
		}
		dark.keySet().retainAll(seen);
		if (!glows.isEmpty()) {
			final VertexConsumer glowQuads = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(GLOW_TEXTURE));
			final Vector3f up = context.camera().getVerticalPlane();
			final Vector3f right = context.camera().getHorizontalPlane().cross(up, new Vector3f());
			glows.forEach(glow -> glow(glowQuads, view, camera, right, up, glow));
		}
		if ((quads != null || !glows.isEmpty()) && consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	/** Whether the camera is in one of the train's cars. */
	private static boolean inside(ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, Vector camera) {
		for (final ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car : cars) {
			final PositionAndRotation pose = pose(car);
			if (pose == null) {
				continue;
			}
			final Vector eye = new Vector(camera.x - pose.position.x, camera.y - pose.position.y, camera.z - pose.position.z).rotateY(-pose.yaw).rotateX(-pose.pitch);
			if (Math.abs(eye.x) <= car.left().getWidth() / 2 && Math.abs(eye.z) <= car.left().getLength() / 2 + COUPLING && eye.y >= 0 && eye.y <= CAR_HEIGHT) {
				return true;
			}
		}
		return false;
	}

	/** A soft round glow that always faces the camera and fades out when the lamp points away from it. */
	private static void glow(VertexConsumer glowQuads, Matrix4f view, Vec3d camera, Vector3f right, Vector3f up, Glow glow) {
		final double dx = camera.x - glow.position().x;
		final double dy = camera.y - glow.position().y;
		final double dz = camera.z - glow.position().z;
		final double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 0.5) {
			return;
		}
		final double towards = (dx * glow.outward().x + dy * glow.outward().y + dz * glow.outward().z) / distance;
		final int alpha = (int) Math.round(GLOW_ALPHA * glow.strength() * Math.max(0, Math.min(1, towards * 1.6 + 0.1)));
		if (alpha <= 0) {
			return;
		}
		final double lift = Math.min(GLOW_LIFT, distance / 2) / distance;
		final float x = (float) (dx * lift - dx);
		final float y = (float) (dy * lift - dy);
		final float z = (float) (dz * lift - dz);
		final float size = (float) (glow.spot().radius() * GLOW_SCALE + GLOW_EXTRA);
		final int rgb = glow.spot().head() ? HEAD_RGB : TAIL_RGB;
		for (int i = 0; i < 4; i++) {
			final float a = i == 1 || i == 2 ? size : -size;
			final float b = i >= 2 ? size : -size;
			glowQuads.vertex(view, x + right.x * a + up.x * b, y + right.y * a + up.y * b, z + right.z * a + up.z * b).color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha)
					.texture(a > 0 ? 1 : 0, b > 0 ? 0 : 1).overlay(OverlayTexture.DEFAULT_UV).light(LIGHT).normal(0, 1, 0).next();
		}
	}

	/** Cuts the ceiling strip off behind the driver's cab: the front (-z) of the first car and the back of the last one. */
	private static void keepOutOfCab(double[] ends, VehicleExtension vehicle, VehicleCar vehicleCar, int car, int totalCars, double halfLength) {
		final VehicleResource[] resource = {null};
		CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), vehicleCar.getVehicleId(), details -> resource[0] = details.left());
		final VehicleResourceCache cache = resource[0] == null ? null : resource[0].getCachedVehicleResource(car, totalCars, false);
		double front = CABIN_CAB_GAP - halfLength;
		double back = halfLength - CABIN_CAB_GAP;
		if (cache != null && !cache.doorways.isEmpty()) {
			front = halfLength;
			back = -halfLength;
			for (final Box doorway : cache.doorways) {
				front = Math.min(front, doorway.getMinZMapped() - CABIN_PAST_DOOR);
				back = Math.max(back, doorway.getMaxZMapped() + CABIN_PAST_DOOR);
			}
		}
		if (car == 0) {
			ends[0] = Math.max(ends[0], front);
		}
		if (car == totalCars - 1) {
			ends[1] = Math.min(ends[1], back);
		}
	}

	/** The car's own lamps. Not kept while the car's models are still loading, so they are read again a little later. */
	private List<LampSpots.Spot> spots(VehicleExtension vehicle, VehicleCar vehicleCar, int car, int totalCars) {
		final VehicleResource[] resource = {null};
		CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), vehicleCar.getVehicleId(), details -> resource[0] = details.left());
		if (resource[0] == null) {
			return List.of();
		}
		final String key = System.identityHashCode(resource[0]) + "|" + car + "|" + totalCars;
		final List<LampSpots.Spot> cached = spots.get(key);
		if (cached != null) {
			return cached;
		}
		final long now = System.currentTimeMillis();
		if (now - spotless.getOrDefault(key, 0L) < SPOTLESS_REFRESH_MILLIS) {
			return List.of();
		}
		final LampSpots.Builder builder = new LampSpots.Builder();
		resource[0].iterateModels(car, totalCars, (index, model) -> model.modelProperties.iterateParts(part -> part.aureliaLampPlacements(builder)));
		final List<LampSpots.Spot> read = builder.build();
		if (!read.isEmpty()) {
			if (spots.size() >= MAX_CACHED_CARS) {
				spots.clear();
			}
			spots.put(key, read);
			spotless.remove(key);
		} else {
			if (spotless.size() >= MAX_CACHED_CARS) {
				spotless.clear();
			}
			spotless.put(key, now);
		}
		return read;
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

	/** The sky light left at each car: low at night and where there is little sky above (a tunnel, a covered station). */
	private int[] light(long id, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, ClientWorld world,
						   long now) {
		final Dark cached = dark.get(id);
		if (cached != null && cached.cars().length == cars.size() && now - cached.millis() <= DARK_REFRESH_MILLIS) {
			return cached.cars();
		}
		final int[] read = new int[cars.size()];
		final int timeDarkness = timeDarkness(world);
		for (int car = 0; car < cars.size(); car++) {
			final PositionAndRotation pose = pose(cars.get(car));
			if (pose == null) {
				read[car] = 15;
				continue;
			}
			final BlockPos pos = BlockPos.ofFloored(pose.position.x, pose.position.y + 2, pose.position.z);
			read[car] = world.getLightLevel(LightType.SKY, pos) - timeDarkness;
		}
		dark.put(id, new Dark(read, now));
		return read;
	}

	/** Minecraft's own sum for the sky's darkness (0 by day, 11 at midnight). The client's copy of that value is only set when a world is joined. */
	private static int timeDarkness(ClientWorld world) {
		final double rain = 1 - world.getRainGradient(1) * 5 / 16;
		final double thunder = 1 - world.getThunderGradient(1) * 5 / 16;
		final double sun = 0.5 + 2 * Math.max(-0.25, Math.min(0.25, Math.cos(world.getSkyAngle(1) * Math.PI * 2)));
		return (int) ((1 - sun * rain * thunder) * 11);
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
