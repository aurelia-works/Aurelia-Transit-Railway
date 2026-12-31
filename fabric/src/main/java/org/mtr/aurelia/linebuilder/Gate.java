package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.mtr.core.data.Position;

/**
 * One end of a stop with two tracks, where a line can go on: trains go out at {@code leave} and come in at {@code arrive}.
 * Trains keep to the left, so looking {@code out} the leaving track is on the left.
 */
public record Gate(Position leave, Position arrive, Heading out) {

	/** Straight track between the platforms and the first bend; the crossover for trains that turn back here lies in it. */
	public static final int LEAD = 24;

	/** The gate of the two tracks {@code a1}-{@code a2} and {@code b1}-{@code b2} on their {@code out} side. */
	public static Gate of(Position a1, Position a2, Position b1, Position b2, Heading out) {
		final Position a = along(a1, out) > along(a2, out) ? a1 : a2;
		final Position b = along(b1, out) > along(b2, out) ? b1 : b2;
		return across(a, out) < across(b, out) ? new Gate(a, b, out) : new Gate(b, a, out);
	}

	static long along(Position position, Heading heading) {
		return position.getX() * heading.dx() + position.getZ() * heading.dz();
	}

	/** How far right of {@code heading}. */
	static long across(Position position, Heading heading) {
		return along(position, heading.right());
	}

	static Position move(Position from, Heading heading, long by) {
		return new Position(from.getX() + heading.dx() * by, from.getY(), from.getZ() + heading.dz() * by);
	}

	static Position level(Position position, long y) {
		return new Position(position.getX(), y, position.getZ());
	}

	/** Blocks between the two tracks. */
	public int spacing() {
		return (int) (across(arrive, out) - across(leave, out));
	}

	/** Where the straight ends on the leaving track; both tracks' straights end side by side. */
	public Position leadLeave() {
		return move(leave, out, leadEnd() - along(leave, out));
	}

	public Position leadArrive() {
		return move(arrive, out, leadEnd() - along(arrive, out));
	}

	private long leadEnd() {
		return Math.max(along(leave, out), along(arrive, out)) + LEAD;
	}
}
