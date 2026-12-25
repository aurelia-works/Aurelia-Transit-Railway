package org.mtr.aurelia.depot;

import org.mtr.core.data.Data;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the place on the track that keeps a train from getting from one platform or siding to another. MTR only says
 * between which two platforms it found no path. It follows the rails by the rules of the engine's {@code SidingPathFinder}:
 * a rail can be entered where its speed limit is above zero, and only in the direction the train already faces, unless
 * the rail lets trains turn back.
 *
 * <p>Reads the simulator's rails, so call it on the simulator's thread.
 */
public final class TrackGap {

	/** With more pairs of loose track ends than this, only the piece of track nearest the goal is looked at. */
	private static final long MAX_PAIRS = 4_000_000;

	private TrackGap() {
	}

	/** What stops the train. The order is sent to clients; add new ones at the end. */
	public enum Kind {
		/** Nothing: there is a way through now. */
		OPEN,
		/** The two sides are not joined; the gap lies between {@code from} and {@code to}. */
		NOT_JOINED,
		/** The rail from {@code from} to {@code to} only runs the other way. */
		ONE_WAY,
		/** At {@code from} the train would have to turn round to go on to {@code to}. */
		TURN_ROUND
	}

	public record Result(Kind kind, Position from, Position to) {
	}

	/** A place and the way a train faces there; null at the start, where it may leave either way. */
	private record State(Position position, @Nullable Angle angle) {
	}

	public static Result find(Data data, Position start, Position end) {
		final Map<Position, Object2ObjectOpenHashMap<Position, Rail>> rails = data.positionsToRail;
		final Result blocked = firstRefusal(rails, start, end);
		return blocked == null ? nearestLooseEnds(rails, start, end) : blocked;
	}

	/**
	 * The way to the goal that breaks the fewest rules, and the first rule it breaks; {@link Kind#OPEN} if it breaks none,
	 * null if no rails lead there at all. States that need no broken rule are looked at first.
	 */
	@Nullable
	private static Result firstRefusal(Map<Position, Object2ObjectOpenHashMap<Position, Rail>> rails, Position start, Position end) {
		final Map<State, Integer> broken = new HashMap<>();
		final Map<State, Result> refusals = new HashMap<>();
		final Set<State> done = new HashSet<>();
		final ArrayDeque<State> queue = new ArrayDeque<>();
		final State first = new State(start, null);
		broken.put(first, 0);
		queue.add(first);
		while (!queue.isEmpty()) {
			final State state = queue.poll();
			if (!done.add(state)) {
				continue;
			}
			if (state.position.equals(end)) {
				final Result refusal = refusals.get(state);
				return refusal == null ? new Result(Kind.OPEN, start, end) : refusal;
			}
			final Object2ObjectOpenHashMap<Position, Rail> connected = rails.get(state.position);
			if (connected == null) {
				continue;
			}
			connected.forEach((position, rail) -> {
				final Kind refused = refused(state, rail);
				final State next = new State(position, rail.getStartAngle(position).getOpposite());
				final int count = broken.get(state) + (refused == null ? 0 : 1);
				if (count < broken.getOrDefault(next, Integer.MAX_VALUE)) {
					broken.put(next, count);
					final Result before = refusals.get(state);
					refusals.put(next, before != null || refused == null ? before : new Result(refused, state.position, position));
					if (refused == null) {
						queue.addFirst(next);
					} else {
						queue.addLast(next);
					}
				}
			});
		}
		return null;
	}

	/** Why a train standing at {@code state} may not enter this rail, or null if it may. */
	@Nullable
	private static Kind refused(State state, Rail rail) {
		if (rail.getSpeedLimitMetersPerMillisecond(state.position) <= 0) {
			return Kind.ONE_WAY;
		}
		return state.angle == null || state.angle == rail.getStartAngle(state.position) || rail.canTurnBack() ? null : Kind.TURN_ROUND;
	}

	/** The two track ends nearest each other, one on the start's piece of track and one on the goal's. */
	private static Result nearestLooseEnds(Map<Position, Object2ObjectOpenHashMap<Position, Rail>> rails, Position start, Position end) {
		final List<Position> near = looseEnds(rails, start);
		List<Position> far = looseEnds(rails, end);
		if ((long) near.size() * far.size() > MAX_PAIRS) {
			far = List.of(end);
		}
		Result best = new Result(Kind.NOT_JOINED, start, end);
		long bestDistance = Long.MAX_VALUE;
		for (final Position from : near) {
			for (final Position to : far) {
				final long distance = from.manhattanDistance(to);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = new Result(Kind.NOT_JOINED, from, to);
				}
			}
		}
		return best;
	}

	/** Where the track joined to {@code start} stops; all of its nodes when it is a loop without an end. */
	private static List<Position> looseEnds(Map<Position, Object2ObjectOpenHashMap<Position, Rail>> rails, Position start) {
		final Set<Position> joined = new HashSet<>();
		final ArrayDeque<Position> queue = new ArrayDeque<>();
		final List<Position> ends = new ArrayList<>();
		joined.add(start);
		queue.add(start);
		while (!queue.isEmpty()) {
			final Position position = queue.poll();
			final Object2ObjectOpenHashMap<Position, Rail> connected = rails.get(position);
			if (connected == null || connected.size() < 2) {
				ends.add(position);
			}
			if (connected != null) {
				connected.keySet().forEach(next -> {
					if (joined.add(next)) {
						queue.add(next);
					}
				});
			}
		}
		return ends.isEmpty() ? new ArrayList<>(joined) : ends;
	}
}
