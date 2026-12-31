package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The railway round a place, as the line planner needs it. Read from MTR's own data every time, so a line laid or changed by
 * hand is as good as one the line builder made, and nothing is stored a second time.
 */
public record Network(List<Place> places, List<Line> lines, List<Leg> legs, Rails rails) {

	/** How far from the click tracks are read. */
	public static final int REACH = 700;
	/** Two platform tracks further apart than this are not one stop's two directions. */
	private static final int MAX_SPACING = 14;

	public static final Network EMPTY = new Network(List.of(), List.of(), List.of(), new Rails());

	/**
	 * A station.
	 *
	 * @param lines how many colours of line stop here
	 * @param free  two platforms side by side that no line uses, or null
	 */
	public record Place(long id, String name, Area area, int lines, @Nullable Pair free) {
	}

	/** Two platforms side by side, one for each way. */
	public record Pair(long platform1, Position a1, Position a2, long platform2, Position b1, Position b2, Heading axis) {

		Gate gate(Heading out) {
			return Gate.of(a1, a2, b1, b2, out);
		}

		/** The platform with {@code end} at one of its ends. */
		long platform(Position end) {
			return end.equals(a1) || end.equals(a2) ? platform1 : platform2;
		}
	}

	/**
	 * A line that goes to and fro.
	 *
	 * @param there the route in the order of {@code stops}; {@code back} the same stops the other way
	 * @param first where the line can go on before its first stop, null when that end is built up; {@code last} after its last
	 */
	public record Line(long depot, String name, int color, long there, long back, List<Long> stops, @Nullable End first, @Nullable End last) {
	}

	/** The open end of a line, or of a station without one ({@code depot} 0). */
	public record End(long depot, long station, String name, Pair pair, Heading out) {

		public Gate gate() {
			return pair.gate(out);
		}
	}

	/**
	 * The two tracks between two stops of a line that run side by side, straight and level for a while.
	 *
	 * @param after    the stop before it, counted in the line's {@code there} route
	 * @param heading  the way trains go on {@code there}
	 * @param from     where the straight part begins on the track of {@code there}, {@code to} where it ends
	 */
	public record Leg(long depot, int after, String there, Position thereFrom, Position thereTo, String back, Position backFrom, Position backTo,
					  Heading heading, Position from, Position to, int spacing) {
	}

	/** Every spot with track on it, rounded to 4 blocks. */
	public static final class Rails {

		private final Long2ObjectOpenHashMap<List<double[]>> cells = new Long2ObjectOpenHashMap<>();

		void add(Rail rail) {
			final double length = rail.railMath.getLength();
			for (double at = 0; at <= length + 1.9; at += 2) {
				final Vector point = rail.railMath.getPosition(Math.min(at, length), false);
				cells.computeIfAbsent(key((int) Math.floor(point.x) >> 2, (int) Math.floor(point.z) >> 2), cell -> new ArrayList<>(2))
						.add(new double[]{point.x, point.y, point.z});
			}
		}

		/** The level of the track nearest {@code x, y, z} that is less than {@code away} blocks from it and {@code high} up or down; NaN for none. */
		double near(double x, double y, double z, double away, double high) {
			final int reach = (int) Math.ceil(away / 4);
			final int cx = (int) Math.floor(x) >> 2;
			final int cz = (int) Math.floor(z) >> 2;
			double best = away * away;
			double level = Double.NaN;
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					final List<double[]> points = cells.get(key(cx + dx, cz + dz));
					if (points == null) {
						continue;
					}
					for (final double[] point : points) {
						final double distance = (point[0] - x) * (point[0] - x) + (point[2] - z) * (point[2] - z);
						if (distance < best && Math.abs(point[1] - y) < high) {
							best = distance;
							level = point[1];
						}
					}
				}
			}
			return level;
		}

		boolean in(Area area, double y, double high) {
			for (long x = Math.floorDiv(area.minX(), 4L); x <= Math.floorDiv(area.maxX(), 4L); x++) {
				for (long z = Math.floorDiv(area.minZ(), 4L); z <= Math.floorDiv(area.maxZ(), 4L); z++) {
					final List<double[]> points = cells.get(key((int) x, (int) z));
					if (points != null && points.stream().anyMatch(point -> area.contains(point[0], point[2]) && Math.abs(point[1] - y) < high)) {
						return true;
					}
				}
			}
			return false;
		}

		private static long key(int x, int z) {
			return (long) x << 32 | z & 0xFFFFFFFFL;
		}
	}

	@Nullable
	public Place place(long id) {
		return places.stream().filter(place -> place.id() == id).findFirst().orElse(null);
	}

	@Nullable
	public Line line(long depot) {
		return lines.stream().filter(line -> line.depot() == depot).findFirst().orElse(null);
	}

	/** The station with {@code x, z} in it or at most {@code margin} blocks away, the nearest middle first. */
	@Nullable
	public Place at(double x, double z, int margin) {
		return places.stream().filter(place -> place.area().grown(margin).contains(x, z))
				.min(java.util.Comparator.comparingDouble(place -> Math.hypot(place.area().centerX() - x, place.area().centerZ() - z))).orElse(null);
	}

	// ---- reading MTR's data, on the simulator's thread ----------------------------------------------------------------

	public static Network read(Simulator simulator, long x, long z) {
		final Position here = new Position(x, 0, z);
		final List<Place> places = new ArrayList<>();
		for (final Station station : simulator.stations) {
			if (!station.isValid()) {
				continue;
			}
			final Set<Integer> colors = new HashSet<>();
			station.savedRails.forEach(platform -> platform.routes.forEach(route -> colors.add(route.getColor())));
			places.add(new Place(station.getId(), station.getName(), new Area(station.getMinX(), station.getMinZ(), station.getMaxX(), station.getMaxZ()),
					colors.size(), free(simulator, station)));
		}
		final Rails rails = new Rails();
		for (final Rail rail : simulator.rails) {
			if (rail.getTransportMode() == TransportMode.TRAIN && rail.closeTo(new Position(here.getX(), rail.railMath.minY, here.getZ()), REACH)) {
				rails.add(rail);
			}
		}
		final List<Line> lines = new ArrayList<>();
		final List<Leg> legs = new ArrayList<>();
		for (final Depot depot : simulator.depots) {
			final Line line = line(simulator, depot);
			if (line != null) {
				lines.add(line);
				legs(simulator, depot, line, here, legs);
			}
		}
		return new Network(List.copyOf(places), List.copyOf(lines), List.copyOf(legs), rails);
	}

	/** A depot whose trains go to and fro between the same stops, or null. */
	@Nullable
	private static Line line(Simulator simulator, Depot depot) {
		if (depot.getTransportMode() != TransportMode.TRAIN || depot.routes.size() != 2) {
			return null;
		}
		final List<Platform> there = platforms(depot.routes.get(0));
		final List<Platform> back = platforms(depot.routes.get(1));
		if (there.size() < 2 || there.size() != back.size()) {
			return null;
		}
		final List<Long> stops = new ArrayList<>();
		for (int i = 0; i < there.size(); i++) {
			final Station station = there.get(i).area;
			if (station == null || back.get(back.size() - 1 - i).area != station) {
				return null;
			}
			stops.add(station.getId());
		}
		return new Line(depot.getId(), depot.getName(), depot.routes.get(0).getColor(), depot.routes.get(0).getId(), depot.routes.get(1).getId(), List.copyOf(stops),
				end(simulator, depot, there.get(0)), end(simulator, depot, there.get(there.size() - 1)));
	}

	private static List<Platform> platforms(Route route) {
		final List<Platform> platforms = new ArrayList<>();
		for (final RoutePlatformData stop : route.getRoutePlatforms()) {
			if (stop.platform == null) {
				return List.of();
			}
			platforms.add(stop.platform);
		}
		return platforms;
	}

	/** The open end at a line's last platform: the platform beside it for the other way, and no track yet beyond either. */
	@Nullable
	private static End end(Simulator simulator, Depot depot, Platform platform) {
		for (final Platform other : platform.area.savedRails) {
			final Pair pair = other == platform || !usedOnlyBy(other, depot) ? null : pair(platform, other);
			if (pair != null) {
				for (final Heading out : new Heading[]{pair.axis(), pair.axis().opposite()}) {
					if (open(simulator, pair.gate(out))) {
						return new End(depot.getId(), platform.area.getId(), platform.area.getName(), pair, out);
					}
				}
			}
		}
		return null;
	}

	private static boolean usedOnlyBy(Platform platform, Depot depot) {
		return platform.routes.stream().allMatch(route -> route.depots.contains(depot));
	}

	@Nullable
	private static Pair free(Simulator simulator, Station station) {
		final List<Platform> free = station.savedRails.stream().filter(platform -> platform.getTransportMode() == TransportMode.TRAIN && platform.routes.isEmpty()).sorted(java.util.Comparator.comparing(Platform::getName).thenComparing(Platform::getId)).toList();
		for (int i = 0; i < free.size(); i++) {
			for (int j = i + 1; j < free.size(); j++) {
				final Pair pair = pair(free.get(i), free.get(j));
				if (pair != null && (open(simulator, pair.gate(pair.axis())) || open(simulator, pair.gate(pair.axis().opposite())))) {
					return pair;
				}
			}
		}
		return null;
	}

	/** Both platforms as one stop: straight along the same axis, level with each other and side by side. */
	@Nullable
	private static Pair pair(Platform platform1, Platform platform2) {
		final Position a1 = platform1.getRandomPosition();
		final Position a2 = platform1.getOtherPosition(a1);
		final Position b1 = platform2.getRandomPosition();
		final Position b2 = platform2.getOtherPosition(b1);
		final Heading axis = heading(a1, a2);
		if (axis == null || heading(b1, b2) == null || heading(b1, b2).alongX() != axis.alongX() || a1.getY() != b1.getY()) {
			return null;
		}
		final long apart = Math.abs(Gate.across(a1, axis) - Gate.across(b1, axis));
		final long from = Math.max(Math.min(Gate.along(a1, axis), Gate.along(a2, axis)), Math.min(Gate.along(b1, axis), Gate.along(b2, axis)));
		final long to = Math.min(Math.max(Gate.along(a1, axis), Gate.along(a2, axis)), Math.max(Gate.along(b1, axis), Gate.along(b2, axis)));
		return apart < 3 || apart > MAX_SPACING || to - from < 16 ? null : new Pair(platform1.getId(), a1, a2, platform2.getId(), b1, b2, axis);
	}

	/** The way from one position to the other when that is straight along an axis and level. */
	@Nullable
	static Heading heading(Position from, Position to) {
		if (from.getY() != to.getY()) {
			return null;
		}
		for (final Heading heading : Heading.values()) {
			if (Gate.across(from, heading) == Gate.across(to, heading) && Gate.along(to, heading) > Gate.along(from, heading)) {
				return heading;
			}
		}
		return null;
	}

	private static boolean open(Simulator simulator, Gate gate) {
		return joined(simulator, gate.leave()) == 1 && joined(simulator, gate.arrive()) == 1;
	}

	private static int joined(Simulator simulator, Position position) {
		final Object2ObjectOpenHashMap<Position, Rail> rails = simulator.positionsToRail.get(position);
		return rails == null ? 0 : rails.size();
	}

	// ---- the track between stops --------------------------------------------------------------------------------------

	private record OneWay(Rail rail, Position from, Position to, int after, Heading heading, double start, double end) {
	}

	private static void legs(Simulator simulator, Depot depot, Line line, Position here, List<Leg> out) {
		final List<OneWay> there = oneWay(simulator, platforms(depot.routes.get(0)), here);
		final List<OneWay> back = oneWay(simulator, platforms(depot.routes.get(1)), here);
		final int last = line.stops().size() - 2;
		for (final OneWay one : there) {
			for (final OneWay other : back) {
				if (other.after != last - one.after || other.heading != one.heading.opposite()) {
					continue;
				}
				final Position a = point(one, one.start);
				final Position b = point(other, other.start);
				final long spacing = Gate.across(b, one.heading) - Gate.across(a, one.heading);
				if (spacing < 3 || spacing > MAX_SPACING || a.getY() != b.getY()) {
					continue;
				}
				// where both are straight
				final long from = Math.max(Gate.along(a, one.heading), Gate.along(point(other, other.end), one.heading));
				final long to = Math.min(Gate.along(point(one, one.end), one.heading), Gate.along(b, one.heading));
				if (to > from) {
					out.add(new Leg(depot.getId(), one.after, one.rail.getHexId(), one.from, one.to, other.rail.getHexId(), other.from, other.to, one.heading,
							Gate.move(a, one.heading, from - Gate.along(a, one.heading)), Gate.move(a, one.heading, to - Gate.along(a, one.heading)), (int) spacing));
				}
			}
		}
	}

	/** The longest straight and level part of every rail that trains take one way between the stops of a route. */
	private static List<OneWay> oneWay(Simulator simulator, List<Platform> stops, Position here) {
		final List<OneWay> found = new ArrayList<>();
		for (int after = 0; after < stops.size() - 1; after++) {
			for (final Position[] step : steps(simulator, stops.get(after), stops.get(after + 1))) {
				final Rail rail = simulator.positionsToRail.get(step[0]).get(step[1]);
				if (rail.isPlatform() || rail.getSpeedLimitMetersPerMillisecond(step[1]) > 0 || !rail.closeTo(new Position(here.getX(), rail.railMath.minY, here.getZ()), REACH)) {
					continue;
				}
				final OneWay straight = straight(rail, step[0], step[1], after);
				if (straight != null) {
					found.add(straight);
				}
			}
		}
		return found;
	}

	/** The track from one platform to the next, node by node: the way a train can take with the fewest rails. */
	private static List<Position[]> steps(Simulator simulator, Platform from, Platform to) {
		final Object2ObjectOpenHashMap<Position, Position> before = new Object2ObjectOpenHashMap<>();
		List<Position> edge = new ArrayList<>(List.of(from.getRandomPosition(), from.getOtherPosition(from.getRandomPosition())));
		edge.forEach(position -> before.put(position, position));
		for (int depth = 0; depth < 24 && !edge.isEmpty(); depth++) {
			final List<Position> next = new ArrayList<>();
			for (final Position position : edge) {
				final Object2ObjectOpenHashMap<Position, Rail> rails = simulator.positionsToRail.get(position);
				if (rails == null) {
					continue;
				}
				for (final java.util.Map.Entry<Position, Rail> joined : rails.entrySet()) {
					if (joined.getValue().isSiding() || joined.getValue().getSpeedLimitMetersPerMillisecond(position) <= 0 || before.containsKey(joined.getKey())) {
						continue;
					}
					before.put(joined.getKey(), position);
					if (to.containsPos(joined.getKey())) {
						final List<Position[]> steps = new ArrayList<>();
						for (Position at = joined.getKey(); !before.get(at).equals(at); at = before.get(at)) {
							steps.add(new Position[]{before.get(at), at});
						}
						Collections.reverse(steps);
						return steps;
					}
					next.add(joined.getKey());
				}
			}
			edge = next;
		}
		return List.of();
	}

	@Nullable
	private static OneWay straight(Rail rail, Position from, Position to, int after) {
		final double length = rail.railMath.getLength();
		// the rail's own maths may run from the other end
		final Vector begin = rail.railMath.getPosition(0, false);
		final boolean reversed = Math.hypot(begin.x - 0.5 - from.getX(), begin.z - 0.5 - from.getZ()) > Math.hypot(begin.x - 0.5 - to.getX(), begin.z - 0.5 - to.getZ());
		OneWay best = null;
		Heading heading = null;
		double start = 0;
		Vector previous = rail.railMath.getPosition(0, reversed);
		for (double at = 1; at <= length; at++) {
			final Vector point = rail.railMath.getPosition(at, reversed);
			Heading now = null;
			for (final Heading each : Heading.values()) {
				if ((point.x - previous.x) * each.dx() + (point.z - previous.z) * each.dz() > 0.9999 && Math.abs(point.y - previous.y) < 0.001) {
					now = each;
				}
			}
			if (now != heading) {
				heading = now;
				start = at - 1;
			}
			if (heading != null && (best == null || at - start > best.end - best.start)) {
				best = new OneWay(rail, from, to, after, heading, start, at);
			}
			previous = point;
		}
		return best;
	}

	private static Position point(OneWay one, double at) {
		final Vector begin = one.rail.railMath.getPosition(0, false);
		final boolean reversed = Math.hypot(begin.x - 0.5 - one.from.getX(), begin.z - 0.5 - one.from.getZ()) > Math.hypot(begin.x - 0.5 - one.to.getX(), begin.z - 0.5 - one.to.getZ());
		final Vector point = one.rail.railMath.getPosition(at, reversed);
		return new Position(Math.round(point.x - 0.5), Math.round(point.y), Math.round(point.z - 0.5));
	}
}
