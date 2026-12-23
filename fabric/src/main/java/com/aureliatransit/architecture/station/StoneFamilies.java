package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.gable;
import static com.aureliatransit.architecture.station.RoomModel.mansard;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Roof;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.StationLook.Front;

/** The families of the stone and concrete stations: each has one great motif of its own, which its whole front is set out round. */
final class StoneFamilies {

	private static final String IRON = "minecraft:sandstone_wall";

	private StoneFamilies() {
	}

	/** What they share: ranges of tall bays between pilasters under a deep cornice, and no tower unless the family asks for one. */
	private abstract static class Stone extends StationFamily {

		Stone(Skin skin, String cornice) {
			super(skin, cornice);
		}

		static int by(StationScale scale, int compact, int city, int grand) {
			return scale == StationScale.GRAND ? grand : scale == StationScale.CITY ? city : compact;
		}

		@Override
		Head head() {
			return Head.ROUND;
		}

		@Override
		int wingTop(StationScale scale) {
			return by(scale, 6, 9, 13);
		}

		@Override
		int[] towers(StationScale scale, int side) {
			return new int[0];
		}

		@Override
		int towerWide(StationScale scale) {
			return scale == StationScale.GRAND ? 9 : 7;
		}

		@Override
		int towerTop(StationScale scale, int hallTop) {
			return hallTop + 7;
		}

		@Override
		Roof spire(double half) {
			return flat(1);
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return flat(2);
		}

		@Override
		Roof endRoof(double wide) {
			return flat(3);
		}

		@Override
		void hall(RoomModel m, String name, Front f, StationLook look, int[] clear) {
			trims(m, f.outline());
			if (!f.gallery() && f.scale() != StationScale.COMPACT) {
				m.rowWhereWhole(m(clear[0]), m(clear[1]), m(f.deep()), m(7), window(3, 8, f.hallTop() - 11, head()));
			}
			front(m, name, f, look, clear, m(-f.stand()), m((clear[0] + clear[1]) / 2.0));
		}

		abstract void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle);

		/** The same opening either side of the middle, moved a little where a wall inside meets it. Left out on both sides rather than on one. */
		static void pair(RoomModel m, double middle, double aside, double d, Cut cut) {
			for (final int by : new int[]{0, 1, -1, 2, -2}) {
				final double at = aside + m(by);
				if (m.whole(middle - at, d, cut) && m.whole(middle + at, d, cut)) {
					m.cut(middle - at, d, cut);
					m.cut(middle + at, d, cut);
					return;
				}
			}
		}

		/** The foot of a tower opened to the hall, its courses and its cornice. Returns the middle of its face. */
		double tower(RoomModel m, Front f, StationLook look, int t) {
			final boolean[] tower = f.towers().get(t);
			final int crown = m.top(tower);
			look.opened(m, f, f.sides()[t], towerWide(f.scale()), Math.min(7, f.hallTop() - 2));
			m.band(tower, f.hallTop(), f.hallTop(), skin.trim());
			m.band(tower, crown - 1, crown, skin.trim());
			m.cornice(tower, crown - 1, cornice);
			return look.middle(f, f.sides()[t]);
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 2, by(f.scale(), 3, 5, 4), head()));
			if (f.scale() == StationScale.GRAND) {
				m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 8, 3));
			}
			if (street) {
				m.piers(a0, a1, d, m(BAY), 3, 1, 1, f.wingTop() - 2, skin.trim(), skin.trim());
			}
		}

		@Override
		void trims(RoomModel m, boolean[] outline) {
			final int top = m.top(outline);
			m.band(outline, top - 1, top, skin.trim());
			m.cornice(outline, top - 1, cornice);
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
		}

		@Override
		void pavilion(RoomModel m, Front f, double a, double d, int wide) {
			m.cut(a, d, new Cut(5, 1, f.scale() == StationScale.GRAND ? 10 : f.wingTop() - 2, 4, head(), true, 2));
		}

		@Override
		void sided(RoomModel m, boolean[] outline, Side side, int low) {
			m.bays(outline, side, low, window(3, low, Math.min(7, m.top(outline) - low - 2), head()), m(BAY), skin.wall(), skin.trim());
		}
	}

	/** A broad gable with the hall's great lunette in it between two lesser ones, statues on the piers, tall slate roofs on the ranges: after Paris Gare du Nord. */
	static final class Lunettes extends Stone {

		Lunettes(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 9, 16, 22);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return pitched(false, gable((from + to) / 2, (to - from) / 2, -1e4, 1e4, .5));
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return pitched(true, mansard(2, 4, .15, 5));
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, mansard(2.6, 8, .15, 9));
		}

		@Override
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int half = (clear[1] - clear[0]) / 2;
			if (f.scale() == StationScale.COMPACT) {
				final int span = Math.min(9, half * 2 - 4) / 2 * 2 + 1;
				final Cut arch = new Cut(span, 1, 7, 4, Head.ROUND, false, 2);
				m.cut(middle, d, arch);
				m.orders(middle, d, arch, 1, skin.trim(), skin.trim());
				look.named(m, name, middle, d, top);
				m.coping(middle, d, m(half + 2), top, skin.trim());
				return;
			}
			final boolean grand = f.scale() == StationScale.GRAND;
			final int great = Math.min(grand ? 17 : 13, Math.max(7, half * 2 - 9));
			final boolean broad = half - great / 2 >= 7; // room for a lesser window and its column on each side
			final int aside = (great / 2 + half) / 2 + 1; // midway between the great window's edge and the corner
			final int small = Math.max(3, Math.min(grand ? 9 : 5, (half - great / 2 - 5) / 2 * 2 + 1));
			m.row(middle - m(great / 2.0), middle + m(great / 2.0 + .5), d, m(5), new Cut(3, 1, 5, 4, Head.FLAT, true, 0));
			final Cut lunette = new Cut(great, 9, Math.min(top - (grand ? 8 : 6), top - 10 + great / 2), 0, Head.ROUND, false, 3);
			m.cut(middle, d, lunette);
			m.orders(middle, d, lunette, 2, skin.trim(), skin.wall());
			if (broad) {
				pair(m, middle, m(aside), d, new Cut(3, 1, 5, 4, Head.FLAT, true, 0));
				pair(m, middle, m(aside), d, new Cut(small, 9, Math.max(4, top - 12), 0, Head.ROUND, true, small > 5 ? 2 : 1));
			}
			for (final int s : new int[]{-1, 1}) {
				if (broad) {
					m.column(middle + s * m(great / 2 + 3), d, 1, top - 3, 1, skin.trim(), skin.trim());
				}
				m.column(middle + s * m(half), d, 1, top - 3, 1, skin.trim(), skin.trim());
			}
			m.coping(middle, d, m(half + 2), top, skin.trim());
			look.named(m, name, middle, d, 7);
			for (final int s : new int[]{-1, 1}) {
				m.obelisk(middle + s * m(half), d + m(1), skin.trim());
			}
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
			if (f.scale() != StationScale.COMPACT) {
				m.dormers(a, a, m(2), m(BAY), skin.trim(), "minecraft:mangrove_planks", skin.roofStairs(), skin.roofSlab());
			}
		}
	}

	/** One triumphal arch as high as the hall between coupled columns, a square attic over it with the clock, low ranges like loggias: after Zurich. */
	static final class Triumph extends Stone {

		Triumph(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 10, 20, 27);
		}

		@Override
		int wingTop(StationScale scale) {
			return by(scale, 6, 8, 12);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return flat(1);
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return pitched(true, RoomModel.hip(.6, 4));
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, RoomModel.hip(1, 6));
		}

		@Override
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int half = (clear[1] - clear[0]) / 2;
			final boolean compact = f.scale() == StationScale.COMPACT;
			final int span = compact ? Math.min(7, half * 2 - 4) / 2 * 2 + 1 : Math.min(f.scale() == StationScale.GRAND ? 17 : 13, half * 2 - 7);
			final Cut arch = new Cut(span, 1, top - (compact ? 3 : 4), 5, Head.ROUND, false, 3);
			m.cut(middle, d, arch);
			m.orders(middle, d, arch, compact ? 1 : 2, skin.trim(), skin.trim());
			if (compact) {
				look.named(m, name, middle, d, top);
				return;
			}
			final int inner = span / 2 + 4;
			final boolean broad = half - inner >= 4;
			if (broad) {
				pair(m, middle, m((inner + half) / 2.0 + .5), d, window(3, 2, 5));
				pair(m, middle, m((inner + half) / 2.0 + .5), d, window(3, 10, top - 15, Head.ROUND));
			}
			for (final int s : new int[]{-1, 1}) {
				for (final int at : broad ? new int[]{inner, half} : new int[]{half}) {
					m.column(middle + s * m(at), d, 1, top - 3, 1, skin.trim(), skin.trim());
				}
			}
			m.gablet(middle, m(span / 2.0 + 3), d, top, 8, 0, 1, skin.wall(), skin.trim(), null, false);
			dial(m, middle, d, top + 6, 2.2);
			look.named(m, name, middle, d, top + 2);
			for (final int s : new int[]{-1, 1}) {
				m.obelisk(middle + s * m(half), d + m(1), skin.trim());
				if (broad) {
					m.obelisk(middle + s * m(half - 5), d + m(1), skin.trim());
				}
			}
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			// two arches to a bay, on one pier: a loggia
			m.rowWhereWhole(a0, a1, d, m(3), window(2, 1, by(f.scale(), 4, 6, 6), Head.ROUND).plain());
			if (f.scale() == StationScale.GRAND) {
				m.rowWhereWhole(a0, a1, d, m(3), window(2, 9, 2).plain());
			}
		}
	}

	/** A cliff of stone: three portals the full height of the hall between piers two blocks deep, a stepped attic with horses on its corners, long high ranges: after Milan. */
	static final class Colossal extends Stone {

		Colossal(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		Head head() {
			return Head.FLAT;
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 10, 22, 30);
		}

		@Override
		int wingTop(StationScale scale) {
			return by(scale, 7, 12, 16);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return flat(2);
		}

		@Override
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int half = (clear[1] - clear[0]) / 2;
			final boolean compact = f.scale() == StationScale.COMPACT;
			final int wide = compact || half < 13 ? 3 : 5;
			final int pitch = Math.max(wide + 3, (half * 2 - 1) / 3);
			final Cut portal = new Cut(wide, 1, top - (compact ? 4 : 7), 5, Head.FLAT, false, compact ? 1 : 2);
			m.cut(middle, d, portal);
			pair(m, middle, m(pitch), d, portal);
			for (int n = -2; n <= 1; n++) {
				m.block(middle + m((n + .5) * pitch), d, 3, 1, top - (compact ? 3 : 6), 2, skin.wall());
			}
			m.band(f.outline(), top - 5, top - 5, skin.trim());
			look.named(m, name, middle, d, top - 3);
			if (compact) {
				return;
			}
			m.gablet(middle, m(pitch + 4), d, top + 2, 3, 0, 1, skin.wall(), skin.trim(), null, false);
			m.gablet(middle, m(pitch / 2.0 + 2), d, top + 5, 3, 0, 1, skin.wall(), skin.trim(), null, false);
			for (final int s : new int[]{-1, 1}) {
				m.horse(middle + s * m(half - 1), d, top + 3, skin.trim());
			}
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 2, by(f.scale(), 3, 4, 5)));
			if (f.scale() != StationScale.COMPACT) {
				m.rowWhereWhole(a0, a1, d, m(BAY), window(3, 8, f.scale() == StationScale.GRAND ? 5 : 2));
			}
			if (street) {
				m.piers(a0, a1, d, m(BAY), 3, 2, 1, f.wingTop() - 2, skin.wall(), skin.trim());
			}
		}
	}

	/** A great dome on a drum over the hall between two turrets, domes on the pavilions too: after Antwerp, and with pointed arches after Mumbai. */
	static final class Domed extends Stone {

		private final Head arch;

		Domed(Skin skin, String cornice, Head arch) {
			super(skin, cornice);
			this.arch = arch;
		}

		@Override
		Head head() {
			return arch;
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 8, 14, 20);
		}

		@Override
		int[] towers(StationScale scale, int side) {
			return new int[]{-1, 1};
		}

		@Override
		int towerTop(StationScale scale, int hallTop) {
			return hallTop + (arch == Head.POINTED ? 9 : 3);
		}

		@Override
		Roof spire(double half) {
			return pitched(true, RoomModel.cloister(half * StationGeometry.BLOCKS_PER_METRE - 1, half * StationGeometry.BLOCKS_PER_METRE + 1.5));
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return pitched(true, RoomModel.hip(1, 5));
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to, double front, double back) {
			if (scale == StationScale.COMPACT) {
				return hallRoof(scale, from, to);
			}
			final double ca = (from + to) / 2;
			final double cd = (front + back) / 2 + m(1);
			final double r = Math.min((to - from) / 2, (back - front) / 2) - m(1);
			final double rise = r * StationGeometry.BLOCKS_PER_METRE * 1.15;
			final int drum = arch == Head.POINTED ? 4 : 8;
			// the drum is upright, so that the dome is seen whole over the cornice
			return pitched(false, (a, d, edge) -> {
				final double q = 1 - ((a - ca) * (a - ca) + (d - cd) * (d - cd)) / (r * r);
				return q <= 0 ? Math.min(edge * .5, 1.5) : drum + rise * Math.sqrt(q);
			});
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return pitched(true, RoomModel.hip(1, 5));
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, RoomModel.cloister(wide * StationGeometry.BLOCKS_PER_METRE / 2 - 1, wide * StationGeometry.BLOCKS_PER_METRE / 2));
		}

		@Override
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int wide = clear[1] - clear[0];
			final boolean compact = f.scale() == StationScale.COMPACT;
			final int span = compact ? 5 : f.scale() == StationScale.GRAND ? 11 : 9;
			final Cut portal = new Cut(span, 1, top - (compact ? 3 : 5), 4, compact && arch == Head.POINTED ? Head.SEGMENT : arch, false, span > 5 ? 3 : 0);
			m.cut(middle, d, portal);
			m.orders(middle, d, portal, compact ? 1 : 2, skin.trim(), skin.trim());
			final int aside = (wide - span) / 2;
			if (aside >= 5) {
				pair(m, middle, m(span / 2.0 + aside / 2.0 + 1), d, window(2, 2, compact ? 4 : 5, arch));
				if (!compact) {
					pair(m, middle, m(span / 2.0 + aside / 2.0 + 1), d, window(2, 9, top - 12, arch));
				}
			}
			look.named(m, name, middle, d, compact ? top : top - 2);
			if (!compact) {
				final double centre = (d + m(f.deep())) / 2 + m(1);
				m.lantern(middle, centre, skin.trim(), IRON, skin.roof(), skin.roofStairs());
			}
			for (int t = 0; t < f.towers().size(); t++) {
				final int w = towerWide(f.scale());
				final double a = tower(m, f, look, t);
				final double face = m(-f.stand() - 2);
				final int crown = m.top(f.towers().get(t));
				m.cut(a, face, window(3, 2, 5, arch));
				if (crown - 16 >= 3) {
					m.cut(a, face, window(3, 9, crown - 16, arch));
				}
				if (arch == Head.POINTED) {
					dial(m, a, face, crown - 4, 2.2);
				} else {
					m.cut(a, face, window(3, crown - 5, 3));
				}
				m.lantern(a, face + m(w / 2), skin.trim(), IRON, skin.roof(), skin.roofStairs());
			}
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
			if (main) {
				m.gablet(a, m(3), 0, f.wingTop(), 2, arch == Head.POINTED ? 5 : 2, 1, skin.wall(), skin.trim(), null, arch == Head.POINTED);
			}
		}
	}

	/** White arcades in two storeys under a parapet, a domed kiosk on every corner: after Kuala Lumpur's old station. */
	static final class Kiosks extends Stone {

		Kiosks(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 8, 15, 20);
		}

		@Override
		Roof hallRoof(StationScale scale, double from, double to) {
			return flat(1);
		}

		@Override
		Roof wingRoof(StationScale scale, double deep, double front) {
			return flat(1);
		}

		@Override
		Roof endRoof(double wide) {
			return pitched(true, RoomModel.cloister(wide * StationGeometry.BLOCKS_PER_METRE / 2 - 1, wide * StationGeometry.BLOCKS_PER_METRE / 2 + 1));
		}

		@Override
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int half = (clear[1] - clear[0]) / 2;
			final boolean compact = f.scale() == StationScale.COMPACT;
			final Cut door = new Cut(compact ? 3 : 7, 1, compact ? 5 : 8, 4, Head.ROUND, false, compact ? 0 : 3);
			m.cut(middle, d, door);
			m.orders(middle, d, door, 1, skin.trim(), skin.trim());
			for (final int s : new int[]{-1, 1}) {
				final double from = middle + s * m(door.wide() / 2 + 2);
				final double to = middle + s * m(half);
				m.rowWhereWhole(Math.min(from, to), Math.max(from, to), d, m(5), new Cut(3, 1, compact ? 4 : 6, 0, Head.ROUND, false, 0));
			}
			if (!compact) {
				m.band(f.outline(), 9, 9, skin.trim());
				m.rowWhereWhole(m(clear[0]), m(clear[1]), d, odd(clear[0], clear[1], 5, 3), window(3, 10, top - 12, Head.ROUND).plain());
			}
			look.named(m, name, middle, d, compact ? top : top + 1);
			m.gablet(middle, m(compact ? 4 : 6), d, top + 1, 2, 3, 1, skin.wall(), skin.trim(), null, false);
			for (final int s : new int[]{-1, 1}) {
				kiosk(m, middle + s * m(half), d + m(1));
				if (!compact) {
					kiosk(m, middle + s * m(half), m(f.deep() - 3));
					kiosk(m, middle + s * m(8), d + m(1));
				}
			}
		}

		private void kiosk(RoomModel m, double a, double d) {
			m.lantern(a, d, skin.trim(), IRON, skin.roof(), skin.roofStairs());
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			m.rowWhereWhole(a0, a1, d, m(3), window(2, 1, by(f.scale(), 4, 6, 6), Head.ROUND).plain());
			if (f.scale() == StationScale.GRAND) {
				m.rowWhereWhole(a0, a1, d, m(3), window(2, 9, 3, Head.ROUND).plain());
			}
		}

		@Override
		void accent(RoomModel m, Front f, double a, boolean main) {
			if (main && f.scale() != StationScale.COMPACT) {
				kiosk(m, a, m(1));
			}
		}
	}

	/** A deep beam of board-marked concrete on fins, glass set back between them, and blank ranges lit by one strip under the roof: after Munich. */
	static final class Frame extends Stone {

		Frame(Skin skin, String cornice) {
			super(skin, cornice);
		}

		@Override
		Head head() {
			return Head.FLAT;
		}

		@Override
		int hallTop(StationScale scale) {
			return by(scale, 8, 15, 20);
		}

		@Override
		int wingTop(StationScale scale) {
			return by(scale, 6, 8, 11);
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
		void front(RoomModel m, String name, Front f, StationLook look, int[] clear, double d, double middle) {
			final int top = f.hallTop();
			final int bays = (clear[1] - clear[0] - 3) / 8 * 2 + 1; // odd, so a bay and not a fin stands on the axis
			for (int n = -bays / 2; n <= bays / 2; n++) {
				m.cut(middle + m(4 * n), d, new Cut(3, 1, top - 4, Math.abs(n) <= Math.max(0, bays / 2 - 2) ? 3 : 0, Head.FLAT, false, 0));
			}
			for (int n = -bays / 2; n <= bays / 2 + 1; n++) {
				m.block(middle + m(4 * n - 2), d, 1, 1, top + 1, 2, skin.trim());
			}
			m.porch(m(clear[0] - 1), m(clear[1] + 1), d - m(5), d, 5, "aurelia_transit_architecture:uk_concrete_canopy", skin.trim());
			look.named(m, name, middle, d - m(5), 5);
		}

		@Override
		void trims(RoomModel m, boolean[] outline) {
			final int top = m.top(outline);
			m.band(outline, top - 2, top + 2, skin.trim());
		}

		@Override
		void range(RoomModel m, Front f, double a0, double a1, double d, boolean street) {
			m.rowWhereWhole(a0, a1, d, m(BAY), new Cut(5, f.wingTop() - 4, 2, 0, Head.FLAT, false, 0));
			if (f.scale() == StationScale.GRAND) {
				m.rowWhereWhole(a0, a1, d, m(BAY), new Cut(5, 2, 3, 0, Head.FLAT, false, 0));
			}
		}

		@Override
		void sided(RoomModel m, boolean[] outline, Side side, int low) {
			final int top = m.top(outline);
			m.bays(outline, side, top - 4, new Cut(5, top - 4, 2, 0, Head.FLAT, false, 0), m(BAY), null, null);
		}
	}
}
