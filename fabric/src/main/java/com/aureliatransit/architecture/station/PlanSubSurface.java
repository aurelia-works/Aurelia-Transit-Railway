package com.aureliatransit.architecture.station;

import java.util.HashMap;
import java.util.Map;

import static com.aureliatransit.architecture.station.StationPlanner.*;

/**
 * A deep tube station's sub-surface level ({@link SubSurface}): the shallow box is planned as a station of its own, then each of its
 * blocks is turned and moved into the deep station's frame. The deep station's own cells win, except in the box's slab row, where
 * the box's stairs and lifts come up through the ticket hall's floor; its street fittings inside the hall (pylons, shelters) are
 * left out, the hall being their street. Its platforms are numbered on from the deep station's.
 * One layer of {@link Planning}: the layers extend one another in order, from {@code PlanState} down to {@code Planning}, and
 * share one set of planned cells.
 */
abstract class PlanSubSurface extends PlanDeep {

	PlanSubSurface(StationSpec spec) {
		super(spec);
	}

	/** A lower level under a station that is not a deep one (a deep station plans its sub-surface level with its hall). */
	void lowerLevel() {
		if (!spec.options().deepStation()) {
			subSurfaceLevel();
		}
	}

	@Override
	void subSurfaceLevel() {
		final SubSurface sub = SubSurface.of(spec);
		if (sub == null) {
			return;
		}
		final StationPlan box = StationPlanner.plan(sub.spec());
		final TrackLayout boxLayout = box.layout();
		final int slab = PlanUnderground.CEILING_Y;
		final int platforms = layout.platforms().size();
		// under a station at ground level its tracks and platforms are the box's roof: the box stays shut under the footprint, its
		// stairs coming up only past the platforms' sides; under a deck (or a deep station's hall) its openings come up into the street
		final boolean shut = !spec.options().deepStation() && !spec.options().raised();
		final Map<Cell, PlannedBlock> own = new HashMap<>();
		for (final PlannedBlock b : box.blocks()) {
			own.put(new Cell(b.u(), b.y(), b.v()), b);
		}
		// the slab row: the box's stairs, lifts and openings win over the hall's floor (its plain slab gives way to the floor)
		for (int bu = 0; bu < boxLayout.width(); bu++) {
			for (int bv = boxLayout.vMin(); bv <= boxLayout.vMax(); bv++) {
				final PlannedBlock b = own.get(new Cell(bu, slab, bv));
				final Cell cell = new Cell(sub.u(bu, bv), slab + sub.dy(), sub.v(bu, bv));
				final PlannedBlock mine = cells.get(cell);
				if (!shut && mine != null && (b == null || b.role() != Role.BUILDING_ROOF) && mine.role().flatFloor()) {
					cells.remove(cell);
				}
			}
		}
		for (final PlannedBlock b : box.blocks()) {
			final int u = sub.u(b.u(), b.v());
			final int y = b.y() + sub.dy();
			final int v = sub.v(b.u(), b.v());
			final boolean inHall = u >= 0 && u < layout.width() && v >= layout.vMin() && v <= layout.vMax();
			// on the street inside the hall only the rails round the openings stand: the hall is the street there
			if (inHall && b.y() > slab && (shut || b.role() != Role.RAILING && b.role() != Role.BARRIER)) {
				continue;
			}
			final String text = b.blockId().equals(NUMBER_SIGN) && b.text().matches("\\d+") ? Integer.toString(Integer.parseInt(b.text()) + platforms) : b.text();
			final Cell cell = new Cell(u, y, v);
			if (cells.containsKey(cell) || air.contains(cell)) {
				skip(b.role(), b.blockId(), cell);
				continue;
			}
			cells.put(cell, new PlannedBlock(u, y, v, b.role(), b.blockId(), SubSurface.turn(b.front()), text, b.state()));
		}
		for (final Box room : box.headroom()) {
			extraHeadroom.add(sub.moved(room));
		}
		// the stairs' headroom up through the slab: on its own the box's street is the ground's top, under the hall it is dug ground,
		// so the openings over the steps are cleared like the deep station's own voids
		for (final PlannedBlock b : box.blocks()) {
			if (b.role() != Role.STAIR && b.role() != Role.ESCALATOR) {
				continue;
			}
			for (int y = b.y() + 1; y <= Math.min(b.y() + 3, slab); y++) {
				if (!own.containsKey(new Cell(b.u(), y, b.v())) && !cells.containsKey(new Cell(sub.u(b.u(), b.v()), y + sub.dy(), sub.v(b.u(), b.v())))) {
					extraHeadroom.add(sub.moved(new Box(b.u(), y, b.v(), b.u(), y, b.v())));
				}
			}
		}
		for (final Box ground : box.supportAreas()) {
			extraSupport.add(sub.moved(ground));
		}
		for (final Box envelope : box.trackEnvelopes()) {
			extraEnvelopes.add(sub.moved(envelope));
		}
	}
}
