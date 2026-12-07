package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.mtr.aurelia.ride.RidePose;
import org.mtr.aurelia.ride.SeatClaims;
import org.mtr.aurelia.ride.SeatSpots;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;
import org.mtr.mod.resource.VehicleResource;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sitting in a train's own seats. While riding, the free seat the player looks at within {@value #REACH} blocks is the
 * target: the use key or the sit key moves the rider onto it, facing the way the seat faces, in the seated pose. Moving
 * stands them up. The server keeps one rider per seat ({@link SeatClaims}), other players see who sits where, and the
 * drawn passengers leave those seats free. Seats come from the model's seat parts ({@link SeatSpots}); a car with none keeps
 * the sit-anywhere pose of {@link RideClient}.
 */
public final class RideSeats {

	public static final double REACH = 3;
	/** How far off the look line a seat may be and still be the target. */
	private static final double AIM = 0.45;
	/** Drawn passengers stay this far from a held seat. */
	private static final double PASSENGER_CLEAR = 0.7;
	private static final double EYE_HEIGHT = 1.62;
	private static final int CACHE_MAX = 64;

	/** Seat spots per vehicle resource, car and train length. Resources are rebuilt on a reload, so their identity is in the key. */
	private static final Map<String, List<SeatSpots.Spot>> SPOTS = new HashMap<>();
	private static final Map<UUID, Held> OTHERS = new HashMap<>();

	private static long heldVehicle;
	private static int heldCar;
	private static int heldSeat = SeatClaims.NONE;
	@Nullable
	private static Target target;

	private RideSeats() {
	}

	public static void register() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			OTHERS.clear();
			SPOTS.clear();
			heldSeat = SeatClaims.NONE;
			target = null;
		});
		ClientTickEvents.START_CLIENT_TICK.register(RideSeats::tick);
		WorldRenderEvents.BEFORE_DEBUG_RENDER.register(RideSeats::renderHighlight);
	}

	public static boolean inSeat() {
		return heldSeat >= 0;
	}

	public static long heldVehicle() {
		return heldSeat >= 0 ? heldVehicle : 0;
	}

	public static int heldCar() {
		return heldSeat >= 0 ? heldCar : 0;
	}

	public static int heldSeat() {
		return heldSeat;
	}

	/**
	 * Lets go of the seat; the pose that goes to the server next says so.
	 */
	public static void release() {
		if (heldSeat >= 0) {
			heldSeat = SeatClaims.NONE;
			RideClient.sendSoon();
		}
	}

	/**
	 * The sit key: sits in the targeted seat.
	 *
	 * @return {@code false} when no free seat is targeted
	 */
	public static boolean sitInTarget(MinecraftClient client) {
		final Target sitIn = target;
		if (sitIn == null || client.player == null || !VehicleRidingMovement.aureliaSitAt(sitIn.vehicleId, sitIn.car, sitIn.spot.x(), sitIn.spot.z())) {
			return false;
		}
		heldVehicle = sitIn.vehicleId;
		heldCar = sitIn.car;
		heldSeat = sitIn.spot.index();
		target = null;
		RideClient.sitDown();
		// Face the seat's way: the car's yaw turns the seat's own direction into the world's
		final double cos = Math.cos(sitIn.carYaw);
		final double sin = Math.sin(sitIn.carYaw);
		final double worldX = sitIn.spot.facingX() * cos + sitIn.spot.facingZ() * sin;
		final double worldZ = sitIn.spot.facingZ() * cos - sitIn.spot.facingX() * sin;
		final float yaw = (float) Math.toDegrees(Math.atan2(-worldX, worldZ));
		client.player.setYaw(yaw);
		client.player.prevYaw = yaw;
		client.player.setHeadYaw(yaw);
		client.player.setBodyYaw(yaw);
		return true;
	}

	/**
	 * Another player's seat as the server reported it, or for the local player, the server turning a seat down.
	 */
	public static void setOther(UUID uuid, long vehicleId, int car, int seat) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null && client.player.getUuid().equals(uuid)) {
			if (seat == SeatClaims.DENIED && heldSeat >= 0 && heldVehicle == vehicleId && heldCar == car) {
				final boolean reserved = SeatBookingClient.reservedForOther(vehicleId, car, heldSeat);
				heldSeat = SeatClaims.NONE;
				RideClient.standUp();
				client.player.sendMessage(Text.translatable(reserved ? "gui.aurelia.booking.reserved_seat" : "gui.aurelia.riding.seat_taken"), true);
			}
			return;
		}
		if (seat >= 0) {
			OTHERS.put(uuid, new Held(vehicleId, car, seat, System.currentTimeMillis()));
		} else {
			OTHERS.remove(uuid);
		}
	}

	/**
	 * Where players sit in this vehicle, as world x and z pairs, for the drawn passengers to leave free.
	 */
	public static double[] heldSeatsInWorld(VehicleExtension vehicle, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars) {
		final DoubleArrayList positions = new DoubleArrayList();
		if (heldSeat >= 0 && heldVehicle == vehicle.getId()) {
			addWorldPosition(positions, vehicle, cars, heldCar, heldSeat);
		}
		final long now = System.currentTimeMillis();
		for (final Held held : OTHERS.values()) {
			if (held.vehicleId == vehicle.getId() && now - held.millis <= RidePose.Others.EXPIRE_MILLIS) {
				addWorldPosition(positions, vehicle, cars, held.car, held.seat);
			}
		}
		return positions.toDoubleArray();
	}

	public static boolean nearHeldSeat(double[] heldSeats, double x, double z) {
		for (int i = 0; i + 1 < heldSeats.length; i += 2) {
			if (Math.abs(heldSeats[i] - x) < PASSENGER_CLEAR && Math.abs(heldSeats[i + 1] - z) < PASSENGER_CLEAR) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftClient client) {
		target = null;
		final long vehicleId = VehicleRidingMovement.aureliaRidingVehicleId();
		final double[] riding = VehicleRidingMovement.aureliaRidingSpot();
		if (client.player == null || !RideClient.sitInSeats() || vehicleId == 0 || riding == null) {
			if (!VehicleRidingMovement.isRidingAnyVehicle() || !RideClient.sitInSeats()) {
				release();
			}
			return;
		}
		final int car = (int) riding[0];
		if (heldSeat >= 0) {
			if (heldVehicle != vehicleId || heldCar != car) {
				release();
			} else if (client.options.forwardKey.isPressed() || client.options.backKey.isPressed() || client.options.leftKey.isPressed() || client.options.rightKey.isPressed() || client.options.jumpKey.isPressed()) {
				RideClient.standUp();
				release();
			}
			return;
		}

		final VehicleExtension vehicle = findVehicle(vehicleId);
		if (vehicle == null) {
			return;
		}
		final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars = vehicle.getVehicleCarsAndPositions();
		if (car < 0 || car >= cars.size()) {
			return;
		}
		final PositionAndRotation carTransform = carTransform(cars.get(car));
		final List<SeatSpots.Spot> spots = spots(vehicle, cars.get(car).left(), car, cars.size());
		if (carTransform == null || spots.isEmpty()) {
			return;
		}

		// The eye and the look direction in car coordinates
		final double eyeX = riding[1];
		final double eyeY = riding[2] + EYE_HEIGHT - (RideClient.isSitting(client.player.getUuid()) ? RideClient.sitDrop() : 0);
		final double eyeZ = riding[3];
		final Vec3d look = client.player.getRotationVec(1);
		final double cos = Math.cos(carTransform.yaw);
		final double sin = Math.sin(carTransform.yaw);
		final double lookX = look.x * cos - look.z * sin;
		final double lookY = look.y;
		final double lookZ = look.z * cos + look.x * sin;

		final long now = System.currentTimeMillis();
		SeatSpots.Spot best = null;
		double bestOff = AIM;
		for (final SeatSpots.Spot spot : spots) {
			final double toX = spot.x() - eyeX;
			final double toY = spot.middleY() - eyeY;
			final double toZ = spot.z() - eyeZ;
			final double along = toX * lookX + toY * lookY + toZ * lookZ;
			if (along <= 0 || toX * toX + toY * toY + toZ * toZ > REACH * REACH) {
				continue;
			}
			final double offX = toX - along * lookX;
			final double offY = toY - along * lookY;
			final double offZ = toZ - along * lookZ;
			final double off = Math.sqrt(offX * offX + offY * offY + offZ * offZ);
			if (off < bestOff && !heldByOther(vehicleId, car, spot.index(), now)) {
				best = spot;
				bestOff = off;
			}
		}
		if (best == null) {
			return;
		}
		target = new Target(vehicleId, car, best, carTransform.yaw, carTransform.pitch, riding[1], riding[2], riding[3]);

		boolean use = false;
		while (client.options.useKey.wasPressed()) {
			use = true;
		}
		if (use) {
			sitInTarget(client);
		}
	}

	/**
	 * Whether a player, this one or another, sits in that seat.
	 */
	static boolean held(long vehicleId, int car, int seat) {
		return heldSeat == seat && heldVehicle == vehicleId && heldCar == car || heldByOther(vehicleId, car, seat, System.currentTimeMillis());
	}

	private static boolean heldByOther(long vehicleId, int car, int seat, long now) {
		for (final Held held : OTHERS.values()) {
			if (held.vehicleId == vehicleId && held.car == car && held.seat == seat && now - held.millis <= RidePose.Others.EXPIRE_MILLIS) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Outlines the targeted seat, turned with the car around the rider.
	 */
	private static void renderHighlight(WorldRenderContext context) {
		final Target outline = target;
		final MinecraftClient client = MinecraftClient.getInstance();
		if (outline == null || !RideClient.seatHighlight() || client.player == null || context.consumers() == null || context.matrixStack() == null || context.camera() == null) {
			return;
		}
		final Vec3d player = client.player.getLerpedPos(context.tickDelta());
		final Vec3d camera = context.camera().getPos();
		final SeatSpots.Spot spot = outline.spot;
		final double[][] corners = new double[8][];
		for (int i = 0; i < 8; i++) {
			corners[i] = toWorld(outline, (i & 1) == 0 ? spot.minX() : spot.maxX(), (i & 2) == 0 ? spot.minY() : spot.maxY(), (i & 4) == 0 ? spot.minZ() : spot.maxZ(), player.x - camera.x, player.y - camera.y, player.z - camera.z);
		}
		final MatrixStack.Entry entry = context.matrixStack().peek();
		final Matrix4f position = entry.getPositionMatrix();
		final Matrix3f normal = entry.getNormalMatrix();
		final VertexConsumer consumer = context.consumers().getBuffer(RenderLayer.getLines());
		for (int i = 0; i < 8; i++) {
			for (int bit = 1; bit < 8; bit <<= 1) {
				if ((i & bit) == 0) {
					line(consumer, position, normal, corners[i], corners[i | bit]);
				}
			}
		}
	}

	private static double[] toWorld(Target target, double x, double y, double z, double originX, double originY, double originZ) {
		final double relativeX = x - target.playerX;
		final double relativeY = y - target.playerY;
		final double relativeZ = z - target.playerZ;
		// Pitch about X, then yaw about Y, as the car is turned
		final double pitchCos = Math.cos(target.carPitch);
		final double pitchSin = Math.sin(target.carPitch);
		final double pitchedY = relativeY * pitchCos - relativeZ * pitchSin;
		final double pitchedZ = relativeZ * pitchCos + relativeY * pitchSin;
		final double cos = Math.cos(target.carYaw);
		final double sin = Math.sin(target.carYaw);
		return new double[]{originX + relativeX * cos + pitchedZ * sin, originY + pitchedY, originZ + pitchedZ * cos - relativeX * sin};
	}

	private static void line(VertexConsumer consumer, Matrix4f position, Matrix3f normal, double[] from, double[] to) {
		final float dx = (float) (to[0] - from[0]);
		final float dy = (float) (to[1] - from[1]);
		final float dz = (float) (to[2] - from[2]);
		final float length = Math.max(1.0E-4F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
		consumer.vertex(position, (float) from[0], (float) from[1], (float) from[2]).color(1F, 1F, 1F, 0.9F).normal(normal, dx / length, dy / length, dz / length).next();
		consumer.vertex(position, (float) to[0], (float) to[1], (float) to[2]).color(1F, 1F, 1F, 0.9F).normal(normal, dx / length, dy / length, dz / length).next();
	}

	private static void addWorldPosition(DoubleArrayList positions, VehicleExtension vehicle, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, int car, int seat) {
		if (car < 0 || car >= cars.size()) {
			return;
		}
		final List<SeatSpots.Spot> spots = spots(vehicle, cars.get(car).left(), car, cars.size());
		final PositionAndRotation carTransform = carTransform(cars.get(car));
		if (seat >= spots.size() || carTransform == null) {
			return;
		}
		final SeatSpots.Spot spot = spots.get(seat);
		final double cos = Math.cos(carTransform.yaw);
		final double sin = Math.sin(carTransform.yaw);
		positions.add(carTransform.position.x + spot.x() * cos + spot.z() * sin);
		positions.add(carTransform.position.z + spot.z() * cos - spot.x() * sin);
	}

	@Nullable
	private static VehicleExtension findVehicle(long vehicleId) {
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (vehicle.getId() == vehicleId) {
				return vehicle;
			}
		}
		return null;
	}

	/**
	 * The car's position and turn, worked out from its bogies as the renderer does.
	 */
	@Nullable
	static PositionAndRotation carTransform(ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car) {
		final ObjectArrayList<PositionAndRotation> bogies = new ObjectArrayList<>();
		for (final ObjectObjectImmutablePair<Vector, Vector> bogie : car.right()) {
			if (bogie.left() == null || bogie.right() == null) {
				return null;
			}
			bogies.add(new PositionAndRotation(bogie.left(), bogie.right(), true));
		}
		return bogies.isEmpty() ? null : new PositionAndRotation(bogies, car.left(), false);
	}

	/**
	 * The car's seat spots. Not kept while the car's models are still loading, so they are read again once they are in.
	 */
	static List<SeatSpots.Spot> spots(VehicleExtension vehicle, VehicleCar vehicleCar, int car, int totalCars) {
		final VehicleResource[] resource = {null};
		CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), vehicleCar.getVehicleId(), details -> resource[0] = details.left());
		if (resource[0] == null) {
			return List.of();
		}
		final String key = System.identityHashCode(resource[0]) + "|" + vehicleCar.getVehicleId() + "|" + car + "|" + totalCars;
		final List<SeatSpots.Spot> cached = SPOTS.get(key);
		if (cached != null) {
			return cached;
		}
		final SeatSpots.Builder builder = new SeatSpots.Builder();
		final int[] models = {0};
		resource[0].iterateModels(car, totalCars, (index, model) -> {
			models[0]++;
			model.modelProperties.iterateParts(part -> part.aureliaSeatPlacements(builder));
		});
		if (models[0] == 0) {
			return List.of();
		}
		if (SPOTS.size() >= CACHE_MAX) {
			SPOTS.clear();
		}
		final List<SeatSpots.Spot> spots = builder.build();
		SPOTS.put(key, spots);
		return spots;
	}

	private record Held(long vehicleId, int car, int seat, long millis) {
	}

	private record Target(long vehicleId, int car, SeatSpots.Spot spot, double carYaw, double carPitch, double playerX, double playerY, double playerZ) {
	}
}
