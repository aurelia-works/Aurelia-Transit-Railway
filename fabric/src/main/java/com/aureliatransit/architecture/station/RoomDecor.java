package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.RoomModel.Piece;
import com.aureliatransit.architecture.station.RoomModel.Room;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Use;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What makes a finished interior of a plastered box: a dado of tile, stone or timber on a dark skirting, a floor laid to its
 * room's shape, a ceiling set out in panels, greenery by the seats. It works on any room the {@link RoomModel} has built, from
 * the {@link Finish} of the station's look, and only repaints or stands in free air, so it closes no way.
 */
final class RoomDecor {

	/**
	 * The second materials of a look: the dado and how high it goes, the skirting under it, the panels in the wall over it (null for
	 * a plain wall), the beams, the floor's border and figures, whether its ceilings are coffered, and the
	 * wood of the trees that grow where it stands.
	 */
	record Finish(String dado, int high, String skirting, String field, String beam, String border, boolean coffers, String tree) {
	}

	private static final Set<Use> PUBLIC = EnumSet.of(Use.HALL, Use.TICKETS, Use.WAITING, Use.LOUNGE, Use.SHOP, Use.CAFE, Use.PASSAGE);
	/** Cells between two coffers' ribs. */
	private static final int COFFER = 3;
	/** The widest circle laid in a floor, in cells from its middle. */
	private static final int MEDALLION = 7;

	private final RoomModel m;
	private final Finish finish;

	RoomDecor(RoomModel m, Finish finish) {
		this.m = m;
		this.finish = finish;
	}

	/** Walls, floor and ceiling of one room, before its lamps and furniture. */
	void surfaces(Room room, List<int[]> floor) {
		if (!PUBLIC.contains(room.use()) || room.skin().lining() == null) {
			return;
		}
		piers(room, floor);
		dado(room, floor);
		if (finish.field() != null) {
			for (final Side side : Side.values()) {
				fields(room, floor, side);
			}
		}
		floor(room, floor);
		if (finish.coffers() && (room.use() == Use.HALL || room.use() == Use.PASSAGE)) {
			coffers(room, floor);
		}
	}

	/** The widest strip of plaster between two stone corners that is stone as well. */
	private static final int PIER = 3;

	/** A wall no wider than a pier is stone from side to side: the scrap of plaster and tile left between its corners read as a patch. */
	private void piers(Room room, List<int[]> floor) {
		final String plaster = room.skin().lining();
		final String trim = room.skin().trim();
		final Set<Integer> marks = new HashSet<>();
		for (final int[] c : floor) {
			final int top = m.ceilingOver(c[0], c[1], c[2]);
			for (final Side side : Side.values()) {
				final Side on = side.right();
				for (int y = c[1]; y < top; y++) {
					if (!is(c[0] + side.di, y, c[2] + side.dk, plaster)) {
						continue;
					}
					int wide = 1;
					int ends = 0;
					for (final int way : new int[]{-1, 1}) {
						int w = way;
						while (Math.abs(w) <= PIER && is(c[0] + side.di + w * on.di, y, c[2] + side.dk + w * on.dk, plaster)) {
							w += way;
							wide++;
						}
						ends += is(c[0] + side.di + w * on.di, y, c[2] + side.dk + w * on.dk, trim) ? 1 : 0;
					}
					if (ends == 2 && wide <= PIER) {
						marks.add(cell(c[0] + side.di, y, c[2] + side.dk));
					}
				}
			}
		}
		for (final int mark : marks) {
			m.repaint(mark / m.width % m.depth, mark / m.width / m.depth, mark % m.width, trim);
		}
	}

	private boolean is(int i, int y, int k, String block) {
		final Piece wall = m.piece(i, y, k);
		return wall != null && wall.role() == Role.WALL && wall.state().isEmpty() && wall.block().equals(block);
	}

	/** Skirting, dado and the course over it on every plastered wall and pier, lower in a low room. */
	private void dado(Room room, List<int[]> floor) {
		for (final int[] c : floor) {
			for (final Side side : Side.values()) {
				final int i = c[0] + side.di;
				final int k = c[2] + side.dk;
				final Piece foot = m.piece(i, c[1], k);
				if (foot == null || foot.role() != Role.WALL) {
					continue;
				}
				final int ceiling = m.ceilingOver(c[0], c[1], c[2]) - c[1];
				// panelling with nothing in the wall over it goes higher in a high hall
				final int high = Math.min(finish.high() + (finish.field() == null && ceiling >= 13 ? 3 : 0), Math.max(2, ceiling - 3));
				for (int h = 0; h <= high; h++) {
					final Piece wall = m.piece(i, c[1] + h, k);
					if (wall == null || wall.role() != Role.WALL || !wall.state().isEmpty()) {
						continue;
					}
					final boolean stone = wall.block().equals(room.skin().trim());
					if (h == 0 && (stone || wall.block().equals(room.skin().lining()))) {
						m.repaint(i, c[1], k, finish.skirting());
					} else if (h > 0 && wall.block().equals(room.skin().lining())) {
						m.repaint(i, c[1] + h, k, h == high ? room.skin().trim() : finish.dado());
					}
				}
			}
		}
	}

	/** Panels in the walls of a room that face one way: whatever plain plaster is left a cell inside every opening, pilaster and course. */
	private void fields(Room room, List<int[]> floor, Side side) {
		final Side on = side.right();
		final Set<Integer> marks = new HashSet<>();
		for (final int[] c : floor) {
			final int top = m.ceilingOver(c[0], c[1], c[2]);
			for (int y = c[1] + 1; y < Math.max(top, c[1] + 2) || m.space(c[0], y, c[2]) == room.id() && y < c[1] + 40; y++) {
				boolean whole = true;
				for (int h = -1; h <= 1 && whole; h++) {
					for (int w = -1; w <= 1 && whole; w++) {
						final Piece wall = m.piece(c[0] + side.di + w * on.di, y + h, c[2] + side.dk + w * on.dk);
						whole = wall != null && wall.role() == Role.WALL && wall.state().isEmpty() && wall.block().equals(room.skin().lining()) && m.piece(c[0] + w * on.di, y + h, c[2] + w * on.dk) == null;
					}
				}
				if (whole) {
					marks.add(cell(c[0] + side.di, y, c[2] + side.dk));
				}
			}
		}
		for (final int mark : marks) {
			final int k = mark % m.width;
			final int i = mark / m.width % m.depth;
			final int y = mark / m.width / m.depth;
			boolean wide = false;
			for (int n = 0; n < 15 && !wide; n++) { // part of a panel five cells by three: anything less reads as a patch in the plaster
				wide = true;
				for (int o = 0; o < 15 && wide; o++) {
					final int w = n % 5 - o % 5;
					wide = marks.contains(cell(i + w * on.di, y + n / 5 - o / 5, k + w * on.dk));
				}
			}
			if (wide) {
				m.repaint(i, y, k, finish.field());
			}
		}
	}

	private int cell(int i, int y, int k) {
		return (y * m.depth + i) * m.width + k;
	}

	/** Greenery in a stone box with seats round all four sides of it. */
	void seats(int[] c, Room room, String bench) {
		m.planter(c[0], c[1], c[2], room.skin().trim(), false);
		for (final Side side : Side.values()) {
			final Side on = side.right();
			for (int w = -1; w <= 1; w++) {
				m.set(c[0] + 2 * side.di + w * on.di, c[1], c[2] + 2 * side.dk + w * on.dk, Role.BENCH, bench, side, "");
			}
		}
	}

	/** A great lamp in a high room: five shades at two heights, each on its own rod from the ceiling, or three in a row in a later look; false where it has no room. */
	boolean chandelier(int i, int low, int k, String lamp, boolean bar) {
		final int[][] at = bar ? new int[][]{{0, 0, -2}, {0, 0, 0}, {0, 0, 2}} : new int[][]{{0, 0, 0}, {-2, 2, 0}, {2, 2, 0}, {0, 2, -2}, {0, 2, 2}};
		for (final int[] a : at) {
			final int top = m.ceilingOver(i + a[0], low, k + a[2]);
			final Piece over = m.piece(i + a[0], top, k + a[2]);
			if (over == null || !over.state().isEmpty() || !over.role().covers() && over.role() != Role.WALL || top - low - a[1] < 2) {
				return false;
			}
		}
		for (final int[] a : at) {
			m.set(i + a[0], low + a[1], k + a[2], Role.FIXTURE, lamp, Side.TRACKS, "");
			final int top = m.ceilingOver(i + a[0], low + a[1] + 1, k + a[2]);
			for (int y = low + a[1] + 1; y < top && (a[0] != 0 || a[2] != 0); y++) { // the middle one's rod is its room's
				m.set(i + a[0], y, k + a[2], Role.FIXTURE, PlanState.DROP_ROD, Side.RIGHT, PlanState.PLAIN_ROD);
			}
		}
		return true;
	}

	/** A border along the walls, a figure where the paths of a plain floor cross, and a great circle in the middle of a hall. */
	private void floor(Room room, List<int[]> floor) {
		final Set<Integer> cells = new HashSet<>();
		int i0 = Integer.MAX_VALUE, k0 = Integer.MAX_VALUE, i1 = 0, k1 = 0;
		for (final int[] c : floor) {
			cells.add(c[0] * m.width + c[2]);
			i0 = Math.min(i0, c[0]);
			i1 = Math.max(i1, c[0]);
			k0 = Math.min(k0, c[2]);
			k1 = Math.max(k1, c[2]);
		}
		if (Math.min(i1 - i0, k1 - k0) < 5) {
			return;
		}
		// a nave has the way from the doors to the gates laid in its floor: a star across that hides both
		final double mi = (i0 + i1) / 2.0;
		final double mk = (k0 + k1) / 2.0;
		final int widest = room.use() == Use.HALL && !m.isNave(room) ? Math.min(MEDALLION, Math.min(i1 - i0, k1 - k0) / 2 - 3) : 0;
		// nor is there one where a pillar or a wall would cut into it
		final int r = floor.stream().filter(c -> Math.hypot(c[0] - mi, c[2] - mk) <= widest + .5).count() >= FIGURE * Math.PI * widest * widest ? widest : 0;
		// the border follows the walls and passes by what stands free of them
		pillars(cells, i0, i1, k0, k1);
		for (final int[] c : floor) {
			final Piece laid = m.piece(c[0], room.floor(), c[2]);
			if (laid == null || laid.role() != Role.FLOOR || !laid.block().equals(room.skin().floor()) && !laid.block().equals(room.skin().inlay())) {
				continue;
			}
			final boolean rim = near(cells, c[0], c[2], 1);
			final double away = Math.hypot(c[0] - mi, c[2] - mk);
			final String tile;
			if (!rim && near(cells, c[0], c[2], 2)) {
				tile = finish.border();
			} else if (r >= 3 && away <= r + .5) {
				// thin spokes read as scattered tiles from eye height, so the figure is a ring round a solid star
				final double di = Math.abs(c[0] - mi);
				final double dk = Math.abs(c[2] - mk);
				tile = away > r - 1 || away >= 1.3 && (di + dk <= r - 3 || Math.max(di, dk) <= (r - 3) * .7) ? finish.border() : room.skin().floor();
			} else if (!rim && room.skin().inlay() == null && finish.coffers() && (Math.floorMod(c[0] - (int) mi, 8) == 4 || Math.floorMod(c[2] - (int) mk, 8) == 4)) {
				tile = finish.border();
			} else {
				continue;
			}
			m.lay(c[0], room.floor(), c[2], tile);
		}
	}

	/** The part of a floor's figure that has to be there for it to read as one. */
	private static final double FIGURE = .95;

	/** Counts what stands in the middle of a floor as part of it: every cell the outside cannot be reached from without crossing the floor. */
	private void pillars(Set<Integer> cells, int i0, int i1, int k0, int k1) {
		final Set<Integer> outside = new HashSet<>();
		final Deque<int[]> next = new ArrayDeque<>(List.of(new int[]{i0 - 1, k0 - 1}));
		while (!next.isEmpty()) {
			final int[] c = next.pop();
			final int at = c[0] * m.width + c[1];
			if (c[0] >= i0 - 1 && c[0] <= i1 + 1 && c[1] >= k0 - 1 && c[1] <= k1 + 1 && !cells.contains(at) && outside.add(at)) {
				for (final Side side : Side.values()) {
					next.push(new int[]{c[0] + side.di, c[1] + side.dk});
				}
			}
		}
		for (int i = i0; i <= i1; i++) {
			for (int k = k0; k <= k1; k++) {
				if (!outside.contains(i * m.width + k)) {
					cells.add(i * m.width + k);
				}
			}
		}
	}

	/** Whether a cell is within {@code n} of the edge of a floor. */
	private boolean near(Set<Integer> cells, int i, int k, int n) {
		for (int di = -n; di <= n; di += n) {
			for (int dk = -n; dk <= n; dk += n) {
				if (!cells.contains((i + di) * m.width + k + dk)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Thin ribs both ways under a flat ceiling high enough to stand under. */
	private void coffers(Room room, List<int[]> floor) {
		final String slab = RoomModel.slabOf(room.skin().trim());
		if (slab == null) {
			return;
		}
		final int mi = (int) floor.stream().mapToInt(c -> c[0]).average().orElse(0);
		final int mk = (int) floor.stream().mapToInt(c -> c[2]).average().orElse(0);
		for (final int[] c : floor) {
			final int top = m.ceiling(room, c[0], c[2]);
			if (top - room.floor() < 8 || Math.floorMod(c[0] - mi, COFFER) != 0 && Math.floorMod(c[2] - mk, COFFER) != 0 || !m.free(c[0], top - 1, c[2])
					|| Arrays.stream(Side.values()).anyMatch(side -> m.beside(c[0], top - 1, c[2], side))) {
				continue;
			}
			m.set(c[0], top - 1, c[2], Role.WALL, slab, Side.TRACKS, "type=top");
		}
	}

	/** A map of the lines on a bare stretch of wall, one or two to a public room. */
	void notices(Room room, List<int[]> floor) {
		if (!PUBLIC.contains(room.use()) || room.use() == Use.PASSAGE || room.skin().lining() == null) {
			return;
		}
		final List<int[]> placed = new ArrayList<>();
		for (final int[] c : floor) {
			final Side wall = m.wallBehind(c[0], c[1], c[2]);
			if (wall == null || placed.size() == 2 || m.counterBehind(c, wall) || placed.stream().anyMatch(p -> Math.abs(p[0] - c[0]) + Math.abs(p[2] - c[2]) < 16)) {
				continue;
			}
			final Side on = wall.right();
			boolean bare = true;
			for (int w = -3; w <= 3 && bare; w++) {
				for (int y = c[1]; y <= c[1] + 2 && bare; y++) {
					final Piece behind = m.piece(c[0] + wall.di + w * on.di, y, c[2] + wall.dk + w * on.dk);
					bare = behind != null && behind.role() == Role.WALL && m.free(c[0] + w * on.di, y, c[2] + w * on.dk);
				}
			}
			if (bare) {
				for (int w = -1; w <= 1; w++) {
					m.set(c[0] + w * on.di, c[1] + 1, c[2] + w * on.dk, Role.FIXTURE, PlanLineSigns.NETWORK_MAP_ID, wall.opposite(), "");
				}
				placed.add(c);
			}
		}
	}

	/** Shrubs in stone tubs against the walls of a big public room, where a cell on both sides is free. */
	void greenery(Room room, List<int[]> floor) {
		int placed = 0;
		int last = Integer.MIN_VALUE;
		for (final int[] c : floor) {
			final Side wall = m.wallBehind(c[0], c[1], c[2]);
			if (wall == null || placed >= floor.size() / 120 || m.counterBehind(c, wall)) {
				continue;
			}
			final int run = wall.di != 0 ? c[2] : c[0];
			final Side on = wall.right();
			if (Math.floorMod(run, 6) != 2 || Math.abs(run - last) < 3 && placed > 0 && wall.di == 0) {
				continue;
			}
			boolean clear = m.free(c[0], c[1], c[2]) && m.free(c[0], c[1] + 1, c[2]) && m.piece(c[0], c[1] + 2, c[2]) == null;
			for (final int s : new int[]{-1, 1}) {
				clear &= m.free(c[0] + s * on.di, c[1], c[2] + s * on.dk);
			}
			if (clear) {
				m.set(c[0], c[1], c[2], Role.FIXTURE, room.skin().trim(), Side.STREET, "");
				m.set(c[0], c[1] + 1, c[2], Role.FIXTURE, placed % 2 == 0 ? "minecraft:azalea_leaves" : "minecraft:flowering_azalea_leaves", Side.STREET, "persistent=true");
				placed++;
				last = run;
			}
		}
	}
}
