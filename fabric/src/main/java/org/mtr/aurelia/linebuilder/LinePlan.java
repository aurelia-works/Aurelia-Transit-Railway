package org.mtr.aurelia.linebuilder;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What one click with the line builder makes, worked out before the click. Nothing here has touched the world.
 *
 * @param stop     the stop that is put down, null when only track is laid (to platforms that stand already) or nothing is built
 * @param name     the name of the stop at the click
 * @param station  the station the stop belongs to when it stands already, else 0
 * @param area     the station's area afterwards
 * @param target   the platforms at the click, either the new stop's (ids 0) or ones that stand already; null for {@link Action#PICK}
 * @param source   where the line goes on from, null without one
 * @param atLast   whether {@code source} is the end of the line's {@code there} route
 * @param tracks   the rails to lay
 * @param beds     the courses that need ground under them
 * @param signals  platforms that stand already and get a signal: pairs of ends
 * @param leg      the track a stop is put into, for {@link Action#INSERT}
 * @param moved    why the stop is not where the player looked, null when it is
 * @param cost     how good the plan is, lower is better
 */
public record LinePlan(Action action, @Nullable StopShape.Placed stop, String name, long station, @Nullable Area area, @Nullable Network.Pair target, @Nullable Network.End source, boolean atLast,
					   List<Track> tracks, List<Bed> beds, List<org.mtr.core.data.Position[]> signals, @Nullable Network.Leg leg, @Nullable Refusal moved, double cost) {

	public enum Action {
		/** A stop with no line yet. */
		START,
		/** The second stop: the line, its siding and its first train. */
		LINE,
		/** One more stop at an end of the line. */
		GROW,
		/** A stop on the line's own track. */
		INSERT,
		/** Nothing is built: the line goes on from this station. */
		PICK
	}

	/** Why a place does not work. The words are in the language file; {@code name} is the station they are about, if any. */
	public record Refusal(Reason reason, String name) {
	}

	public enum Reason {
		TOO_NEAR, TOO_FAR, WATER, HILLY, BUILT, TOO_TIGHT, TOO_STEEP, IN_THE_WAY, NO_ROOM_FOR_TRAINS, ON_A_BEND, NO_LAND
	}

	/** @param half blocks from the middle of the course to the edge of its deck */
	public record Bed(Course course, int half) {
	}

	/** Either a plan, or why there is none anywhere near. */
	public record Answer(@Nullable LinePlan plan, @Nullable Refusal refusal) {
	}

	LinePlan because(@Nullable Refusal why) {
		return new LinePlan(action, stop, name, station, area, target, source, atLast, tracks, beds, signals, leg, why, cost);
	}

	/** Blocks of new line, both tracks as one. */
	public int length() {
		return (int) Math.round(beds.stream().mapToDouble(bed -> bed.course().length()).max().orElse(0));
	}
}
