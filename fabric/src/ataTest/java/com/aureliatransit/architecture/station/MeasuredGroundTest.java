package com.aureliatransit.architecture.station;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.aureliatransit.architecture.earthworks.StationPad;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A measured station's street lies level with the ground, one block over its track bed: building it once left turf on the ballast between the tracks. */
class MeasuredGroundTest {

	private static final int GROUND = 63;

	private static final SiteProbe FLAT = new SiteProbe() {
		@Override
		public CellKind kind(int x, int y, int z) {
			return y < 0 ? CellKind.PROTECTED : y <= GROUND ? CellKind.SOLID : CellKind.AIR;
		}

		@Override
		public boolean sturdyTop(int x, int y, int z) {
			return y <= GROUND;
		}

		@Override
		public String describe(int x, int y, int z) {
			return "minecraft:grass_block";
		}
	};

	@Test
	void noTurfIsLeftOnTheTrackBed() {
		final StationSpec spec = StationDescriptionParser.parse("woking station").spec();
		final StationPlan plan = StationPlanner.plan(spec);
		final LocalFrame frame = StationPlacement.sunk(spec, LocalFrame.inFrontOf(0, GROUND + 1, 0, Heading.SOUTH, plan.layout()));
		final StationPad pad = StationPad.start(plan, frame);
		pad.step(FLAT, Long.MAX_VALUE);
		final Set<String> changed = new HashSet<>();
		pad.merge(SiteSurvey.survey(plan, frame, FLAT, true), FLAT).ops().forEach(op -> changed.add(op.x() + " " + op.y() + " " + op.z()));
		final long buried = plan.blocks().stream().filter(b -> b.role() == Role.TRACK_BED).filter(b -> {
			final int y = frame.y(b.y()) + 1;
			return y <= GROUND && !changed.contains(frame.x(b.u(), b.v()) + " " + y + " " + frame.z(b.u(), b.v()));
		}).count();
		assertEquals(0, buried, "track bed cells with turf on them");
	}

	/** St Pancras' last rail node stood in the middle of each buffer stop, which left the stop in two halves with a gap between. */
	@Test
	void bufferStopsReachAcrossTheirTracks() {
		final TrackLayout layout = StationGeometry.layout(StationDescriptionParser.parse("st pancras international").spec());
		final StationPlan plan = StationPlanner.plan(StationDescriptionParser.parse("st pancras international").spec());
		final long stops = plan.blocks().stream().filter(b -> b.role() == Role.BUFFER_STOP && b.y() == StationGeometry.PLATFORM_Y).count();
		assertEquals(layout.tracks().size() * (2L * StationGeometry.ENVELOPE_HALF_WIDTH + 1), stops, "buffer stop cells across the tracks");
	}

	/** The foundations under a terminus's head once rose to rail level round St Pancras' forecourt, eight blocks over the street, and shut its doors in. */
	@Test
	void noWallRisesRoundTheForecourt() {
		final StationSpec spec = StationDescriptionParser.parse("st pancras international").spec();
		final StationPlan plan = StationPlanner.plan(spec);
		final LocalFrame frame = StationPlacement.sunk(spec, LocalFrame.inFrontOf(0, GROUND + 1, 0, Heading.SOUTH, plan.layout()));
		final Set<String> built = new HashSet<>();
		plan.blocks().forEach(b -> built.add(b.u() + " " + b.v()));
		final long walls = SiteSurvey.survey(plan, frame, FLAT, true).ops().stream().filter(op -> op.kind() == WorldOp.Kind.FILL && op.y() > GROUND && frame.v(op.x(), op.z()) >= plan.layout().platformLength()
				&& !built.contains(frame.u(op.x(), op.z()) + " " + frame.v(op.x(), op.z()))).count();
		assertEquals(0, walls, "foundation over the ground where nothing is built");
	}
}
