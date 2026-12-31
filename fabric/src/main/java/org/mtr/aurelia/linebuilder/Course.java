package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * Rails one after the other as one course over the land, for the earthworks under them: the middle of the two tracks, or of one
 * track alone.
 */
public final class Course implements BridgeStampPlan.Path {

	private record Piece(Rail rail, boolean reversed, double start, double length) {
	}

	private final List<Piece> pieces = new ArrayList<>();
	private final double offset1;
	private final double offset2;
	private double length;

	/** {@code tracks} head to tail; the course lies {@code offset1} right of the first one's start and {@code offset2} right of the last one's end. */
	Course(List<Track> tracks, double offset1, double offset2) {
		this.offset1 = offset1;
		this.offset2 = offset2;
		for (final Track track : tracks) {
			final Rail rail = track.rail();
			final double long1 = rail.railMath.getLength();
			final Vector begin = rail.railMath.getPosition(0, false);
			pieces.add(new Piece(rail, away(begin, track.from()) > away(begin, track.to()), length, long1));
			length += long1;
		}
	}

	private static double away(Vector point, Position position) {
		return Math.hypot(point.x - 0.5 - position.getX(), point.z - 0.5 - position.getZ());
	}

	@Override
	public double length() {
		return length;
	}

	@Override
	public BridgeStampPlan.Sample at(double distance) {
		final double at = Math.max(0, Math.min(length, distance));
		Piece piece = pieces.get(0);
		for (final Piece each : pieces) {
			if (at >= each.start) {
				piece = each;
			}
		}
		final double local = Math.min(piece.length, at - piece.start);
		final Vector point = piece.rail.railMath.getPosition(local, piece.reversed);
		final Vector ahead = piece.rail.railMath.getPosition(Math.min(piece.length, local + 0.1), piece.reversed);
		final Vector behind = piece.rail.railMath.getPosition(Math.max(0, local - 0.1), piece.reversed);
		final double dx = ahead.x - behind.x;
		final double dz = ahead.z - behind.z;
		final double size = Math.max(1E-9, Math.hypot(dx, dz));
		final double offset = offset1 + (offset2 - offset1) * (length <= 0 ? 0 : at / length);
		// right of the way it runs
		return new BridgeStampPlan.Sample(point.x - dz / size * offset, point.y, point.z + dx / size * offset, dx, dz);
	}
}
