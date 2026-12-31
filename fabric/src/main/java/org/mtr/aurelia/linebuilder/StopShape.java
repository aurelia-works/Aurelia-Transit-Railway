package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.ParseResult;
import com.aureliatransit.architecture.station.PlatformRail;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.StationDescriptionParser;
import com.aureliatransit.architecture.station.StationPlacement;
import com.aureliatransit.architecture.station.StationPlan;
import com.aureliatransit.architecture.station.StationPlanner;
import org.mtr.core.data.Position;

import java.util.List;

/**
 * A size of stop the line builder can put down: the station generator's plan of it, and what the planner needs to know of that
 * plan to place it. Every size has two tracks with a platform on each outer side.
 */
public final class StopShape {

	/** Sizes, small to large. */
	public enum Size {
		/** Out in the country. */
		HALT("halt class station with footbridge"),
		/** Where lines meet. */
		INTERCHANGE("regional class station");

		private final String words;

		Size(String words) {
			this.words = words;
		}

		/** What the station generator is asked for. */
		public String description(String name) {
			return words + ", two tracks, side platforms, " + PLATFORM_LENGTH + " long, no catenary, named " + name;
		}
	}

	public static final int PLATFORM_LENGTH = 48;

	private final Size size;
	private final int depth;
	private final int uMin;
	private final int uMax;
	private final int vMin;
	private final int vMax;
	private final StationPlan plan;

	private StopShape(Size size, StationPlan plan) {
		this.size = size;
		this.plan = plan;
		depth = StationPlacement.depth(plan.spec());
		int u0 = Integer.MAX_VALUE;
		int u1 = Integer.MIN_VALUE;
		int v0 = plan.layout().vMin();
		int v1 = plan.layout().vMax();
		for (final PlannedBlock block : plan.blocks()) {
			u0 = Math.min(u0, block.u());
			u1 = Math.max(u1, block.u());
			v0 = Math.min(v0, block.v());
			v1 = Math.max(v1, block.v());
		}
		uMin = u0;
		uMax = u1;
		vMin = v0;
		vMax = v1;
	}

	/** Runs the station generator; the name only changes the signs. */
	public static StopShape plan(Size size, String name) {
		final ParseResult parse = StationDescriptionParser.parse(size.description(name));
		return new StopShape(size, StationPlanner.plan(parse.spec()));
	}

	/** The plan's blocks, for the hologram. */
	List<PlannedBlock> blocks() {
		return plan.blocks();
	}

	/** The full station plan, reused at build and preview time without re-planning. */
	StationPlan stationPlan() {
		return plan;
	}

	int depth() {
		return depth;
	}

	public Size size() {
		return size;
	}

	/** The stop with its middle at {@code x, z} on land whose top block is at {@code top}, its tracks running {@code heading}. */
	Placed at(int x, int top, int z, Heading heading) {
		final Heading right = heading.right();
		final int u = (uMin + uMax) / 2;
		final int v = (vMin + vMax) / 2;
		return new Placed(this, new LocalFrame(x - right.dx() * u - heading.dx() * v, top + 1 - depth, z - right.dz() * u - heading.dz() * v, heading));
	}

	/** Half the stop's size along its tracks, rounded up. */
	int halfLength() {
		return (vMax - vMin + 2) / 2;
	}

	int halfWidth() {
		return (uMax - uMin + 2) / 2;
	}

	/** A stop at a place in the world. */
	public record Placed(StopShape shape, LocalFrame frame) {

		public Area area() {
			return new Area(frame.x(shape.uMin, shape.vMin), frame.z(shape.uMin, shape.vMin), frame.x(shape.uMax, shape.vMax), frame.z(shape.uMax, shape.vMax));
		}

		/** Its two platform tracks, as pairs of ends. */
		List<Position[]> tracks() {
			return PlatformRail.of(shape.plan, frame).stream()
					.map(rail -> new Position[]{new Position(rail.x1(), rail.y1(), rail.z1()), new Position(rail.x2(), rail.y2(), rail.z2())}).toList();
		}

		public Gate gate(Heading out) {
			final List<Position[]> tracks = tracks();
			return Gate.of(tracks.get(0)[0], tracks.get(0)[1], tracks.get(1)[0], tracks.get(1)[1], out);
		}

		Placed moved(int dx, int dy, int dz) {
			return new Placed(shape, new LocalFrame(frame.ox() + dx, frame.oy() + dy, frame.oz() + dz, frame.forward()));
		}

		/** The land's top block the stop was placed for. */
		int top() {
			return frame.oy() + shape.depth - 1;
		}
	}
}
