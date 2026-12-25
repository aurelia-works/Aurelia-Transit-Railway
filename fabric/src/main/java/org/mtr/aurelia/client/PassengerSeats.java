package org.mtr.aurelia.client;

import org.mtr.aurelia.ride.SeatSpots;
import org.mtr.core.data.PathData;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.Box;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.resource.VehicleResourceCache;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the drawn riders of a car need: the car's seats ({@link RideSeats}, the same ones players sit in) that no player holds
 * and nobody booked, the car's doorways, and where the car is now. Also how near the train is to its next stop, or how long since
 * it left the last one, for riders getting off ({@link PassengerMotion#leave}).
 */
public final class PassengerSeats {

	/**
	 * Seats taken by a booking (brief 11 sets this); drawn riders leave them free. Never null.
	 */
	public static Booked booked = (vehicleId, car, seat) -> false;

	/** A doorway this far in from the car's side is where people wait to get off. */
	private static final double DOOR_INSET = 0.45;
	/** With no doorways in the model, people wait this far out from the middle, a quarter from each end. */
	private static final double FALLBACK_DOOR_SIDE = 0.8;
	/** A train this slow at its stopping point has stopped there. */
	private static final double STOPPED_SPEED = 1.0E-4;
	/** And its front within this many blocks of the stopping point. */
	private static final double AT_STOP = 2;
	private static final int CACHE_MAX = 64;
	/** Half a seated person across the elbows. */
	private static final double HALF_ELBOWS = 0.45;

	private static final Map<String, double[]> DOORWAYS = new HashMap<>();
	/** When each train was last seen standing at a stop. */
	private static final Map<Long, Long> LAST_STOPPED = new HashMap<>();

	private PassengerSeats() {
	}

	/**
	 * The car as it is this frame, or {@code null} while its bogies are not placed.
	 */
	@Nullable
	public static Car car(VehicleExtension vehicle, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, int car) {
		final PositionAndRotation transform = RideSeats.carTransform(cars.get(car));
		if (transform == null) {
			return null;
		}
		final VehicleCar vehicleCar = cars.get(car).left();
		final List<SeatSpots.Spot> spots = RideSeats.spots(vehicle, vehicleCar, car, cars.size());
		final boolean[] usable = new boolean[spots.size()];
		final Booked bookedNow = booked;
		for (int seat = 0; seat < usable.length; seat++) {
			usable[seat] = !RideSeats.held(vehicle.getId(), car, spots.get(seat).index()) && !bookedNow.booked(vehicle.getId(), car, spots.get(seat).index());
		}
		return new Car(spots, usable, doorways(vehicle, vehicleCar, car, cars.size()), transform.position.x, transform.position.y, transform.position.z, transform.yaw);
	}

	/**
	 * How long until the train stands at its next stop (0 while it stands there), or, once it has left, how long since; the
	 * smaller of the two, and whether it is the time since leaving. {@link Long#MAX_VALUE} when neither is close.
	 */
	public static Timing timing(VehicleExtension vehicle, long now) {
		final long toStop = millisToStop(vehicle);
		if (toStop == 0) {
			if (LAST_STOPPED.size() > 512) {
				LAST_STOPPED.clear();
			}
			LAST_STOPPED.put(vehicle.getId(), now);
		}
		final Long stopped = LAST_STOPPED.get(vehicle.getId());
		final long sinceStop = stopped == null || toStop == 0 ? Long.MAX_VALUE : now - stopped;
		return sinceStop < toStop ? new Timing(sinceStop, true) : new Timing(toStop, false);
	}

	/**
	 * Milliseconds until the front reaches the next stop at the current speed, 0 when standing there, or {@link Long#MAX_VALUE}.
	 */
	private static long millisToStop(VehicleExtension vehicle) {
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		if (path.isEmpty() || !vehicle.getIsOnRoute()) {
			return Long.MAX_VALUE;
		}
		final double head = vehicle.getRailProgress();
		final double speed = vehicle.getSpeed();
		final double reach = speed * (PassengerMotion.STAND_LEAD_MILLIS + PassengerMotion.STAGGER_MILLIS) + AT_STOP;
		for (int i = Math.max(0, Utilities.getIndexFromConditionalList(path, head)); i < path.size(); i++) {
			final PathData pathData = path.get(i);
			if (pathData.getStartDistance() > head + reach) {
				break;
			}
			if (pathData.getSavedRailBaseId() == 0 || pathData.getEndDistance() < head - AT_STOP) {
				continue;
			}
			final double remaining = Math.max(0, pathData.getEndDistance() - head);
			if (remaining <= AT_STOP && speed <= STOPPED_SPEED) {
				return 0;
			}
			return speed <= STOPPED_SPEED ? Long.MAX_VALUE : Math.round(remaining / speed);
		}
		return Long.MAX_VALUE;
	}

	/**
	 * Each doorway's middle as x, z in the car's coordinates, moved in from the side; two each side when the model has none.
	 */
	private static double[] doorways(VehicleExtension vehicle, VehicleCar vehicleCar, int car, int totalCars) {
		final VehicleResource[] resource = {null};
		CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), vehicleCar.getVehicleId(), details -> resource[0] = details.left());
		final String key = resource[0] == null ? null : System.identityHashCode(resource[0]) + "|" + vehicleCar.getVehicleId() + "|" + car + "|" + totalCars;
		final double[] cached = key == null ? null : DOORWAYS.get(key);
		if (cached != null) {
			return cached;
		}
		final DoubleArrayList found = new DoubleArrayList();
		final VehicleResourceCache cache = resource[0] == null ? null : resource[0].getCachedVehicleResource(car, totalCars, false);
		if (cache != null) {
			for (final Box doorway : cache.doorways) {
				final double across = (doorway.getMinXMapped() + doorway.getMaxXMapped()) / 2;
				found.add(across - Math.signum(across) * DOOR_INSET);
				found.add((doorway.getMinZMapped() + doorway.getMaxZMapped()) / 2);
			}
		}
		if (found.isEmpty()) {
			final double quarter = vehicleCar.getLength() / 4;
			for (final double along : new double[]{-quarter, quarter}) {
				found.add(FALLBACK_DOOR_SIDE);
				found.add(along);
				found.add(-FALLBACK_DOOR_SIDE);
				found.add(along);
			}
		}
		final double[] doorways = found.toDoubleArray();
		// Kept only once the model is in, so a car seen while loading is read again
		if (cache != null) {
			if (DOORWAYS.size() >= CACHE_MAX) {
				DOORWAYS.clear();
			}
			DOORWAYS.put(key, doorways);
		}
		return doorways;
	}

	@FunctionalInterface
	public interface Booked {
		boolean booked(long vehicleId, int car, int seat);
	}

	public record Timing(long millis, boolean sinceLeaving) {
	}

	/**
	 * @param usable    for each of {@code spots}, whether a drawn rider may sit there
	 * @param doorways  x, z pairs in car coordinates
	 */
	public record Car(List<SeatSpots.Spot> spots, boolean[] usable, double[] doorways, double x, double y, double z, double yaw) {

		/**
		 * Where someone sits across the car: a seat by the window is nearer the wall than elbows are wide, so they sit in a
		 * little, with elbows no farther out than the car's outermost seat.
		 */
		public double sittingX(SeatSpots.Spot spot) {
			if (spot.facingZ() == 0) {
				return spot.x();
			}
			double outermost = 0;
			for (final SeatSpots.Spot other : spots) {
				outermost = Math.max(outermost, Math.max(-other.minX(), other.maxX()));
			}
			final double limit = Math.max(0, outermost - HALF_ELBOWS);
			return Math.max(-limit, Math.min(limit, spot.x()));
		}

		/** A point in car coordinates (+Z towards the back) in the world, written as x, z into {@code out}. */
		public void toWorld(double localX, double localZ, double[] out) {
			final double cos = Math.cos(yaw);
			final double sin = Math.sin(yaw);
			out[0] = x + localX * cos + localZ * sin;
			out[1] = z + localZ * cos - localX * sin;
		}

		/** The world yaw, in degrees as {@link PassengerLook#yawToward} gives it, of a direction in car coordinates. */
		public float yawOf(double localX, double localZ) {
			final double cos = Math.cos(yaw);
			final double sin = Math.sin(yaw);
			return PassengerLook.yawToward(localX * cos + localZ * sin, localZ * cos - localX * sin);
		}
	}
}
