package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

/**
 * One rail of a planned line, in the direction trains use it. {@code back} is the speed the other way, 0 for one way.
 *
 * @param signal only one train at a time on this rail and the ones like it that it is joined to
 */
public record Track(Kind kind, Position from, Heading start, Position to, Heading end, int speed, int back, boolean signal) {

	public enum Kind {RUN, PLATFORM, SIDING}

	/** MTR's red signal. */
	public static final int SIGNAL_COLOR = 0xFF0000;
	private static final int SLOW = 40;

	static Track run(Position from, Heading start, Position to, Heading end) {
		final Track track = new Track(Kind.RUN, from, start, to, end, SLOW, 0, false);
		return new Track(Kind.RUN, from, start, to, end, speed(track.rail()), 0, false);
	}

	/** The straight, or the crossover, between a platform and the open line. Used both ways when {@code both}. */
	static Track lead(Position from, Position to, Heading heading, boolean both, boolean signal) {
		return new Track(Kind.RUN, from, heading, to, heading, SLOW + 20, both ? SLOW : 0, signal);
	}

	static Track platform(Position from, Position to, Heading heading, boolean signal) {
		return new Track(Kind.PLATFORM, from, heading, to, heading, 0, 0, signal);
	}

	static Track siding(Position from, Position to, Heading heading) {
		return new Track(Kind.SIDING, from, heading, to, heading, 0, 0, false);
	}

	/** As fast as the tightest bend looks right at. */
	private static int speed(Rail rail) {
		final double radius = radius(rail);
		return radius >= 150 ? 120 : radius >= 60 ? 80 : radius >= 30 ? 60 : SLOW;
	}

	/** The tightest bend, infinite for straight track. */
	static double radius(Rail rail) {
		final double first = rail.railMath.getHorizontalRadii().leftDouble();
		final double second = rail.railMath.getHorizontalRadii().rightDouble();
		return Math.min(first <= 0 ? Double.POSITIVE_INFINITY : first, second <= 0 ? Double.POSITIVE_INFINITY : second);
	}

	/** The rail MTR is given, drawn in its default style. */
	public Rail rail() {
		final ObjectArrayList<String> style = ObjectArrayList.of("default");
		final Angle angle1 = angle(start);
		final Angle angle2 = angle(end).getOpposite();
		return switch (kind) {
			case PLATFORM -> Rail.newPlatformRail(from, angle1, to, angle2, Rail.Shape.QUADRATIC, 0, style, TransportMode.TRAIN);
			case SIDING -> Rail.newSidingRail(from, angle1, to, angle2, Rail.Shape.QUADRATIC, 0, style, TransportMode.TRAIN);
			case RUN -> Rail.newRail(from, angle1, to, angle2, Rail.Shape.QUADRATIC, 0, style, speed, back, false, false, true, false, true, TransportMode.TRAIN);
		};
	}

	static Angle angle(Heading heading) {
		return switch (heading) {
			case EAST -> Angle.E;
			case SOUTH -> Angle.S;
			case WEST -> Angle.W;
			case NORTH -> Angle.N;
		};
	}
}
