package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.StationPlanner.Cell;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plans one railway of a station that has several over each other ({@link StationSite.Line}) with the passes that plan a station's
 * only one: the plan is moved, and turned where the line runs across, so that the line's rails lie at level 0 along {@code v}; the
 * passes run; and what they planned is moved back. Whatever stood before stays exactly as it was.
 */
final class LineFrame {

	private final PlanState plan;
	private final StationSite.Line line;

	LineFrame(PlanState plan, StationSite.Line line) {
		this.plan = plan;
		this.line = line;
	}

	void plan(Runnable passes) {
		final TrackLayout whole = plan.layout;
		final StationLayout site = plan.site;
		final Map<Cell, PlannedBlock> stood = new HashMap<>(plan.cells);
		final Set<Cell> clear = new HashSet<>(plan.air);
		plan.cells.clear();
		stood.forEach((cell, b) -> {
			final Cell in = in(cell);
			plan.cells.put(in, new PlannedBlock(in.u(), in.y(), in.v(), b.role(), b.blockId(), line.across() ? unturn(b.front()) : b.front(), b.text(), b.state()));
		});
		plan.air.clear();
		clear.forEach(cell -> plan.air.add(in(cell)));
		final Map<Cell, PlannedBlock> before = new HashMap<>(plan.cells);
		final List<List<Box>> boxes = List.of(plan.extraHeadroom, plan.extraSupport, plan.extraEnvelopes);
		final int[] counts = boxes.stream().mapToInt(List::size).toArray();
		plan.layout = line.layout();
		plan.site = StationLayout.of(plan.spec, line.layout());

		passes.run();

		plan.layout = whole;
		plan.site = site;
		final Map<Cell, PlannedBlock> planned = new HashMap<>(plan.cells);
		plan.cells.clear();
		planned.forEach((cell, b) -> {
			final Cell out = out(cell);
			plan.cells.put(out, before.get(cell) == b ? stood.get(out) : new PlannedBlock(out.u(), out.y(), out.v(), b.role(), b.blockId(), line.across() ? SubSurface.turn(b.front()) : b.front(), text(b), b.state()));
		});
		final Set<Cell> kept = new HashSet<>(plan.air);
		plan.air.clear();
		kept.forEach(cell -> plan.air.add(out(cell)));
		for (int n = 0; n < counts.length; n++) {
			final List<Box> added = boxes.get(n).subList(counts[n], boxes.get(n).size());
			final List<Box> moved = new ArrayList<>();
			added.forEach(box -> moved.add(out(box)));
			added.clear();
			boxes.get(n).addAll(moved);
		}
		if (line.across()) {
			// the station's own layout has no tracks this way round; their clearances and platforms' headroom go in by themselves
			for (final TrackLayout.Track t : line.layout().tracks()) {
				plan.extraEnvelopes.add(out(new Box(t.u() - StationGeometry.ENVELOPE_HALF_WIDTH, 0, line.layout().vMin() + 1, t.u() + StationGeometry.ENVELOPE_HALF_WIDTH,
						StationGeometry.ENVELOPE_HEIGHT - 1, line.layout().vMax() - 1)));
			}
		}
	}

	/** Its platforms are numbered on from those before it. */
	private String text(PlannedBlock b) {
		return b.blockId().equals(StationPlanner.NUMBER_SIGN) && b.text().matches("\\d+") ? Integer.toString(Integer.parseInt(b.text()) + line.after()) : b.text();
	}

	private Cell out(Cell c) {
		return line.across() ? new Cell(c.v() + line.du(), c.y() + line.dy(), line.dv() - c.u()) : new Cell(c.u() + line.du(), c.y() + line.dy(), c.v() + line.dv());
	}

	private Cell in(Cell c) {
		return line.across() ? new Cell(line.dv() - c.v(), c.y() - line.dy(), c.u() - line.du()) : new Cell(c.u() - line.du(), c.y() - line.dy(), c.v() - line.dv());
	}

	private Box out(Box b) {
		final Cell p = out(new Cell(b.uMin(), b.yMin(), b.vMin()));
		final Cell q = out(new Cell(b.uMax(), b.yMax(), b.vMax()));
		return new Box(Math.min(p.u(), q.u()), p.y(), Math.min(p.v(), q.v()), Math.max(p.u(), q.u()), q.y(), Math.max(p.v(), q.v()));
	}

	/** The other way round from {@link SubSurface#turn}. */
	private static LocalDir unturn(LocalDir dir) {
		return SubSurface.turn(SubSurface.turn(SubSurface.turn(dir)));
	}
}
