package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.gable;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.ridge;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Roof;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.StationLook.Front;

/**
 * A way of building a whole station, not a dress for one: its structure and proportions, where its tower stands, its roofs, what its
 * front is composed of and how passengers find the way in. Every family keeps three rules, which the front is set out from:
 * <ul>
 * <li>one way in is greater than anything beside it, and stands on the axis of the part it leads to, never behind a pier;</li>
 * <li>what shows on the front is what stands behind it: a gable where the hall's roof ends, a pier where its beams come down;</li>
 * <li>the hall is the greatest part, a tower the only thing higher, the ranges lower and plainer than both.</li>
 * </ul>
 */
abstract class StationFamily {

	static final String BRICK_STEP = "minecraft:brick_stairs";
	private static final String CLOCK = "aurelia_transit_architecture:station_analog_clock";
	private static final String DIAL = "minecraft:white_concrete";
	static final int BAY = StationScheme.BAY;

	final Skin skin;
	final String cornice;

	StationFamily(Skin skin, String cornice) {
		this.skin = skin;
		this.cornice = cornice;
	}

	/** The family a building belongs to, or null while it is composed by its {@link StationLook.Manner} alone. */
	static StationFamily of(BuildingStyle building, Skin skin, String cornice) {
		return switch (building) {
			case GOTHIC_BRICK -> new Gothic(skin, cornice);
			case AMSTERDAM -> new Range(skin, cornice);
			case CLINKER -> new Monolith(skin, cornice);
			case PARIS -> new StoneFamilies.Lunettes(skin, cornice);
			case ZURICH -> new StoneFamilies.Triumph(skin, cornice);
			case MILAN -> new StoneFamilies.Colossal(skin, cornice);
			case ANTWERP -> new StoneFamilies.Domed(skin, cornice, Head.ROUND);
			case MUMBAI -> new StoneFamilies.Domed(skin, cornice, Head.POINTED);
			case KUALA_LUMPUR -> new StoneFamilies.Kiosks(skin, cornice);
			case CONCRETE -> new StoneFamilies.Frame(skin, cornice);
			default -> null;
		};
	}

	static double m(double blocks) {
		return blocks / StationGeometry.BLOCKS_PER_METRE;
	}

	// Structure and proportion, in blocks

	abstract Head head();

	/** The eaves of the hall, and of the ranges beside it. */
	abstract int hallTop(StationScale scale);

	abstract int wingTop(StationScale scale);

	/** The sides of the hall a tower stands on; {@code side} is the one the site leaves it to. */
	abstract int[] towers(StationScale scale, int side);

	abstract int towerWide(StationScale scale);

	abstract int towerTop(StationScale scale, int hallTop);

	abstract Roof spire(double half);

	/** The hall's roof, in metres; {@code from} and {@code to} are the part of its front no tower takes. */
	abstract Roof hallRoof(StationScale scale, double from, double to);

	/** The same where the roof is set out from its depth as well; {@code front} and {@code back} are the hall's walls. */
	Roof hallRoof(StationScale scale, double from, double to, double front, double back) {
		return hallRoof(scale, from, to);
	}

	abstract Roof wingRoof(StationScale scale, double deep, double front);

	abstract Roof endRoof(double wide);

	/** The front of the hall and its towers. */
	abstract void hall(RoomModel m, String name, Front f, StationLook look, int[] clear);

	/** The windows of one side of a range, in its bays, and what stands between them. */
	abstract void range(RoomModel m, Front f, double a0, double a1, double d, boolean street);

	/** Courses and corners round one part of the building. */
	abstract void trims(RoomModel m, boolean[] outline);

	/** What breaks a long range's roof on the street. */
	abstract void accent(RoomModel m, Front f, double a, boolean main);

	/** The front of a pavilion that ends a range. */
	abstract void pavilion(RoomModel m, Front f, double a, double d, int wide);

	/** One side of a building in this family's bays, its windows from a height up. */
	abstract void sided(RoomModel m, boolean[] outline, Side side, int low);

	/** The pitch that sets an odd number of openings out between two points, so that the middle one is on the axis. */
	static double odd(int from, int to, int pitch, int wide) {
		final int n = Math.max(1, (to - from + pitch - wide) / pitch);
		return m(n % 2 == 1 ? pitch : Math.max(pitch, (to - from) / Math.max(1, n - 1)));
	}

	void dial(RoomModel m, double a, double d, int y, double r) {
		m.dial(a, d, y, r, skin.trim(), DIAL, CLOCK);
	}

	/** Brick under steep slate: the hall is a nave whose gable stands on the street over one deep doorway, a great window of lancets over it, one tower at its corner. */
	private static final class Gothic extends StationFamily {

		private static final double PITCH = 1.35;

		private Gothic(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		Head head() {
			return Head.POINTED;
		}

		@Override
		int hallTop(StationScale scale) {
			return scale == StationScale.GRAND ? 17 : scale == StationScale.CITY ? 12 : 7;
		}

		@Override
		int wingTop(StationScale scale) {
			return scale == StationScale.GRAND ? 12 : scale == StationScale.CITY ? 7 : 5;
		}

		@Override
		int[] towers(StationScale scale, int side) {
			return new int[]{side};
		}

		@Override
		int towerWide(StationScale scale) {
			return scale == StationScale.GRAND ? 9 : 7;
		}

		@Override
		int towerTop(StationScale scale, int hallTop) {
			return hallTop + (scale == StationScale.GRAND ? 22 : 16);
		}

		@Override
		Roof spire(double half) {
			return pitched(true, (a, d, edge) -> edge * (2.4 + edge * 1.9 / half)); // steeper as it goes up
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return pitched(false, gable((from + to) / 2, (to - from) / 2, -1e4, 1e4, scale == StationScale.GRAND ? 1.1 : PITCH), hip(1, 3));
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return pitched(true, ridge(front + deep / 2, deep / 2, -1e4, 1e4, scale == StationScale.GRAND ? 1.2 : .95));
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, hip(1.6, 12));
		}

		@Override
		void hall(RoomModel m, String name, Front f, StationLook look, int[] clear) {
			final double d = m(-f.stand());
			final int top = f.hallTop();
			final int wide = clear[1] - clear[0];
			final double middle = m((clear[0] + clear[1]) / 2.0);
			final boolean compact = f.scale() == StationScale.COMPACT;
			final boolean grand = f.scale() == StationScale.GRAND;
			trims(m, f.outline());
			// one doorway, recessed in orders, the only wide opening at the foot of the front
			final int door = grand ? 7 : 5;
			final int high = compact ? 6 : grand ? 11 : 9;
			final Cut portal = new Cut(door, 1, high, 4, compact ? Head.SEGMENT : Head.POINTED, false, 0); // a pointed arch this low comes down to people's heads
			m.cut(middle, d, portal);
			m.orders(middle, d, portal, compact ? 1 : 2, skin.trim(), skin.wall());
			// lancets beside it, two and two between buttresses
			final int aside = (wide - door) / 2;
			for (final int s : new int[]{-1, 1}) {
				if (grand) {
					final Cut small = new Cut(3, 1, 7, 4, Head.POINTED, true, 0);
					m.cut(middle + s * m(door / 2.0 + aside / 2.0 + .5), d, small);
				} else if (aside >= 5) {
					m.cut(middle + s * m(door / 2.0 + aside / 2.0 + 1), d, window(2, 3, compact ? 4 : 7, Head.POINTED));
				}
			}
			m.buttress(m(clear[0] - (compact ? 2 : 1)), d, 2, top + 1, skin.wall(), skin.trim(), !compact);
			m.buttress(m(clear[1] + (compact ? 0 : -1)), d, 2, top + 1, skin.wall(), skin.trim(), !compact);
			if (!compact) {
				m.gableWindow(middle, d, top + 5, Math.min(grand ? 13 : 9, wide - 8), grand ? 3 : 2, Head.POINTED);
			}
			look.named(m, name, middle, d, compact ? top : top + 2);
			m.coping(middle, d, m(wide / 2.0 + 1), top, skin.trim());
			if (!f.gallery() && !compact) {
				m.rowWhereWhole(m(clear[0]), m(clear[1]), m(f.deep()), odd(clear[0], clear[1], 5, 2), window(2, 4, top - 6, Head.POINTED));
			}
			for (int t = 0; t < f.towers().size(); t++) {
				final boolean[] tower = f.towers().get(t);
				final int s = f.sides()[t];
				final int w = towerWide(f.scale());
				final int crown = m.top(tower);
				final double a = look.middle(f, s);
				final double face = m(-f.stand() - 2);
				look.opened(m, f, s, w, Math.min(7, top - 2));
				m.cut(a, face, window(2, 3, 6, Head.POINTED).plain());
				m.cut(a, face, window(2, top - 1, 5, Head.POINTED).plain());
				for (final int y : new int[]{top + 6, crown - 9}) {
					m.band(tower, y, y, skin.trim());
				}
				dial(m, a, face, crown - 12, 2.2);
				for (final Side side : Side.values()) {
					m.bays(tower, side, crown - 8, window(2, crown - 8, 6, Head.POINTED).plain(), m(w), null, null);
				}
				m.cornice(tower, crown, cornice);
				m.pinnacles(tower, crown + 1, skin.wall(), skin.trim());
			}
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			// two lights under one head in every bay, a buttress between two bays
			m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 2, f.scale() == StationScale.COMPACT ? 3 : 4, Head.POINTED).lights(1).plain());
			if (f.scale() == StationScale.GRAND) {
				m.rowWhereWhole(a0, a1, d, m(BAY), window(2, 8, 3, Head.POINTED));
			}
			if (street) {
				m.piers(a0, a1, d, m(BAY), 3, 1, 1, f.wingTop() - 2, skin.wall(), skin.trim());
			}
		}

		@Override
		void trims(RoomModel m, boolean[] outline) {
			final int top = m.top(outline);
			for (int y = 6; y < top - 1; y += 5) {
				m.band(outline, y, y, skin.trim()); // brick banded with stone
			}
			m.band(outline, top, top, skin.trim());
			m.cornice(outline, top, cornice);
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
			if (main) {
				m.gablet(a, m(3), 0, f.wingTop(), 1, 6, 2, skin.wall(), skin.trim(), null, true);
				if (f.scale() != StationScale.GRAND) {
					m.cut(a, 0, window(1, f.wingTop() + 2, 3)); // the attic behind a grand range starts higher
				}
			}
		}

		@Override
		void pavilion(RoomModel m, Front f, double a, double d, int wide) {
			m.cut(a, d, new Cut(5, 1, f.scale() == StationScale.GRAND ? 9 : 6, 4, Head.POINTED, true, 1));
		}

		@Override
		void sided(RoomModel m, boolean[] outline, Side side, int low) {
			m.bays(outline, side, low, window(2, low, Math.min(7, m.top(outline) - low - 1), Head.POINTED), m(BAY), skin.wall(), skin.trim());
		}
	}

	/** A long palace of brick banded with stone: two square towers about a broad middle, storeys of cross windows, stepped gables, pavilions at the ends. */
	private static final class Range extends StationFamily {

		private Range(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		Head head() {
			return Head.ROUND;
		}

		@Override
		int hallTop(StationScale scale) {
			return scale == StationScale.GRAND ? 21 : scale == StationScale.CITY ? 17 : 8;
		}

		@Override
		int wingTop(StationScale scale) {
			return scale == StationScale.GRAND ? 13 : scale == StationScale.CITY ? 10 : 6;
		}

		@Override
		int[] towers(StationScale scale, int side) {
			return new int[]{-1, 1};
		}

		@Override
		int towerWide(StationScale scale) {
			return scale == StationScale.GRAND ? 9 : 7;
		}

		@Override
		int towerTop(StationScale scale, int hallTop) {
			return hallTop + (scale == StationScale.GRAND ? 12 : 9);
		}

		@Override
		Roof spire(double half) {
			return pitched(true, hip(2.5, scaleOf(half) ? 8 : 5));
		}

		private static boolean scaleOf(double half) {
			return half > m(4);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return pitched(true, RoomModel.mansard(2.2, scale == StationScale.GRAND ? 9 : 6, .15, scale == StationScale.GRAND ? 10 : 7));
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return pitched(true, RoomModel.mansard(2, 4, .15, 5));
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, RoomModel.mansard(2.4, 9, .2, 10));
		}

		@Override
		void hall(RoomModel m, String name, Front f, StationLook look, int[] clear) {
			final double d = m(-f.stand());
			final int top = f.hallTop();
			final int wide = clear[1] - clear[0];
			final double middle = m((clear[0] + clear[1]) / 2.0);
			final boolean compact = f.scale() == StationScale.COMPACT;
			final boolean grand = f.scale() == StationScale.GRAND;
			trims(m, f.outline());
			final int door = compact ? 5 : grand ? 9 : wide >= 11 ? 7 : 5;
			final int high = compact ? 6 : grand ? 11 : 9;
			final Cut portal = new Cut(door, 1, high, 4, Head.ROUND, false, 0).lights(door > 5 ? 2 : 0);
			m.cut(middle, d, new Cut(door, 1, high, 4, Head.ROUND, false, 0));
			m.orders(middle, d, portal, 1, skin.trim(), skin.trim());
			for (final int s : new int[]{-1, 1}) {
				final int aside = (wide - door) / 2;
				if (aside >= 5) {
					m.cut(middle + s * m(door / 2.0 + aside / 2.0 + 1), d, grand ? new Cut(3, 1, 6, 4, Head.ROUND, true, 0) : window(aside >= 6 ? 3 : 2, 2, 4).lights(1));
				}
			}
			final int storey = high + (compact ? 0 : 3);
			if (top - storey >= 4) {
				// a storey of cross windows over the doorway, the middle three close together
				m.rowWhereWhole(m(clear[0]), m(clear[1]), d, odd(clear[0], clear[1], 4, 3), window(3, storey, Math.min(6, top - storey - 2)).lights(1));
			}
			m.gablet(middle, m(Math.min(wide / 2.0, grand ? 8 : 5)), d, top, grand ? 5 : 3, grand ? 10 : 6, 2, skin.wall(), skin.trim(), null);
			look.named(m, name, middle, d, top + 2);
			for (int t = 0; t < f.towers().size(); t++) {
				final boolean[] tower = f.towers().get(t);
				final int s = f.sides()[t];
				final int w = towerWide(f.scale());
				final int crown = m.top(tower);
				final double a = look.middle(f, s);
				final double face = m(-f.stand() - 2);
				look.opened(m, f, s, w, Math.min(7, top - 2));
				m.cut(a, face, window(3, 2, 4).lights(1).plain());
				for (int y = 8; y + 4 < crown - 8; y += 6) {
					m.cut(a, face, window(3, y, 4).lights(1).plain());
				}
				for (int y = 6; y < crown - 1; y += 3) {
					m.band(tower, y, y, skin.trim());
				}
				dial(m, a, face, crown - 4, w >= 9 ? 3.2 : 2.2);
				m.band(tower, crown - 1, crown, skin.trim());
				m.cornice(tower, crown - 1, cornice);
			}
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			final Cut low = window(3, 2, 3).lights(1);
			m.rowWhereWhole(a0, a1, d, m(BAY), low);
			if (f.scale() != StationScale.COMPACT) {
				m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 7, f.scale() == StationScale.GRAND ? 4 : 2).lights(1));
			}
		}

		@Override
		void trims(RoomModel m, boolean[] outline) {
			final int top = m.top(outline);
			for (int y = 6; y < top - 2; y += 5) {
				m.band(outline, y, y, skin.trim());
			}
			m.band(outline, top - 1, top, skin.trim());
			m.quoins(outline, 2, top - 2, skin.trim());
			m.cornice(outline, top - 1, cornice);
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
			if (main) {
				m.gablet(a, m(3), 0, f.wingTop(), 2, 4, 2, skin.wall(), skin.trim(), null, false);
			} else {
				m.dormers(a, a, m(2), m(BAY), skin.wall(), "minecraft:mangrove_planks", skin.roofStairs(), skin.roofSlab());
			}
		}

		@Override
		void pavilion(RoomModel m, Front f, double a, double d, int wide) {
			m.cut(a, d, new Cut(5, 1, 6, 4, Head.ROUND, true, 1));
			m.cut(a, d, window(5, 8, f.scale() == StationScale.GRAND ? 5 : 3).lights(1));
			m.gablet(a, m(4), d, f.wingTop() + 3, 2, 6, 2, skin.wall(), skin.trim(), null, true);
		}

		@Override
		void sided(RoomModel m, boolean[] outline, Side side, int low) {
			m.bays(outline, side, low, window(3, low, Math.min(6, m.top(outline) - low - 2)).lights(1), m(BAY), null, null);
		}
	}

	/** Plain cubes of dark brick: one arch as high as the hall, a bare square tower beside it, ranges of tall windows between thin piers under a flat top. */
	private static final class Monolith extends StationFamily {

		private Monolith(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		Head head() {
			return Head.ROUND;
		}

		@Override
		int hallTop(StationScale scale) {
			return scale == StationScale.GRAND ? 25 : scale == StationScale.CITY ? 17 : 9;
		}

		@Override
		int wingTop(StationScale scale) {
			return scale == StationScale.GRAND ? 13 : scale == StationScale.CITY ? 9 : 6;
		}

		@Override
		int[] towers(StationScale scale, int side) {
			return new int[]{side};
		}

		@Override
		int towerWide(StationScale scale) {
			return scale == StationScale.GRAND ? 9 : 7;
		}

		@Override
		int towerTop(StationScale scale, int hallTop) {
			return hallTop + (scale == StationScale.GRAND ? 18 : 14);
		}

		@Override
		Roof spire(double half) {
			return flat(1);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return flat(2);
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return flat(1);
		}

		@Override
		Roof endRoof(double wide) {
			return flat(1);
		}

		@Override
		void hall(RoomModel m, String name, Front f, StationLook look, int[] clear) {
			final double d = m(-f.stand());
			final int top = f.hallTop();
			final int wide = clear[1] - clear[0];
			final double middle = m((clear[0] + clear[1]) / 2.0);
			final boolean compact = f.scale() == StationScale.COMPACT;
			trims(m, f.outline());
			// the arch takes most of the front: doors along its foot, glass between brick piers over them
			final int span = Math.min(compact ? 9 : 25, wide - (compact ? 6 : 4)) / 2 * 2 + 1;
			final int high = Math.min(top - (compact ? 3 : 6), compact ? 6 : 2 + span);
			final Cut arch = new Cut(span, 1, high, 4, Head.ROUND, false, 3);
			m.cut(middle, d, arch);
			m.orders(middle, d, arch, compact ? 1 : 2, skin.wall(), skin.trim());
			if (!f.gallery() && !compact) {
				m.rowWhereWhole(m(clear[0]), m(clear[1]), m(f.deep()), odd(clear[0], clear[1], 4, 2), window(2, 8, top - 11).plain());
			}
			look.named(m, name, middle, d, top - 1);
			for (int t = 0; t < f.towers().size(); t++) {
				final boolean[] tower = f.towers().get(t);
				final int s = f.sides()[t];
				final int w = towerWide(f.scale());
				final int crown = m.top(tower);
				final double a = look.middle(f, s);
				final double face = m(-f.stand() - 2);
				look.opened(m, f, s, w, Math.min(7, top - 2));
				// a slit up the shaft and an open belfry
				m.cut(a, face, window(1, 6, top - 8).plain());
				for (final Side side : Side.values()) {
					m.bays(tower, side, crown - 7, window(3, crown - 7, 5).lights(1).plain(), m(w), null, null);
				}
				dial(m, a, face, crown - 11, w >= 9 ? 3.2 : 2.2);
				m.band(tower, crown + 1, crown + 1, skin.trim());
			}
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			// windows as high as the wall, a thin pier between any two
			m.rowWhereWhole(a0, a1, d, m(3), window(2, 2, f.wingTop() - 4).plain());
			if (street) {
				m.piers(a0, a1, d, m(3), 2, 1, 1, f.wingTop() - 1, skin.wall(), skin.wall());
			}
		}

		@Override
		void trims(RoomModel m, boolean[] outline) {
			final int top = m.top(outline);
			m.band(outline, top + 1, top + 2, skin.trim());
			m.band(outline, 1, 1, skin.plinth());
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
		}

		@Override
		void pavilion(RoomModel m, Front f, double a, double d, int wide) {
			m.cut(a, d, new Cut(5, 1, Math.min(10, f.wingTop() - 1), 4, Head.ROUND, false, 1));
		}

		@Override
		void sided(RoomModel m, boolean[] outline, Side side, int low) {
			m.bays(outline, side, low, window(2, low, Math.max(2, m.top(outline) - low - 3)).plain(), m(4), null, null);
		}
	}
}
