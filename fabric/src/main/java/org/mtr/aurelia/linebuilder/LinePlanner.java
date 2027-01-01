package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import com.aureliatransit.architecture.station.Heading;
import org.mtr.aurelia.linebuilder.LinePlan.Action;
import org.mtr.aurelia.linebuilder.LinePlan.Answer;
import org.mtr.aurelia.linebuilder.LinePlan.Bed;
import org.mtr.aurelia.linebuilder.LinePlan.Reason;
import org.mtr.aurelia.linebuilder.LinePlan.Refusal;
import org.mtr.aurelia.linebuilder.Network.End;
import org.mtr.aurelia.linebuilder.Network.Leg;
import org.mtr.aurelia.linebuilder.Network.Line;
import org.mtr.aurelia.linebuilder.Network.Pair;
import org.mtr.aurelia.linebuilder.Network.Place;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Works out what a click with the line builder makes: from the land, the railway that is there and the place, to a stop, the
 * track to it and room for the trains. Changes nothing, so the hologram and the click use the same answer.
 *
 * <p>Every line has two tracks, one for each way, with a crossover at every stop. So each stop can be the end of its line, and a
 * line goes on from there without rebuilding anything.
 */
public final class LinePlanner {

	/** The tightest bend of the inner track's neighbour, in blocks. */
	static final int MIN_RADIUS = 24;
	/** Sideways over forward in an S-bend; more is laid as two quarter bends. */
	private static final double MAX_SLANT = 0.36;
	/** Up or down over the length of a rail, on average. */
	private static final double MAX_SLOPE = 0.1;
	/** Between the middles of two stops. */
	public static final int MAX_DISTANCE = 500;
	/** How far a line's end may be to be the one meant when the player has not picked a line. */
	private static final int NEAR_A_LINE = 400;
	static final int SIDING_LENGTH = 46;
	private static final int SIDING_ASIDE = 6;
	/** Between the tracks of two lines at one station: a line can bend towards the other and bridge it on the straight. */
	private static final int TO_CROSS = 34;
	/** Extra straight track before a line turns to cross another. */
	private static final int[] RUN_UP = {0, 40, 80, 120};
	/** A track over another one: high enough for a train and the deck. */
	private static final int OVER = 8;
	private static final double CLEAR = 6;
	/** Clicks this close to a station mean the station. */
	private static final int STATION_MARGIN = 4;
	private static final int ON_TRACK = 6;
	private static final int[] AWAY = {8, 16, 26, 40, 56, 76, 100, 130};

	/** Which line the player is working on: a line, a station without one yet, or neither; {@code fresh} begins another line. */
	public record Choice(long depot, long station, boolean fresh) {
		public static final Choice NONE = new Choice(0, 0, false);
	}

	/**
	 * @param look   the way the player looks; the first stop of a line lies along it
	 * @param name   the name for a new stop
	 * @param shapes the stop of a size with a name on its signs
	 * @param nanos  how long to go on looking for another place, all steps together
	 */
	public record Request(int x, int z, Heading look, String name, Choice choice, Network network, Ground ground, BiFunction<StopShape.Size, String, StopShape> shapes, long nanos) {
	}

	private final Request request;
	private final Network network;
	private final Ground ground;
	private long deadline;
	/** What is left of the request's time. */
	private long left;
	@Nullable
	private Answer answer;
	private boolean begun;
	/** Where the search for another place is: why not at the click itself, the ring and the way from it, and the best of this ring. */
	private List<End> ends = List.of();
	@Nullable
	private Refusal why;
	private int ring;
	private int turn;
	@Nullable
	private LinePlan best;
	@Nullable
	private Refusal refusal;
	private double refusalCost = Double.POSITIVE_INFINITY;

	private LinePlanner(Request request) {
		this.request = request;
		network = request.network;
		ground = request.ground;
		left = request.nanos;
	}

	/** The whole search in one go. */
	public static Answer plan(Request request) {
		final LinePlanner planner = new LinePlanner(request);
		Answer answer = null;
		while (answer == null) {
			answer = planner.step(Long.MAX_VALUE);
		}
		return answer;
	}

	/** A search to go through with {@link #step}, so that no tick waits for all of it. */
	static LinePlanner start(Request request) {
		return new LinePlanner(request);
	}

	/** Looks on for about {@code nanos}, at one place at least; null when there is more to look at. The steps end where {@link #plan} does. */
	@Nullable
	Answer step(long nanos) {
		if (answer != null) {
			return answer;
		}
		final long started = System.nanoTime();
		final long now = Math.min(nanos, left);
		deadline = started + now;
		if (!begun) {
			begun = true;
			answer = begin();
		} else if (left <= 0) {
			answer = answer(best);
		} else {
			answer = elsewhere();
		}
		left -= System.nanoTime() - started;
		return answer;
	}

	/** The click's own place; null when it does not work, and others have to be looked at. */
	@Nullable
	private Answer begin() {
		final Place place = network.at(request.x, request.z, STATION_MARGIN);
		ends = ends();
		if (place != null) {
			return atStation(place, ends);
		}
		final Leg leg = leg();
		if (leg != null) {
			return insert(leg);
		}
		final LinePlan plan = tryAt(request.x, request.z, ends);
		why = refusal;
		return plan == null ? null : answer(plan);
	}

	private Answer answer(@Nullable LinePlan plan) {
		return plan == null ? refuse(why) : new Answer(plan.because(plan.stop() != null && middle(plan.stop(), request.x, request.z) ? null : why), null);
	}

	private static boolean middle(StopShape.Placed stop, int x, int z) {
		return Math.abs(stop.area().centerX() - x) <= 2 && Math.abs(stop.area().centerZ() - z) <= 2;
	}

	private static Answer refuse(@Nullable Refusal why) {
		return new Answer(null, why == null ? new Refusal(Reason.TOO_TIGHT, "") : why);
	}

	/** Remembers why the best of the plans that failed did, for the player. */
	private void refuse(Reason reason, String name, double cost) {
		if (cost < refusalCost) {
			refusal = new Refusal(reason, name);
			refusalCost = cost;
		}
	}

	// ---- where the line goes on from ----------------------------------------------------------------------------------

	private List<End> ends() {
		if (request.choice.fresh) {
			return List.of();
		}
		final Line line = network.line(request.choice.depot);
		if (line != null) {
			return ends(line);
		}
		final Place station = network.place(request.choice.station);
		if (station != null && station.free() != null) {
			return ends(station);
		}
		List<End> best = List.of();
		double nearest = NEAR_A_LINE;
		for (final Line each : network.lines()) {
			final List<End> ends = ends(each);
			if (distance(ends) < nearest) {
				nearest = distance(ends);
				best = ends;
			}
		}
		for (final Place each : network.places()) {
			final List<End> ends = each.lines() > 0 || each.free() == null ? List.of() : ends(each);
			if (distance(ends) < nearest) {
				nearest = distance(ends);
				best = ends;
			}
		}
		return best;
	}

	private double distance(List<End> ends) {
		return ends.stream().mapToDouble(end -> Math.hypot(end.gate().leave().getX() - request.x, end.gate().leave().getZ() - request.z)).min().orElse(Double.POSITIVE_INFINITY);
	}

	private static List<End> ends(Line line) {
		final List<End> ends = new ArrayList<>();
		if (line.last() != null) {
			ends.add(line.last());
		}
		if (line.first() != null) {
			ends.add(line.first());
		}
		return ends;
	}

	private static List<End> ends(Place place) {
		final Pair pair = place.free();
		return pair == null ? List.of() : List.of(new End(0, place.id(), place.name(), pair, pair.axis()), new End(0, place.id(), place.name(), pair, pair.axis().opposite()));
	}

	// ---- a click on a station -----------------------------------------------------------------------------------------

	private Answer atStation(Place place, List<End> ends) {
		final Line own = ends.isEmpty() || ends.get(0).depot() == 0 ? null : network.line(ends.get(0).depot());
		final boolean here = ends.stream().anyMatch(end -> end.station() == place.id());
		if (here) {
			return pick(place, ends.stream().filter(end -> end.station() == place.id()).findFirst().orElseThrow());
		}
		if (own != null && own.stops().contains(place.id())) {
			// a stop in the middle of the line: another line begins here
			return join(place, List.of());
		}
		if (ends.isEmpty() && !request.choice.fresh) {
			for (final Line line : network.lines()) {
				for (final End end : ends(line)) {
					if (end.station() == place.id()) {
						return pick(place, end);
					}
				}
			}
		}
		if (place.free() != null) {
			if (ends.isEmpty()) {
				return pick(place, ends(place).get(0));
			}
			LinePlan best = null;
			for (final End end : ends) {
				for (final End to : ends(place)) {
					best = better(best, connect(end, to.gate(), new Target(null, place, place.free(), place.area())));
				}
			}
			if (best != null) {
				return new Answer(best, null);
			}
		}
		return join(place, ends);
	}

	private Answer pick(Place place, End end) {
		return new Answer(new LinePlan(Action.PICK, null, place.name(), place.id(), place.area(), null, end, false, List.of(), List.of(), List.of(), null, null, 0), null);
	}

	/** New platforms beside a station that stands already, for a line of their own. */
	private Answer join(Place place, List<End> ends) {
		LinePlan best = null;
		final Area area = place.area();
		final boolean wide = area.maxX() - area.minX() >= area.maxZ() - area.minZ();
		for (final StopShape.Size size : new StopShape.Size[]{StopShape.Size.INTERCHANGE, StopShape.Size.HALT}) {
			final StopShape shape = request.shapes.apply(size, place.name());
			for (final Heading heading : wide ? new Heading[]{Heading.EAST, Heading.WEST, Heading.SOUTH, Heading.NORTH} : new Heading[]{Heading.SOUTH, Heading.NORTH, Heading.EAST, Heading.WEST}) {
				for (final Heading side : new Heading[]{heading.left(), heading.right()}) {
					final long away = (side.alongX() ? area.maxX() - area.minX() : area.maxZ() - area.minZ()) / 2 + shape.halfWidth() + 2;
					final long apart = away + Math.max(0, TO_CROSS - trackApart(shape, area, heading, side, away));
					final StopShape.Placed stop = site(shape, (int) (area.centerX() + side.dx() * apart), (int) (area.centerZ() + side.dz() * apart), heading, place);
					if (stop == null) {
						continue;
					}
					// the platforms next to the station's own ones are the short way to change
					final double turned = heading.alongX() == wide ? 0 : 60;
					final Target target = new Target(stop, place, null, area.with(stop.area().grown(1)));
					if (ends.isEmpty()) {
						best = better(best, new LinePlan(Action.START, stop, place.name(), place.id(), target.area, pair(stop), null, false, platforms(stop), List.of(), List.of(), null, null,
								turned + Math.hypot(stop.area().centerX() - request.x, stop.area().centerZ() - request.z)));
					} else {
						for (final End end : ends) {
							final LinePlan plan = connect(end, stop.gate(heading.opposite()), target);
							best = better(best, plan == null ? null : dearer(plan, turned));
						}
					}
				}
			}
			if (best != null) {
				return new Answer(best, null);
			}
		}
		return refuse(refusal);
	}

	/** From the middle of a station to the nearest track of a stop put {@code away} from it. */
	private static long trackApart(StopShape shape, Area area, Heading heading, Heading side, long away) {
		final Position middle = new Position(area.centerX(), 0, area.centerZ());
		final Gate gate = shape.at((int) (area.centerX() + side.dx() * away), 0, (int) (area.centerZ() + side.dz() * away), heading).gate(heading);
		return Math.min(Gate.along(gate.leave(), side), Gate.along(gate.arrive(), side)) - Gate.along(middle, side);
	}

	private static LinePlan dearer(LinePlan plan, double by) {
		return new LinePlan(plan.action(), plan.stop(), plan.name(), plan.station(), plan.area(), plan.target(), plan.source(), plan.atLast(), plan.tracks(), plan.beds(), plan.signals(), plan.leg(), plan.moved(), plan.cost() + by);
	}

	@Nullable
	private static LinePlan better(@Nullable LinePlan plan, @Nullable LinePlan other) {
		return plan == null || other != null && other.cost() < plan.cost() ? other : plan;
	}

	// ---- a click on open land -----------------------------------------------------------------------------------------

	/** The stop with its middle at {@code x, z}, joined to the best of {@code ends}; null when that doesn't work. */
	@Nullable
	private LinePlan tryAt(int x, int z, List<End> ends) {
		final StopShape shape = request.shapes.apply(StopShape.Size.HALT, request.name);
		if (ends.isEmpty()) {
			final StopShape.Placed stop = site(shape, x, z, request.look, null);
			return stop == null ? null : new LinePlan(Action.START, stop, request.name, 0, stop.area().grown(1), pair(stop), null, false, platforms(stop), List.of(), List.of(), null, null, 0);
		}
		LinePlan best = null;
		final StopShape.Placed alongX = site(shape, x, z, Heading.EAST, null);
		final StopShape.Placed alongZ = site(shape, x, z, Heading.SOUTH, null);
		for (final End end : ends) {
			if (tooFar(end, x, z)) {
				// only when the line has no nearer end
				refuse(Reason.TOO_FAR, end.name(), ends.stream().allMatch(each -> tooFar(each, x, z)) ? 0 : 2000);
				continue;
			}
			for (final Heading heading : Heading.values()) {
				final StopShape.Placed stop = heading.alongX() ? alongX : alongZ;
				if (stop != null) {
					best = better(best, connect(end, stop.gate(heading.opposite()), new Target(stop, null, null, stop.area().grown(1))));
				}
			}
		}
		return best;
	}

	private static boolean tooFar(End end, int x, int z) {
		return Math.hypot(end.gate().leave().getX() - x, end.gate().leave().getZ() - z) > MAX_DISTANCE;
	}

	/** The nearest place round the click where a stop works; null when the time for now is up before that is known. */
	@Nullable
	private Answer elsewhere() {
		if (why != null && why.reason() == Reason.TOO_FAR) {
			final Position from = ends.get(0).gate().leave();
			final double distance = Math.hypot(request.x - from.getX(), request.z - from.getZ());
			for (int length = MAX_DISTANCE - 20 - ring * 60; length > 200; length -= 60) {
				ring++;
				final LinePlan plan = tryAt((int) (from.getX() + (request.x - from.getX()) * length / distance), (int) (from.getZ() + (request.z - from.getZ()) * length / distance), ends);
				if (plan != null) {
					return answer(plan);
				}
				if (System.nanoTime() >= deadline) {
					return null;
				}
			}
			return answer(null);
		}
		while (ring < AWAY.length) {
			final int x = request.x + (int) Math.round(AWAY[ring] * Math.cos(turn * Math.PI / 4));
			final int z = request.z + (int) Math.round(AWAY[ring] * Math.sin(turn * Math.PI / 4));
			if (network.at(x, z, STATION_MARGIN) == null) {
				best = better(best, tryAt(x, z, ends));
			}
			if (++turn == 8) {
				if (best != null) {
					return answer(best);
				}
				turn = 0;
				ring++;
			}
			if (System.nanoTime() >= deadline) {
				return null;
			}
		}
		return answer(null);
	}

	/** The stop placed on its land, or null after noting what is wrong with the land. */
	@Nullable
	private StopShape.Placed site(StopShape shape, int x, int z, Heading heading, @Nullable Place joined) {
		final Area area = shape.at(x, 0, z, heading).area();
		final List<Integer> tops = new ArrayList<>();
		int columns = 0;
		int wet = 0;
		int built = 0;
		for (long cx = area.minX(); cx <= area.maxX(); cx += 4) {
			for (long cz = area.minZ(); cz <= area.maxZ(); cz += 4) {
				columns++;
				final int top = ground.top((int) cx, (int) cz);
				if (top != Ground.UNKNOWN) {
					tops.add(top);
					wet += ground.wet((int) cx, (int) cz) ? 1 : 0;
					built += ground.built((int) cx, (int) cz) ? 1 : 0;
				}
			}
		}
		if (tops.size() * 2 < columns) {
			refuse(Reason.NO_LAND, "", 5);
			return null;
		}
		for (final Place place : network.places()) {
			if (place != joined && place.area().overlaps(area.grown(3))) {
				refuse(Reason.TOO_NEAR, place.name(), 1);
				return null;
			}
		}
		if (wet * 6 > columns) {
			refuse(Reason.WATER, "", 2);
			return null;
		}
		if (built > 0) {
			refuse(Reason.BUILT, "", 3);
			return null;
		}
		tops.sort(null);
		final int top = tops.get(tops.size() / 2);
		// a tenth of the land may stick out: a boulder, a ditch
		if (tops.get(tops.size() * 9 / 10) - top > 5 || top - tops.get(tops.size() / 10) > 5) {
			refuse(Reason.HILLY, "", 4);
			return null;
		}
		if (network.rails().in(area.grown(2), top + 1, OVER)) {
			refuse(Reason.IN_THE_WAY, "", 2);
			return null;
		}
		return shape.at(x, top, z, heading);
	}

	private static List<Track> platforms(StopShape.Placed stop) {
		final Gate out = stop.gate(stop.frame().forward());
		final Gate in = stop.gate(stop.frame().forward().opposite());
		return List.of(Track.platform(in.arrive(), out.leave(), out.out(), true), Track.platform(out.arrive(), in.leave(), in.out(), true));
	}

	private static Pair pair(StopShape.Placed stop) {
		final Gate out = stop.gate(stop.frame().forward());
		final Gate in = stop.gate(stop.frame().forward().opposite());
		return new Pair(0, in.arrive(), out.leave(), 0, out.arrive(), in.leave(), out.out());
	}

	// ---- track between two stops --------------------------------------------------------------------------------------

	/** The stop at the click: a new one, or the platforms {@code pair} of a station that stands. */
	private record Target(@Nullable StopShape.Placed stop, @Nullable Place place, @Nullable Pair pair, Area area) {
	}

	/** A point the line goes through on its way: the left track's, going {@code heading}. */
	private record Via(Position left, Heading heading) {
	}

	/** Track from the line's end to a stop's gate, and the siding when it is the line's first; null after noting why not. */
	@Nullable
	private LinePlan connect(End end, Gate to, Target target) {
		final Gate from = end.gate();
		final double apart = Math.hypot(from.leave().getX() - to.leave().getX(), from.leave().getZ() - to.leave().getZ());
		final List<List<Via>> ways = ways(from, to);
		if (ways.isEmpty()) {
			refuse(apart < 2 * Gate.LEAD + 2 * MIN_RADIUS ? Reason.TOO_NEAR : Reason.TOO_TIGHT, end.name(), 1000 + apart);
			return null;
		}
		LinePlan best = null;
		for (final List<Via> way : ways) {
			best = better(best, lay(end, from, to, target, way, true));
		}
		if (best == null) {
			for (final List<Via> way : longWays(from, to)) {
				best = better(best, lay(end, from, to, target, way, true));
			}
		}
		return best;
	}

	/** The ways from one gate to the other without a bend that is too tight; the shapes MTR's rails can take. */
	private static List<List<Via>> ways(Gate from, Gate to) {
		final Heading out = from.out();
		final Heading in = to.out().opposite();
		final Position start = from.leadLeave();
		final Position goal = to.leadArrive();
		final long forward = Gate.along(goal, out) - Gate.along(start, out);
		final long right = Gate.across(goal, out) - Gate.across(start, out);
		final Heading turn = right > 0 ? out.right() : out.left();
		final long aside = Math.abs(right);
		final List<List<Via>> ways = new ArrayList<>();
		if (in == out) {
			if (forward >= 4 && aside == 0 || forward > 0 && aside <= MAX_SLANT * forward && (forward * forward + aside * aside) / (4.0 * aside) >= MIN_RADIUS) {
				ways.add(List.of());
			}
			if (forward >= 2 * MIN_RADIUS && aside >= 2 * MIN_RADIUS) {
				ways.add(List.of(via(start, out, forward / 2, turn, aside / 2, start, goal)));
			}
		} else if (in == turn) {
			if (forward >= MIN_RADIUS && aside >= MIN_RADIUS) {
				ways.add(List.of());
			}
		} else if (in == out.opposite() && aside >= 2 * MIN_RADIUS) {
			ways.add(List.of(via(start, out, Math.max(0, forward) + Math.min(aside / 2, 60), turn, aside / 2, start, goal)));
		}
		return ways;
	}

	/**
	 * Ways that first go on straight, then turn square to it in one short bend: room to climb, and a straight piece on which to
	 * cross other track.
	 */
	private static List<List<Via>> longWays(Gate from, Gate to) {
		final Heading out = from.out();
		final Heading in = to.out().opposite();
		final Position start = from.leadLeave();
		final Position goal = to.leadArrive();
		final long forward = Gate.along(goal, out) - Gate.along(start, out);
		final long right = Gate.across(goal, out) - Gate.across(start, out);
		final Heading turn = right > 0 ? out.right() : out.left();
		final long aside = Math.abs(right);
		final List<List<Via>> ways = new ArrayList<>();
		if (aside < 3 * MIN_RADIUS) {
			return ways;
		}
		if (in == turn && forward >= MIN_RADIUS) {
			ways.add(List.of(via(start, out, forward, turn, MIN_RADIUS, start, start)));
		} else if (in == out && forward >= 2 * MIN_RADIUS) {
			ways.add(List.of(via(start, out, forward - MIN_RADIUS, turn, MIN_RADIUS, start, start)));
			ways.add(List.of(via(start, out, MIN_RADIUS, turn, MIN_RADIUS, start, start)));
		} else if (in == out.opposite()) {
			for (final int run : RUN_UP) {
				ways.add(List.of(via(start, out, Math.max(0, forward) + MIN_RADIUS + run, turn, MIN_RADIUS, start, start)));
			}
		}
		return ways;
	}

	private static Via via(Position from, Heading out, long forward, Heading turn, long aside, Position start, Position goal) {
		return new Via(Gate.level(Gate.move(Gate.move(from, out, forward), turn, aside), Math.floorDiv(start.getY() + goal.getY(), 2)), turn);
	}

	@Nullable
	private LinePlan lay(End end, Gate from, Gate to, Target target, List<Via> way, boolean mayRise) {
		final int spacing1 = from.spacing();
		final int spacing2 = to.spacing();
		final List<Track> there = new ArrayList<>();
		final List<Track> back = new ArrayList<>();
		there.add(Track.lead(from.leave(), from.leadLeave(), from.out(), false, false));
		Position left = from.leadLeave();
		Position right = from.leadArrive();
		Heading heading = from.out();
		final int between = Math.min(spacing1, spacing2);
		for (final Via via : way) {
			final Position other = Gate.move(via.left, via.heading.right(), between);
			there.add(Track.run(left, heading, via.left, via.heading));
			back.add(Track.run(other, via.heading.opposite(), right, heading.opposite()));
			left = via.left;
			right = other;
			heading = via.heading;
		}
		there.add(Track.run(left, heading, to.leadArrive(), to.out().opposite()));
		back.add(Track.run(to.leadLeave(), to.out(), right, heading.opposite()));
		there.add(Track.lead(to.leadArrive(), to.arrive(), to.out().opposite(), false, true));

		double cost = 40 * way.size();
		for (final List<Track> tracks : List.of(there.subList(1, there.size() - 1), back)) {
			for (final Track track : tracks) {
				final Rail rail = track.rail();
				if (!rail.isValid() || Track.radius(rail) < MIN_RADIUS - between) {
					refuse(Reason.TOO_TIGHT, end.name(), 1000);
					return null;
				}
				if (Math.abs(track.from().getY() - track.to().getY()) > MAX_SLOPE * rail.railMath.getLength()) {
					refuse(Reason.TOO_STEEP, end.name(), 900);
					return null;
				}
			}
		}
		final Course course = new Course(there, spacing1 / 2.0, spacing2 / 2.0);
		final Check check = check(course, half(Math.max(spacing1, spacing2)), end, target);
		if (check.cross != null && mayRise) {
			final List<Via> over = over(way, there, check.cross);
			if (over != null) {
				return lay(end, from, to, target, over, false);
			}
		}
		if (check.reason != null) {
			refuse(check.reason, check.name, 500);
			return null;
		}
		cost += check.cost;

		final List<Track> tracks = new ArrayList<>();
		if (target.stop != null) {
			tracks.addAll(platforms(target.stop));
		}
		tracks.addAll(there);
		tracks.addAll(back);
		tracks.addAll(crossover(from));
		tracks.add(Track.lead(to.leave(), to.leadLeave(), to.out(), false, false));
		tracks.add(cross(to));
		final List<Bed> beds = new ArrayList<>(List.of(new Bed(course, half(Math.max(spacing1, spacing2)))));
		if (end.depot() == 0) {
			final Siding siding = siding(from, to, target, course, end);
			if (siding == null) {
				refuse(Reason.NO_ROOM_FOR_TRAINS, end.name(), 400);
				return null;
			}
			tracks.addAll(siding.tracks);
			beds.add(siding.bed);
			cost += siding.cost;
		}
		final List<Position[]> signals = new ArrayList<>();
		signals.add(platform(end.pair(), from.arrive()));
		if (target.pair != null) {
			signals.add(platform(target.pair, to.arrive()));
		}
		final Line line = network.line(end.depot());
		return new LinePlan(end.depot() == 0 ? Action.LINE : Action.GROW, target.stop, target.place == null ? request.name : target.place.name(), target.place == null ? 0 : target.place.id(), target.area,
				target.stop != null ? pair(target.stop) : target.pair, end, line == null || end.equals(line.last()), List.copyOf(tracks), List.copyOf(beds), signals, null, null, cost);
	}

	/** The part of a station that a line's platforms take up; the area somebody drew round them may be far bigger. */
	static Area core(Pair pair) {
		return new Area(pair.a1().getX(), pair.a1().getZ(), pair.a2().getX(), pair.a2().getZ()).with(new Area(pair.b1().getX(), pair.b1().getZ(), pair.b2().getX(), pair.b2().getZ())).grown(7);
	}

	private static Position[] platform(Pair pair, Position end) {
		return end.equals(pair.a1()) || end.equals(pair.a2()) ? new Position[]{pair.a1(), pair.a2()} : new Position[]{pair.b1(), pair.b2()};
	}

	/** Half a deck: the tracks and a walkway on either side. */
	private static int half(int spacing) {
		return (spacing + 1) / 2 + 2;
	}

	/** The rest of the straight at a gate that a line leaves from: the way in, and the crossover for trains that turn back. */
	private static List<Track> crossover(Gate gate) {
		return List.of(Track.lead(gate.leadArrive(), gate.arrive(), gate.out().opposite(), false, true), cross(gate));
	}

	private static Track cross(Gate gate) {
		return Track.lead(gate.arrive(), gate.leadLeave(), gate.out(), true, true);
	}

	/** Lifts the line over the track it would run into, where it crosses on the straight; null when it can't. */
	@Nullable
	private static List<Via> over(List<Via> way, List<Track> there, Crossing cross) {
		double start = there.get(0).rail().railMath.getLength();
		for (int i = 1; i < there.size() - 1; i++) {
			final Track track = there.get(i);
			final Course course = new Course(List.of(track), 0, 0);
			if (cross.at < start + course.length()) {
				final BridgeStampPlan.Sample sample = course.at(cross.at - start);
				for (final Heading heading : Heading.values()) {
					if (sample.dx() * heading.dx() + sample.dz() * heading.dz() > 0.9999 * Math.hypot(sample.dx(), sample.dz())) {
						final List<Via> over = new ArrayList<>(way);
						final Via top = new Via(new Position(Math.round(sample.x() - 0.5), Math.round(cross.level) + OVER, Math.round(sample.z() - 0.5)), heading);
						final Via before = i > 1 ? way.get(i - 2) : null;
						if (before != null && before.heading == heading && Gate.across(before.left, heading) == Gate.across(top.left, heading)) {
							// on the same straight: the climb takes in the bend before it too
							over.set(i - 2, top);
						} else {
							over.add(i - 1, top);
						}
						return over;
					}
				}
				return null;
			}
			start += course.length();
		}
		return null;
	}

	private record Crossing(double at, double level) {
	}

	private record Check(@Nullable Reason reason, String name, @Nullable Crossing cross, double cost) {
	}

	/** What lies under a course: what is in its way, and how much digging and bridging it takes. */
	private Check check(Course course, int half, End end, Target target) {
		double cost = course.length();
		int built = 0;
		double crossFrom = -1;
		double crossTo = -1;
		double level = 0;
		final Place source = network.place(end.station());
		for (double at = 0; at <= course.length(); at += 2) {
			final BridgeStampPlan.Sample sample = course.at(at);
			final int x = (int) Math.floor(sample.x());
			final int z = (int) Math.floor(sample.z());
			final double left = course.length() - at;
			// the platforms' own track lies right behind either end
			if (at > half + 3 && left > half + 3) {
				final double track = network.rails().near(sample.x(), sample.y(), sample.z(), half + 1.5, CLEAR);
				if (!Double.isNaN(track)) {
					crossFrom = crossFrom < 0 ? at : crossFrom;
					crossTo = at;
					level = track;
				}
			}
			for (final Place place : network.places()) {
				if (place != source && (place != target.place || target.stop != null && left > Gate.LEAD) && place.area().grown(half - 1).contains(sample.x(), sample.z())) {
					return new Check(Reason.IN_THE_WAY, place.name(), null, 0);
				}
			}
			if (at > Gate.LEAD && core(end.pair()).grown(half - 1).contains(sample.x(), sample.z())
					|| left > Gate.LEAD && (target.stop != null ? target.stop.area() : core(target.pair)).grown(half - 1).contains(sample.x(), sample.z())) {
				return new Check(Reason.TOO_TIGHT, end.name(), null, 0);
			}
			final int top = ground.top(x, z);
			if (top == Ground.UNKNOWN) {
				continue;
			}
			final double above = sample.y() - 1 - top;
			if (ground.wet(x, z)) {
				cost += 3;
			}
			cost += Math.min(12, Math.abs(above)) * (Math.abs(above) > 1 ? 1 : 0);
			// a bridge or a tunnel passes a house, track on the ground does not
			if (at > Gate.LEAD - 6 && left > Gate.LEAD - 6 && above > -7 && above < 6 && ground.built(x, z)) {
				built++;
			}
		}
		if (crossFrom >= 0) {
			return new Check(Reason.IN_THE_WAY, "", new Crossing((crossFrom + crossTo) / 2, level), 0);
		}
		return built > 0 ? new Check(Reason.BUILT, "", null, 0) : new Check(null, "", null, cost);
	}

	// ---- room for the trains ------------------------------------------------------------------------------------------

	private record Siding(List<Track> tracks, Bed bed, double cost) {
	}

	/** A siding beside the line's first piece of track, or past one of its two stops when there is no room between them. */
	@Nullable
	private Siding siding(Gate from, Gate to, Target target, Course line, End end) {
		final Gate behindFrom = end.pair().gate(from.out().opposite());
		final Pair pair = target.stop != null ? pair(target.stop) : target.pair;
		final List<Area> areas = new ArrayList<>(network.places().stream().filter(place -> place.id() != end.station() && place != target.place).map(Place::area).toList());
		areas.add(core(end.pair()));
		areas.add(target.stop != null ? target.stop.area() : core(target.pair));
		double cost = 0;
		for (final Gate gate : pair == null ? new Gate[]{from, to, behindFrom} : new Gate[]{from, to, behindFrom, pair.gate(to.out().opposite())}) {
			final boolean outside = gate != from && gate != to;
			for (final boolean right : new boolean[]{true, false}) {
				cost += 5;
				if (outside && !right) {
					// past the last stop only the way in is laid
					continue;
				}
				final Heading out = gate.out();
				final Position join = right ? gate.leadArrive() : gate.leadLeave();
				final Position near = Gate.move(Gate.move(join, out, Gate.LEAD), right ? out.right() : out.left(), SIDING_ASIDE);
				final Position far = Gate.move(near, out, SIDING_LENGTH);
				final Track in = new Track(Track.Kind.RUN, near, out.opposite(), join, out.opposite(), 40, 40, false);
				final Course course = new Course(List.of(new Track(Track.Kind.RUN, join, out, near, out, 40, 40, false), Track.siding(near, far, out)), 0, 0);
				if (roomFor(course, line, areas)) {
					final List<Track> tracks = new ArrayList<>(List.of(in, Track.siding(near, far, out)));
					if (outside) {
						tracks.add(Track.lead(gate.leadArrive(), gate.arrive(), out.opposite(), true, true));
					}
					return new Siding(tracks, new Bed(outside ? new Course(List.of(Track.lead(gate.arrive(), join, out, true, false),
							new Track(Track.Kind.RUN, join, out, near, out, 40, 40, false), Track.siding(near, far, out)), 0, 0) : course, 2), cost);
				}
			}
		}
		return null;
	}

	private boolean roomFor(Course siding, Course line, List<Area> areas) {
		final List<BridgeStampPlan.Sample> others = new ArrayList<>();
		for (double at = 0; at <= line.length(); at += 2) {
			others.add(line.at(at));
		}
		for (double at = 0; at <= siding.length(); at += 2) {
			final BridgeStampPlan.Sample sample = siding.at(at);
			final int x = (int) Math.floor(sample.x());
			final int z = (int) Math.floor(sample.z());
			final int top = ground.top(x, z);
			if (top != Ground.UNKNOWN && (ground.wet(x, z) || ground.built(x, z) || Math.abs(sample.y() - 1 - top) > 4)) {
				return false;
			}
			if (areas.stream().anyMatch(area -> area.grown(1).contains(sample.x(), sample.z()))) {
				return false;
			}
			if (at >= Gate.LEAD - 2 && others.stream().anyMatch(other -> Math.hypot(other.x() - sample.x(), other.z() - sample.z()) < 6.5)) {
				return false;
			}
			if (at > 6 && !Double.isNaN(network.rails().near(sample.x(), sample.y(), sample.z(), 4, CLEAR))) {
				return false;
			}
		}
		return true;
	}

	// ---- a stop on the line's own track -------------------------------------------------------------------------------

	/** The line's track the click is on; the nearest one. */
	@Nullable
	private Leg leg() {
		return network.legs().stream().filter(leg -> beside(leg) <= leg.spacing() / 2.0 + ON_TRACK && beyond(leg) <= 12)
				.min(Comparator.comparingDouble(this::beyond).thenComparingDouble(this::beside)).orElse(null);
	}

	private double beside(Leg leg) {
		return Math.abs(Gate.across(new Position(request.x, 0, request.z), leg.heading()) - Gate.across(leg.from(), leg.heading()) - leg.spacing() / 2.0);
	}

	/** How far the click is past the ends of the straight part, 0 on it. */
	private double beyond(Leg leg) {
		final long at = Gate.along(new Position(request.x, 0, request.z), leg.heading());
		return Math.max(0, Math.max(Gate.along(leg.from(), leg.heading()) - at, at - Gate.along(leg.to(), leg.heading())));
	}

	private Answer insert(Leg leg) {
		final StopShape shape = request.shapes.apply(StopShape.Size.HALT, request.name);
		final StopShape.Placed sample = shape.at(0, (int) leg.from().getY() - 1, 0, leg.heading());
		final int need = shape.halfLength() + Gate.LEAD + 4;
		final long from = Gate.along(leg.from(), leg.heading()) + need;
		final long to = Gate.along(leg.to(), leg.heading()) - need;
		if (sample.gate(leg.heading()).spacing() != leg.spacing() || to < from) {
			final Line line = network.line(leg.depot());
			final Place near = line == null ? null : network.place(line.stops().get(leg.after()));
			return refuse(new Refusal(to < from && to > from - 2L * need && near != null ? Reason.TOO_NEAR : Reason.ON_A_BEND, near == null ? "" : near.name()));
		}
		final long wanted = Gate.along(new Position(request.x, 0, request.z), leg.heading());
		final long nearest = Math.max(from, Math.min(to, wanted));
		final Position onTrack = Gate.move(leg.from(), leg.heading(), nearest - Gate.along(leg.from(), leg.heading()));
		// the stop's own left track onto the line's
		StopShape.Placed stop = shape.at((int) onTrack.getX(), (int) onTrack.getY() - 1, (int) onTrack.getZ(), leg.heading());
		final long aside = Gate.across(leg.from(), leg.heading()) - Gate.across(stop.gate(leg.heading()).leave(), leg.heading());
		stop = stop.moved((int) (leg.heading().right().dx() * aside), (int) (leg.from().getY() - stop.gate(leg.heading()).leave().getY()), (int) (leg.heading().right().dz() * aside));
		int wet = 0;
		int uneven = 0;
		int columns = 0;
		int built = 0;
		final Area area = stop.area();
		for (long x = area.minX(); x <= area.maxX(); x += 4) {
			for (long z = area.minZ(); z <= area.maxZ(); z += 4) {
				final int top = ground.top((int) x, (int) z);
				columns++;
				if (top != Ground.UNKNOWN) {
					wet += ground.wet((int) x, (int) z) ? 1 : 0;
					uneven += Math.abs(top - stop.top()) > 5 ? 1 : 0;
					built += ground.built((int) x, (int) z) ? 1 : 0;
				}
			}
		}
		final StopShape.Placed placed = stop;
		final Place other = network.places().stream().filter(place -> place.area().overlaps(placed.area().grown(3))).findFirst().orElse(null);
		if (other != null) {
			return refuse(new Refusal(Reason.TOO_NEAR, other.name()));
		} else if (wet * 6 > columns) {
			return refuse(new Refusal(Reason.WATER, ""));
		} else if (uneven * 5 > columns) {
			return refuse(new Refusal(Reason.HILLY, ""));
		} else if (built > 0) {
			return refuse(new Refusal(Reason.BUILT, ""));
		}
		final Gate ahead = stop.gate(leg.heading());
		final Gate behind = stop.gate(leg.heading().opposite());
		final List<Track> tracks = new ArrayList<>(platforms(stop));
		for (final Gate gate : List.of(ahead, behind)) {
			tracks.add(Track.lead(gate.leave(), gate.leadLeave(), gate.out(), false, false));
			tracks.addAll(crossover(gate));
		}
		final Heading thereStart = start(leg.thereFrom(), leg, true);
		final Heading thereEnd = start(leg.thereTo(), leg, false);
		final List<Track> runs = List.of(
				Track.run(leg.thereFrom(), thereStart, behind.leadArrive(), leg.heading()),
				Track.run(ahead.leadLeave(), leg.heading(), leg.thereTo(), thereEnd),
				Track.run(leg.backFrom(), thereEnd.opposite(), ahead.leadArrive(), leg.heading().opposite()),
				Track.run(behind.leadLeave(), leg.heading().opposite(), leg.backTo(), thereStart.opposite()));
		if (runs.stream().anyMatch(track -> !track.rail().isValid())) {
			return refuse(new Refusal(Reason.ON_A_BEND, ""));
		}
		tracks.addAll(runs);
		final LinePlan plan = new LinePlan(Action.INSERT, stop, request.name, 0, area.grown(1), pair(stop), null, false, List.copyOf(tracks), List.of(), List.of(), leg, null, 0);
		return new Answer(plan.because(nearest == wanted ? null : new Refusal(Reason.ON_A_BEND, "")), null);
	}

	/** The way trains go on {@code there} at an end of its rail. The straight part keeps the leg's heading; past a bend it is told by where the rail ends. */
	private static Heading start(Position end, Leg leg, boolean begin) {
		final long aside = Gate.across(end, leg.heading()) - Gate.across(begin ? leg.from() : leg.to(), leg.heading());
		if (aside == 0) {
			return leg.heading();
		}
		// a quarter bend: the rail begins (or ends) square to the straight
		return aside < 0 == begin ? leg.heading().right() : leg.heading().left();
	}

	/** Every reason, for the check that each has its words. */
	public static List<Reason> reasons() {
		return Arrays.asList(Reason.values());
	}
}
