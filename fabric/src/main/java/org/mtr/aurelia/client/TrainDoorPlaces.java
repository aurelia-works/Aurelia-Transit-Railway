package org.mtr.aurelia.client;

import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.Box;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;
import org.mtr.mod.resource.VehicleResourceCache;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Where a train's doors are, from its own model's doorways ({@code VehicleResourceCache.doorways}), one entry per door:
 * the leaves of a door count once. Read again at most every {@link #REFRESH_MILLIS} or when the train gains or loses cars,
 * so drawing at doors costs nothing per frame. Used by the train screens and the door lights.
 */
public final class TrainDoorPlaces {

	public static final long REFRESH_MILLIS = 2000;
	/** Numbers per door in {@link #doors}: inner face x, outer face x (both signed by side), floor y, top y, z. */
	public static final int STRIDE = 5;
	/** Doorways closer than this along the car are the leaves of one door. */
	private static final double SAME_DOOR_GAP = 0.6;

	private final Map<Long, Doors> cache = new HashMap<>();

	/**
	 * Each car's doors, in the car's own coordinates: x across, y up, z along the car; {@link #STRIDE} numbers a door.
	 */
	private record Doors(double[][] cars, int carCount, long millis) {
	}

	/** The doors of each of the train's cars, {@link #STRIDE} numbers a door, in the car's coordinates. */
	public double[][] doors(VehicleExtension vehicle, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars,
							long now) {
		final Doors cached = cache.get(vehicle.getId());
		if (cached != null && cached.carCount() == cars.size() && now - cached.millis() <= REFRESH_MILLIS) {
			return cached.cars();
		}
		final double[][] perCar = new double[cars.size()][];
		final List<double[]> boxes = new ArrayList<>();
		for (int car = 0; car < cars.size(); car++) {
			boxes.clear();
			final int carNumber = car;
			final int total = cars.size();
			CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), cars.get(car).left().getVehicleId(), details -> {
				final VehicleResourceCache resource = details.left().getCachedVehicleResource(carNumber, total, false);
				if (resource != null) {
					for (final Box doorway : resource.doorways) {
						boxes.add(new double[]{doorway.getMinXMapped(), doorway.getMaxXMapped(), doorway.getMinYMapped(), doorway.getMaxYMapped(),
								doorway.getMinZMapped(), doorway.getMaxZMapped()});
					}
				}
			});
			perCar[car] = merge(boxes);
		}
		cache.put(vehicle.getId(), new Doors(perCar, cars.size(), now));
		return perCar;
	}

	/** Forgets trains not in {@code seen}. */
	public void retain(Collection<Long> seen) {
		cache.keySet().retainAll(seen);
	}

	public void clear() {
		cache.clear();
	}

	/** Where a car is and which way it faces, from its bogies; null when MTR gave no usable bogies. */
	@Nullable
	public static PositionAndRotation pose(ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car) {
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
	public static Vector world(PositionAndRotation pose, double x, double y, double z) {
		return new Vector(x, y, z).rotateX(pose.pitch).rotateY(pose.yaw).add(pose.position);
	}

	/** A direction in the car's coordinates, in the world. */
	public static Vector direction(PositionAndRotation pose, double x, double y, double z) {
		return new Vector(x, y, z).rotateX(pose.pitch).rotateY(pose.yaw);
	}

	public static Vector cross(Vector a, Vector b) {
		return new Vector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x).normalize();
	}

	/**
	 * One entry per door: doorways on the same side that touch along the car are the leaves of one door; a car with no
	 * doors of its own (MTR then makes every block a doorway) is one long run, which counts as one door a side.
	 *
	 * @param boxes min x, max x, min y, max y, min z, max z of each doorway
	 * @return inner face x, outer face x (both signed by side), floor y, top y, z of each door
	 */
	static double[] merge(List<double[]> boxes) {
		final DoubleArrayList out = new DoubleArrayList();
		for (final int side : new int[]{-1, 1}) {
			final List<double[]> onSide = new ArrayList<>();
			for (final double[] box : boxes) {
				if (Math.signum(box[0] + box[1]) == side) {
					onSide.add(box);
				}
			}
			onSide.sort((a, b) -> Double.compare(a[4], b[4]));
			final Iterator<double[]> iterator = onSide.iterator();
			// inner, outer, floor, top, start z, end z
			double[] run = null;
			while (true) {
				final double[] box = iterator.hasNext() ? iterator.next() : null;
				if (run != null && (box == null || box[4] > run[5] + SAME_DOOR_GAP)) {
					out.add(side * run[0]);
					out.add(side * run[1]);
					out.add(run[2]);
					out.add(run[3]);
					out.add((run[4] + run[5]) / 2);
					run = null;
				}
				if (box == null) {
					break;
				}
				final double inner = Math.min(Math.abs(box[0]), Math.abs(box[1]));
				final double outer = Math.max(Math.abs(box[0]), Math.abs(box[1]));
				if (run == null) {
					run = new double[]{inner, outer, box[2], box[3], box[4], box[5]};
				} else {
					run[0] = Math.min(run[0], inner);
					run[1] = Math.max(run[1], outer);
					run[2] = Math.min(run[2], box[2]);
					run[3] = Math.max(run[3], box[3]);
					run[5] = Math.max(run[5], box[5]);
				}
			}
		}
		return out.toDoubleArray();
	}
}
