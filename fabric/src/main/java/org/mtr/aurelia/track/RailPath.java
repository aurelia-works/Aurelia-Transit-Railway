package org.mtr.aurelia.track;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Angle;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;

/**
 * The shortest stretch of track between two nodes, for the brush's "paint a stretch". It goes the way a train could:
 * through a node it only carries on along a rail leaving on the far side from the one it came in on, so it never turns
 * back at a switch. Shortest by length. No Minecraft here, so it runs in plain tests.
 */
public final class RailPath {

	/** How many nodes the search looks at before giving up, so a far-off or missing end costs a bounded amount. */
	public static final int MAX_NODES_SEARCHED = 200_000;

	public enum Reason {NONE, TOO_LONG}

	/** One rail of the stretch and the end it is entered from. */
	public static final class Leg {

		public final Rail rail;
		public final Position from;

		private Leg(Rail rail, Position from) {
			this.rail = rail;
			this.from = from;
		}
	}

	public static final class Result {

		public final List<Leg> legs;
		@Nullable
		public final Reason refused;

		private Result(List<Leg> legs, @Nullable Reason refused) {
			this.legs = legs;
			this.refused = refused;
		}
	}

	private RailPath() {
	}

	/** The stretch from {@code start} to {@code end} over {@code positionsToRail} (node to its far nodes to the rail between). */
	public static Result find(Map<Position, ? extends Map<Position, Rail>> positionsToRail, Position start, Position end, int maxRails) {
		if (start.equals(end)) {
			return new Result(Collections.emptyList(), Reason.NONE);
		}
		final Map<State, Double> best = new HashMap<>();
		final Map<State, Previous> previous = new HashMap<>();
		final PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> Double.compare(a.distance, b.distance));
		final State first = new State(start, null);
		best.put(first, 0D);
		queue.add(new Entry(first, 0));
		int searched = 0;

		while (!queue.isEmpty() && searched < MAX_NODES_SEARCHED) {
			final Entry entry = queue.poll();
			if (entry.distance > best.getOrDefault(entry.state, Double.MAX_VALUE)) {
				continue;
			}
			searched++;
			if (entry.state.position.equals(end)) {
				final List<Leg> legs = new ArrayList<>();
				State state = entry.state;
				while (previous.containsKey(state)) {
					final Previous step = previous.get(state);
					legs.add(new Leg(step.rail, step.state.position));
					state = step.state;
				}
				Collections.reverse(legs);
				return legs.size() > maxRails ? new Result(Collections.emptyList(), Reason.TOO_LONG) : new Result(legs, null);
			}

			final Map<Position, Rail> connected = positionsToRail.get(entry.state.position);
			if (connected == null) {
				continue;
			}
			for (final Map.Entry<Position, Rail> next : connected.entrySet()) {
				final Rail rail = next.getValue();
				final Angle leaving = rail.getStartAngle(entry.state.position);
				if (entry.state.arrivedFacing != null && leaving == entry.state.arrivedFacing.getOpposite()) {
					// out the same side it came in: a train would have to reverse here
					continue;
				}
				final Position far = next.getKey();
				final State nextState = new State(far, rail.getStartAngle(far).getOpposite());
				final double distance = entry.distance + rail.railMath.getLength();
				if (distance < best.getOrDefault(nextState, Double.MAX_VALUE)) {
					best.put(nextState, distance);
					previous.put(nextState, new Previous(entry.state, rail));
					queue.add(new Entry(nextState, distance));
				}
			}
		}
		return new Result(Collections.emptyList(), Reason.NONE);
	}

	/** A node and the way a train faces arriving at it (null at the start, where any way is fine). */
	private static final class State {

		private final Position position;
		@Nullable
		private final Angle arrivedFacing;

		private State(Position position, @Nullable Angle arrivedFacing) {
			this.position = position;
			this.arrivedFacing = arrivedFacing;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof State && ((State) other).position.equals(position) && ((State) other).arrivedFacing == arrivedFacing;
		}

		@Override
		public int hashCode() {
			return Objects.hash(position, arrivedFacing);
		}
	}

	private static final class Previous {

		private final State state;
		private final Rail rail;

		private Previous(State state, Rail rail) {
			this.state = state;
			this.rail = rail;
		}
	}

	private static final class Entry {

		private final State state;
		private final double distance;

		private Entry(State state, double distance) {
			this.state = state;
			this.distance = distance;
		}
	}
}
