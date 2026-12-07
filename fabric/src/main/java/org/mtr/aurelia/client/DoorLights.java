package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;

import java.util.ArrayList;
import java.util.List;

/**
 * Orange lights over each door that flash while a train's doors are about to close and closing ({@link DoorWarnings}):
 * one above the door outside, for people on the platform, and one at the top of the doorway inside. Flat lit strips at
 * the train's own doorways ({@link TrainDoorPlaces}); only trains whose warning is running are drawn.
 */
public final class DoorLights {

	private static final double DRAW_DISTANCE = 48;
	/** Half the length and half the height of a light, in blocks. */
	private static final double HALF_LENGTH = 0.2;
	private static final double HALF_HEIGHT = 0.04;
	/** How far a light stands off the car's side, so it is not hidden in the wall. */
	private static final double OFF_WALL = 0.03;
	/** The outside light's middle above the doorway's top, and the inside one's below it. */
	private static final double OUTSIDE_ABOVE = 0.12;
	private static final double INSIDE_BELOW = 0.06;
	private static final int ORANGE_R = 0xFF;
	private static final int ORANGE_G = 0x8C;
	private static final int ORANGE_B = 0x00;
	private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;

	private final TrainDoorPlaces doors = new TrainDoorPlaces();

	private DoorLights() {
	}

	public static void register() {
		final DoorLights lights = new DoorLights();
		WorldRenderEvents.BEFORE_DEBUG_RENDER.register(lights::render);
	}

	private void render(WorldRenderContext context) {
		if (!DoorWarnings.lights() || context.consumers() == null || context.camera() == null || context.matrixStack() == null) {
			doors.clear();
			return;
		}
		final long now = System.currentTimeMillis();
		final Vec3d camera = context.camera().getPos();
		final Vector cameraVector = new Vector(camera.x, camera.y, camera.z);
		final Matrix4f view = context.matrixStack().peek().getPositionMatrix();
		final VertexConsumerProvider consumers = context.consumers();
		final List<Long> seen = new ArrayList<>();
		VertexConsumer quads = null;
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (DoorWarnings.phase(vehicle.getId()) == org.mtr.aurelia.doors.DoorWarning.Phase.NONE) {
				continue;
			}
			seen.add(vehicle.getId());
			if (!DoorWarnings.lit(vehicle.getId(), now)) {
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
			final double[][] trainDoors = doors.doors(vehicle, cars, now);
			for (int car = 0; car < cars.size() && car < trainDoors.length; car++) {
				final double[] places = trainDoors[car];
				if (places.length == 0) {
					continue;
				}
				final PositionAndRotation pose = TrainDoorPlaces.pose(cars.get(car));
				if (pose == null || pose.position.distanceTo(cameraVector) > DRAW_DISTANCE) {
					continue;
				}
				if (quads == null) {
					quads = consumers.getBuffer(RenderLayer.getTextBackground());
				}
				final Vector along = TrainDoorPlaces.direction(pose, 0, 0, 1);
				final Vector up = TrainDoorPlaces.direction(pose, 0, 1, 0);
				for (int i = 0; i < places.length; i += TrainDoorPlaces.STRIDE) {
					final double inner = places[i];
					final double outer = places[i + 1];
					final double side = Math.signum(outer);
					final double top = places[i + 3];
					final double z = places[i + 4];
					light(quads, view, TrainDoorPlaces.world(pose, outer + side * OFF_WALL, top + OUTSIDE_ABOVE, z), along, up, camera);
					light(quads, view, TrainDoorPlaces.world(pose, inner - side * OFF_WALL, top - INSIDE_BELOW, z), along, up, camera);
				}
			}
		}
		doors.retain(seen);
		if (quads != null && consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	/** One light: a strip along the car, drawn from both sides. */
	private static void light(VertexConsumer quads, Matrix4f view, Vector centre, Vector along, Vector up, Vec3d camera) {
		final float[] corners = new float[12];
		final double[][] signs = {{-1, -1}, {-1, 1}, {1, 1}, {1, -1}};
		for (int i = 0; i < 4; i++) {
			corners[i * 3] = (float) (centre.x + along.x * HALF_LENGTH * signs[i][0] + up.x * HALF_HEIGHT * signs[i][1] - camera.x);
			corners[i * 3 + 1] = (float) (centre.y + along.y * HALF_LENGTH * signs[i][0] + up.y * HALF_HEIGHT * signs[i][1] - camera.y);
			corners[i * 3 + 2] = (float) (centre.z + along.z * HALF_LENGTH * signs[i][0] + up.z * HALF_HEIGHT * signs[i][1] - camera.z);
		}
		for (final int i : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) {
			quads.vertex(view, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).color(ORANGE_R, ORANGE_G, ORANGE_B, 0xFF).light(LIGHT).next();
		}
	}
}
