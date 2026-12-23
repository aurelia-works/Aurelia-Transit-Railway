package com.aureliatransit.architecture.station;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A station worked out from its rooms. A building is an outline divided completely into rooms, storey by storey; its walls,
 * floors and roof follow from that division, so nothing inside an outline is left over. Doors, windows, stairs and lifts join
 * two spaces and are refused where they would not. Fittings go in last, into cells no door, window or flight needs.
 * <p>
 * Plan positions are metres as seen from the street: {@code a} runs left to right along the front, {@code d} from the street
 * towards the tracks. Heights are blocks: a floor at {@code y} is walked on at {@code y + 1}. {@link #faults()} lists everything
 * that could not be built as asked; an empty list is part of the design's acceptance.
 */
final class RoomModel {

	/** A side of a cell, named as seen from the street. */
	enum Side {
		STREET(-1, 0), TRACKS(1, 0), LEFT(0, -1), RIGHT(0, 1);

		final int di;
		final int dk;

		Side(int di, int dk) {
			this.di = di;
			this.dk = dk;
		}

		Side opposite() {
			return switch (this) {
				case STREET -> TRACKS;
				case TRACKS -> STREET;
				case LEFT -> RIGHT;
				case RIGHT -> LEFT;
			};
		}

		/** The side on the right hand of someone looking this way. */
		Side right() {
			return switch (this) {
				case TRACKS -> RIGHT;
				case RIGHT -> STREET;
				case STREET -> LEFT;
				case LEFT -> TRACKS;
			};
		}
	}

	/** What a room is for; it decides the fittings. */
	enum Use {
		HALL, TICKETS, WAITING, LOUNGE, SHOP, CAFE, OFFICE, TOILETS, PASSAGE, PLAIN
	}

	/** The materials of a building. A null lining leaves walls one block thick; a null ceiling leaves the slab above in sight. */
	record Skin(String wall, String trim, String plinth, String lining, String floor, String inlay, String ceiling, String roof, String roofStairs,
			String roofSlab, String glass) {

		Skin wall(String id) {
			return new Skin(id, trim, plinth, lining, floor, inlay, ceiling, roof, roofStairs, roofSlab, glass);
		}

		Skin lining(String id) {
			return new Skin(wall, trim, plinth, id, floor, inlay, ceiling, roof, roofStairs, roofSlab, glass);
		}

		Skin floors(String id, String accent) {
			return new Skin(wall, trim, plinth, lining, id, accent, ceiling, roof, roofStairs, roofSlab, glass);
		}

		Skin ceiling(String id) {
			return new Skin(wall, trim, plinth, lining, floor, inlay, id, roof, roofStairs, roofSlab, glass);
		}

		Skin roof(String full, String stairs, String slab) {
			return new Skin(wall, trim, plinth, lining, floor, inlay, ceiling, full, stairs, slab, glass);
		}
	}

	record Piece(Role role, String block, Side front, String state, String text) {
	}

	record Part(String name, Use use, boolean[] area) {
	}

	record Storey(int y, List<Part> parts) {
	}

	record Room(int id, String name, Use use, int floor, Skin skin) {
	}

	/** Height of a roof over the wall top, in blocks, at a point; {@code edge} is the distance to the outline in cells. */
	@FunctionalInterface
	interface Form {
		double height(double a, double d, double edge);
	}

	/** A flat roof behind a parapet ({@code forms} empty), or the highest of several forms; {@code loft} closes the rooms below with a ceiling. */
	record Roof(int parapet, List<Form> forms, boolean loft) {
	}

	private static final int OPEN = 0;
	private static final int SOLID = -1;
	private static final int PANE = -2;
	private static final int DOORWAY = -3;
	/** A roof space over a ceiling: closed on purpose. */
	private static final int LOFT = -4;
	private static final int MARGIN = 3;
	private static final double S = StationGeometry.BLOCKS_PER_METRE;

	private final double a0;
	private final double d0;
	private final int y0;
	final int depth;
	final int width;
	final int height;
	private final Piece[] pieces;
	private final short[] space;
	/** Cells fittings keep out of: in front of doors, at the foot and head of stairs. */
	private final BitSet kept = new BitSet();
	private final List<Room> rooms = new ArrayList<>();
	/** The box of each room's cells, by room: {@code {top, i0, i1, k0, k1}}. */
	private final Map<Integer, int[]> extents = new HashMap<>();
	private final List<String> faults = new ArrayList<>();
	private final List<int[]> grounds = new ArrayList<>();
	/** The cells of the walls that stand in the open along the edge of the station. */
	private final BitSet flanks = new BitSet();
	/** Escalator steps, each with the floor it climbs from and the way to its free side: {@code {i, y, k, from, di, dk}}. */
	private final List<int[]> escalators = new ArrayList<>();
	/** Forecourts to set out once the building stands: {@code {i0, i1, k0, k1, y, axis}}. */
	private final List<int[]> squares = new ArrayList<>();
	private BitSet reach;

	RoomModel(double a0, double a1, double d0, double d1, int y0, int y1) {
		this.a0 = a0;
		this.d0 = d0;
		this.y0 = y0;
		this.width = (int) Math.ceil((a1 - a0) * S) + 2 * MARGIN;
		this.depth = (int) Math.ceil((d1 - d0) * S) + 2 * MARGIN;
		this.height = y1 - y0 + 1;
		this.pieces = new Piece[width * depth * height];
		this.space = new short[pieces.length];
		rooms.add(new Room(0, "outside", Use.PLAIN, 0, null));
	}

	// Positions

	/** The cell edge nearest to a distance from the street. */
	int i(double d) {
		return (int) Math.round((d - d0) * S) + MARGIN;
	}

	/** The cell edge nearest to a distance along the front. */
	int k(double a) {
		return (int) Math.round((a - a0) * S) + MARGIN;
	}

	private int at(int i, int y, int k) {
		return ((y - y0) * depth + i) * width + k;
	}

	private boolean in(int i, int y, int k) {
		return i >= 0 && i < depth && k >= 0 && k < width && y >= y0 && y < y0 + height;
	}

	Piece piece(int i, int y, int k) {
		return in(i, y, k) ? pieces[at(i, y, k)] : null;
	}

	int space(int i, int y, int k) {
		return in(i, y, k) ? space[at(i, y, k)] : OPEN;
	}

	boolean set(int i, int y, int k, Role role, String block, Side front, String state) {
		if (!in(i, y, k)) {
			faults.add(block + " outside the site at " + i + "," + y + "," + k);
			return false;
		}
		pieces[at(i, y, k)] = new Piece(role, block, front, state, "");
		return true;
	}

	private void solid(int i, int y, int k, Role role, String block, Side front) {
		if (set(i, y, k, role, block, front, "")) {
			space[at(i, y, k)] = SOLID;
		}
	}

	/** Gives a cell to a room, and the room the box that holds all its cells. */
	private void inside(int id, int i, int y, int k) {
		space[at(i, y, k)] = (short) id;
		final int[] box = extents.computeIfAbsent(id, r -> new int[]{y, i, i, k, k});
		box[0] = Math.max(box[0], y);
		box[1] = Math.min(box[1], i);
		box[2] = Math.max(box[2], i);
		box[3] = Math.min(box[3], k);
		box[4] = Math.max(box[4], k);
	}

	List<String> faults() {
		return faults;
	}

	// Outlines

	boolean[] rect(double a0, double a1, double d0, double d1) {
		final boolean[] m = new boolean[depth * width];
		for (int i = Math.max(0, i(d0)); i < Math.min(depth, i(d1)); i++) {
			for (int k = Math.max(0, k(a0)); k < Math.min(width, k(a1)); k++) {
				m[i * width + k] = true;
			}
		}
		return m;
	}

	/** An outline from corner points {@code a, d, a, d, ...}. */
	boolean[] polygon(double... points) {
		final boolean[] m = new boolean[depth * width];
		final int n = points.length / 2;
		for (int i = 0; i < depth; i++) {
			for (int k = 0; k < width; k++) {
				boolean inside = false;
				for (int p = 0, q = n - 1; p < n; q = p++) {
					final double xp = (points[2 * p] - a0) * S + MARGIN;
					final double yp = (points[2 * p + 1] - d0) * S + MARGIN;
					final double xq = (points[2 * q] - a0) * S + MARGIN;
					final double yq = (points[2 * q + 1] - d0) * S + MARGIN;
					if (yp > i + 0.5 != yq > i + 0.5 && k + 0.5 < (xq - xp) * (i + 0.5 - yp) / (yq - yp) + xp) {
						inside = !inside;
					}
				}
				m[i * width + k] = inside;
			}
		}
		return m;
	}

	boolean[] circle(double ca, double cd, double r) {
		final double[] points = new double[96];
		for (int p = 0; p < 48; p++) {
			points[2 * p] = ca + r * Math.cos(p * Math.PI / 24);
			points[2 * p + 1] = cd + r * Math.sin(p * Math.PI / 24);
		}
		return polygon(points);
	}

	static boolean[] both(boolean[]... areas) {
		final boolean[] m = areas[0].clone();
		for (final boolean[] area : areas) {
			for (int c = 0; c < m.length; c++) {
				m[c] |= area[c];
			}
		}
		return m;
	}

	private boolean[] shrink(boolean[] m) {
		final boolean[] out = new boolean[m.length];
		for (int i = 1; i < depth - 1; i++) {
			for (int k = 1; k < width - 1; k++) {
				final int c = i * width + k;
				out[c] = m[c] && m[c - 1] && m[c + 1] && m[c - width] && m[c + width];
			}
		}
		return out;
	}

	// Buildings

	static Storey storey(int y, Part... parts) {
		return new Storey(y, List.of(parts));
	}

	/** A room filling an area, or with a null area the rest of its storey. A name used on two storeys running is one tall room. */
	static Part room(String name, Use use, boolean[] area) {
		return new Part(name, use, area);
	}

	private Room named(String name, Use use, int floor, Skin skin) {
		for (final Room room : rooms) {
			if (room.name().equals(name)) {
				return room;
			}
		}
		final Room made = new Room(rooms.size(), name, use, floor, skin);
		rooms.add(made);
		return made;
	}

	/** A building: every cell of the outline from the lowest storey to {@code top} becomes a room, a wall, a floor or the roof. The first building to claim a cell keeps it. */
	void mass(boolean[] outline, Skin skin, int top, Roof roof, Storey... storeys) {
		tops.put(outline, top);
		final boolean[] inner = shrink(outline);
		final boolean[] clear = skin.lining() == null ? inner : shrink(inner);
		final BitSet mine = new BitSet();
		final int base = storeys[0].y();
		for (int y = base; y <= y0 + height - 1; y++) {
			for (int c = 0; c < outline.length; c++) {
				mine.set((y - y0) * depth * width + c, outline[c] && space[(y - y0) * depth * width + c] == OPEN);
			}
		}
		if (base == groundOf(base)) {
			grounds.add(bounds(outline, base));
		}
		final boolean pitched = !roof.forms().isEmpty();
		int[] label = new int[outline.length];
		for (int s = 0; s < storeys.length; s++) {
			final Storey storey = storeys[s];
			final int from = storey.y();
			final int to = s + 1 < storeys.length ? storeys[s + 1].y() : top;
			final int[] below = label;
			label = new int[outline.length];
			int loose = 0;
			for (final Part part : storey.parts()) {
				final int id = named(part.name(), part.use(), from, skin).id();
				for (int c = 0; c < outline.length; c++) {
					if (clear[c] && label[c] == 0 && (part.area() == null || part.area()[c])) {
						label[c] = id;
					}
				}
			}
			for (int i = 0; i < depth; i++) {
				for (int k = 0; k < width; k++) {
					final int c = i * width + k;
					if (!outline[c]) {
						continue;
					}
					if (clear[c] && label[c] == 0) {
						loose++;
					}
					final boolean split = clear[c] && (clear[c + 1] && label[c + 1] != label[c] || clear[c + width] && label[c + width] != label[c]);
					final boolean tall = s > 0 && clear[c] && !split && label[c] != 0 && label[c] == below[c];
					for (int y = from; y <= to; y++) {
						final int cell = at(i, y, k);
						if (!mine.get(cell)) {
							continue;
						}
						final boolean slab = y == from || y == to && s + 1 == storeys.length;
						if (!inner[c]) {
							solid(i, y, k, Role.WALL, y <= from && s == 0 || s == 0 && y <= from + 1 ? skin.plinth() : skin.wall(), Side.STREET);
						} else if (!clear[c] || split) {
							solid(i, y, k, Role.WALL, skin.lining() == null ? skin.wall() : skin.lining(), Side.STREET);
						} else if (y == from && !tall) {
							solid(i, y, k, Role.FLOOR, floorBlock(skin, i, k), Side.TRACKS);
						} else if (y == to && s + 1 == storeys.length && !(pitched && !roof.loft())) {
							solid(i, y, k, Role.BUILDING_ROOF, pitched && skin.ceiling() != null ? skin.ceiling() : skin.roof(), Side.TRACKS);
						} else if (skin.ceiling() != null && y == to - 1 && to - from >= 6 && !slab && !(pitched && !roof.loft() && s + 1 == storeys.length)
								&& !continues(storeys, s, label[c], c)) {
							solid(i, y, k, Role.BUILDING_ROOF, skin.ceiling(), Side.TRACKS);
						} else {
							inside(label[c], i, y, k);
							pieces[cell] = null;
						}
					}
				}
			}
			if (loose > 0) {
				faults.add("storey y" + from + " leaves " + loose + " cells of floor without a room");
			}
		}
		if (pitched) {
			pitch(outline, inner, label, top, skin, roof, mine);
		} else {
			parapet(outline, inner, top, skin, roof.parapet(), mine);
		}
	}

	/** The wall top of the building an outline was given to {@link #mass} for. */
	int top(boolean[] outline) {
		return tops.get(outline);
	}

	private final Map<boolean[], Integer> tops = new java.util.IdentityHashMap<>();

	private int groundOf(int y) {
		return Math.min(y, 0);
	}

	/** True when the room at a cell goes on through the storey above, by its name. */
	private boolean continues(Storey[] storeys, int s, int id, int c) {
		if (s + 1 >= storeys.length) {
			return false;
		}
		for (final Part part : storeys[s + 1].parts()) {
			if (part.area() == null || part.area()[c]) {
				return part.name().equals(rooms.get(id).name());
			}
		}
		return false;
	}

	private static String floorBlock(Skin skin, int i, int k) {
		return skin.inlay() != null && (Math.floorMod(i, 6) == 0 || Math.floorMod(k, 6) == 0) ? skin.inlay() : skin.floor();
	}

	private int[] bounds(boolean[] m, int y) {
		int i0 = depth, i1 = 0, k0 = width, k1 = 0;
		for (int c = 0; c < m.length; c++) {
			if (m[c]) {
				i0 = Math.min(i0, c / width);
				i1 = Math.max(i1, c / width);
				k0 = Math.min(k0, c % width);
				k1 = Math.max(k1, c % width);
			}
		}
		return new int[]{i0, i1, k0, k1, y};
	}

	private void parapet(boolean[] outline, boolean[] inner, int top, Skin skin, int high, BitSet mine) {
		for (int i = 0; i < depth; i++) {
			for (int k = 0; k < width; k++) {
				final int c = i * width + k;
				for (int h = 1; h <= high && outline[c] && !inner[c]; h++) {
					if (mine.get(at(i, top + h, k))) {
						solid(i, top + h, k, Role.WALL, h == high ? skin.trim() : skin.wall(), Side.STREET);
					}
				}
			}
		}
	}

	/** One height field over the outline, stepped in stairs and slabs; the room below stays open to it unless a loft closes it off. */
	private void pitch(boolean[] outline, boolean[] inner, int[] label, int top, Skin skin, Roof roof, BitSet mine) {
		final int[] edge = edges(outline);
		final int[] half = new int[outline.length];
		for (int c = 0; c < outline.length; c++) {
			if (outline[c]) {
				final double a = a0 + (c % width + 0.5 - MARGIN) / S;
				final double d = d0 + (c / width + 0.5 - MARGIN) / S;
				double best = 0;
				for (final Form form : roof.forms()) {
					best = Math.max(best, form.height(a, d, edge[c]));
				}
				half[c] = (int) Math.floor(2 * best + 1e-6);
			}
		}
		for (int i = 0; i < depth; i++) {
			for (int k = 0; k < width; k++) {
				final int c = i * width + k;
				if (!outline[c]) {
					continue;
				}
				final int h = half[c];
				int low = h;
				Side down = null;
				int falls = 0;
				for (final Side side : Side.values()) {
					final int n = c + side.di * width + side.dk;
					final int there = outline[n] ? half[n] : 0;
					low = Math.min(low, there);
					if (h - there >= 2) {
						falls++;
						down = side;
					}
				}
				final int full = h / 2;
				final int from = inner[c] ? Math.min(full, low / 2) : 0;
				for (int y = 0; y <= full + (h & 1); y++) {
					final int cell = at(i, top + y, k);
					if (!in(i, top + y, k)) {
						faults.add("roof higher than the site at " + i + "," + k);
						break;
					}
					if (!mine.get(cell) || y == 0 && pieces[cell] != null && roof.loft() && inner[c]) {
						continue;
					}
					if (y < from) {
						if (roof.loft()) {
							space[cell] = LOFT;
						} else {
							inside(besides(label, c), i, top + y, k);
						}
						pieces[cell] = null;
						continue;
					}
					final boolean gable = !inner[c] && y < full;
					if (gable) {
						solid(i, top + y, k, Role.WALL, skin.wall(), Side.STREET);
					} else if (y > full) {
						solid(i, top + y, k, Role.BUILDING_ROOF, skin.roofSlab(), Side.TRACKS);
						pieces[cell] = new Piece(Role.BUILDING_ROOF, skin.roofSlab(), Side.TRACKS, "type=bottom", "");
					} else if (y == full && y > 0 && (h & 1) == 0 && falls == 1) {
						solid(i, top + y, k, Role.BUILDING_ROOF, skin.roofStairs(), down.opposite());
						pieces[cell] = new Piece(Role.BUILDING_ROOF, skin.roofStairs(), down.opposite(), StationPlanner.PITCH_STATE, "");
					} else {
						solid(i, top + y, k, Role.BUILDING_ROOF, skin.roof(), Side.TRACKS);
					}
				}
			}
		}
	}

	/** The room of a cell, or of the one next to a cell of a wall's lining, which ends under an open roof. */
	private int besides(int[] label, int c) {
		for (final int n : new int[]{c, c - 1, c + 1, c - width, c + width, c - width - 1, c - width + 1, c + width - 1, c + width + 1}) {
			if (label[n] != 0) {
				return label[n];
			}
		}
		return 0;
	}

	/** Steps from each cell of an outline to its edge (0 on the wall line). */
	private int[] edges(boolean[] outline) {
		final int[] out = new int[outline.length];
		boolean[] left = outline;
		for (int n = 0; n < Math.max(depth, width); n++) {
			boolean any = false;
			for (int c = 0; c < outline.length; c++) {
				if (left[c]) {
					out[c] = n;
					any = true;
				}
			}
			if (!any) {
				break;
			}
			left = shrink(left);
		}
		return out;
	}

	// Roof forms, in metres on plan and blocks up

	static Roof flat(int parapet) {
		return new Roof(parapet, List.of(), false);
	}

	static Roof pitched(boolean loft, Form... forms) {
		return new Roof(0, List.of(forms), loft);
	}

	/** Rises from every edge at a slope (blocks per block) up to a flat of {@code most}. */
	static Form hip(double slope, double most) {
		return (a, d, edge) -> Math.min(edge * slope, most);
	}

	/** A steep lower slope and a shallow one over it. */
	static Form mansard(double slope, double knee, double upper, double most) {
		return (a, d, edge) -> Math.min(edge * slope <= knee ? edge * slope : knee + (edge - knee / slope) * upper, most);
	}

	/** A gable whose ridge runs from the street to the tracks, centred on {@code ca}, over {@code d0..d1}. */
	static Form gable(double ca, double half, double d0, double d1, double slope) {
		return (a, d, edge) -> d < d0 || d > d1 ? 0 : (half - Math.abs(a - ca)) * S * slope;
	}

	/** A gable whose ridge runs along the front, centred on {@code cd}, over {@code a0..a1}. */
	static Form ridge(double cd, double half, double a0, double a1, double slope) {
		return (a, d, edge) -> a < a0 || a > a1 ? 0 : (half - Math.abs(d - cd)) * S * slope;
	}

	static Form dome(double ca, double cd, double r, double rise) {
		return (a, d, edge) -> {
			final double q = 1 - ((a - ca) * (a - ca) + (d - cd) * (d - cd)) / (r * r);
			return q <= 0 ? 0 : rise * Math.sqrt(q);
		};
	}

	/** A dome over a square: every side of it curves in to a small flat, {@code r} blocks from the edge, for a lantern. */
	static Form cloister(double r, double rise) {
		return (a, d, edge) -> {
			final double q = Math.max(0, 1 - edge / r);
			return rise * Math.sqrt(1 - q * q);
		};
	}

	/** A square spire. */
	static Form spire(double ca, double cd, double half, double rise) {
		return (a, d, edge) -> rise * (1 - Math.max(Math.abs(a - ca), Math.abs(d - cd)) / half);
	}

	/** A half barrel over {@code a0..a1} whose axis runs from the street to the tracks. */
	static Form barrel(double a0, double a1, double rise) {
		return (a, d, edge) -> {
			final double q = (a - (a0 + a1) / 2) / ((a1 - a0) / 2);
			return Math.abs(q) >= 1 ? 0 : rise * Math.sqrt(1 - q * q);
		};
	}

	// Ground, platforms

	/** Paving at a level, wherever nothing stands yet. */
	void paving(boolean[] area, int y, String block) {
		pave(area, y, block);
		grounds.add(bounds(area, y));
	}

	/** Another surface on one cell of paving. */
	void resurface(int i, int y, int k, String block, Side front) {
		if (in(i, y, k) && piece(i, y, k) != null && piece(i, y, k).role() == Role.FLOOR) {
			pieces[at(i, y, k)] = new Piece(Role.FLOOR, block, front, "", "");
		}
	}

	/** As {@link #paving}, on ground that is dug under: it asks for no support of its own. */
	void pave(boolean[] area, int y, String block) {
		for (int c = 0; c < area.length; c++) {
			final int i = c / width;
			final int k = c % width;
			if (area[c] && space(i, y, k) == OPEN && piece(i, y, k) == null) {
				solid(i, y, k, Role.FLOOR, block, Side.TRACKS);
			}
		}
	}

	/** A fence on its own strip of paving along the back of a platform, from one side to the other, wherever no building stands. */
	void fence(double a0, double a1, double d, int floor, String fence, String paving) {
		final int i = i(d) - 1;
		for (int k = k(a0); k < k(a1); k++) {
			if (space(i, floor, k) == OPEN && piece(i, floor, k) == null) {
				solid(i, floor, k, Role.FLOOR, paving, Side.TRACKS);
			}
			if (space(i, floor + 1, k) == OPEN && piece(i, floor + 1, k) == null) {
				set(i, floor + 1, k, Role.BARRIER, fence, Side.TRACKS, "");
			}
		}
		grounds.add(new int[]{i, i, k(a0), k(a1) - 1, floor});
	}

	/** A floor part of the way up a tall room or over the platforms: a landing, a gallery. Its open edges are railed with the rest. */
	void gallery(boolean[] area, int y, String block) {
		for (int c = 0; c < area.length; c++) {
			if (area[c] && (space(c / width, y, c % width) > 0 || space(c / width, y, c % width) == OPEN && piece(c / width, y, c % width) == null)) {
				solid(c / width, y, c % width, Role.FLOOR, block, Side.TRACKS);
			}
		}
	}

	/** A retaining wall round raised ground, wherever nothing stands on its line yet. The ground itself is filled when the station is built. */
	void retain(boolean[] area, int from, int to, String face, String cap) {
		final boolean[] inner = shrink(area);
		for (int c = 0; c < area.length; c++) {
			for (int y = from; y <= to && area[c] && !inner[c]; y++) {
				final int i = c / width;
				final int k = c % width;
				if (space(i, y, k) == OPEN && piece(i, y, k) == null) {
					solid(i, y, k, y == to ? Role.FLOOR : Role.WALL, y == to ? cap : face, Side.STREET);
				}
			}
		}
		grounds.add(bounds(area, from));
	}

	/**
	 * A wall in the open along the edge of a station, one block thick: a plinth, piers standing out on the side away from the
	 * tracks at every bay, a coping, and between the piers round-headed windows where it is high enough to need them.
	 */
	void flank(double a0, double a1, double d0, double d1, int top, Side out, Skin skin) {
		final boolean along = out == Side.STREET || out == Side.TRACKS;
		final int l0 = along ? k(a0) : i(d0);
		final int l1 = (along ? k(a1) : i(d1)) - 1;
		final int x = along ? i(d0) : k(a0);
		final int bays = Math.max(1, (l1 - l0) / 8);
		// how high each bay stands on a building: over its roof the wall is a strip of clerestory lights, square-headed, or plain where there is no height for them
		final int[] feet = new int[bays];
		for (int l = l0; l < l1; l++) {
			final int bay = (int) ((double) (l - l0) * bays / (l1 - l0));
			for (int y = feet[bay]; y <= top; y++) {
				if (space(along ? x : l, y, along ? l : x) != OPEN || piece(along ? x : l, y, along ? l : x) != null) {
					feet[bay] = y + 1;
				}
			}
		}
		for (int l = l0; l <= l1; l++) {
			final int b = (int) Math.round((double) (l - l0) * bays / (l1 - l0));
			final int off = Math.abs(l - l0 - (int) Math.round((double) b * (l1 - l0) / bays));
			final int foot = feet[Math.min(bays - 1, (int) ((double) (l - l0) * bays / (l1 - l0)))];
			final int sill = foot == 0 ? 3 : foot + 1;
			for (int y = 0; y <= top; y++) {
				final int i = along ? x : l;
				final int k = along ? l : x;
				if (space(i, y, k) != OPEN || piece(i, y, k) != null) {
					continue;
				}
				flanks.set(at(i, y, k));
				final int crown = top - 3 - (off == 2 && foot == 0 ? 1 : 0);
				if (top >= 8 && off >= 2 && y >= sill && y <= crown && top - 3 - sill >= 1) {
					solid(i, y, k, Role.WINDOW, off == 4 || y == sill + 2 && top - 3 - sill >= 5 ? skin.trim() : skin.glass(), out);
					space[at(i, y, k)] = PANE;
				} else {
					solid(i, y, k, y == 0 ? Role.FLOOR : Role.WALL, y <= 1 ? skin.plinth() : y == top || y == 2 && top >= 8 ? skin.trim() : skin.wall(), out);
				}
				if (off == 0 && y < top && in(i + out.di, y, k + out.dk) && space(i + out.di, y, k + out.dk) == OPEN && piece(i + out.di, y, k + out.dk) == null) {
					solid(i + out.di, y, k + out.dk, y == 0 ? Role.FLOOR : Role.WALL, y <= 1 ? skin.plinth() : y == top - 1 ? skin.trim() : skin.wall(), out);
				}
			}
		}
		grounds.add(along ? new int[]{x, x, l0, l1, 0} : new int[]{l0, l1, x, x, 0});
	}

	/**
	 * A viaduct along the whole site from its front to {@code d1}: a slab under the railway, a parapet on both faces, and under it,
	 * wherever nothing stands yet, piers every {@code bay} cells from the middle, with vaults of masonry between them or beams on them.
	 */
	void viaduct(double d1, int street, int bay, boolean arched, Skin skin) {
		final int i0 = i(0);
		final int i1 = i(d1) - 1;
		final int middle = k(0);
		final int pier = arched ? 3 : 2;
		final double r = (bay - pier) / 2.0;
		// columns under a frame stand at both faces and no more than nine cells apart between
		final int rows = Math.max(1, (int) Math.ceil((i1 - i0 - 3) / 9.0));
		for (int k = 0; k < width; k++) {
			final int t = Math.floorMod(k - middle + pier / 2, bay);
			final double x = t - pier + 0.5 - r;
			final int soffit = t < pier ? street + 1 : arched ? (int) Math.round(-3 - Math.min(-street - 5, r - Math.sqrt(Math.max(0, r * r - x * x)))) : -2;
			for (int i = i0; i <= i1; i++) {
				final boolean face = i == i0 || i == i1;
				final int row = nearest(i, i0 + 1, i1 - 2, rows);
				final boolean column = i == row || i == row + 1;
				for (int y = street + 1; y <= (face ? 1 : -2); y++) {
					if (space(i, y, k) != OPEN || piece(i, y, k) != null) {
						continue;
					}
					final boolean solid = y >= -2 || (arched ? y >= soffit : t < pier && (column || y >= -4) || column && y == -3);
					if (solid) {
						final boolean ring = arched && face && t >= pier && y == soffit;
						solid(i, y, k, Role.WALL, y == 1 || ring || y == -2 && face ? skin.trim() : y <= street + 2 ? skin.plinth() : skin.wall(), i == i1 ? Side.TRACKS : Side.STREET);
					}
				}
			}
		}
	}

	/** Pilasters on both faces of a viaduct at each pier, up to its parapet, and a course under that. */
	void buttresses(double d1, int street, int bay, String block, String trim) {
		for (int k = 0; k < width; k++) {
			final int t = Math.floorMod(k - k(0) + 1, bay);
			for (final int i : new int[]{i(0) - 1, i(d1)}) {
				for (int y = street + 1; y <= -1; y++) {
					final boolean course = y == -1;
					if (t < 3 && y < -1 || course) {
						if (piece(i(0), y, k) != null && (course || piece(i, y - 1, k) != null)) {
							fix(i, y, k, Role.WALL, course ? trim : block, i < i(0) ? Side.STREET : Side.TRACKS, "");
						}
					}
				}
			}
		}
	}

	/** The one of some rows in equal steps from {@code from} to {@code to} that is nearest to a row and not past it. */
	private static int nearest(int i, int from, int to, int steps) {
		int best = from;
		for (int n = 0; n <= steps; n++) {
			final int row = from + n * (to - from) / steps;
			best = row <= i ? row : best;
		}
		return best;
	}

	/** Marks a platform's floor, which the platform rules lay; only what rises through it is planned here. */
	void platform(int i0, int i1, int k0, int k1) {
		platform(i0, i1, k0, k1, 0);
	}

	/** As above, at another level: the upper of two platforms over each other. */
	void platform(int i0, int i1, int k0, int k1, int y) {
		for (int i = i0; i <= i1; i++) {
			for (int k = k0; k <= k1; k++) {
				if (space(i, y, k) == OPEN || piece(i, y, k) != null && piece(i, y, k).role() != Role.WALL) {
					pieces[at(i, y, k)] = new Piece(Role.PLATFORM_SURFACE, "", Side.STREET, "", "");
					space[at(i, y, k)] = SOLID;
				}
			}
		}
	}

	/** Keeps a train's clearance empty: whatever was planned there is a fault. */
	void clearance(int i0, int i1, int k0, int k1, int y0, int y1) {
		int hit = 0;
		String what = "";
		for (int y = y0; y <= y1; y++) {
			for (int i = i0; i <= i1; i++) {
				for (int k = k0; k <= k1; k++) {
					if (piece(i, y, k) != null) {
						hit++;
						what = piece(i, y, k).block() + " at " + i + "," + y + "," + k;
						pieces[at(i, y, k)] = null;
						space[at(i, y, k)] = OPEN;
					}
				}
			}
		}
		if (hit > 0) {
			faults.add(hit + " blocks in a train's way, as " + what);
		}
	}

	// Openings

	enum Head {
		FLAT, ROUND, POINTED, SEGMENT
	}

	/** An opening's shape: cells wide and high from {@code y}; {@code open} rows from its foot are walked through, the rest is glazed. */
	record Cut(int wide, int y, int high, int open, Head head, boolean dressed, int light) {

		/** Stone mullions between lights so many cells wide, and in a tall window a transom across them. */
		Cut lights(int cells) {
			return new Cut(wide, y, high, open, head, dressed, cells);
		}

		Cut with(Head other) {
			return new Cut(wide, y, high, open, other, dressed, light);
		}

		/** Without the stone surround: the wall runs up to the glass, as between windows that stand close. */
		Cut plain() {
			return new Cut(wide, y, high, open, head, false, light);
		}

		private boolean bar(int w, int h) {
			return light > 0 && (w % (light + 1) == light || high >= 6 && h == high * 3 / 5);
		}
	}

	static Cut door(int wide, int y, int high) {
		return new Cut(wide, y, high, high, Head.FLAT, false, 0);
	}

	/** A doorway with glass over the door, under a round head. */
	static Cut portal(int wide, int y, int high, Head head) {
		return new Cut(wide, y, high, 4, head, true, 0);
	}

	/** An open arch all the way up. */
	static Cut arch(int wide, int y, int high, Head head) {
		return new Cut(wide, y, high, high, head, true, 0);
	}

	static Cut window(int wide, int y, int high) {
		return new Cut(wide, y, high, 0, Head.FLAT, true, 0);
	}

	static Cut window(int wide, int y, int high, Head head) {
		return new Cut(wide, y, high, 0, head, true, 0);
	}

	/** Cuts through the wall nearest to a point that faces the street or the tracks. */
	void cut(double a, double d, Cut cut) {
		cut(a, d, cut, false);
	}

	/** Cuts through the wall nearest to a point that faces along the front. */
	void cutAcross(double a, double d, Cut cut) {
		cut(a, d, cut, true);
	}

	/** The first cells of {@code n} equal bays between two cells, a whole number of cells apart, so no bay is wider than its neighbour. */
	private static int[] bays(int from, int to, double pitch, int wide) {
		final int step = Math.max(wide + 1, (int) Math.round(pitch * S));
		final int n = Math.max(1, (to - from + step - wide) / step);
		final int first = from + (to - from - (n - 1) * step - wide) / 2;
		final int[] out = new int[n];
		for (int p = 0; p < n; p++) {
			out[p] = first + p * step;
		}
		return out;
	}

	/** The middle of the bay nearest to a point, among those {@link #row} makes. */
	double bay(double a0, double a1, double pitch, int wide, double a) {
		return nearest(a0, a1, pitch, wide, a, wide / 2.0);
	}

	/** Where a partition can stand between two of the bays {@link #row} makes, nearest to a point. */
	double between(double a0, double a1, double pitch, int wide, double a) {
		return nearest(a0, a1, pitch, wide, a, wide + (Math.max(wide + 1, Math.round(pitch * S)) - wide) / 2 + 1);
	}

	private double nearest(double a0, double a1, double pitch, int wide, double a, double past) {
		double best = Double.MAX_VALUE;
		for (final int first : bays(k(a0), k(a1), pitch, wide)) {
			final double at = this.a0 + (first + past - MARGIN) / S;
			best = Math.abs(at - a) < Math.abs(best - a) ? at : best;
		}
		return best;
	}

	/** The same opening in equal bays between two points of a wall that faces the street or the tracks. */
	void row(double a0, double a1, double d, double pitch, Cut cut) {
		for (final int first : bays(k(a0), k(a1), pitch, cut.wide())) {
			cut(i(d), first + cut.wide() / 2, cut, false);
		}
	}

	/** As {@link #row}, leaving out each bay where something is cut already or a wall inside meets the opening. */
	void rowWhereWhole(double a0, double a1, double d, double pitch, Cut cut) {
		for (final int first : bays(k(a0), k(a1), pitch, cut.wide())) {
			if (whole(i(d), first, cut)) {
				cut(i(d), first + cut.wide() / 2, cut, false);
			}
		}
	}

	/** Whether an opening about a point would have a wall to go in and nothing behind it. */
	boolean whole(double a, double d, Cut cut) {
		return whole(i(d), k(a) - cut.wide() / 2, cut);
	}

	private boolean whole(int line, int first, Cut cut) {
		boolean whole = false;
		for (int n = 0; n < 5 && !whole; n++) {
			final int i = line + (n + 1) / 2 * ((n & 1) == 0 ? 1 : -1);
			whole = true;
			for (int w = 0; w < cut.wide() && whole; w++) {
				for (int y = cut.y(); y < cut.y() + cut.high() && whole; y++) {
					whole = space(i, y, first + w) == SOLID && through(i, y, first + w, Side.TRACKS) != null;
				}
			}
		}
		return whole;
	}

	/** As {@link #rowAcross}, leaving out each bay where a wall inside meets the opening. */
	void rowWhereWholeAcross(double a, double d0, double d1, double pitch, Cut cut) {
		for (final int first : bays(i(d0), i(d1), pitch, cut.wide())) {
			boolean whole = true;
			for (int w = 0; w < cut.wide() && whole; w++) {
				whole = space(first + w, cut.y(), k(a)) == SOLID && through(first + w, cut.y(), k(a), Side.RIGHT) != null;
			}
			if (whole) {
				cut(first + cut.wide() / 2, k(a), cut, true);
			}
		}
	}

	void rowAcross(double a, double d0, double d1, double pitch, Cut cut) {
		for (final int first : bays(i(d0), i(d1), pitch, cut.wide())) {
			cut(first + cut.wide() / 2, k(a), cut, true);
		}
	}

	private void cut(double a, double d, Cut cut, boolean across) {
		cut(i(d), k(a), cut, across);
	}

	private void cut(int i, int k, Cut asked, boolean across) {
		// an arch that would come down to the heads of those who walk through it is struck flatter
		final Cut cut = asked.open() > 0 && asked.high() >= 3 && rise(asked, 0) < 3
				? asked.with(rise(asked.with(Head.SEGMENT), 0) < 3 ? Head.FLAT : Head.SEGMENT) : asked;
		final Side in = across ? Side.RIGHT : Side.TRACKS;
		final double a = a0 + (k - MARGIN) / S;
		final double d = d0 + (i - MARGIN) / S;
		int[][] wall = null;
		for (int n = 0; n < 12 && wall == null; n++) {
			final int off = (n + 1) / 2 * ((n & 1) == 0 ? 1 : -1);
			final int ci = i + in.di * off;
			final int ck = k + in.dk * off;
			if (space(ci, cut.y(), ck) == SOLID) {
				wall = through(ci, cut.y(), ck, in);
			}
		}
		final String what = (cut.open() > 0 ? "door" : "window") + " at a" + Math.round(a * 10) / 10.0 + " d" + Math.round(d * 10) / 10.0 + " y" + cut.y();
		if (wall == null) {
			faults.add(what + " has no wall between two spaces");
			return;
		}
		final int from = -cut.wide() / 2;
		int blocked = 0;
		for (int w = 0; w < cut.wide(); w++) {
			final int rise = rise(cut, w);
			for (int h = 0; h < cut.high(); h++) {
				int ci = across ? i + from + w : wall[0][0];
				int ck = across ? wall[0][1] : k + from + w;
				final int y = cut.y() + h;
				// a curved wall stands further in or out beside the opening's middle
				for (int n = 1; n <= 8 && space(ci, y, ck) != SOLID; n++) {
					final int off = (n & 1) == 0 ? -n : n;
					ci += in.di * off;
					ck += in.dk * off;
				}
				final int[][] cells = space(ci, y, ck) == SOLID ? through(ci, y, ck, in) : null;
				if (h >= rise) {
					if (h == rise && cut.wide() >= 3 && cells != null && h > 0) {
						haunch(cells, y, w < cut.wide() / 2.0 ? in.right().opposite() : in.right());
					}
					continue;
				}
				if (cells == null) {
					blocked++;
					continue;
				}
				final boolean walked = h < cut.open();
				for (int n = 0; n < cells.length; n++) {
					final int cell = at(cells[n][0], y, cells[n][1]);
					final Piece was = pieces[cell];
					pieces[cell] = null;
					space[cell] = DOORWAY;
					// the glass stands at the back of a thick wall, so a window has a reveal
					if (!walked && n == cells.length - 1) {
						final Skin skin = skinAt(cells, y, in);
						final boolean bar = cut.bar(w, h - cut.open());
						pieces[cell] = new Piece(bar ? Role.WALL : Role.WINDOW, skin == null ? was.block() : bar ? skin.trim() : skin.glass(), in.opposite(), "", "");
						space[cell] = PANE;
					}
				}
				if (walked && h < 3) {
					keepFront(cells, y, in);
				}
				if (walked && h == 0) {
					threshold(cells, y - 1, in);
				}
			}
		}
		if (blocked > 0) {
			faults.add(what + " meets a solid at " + blocked + " cells");
		}
		if (cut.dressed()) {
			dress(wall, cut, in, across, across ? i + from : k + from);
		}
	}

	/** The floor carried through a doorway in place of the wall's own course. */
	private void threshold(int[][] cells, int y, Side in) {
		Piece floor = null;
		for (final int[] c : new int[][]{cells[0], cells[cells.length - 1]}) {
			for (final int sign : new int[]{1, -1}) {
				final Piece beside = piece(c[0] + sign * in.di, y, c[1] + sign * in.dk);
				floor = paved(beside) ? beside : floor;
			}
		}
		for (final int[] c : cells) {
			final Piece was = piece(c[0], y, c[1]);
			if (floor != null && was != null && was.role() == Role.WALL) {
				solid(c[0], y, c[1], Role.FLOOR, floor.block(), Side.TRACKS);
			}
		}
	}

	/** A floor of the building's own, as against a platform's place, whose blocks the plan chooses. */
	private static boolean paved(Piece p) {
		return p != null && p.role().flatFloor() && !p.block().isEmpty();
	}

	/** Rows of an opening's column {@code w} below its head. */
	private static int rise(Cut cut, int w) {
		final double half = cut.wide() / 2.0;
		final double x = Math.abs(w + 0.5 - half) / half;
		return switch (cut.head()) {
			case FLAT -> cut.high();
			case ROUND -> cut.high() - (int) Math.round(half * (1 - Math.sqrt(1 - x * x)));
			case SEGMENT -> cut.high() - (int) Math.round(half * 0.45 * x * x);
			case POINTED -> cut.high() - (int) Math.round(half * 1.35 * (1 - Math.sqrt(Math.max(0, 1 - Math.pow((x + 0.35) / 1.35, 2))) ) );
		};
	}

	/** The corner of an arch: an upside-down stair whose full side is at the jamb. */
	private void haunch(int[][] cells, int y, Side jamb) {
		for (final int[] c : cells) {
			final Piece was = piece(c[0], y, c[1]);
			final String stairs = was == null ? null : STAIRS.get(was.block());
			if (stairs != null) {
				pieces[at(c[0], y, c[1])] = new Piece(Role.WALL, stairs, jamb, "half=top,shape=straight", "");
			}
		}
	}

	/** Stairs that match a wall block, where the game has them. */
	static final Map<String, String> STAIRS = Map.ofEntries(Map.entry("minecraft:bricks", "minecraft:brick_stairs"),
			Map.entry("minecraft:smooth_sandstone", "minecraft:smooth_sandstone_stairs"), Map.entry("minecraft:cut_sandstone", "minecraft:sandstone_stairs"),
			Map.entry("minecraft:sandstone", "minecraft:sandstone_stairs"), Map.entry("minecraft:smooth_quartz", "minecraft:smooth_quartz_stairs"),
			Map.entry("minecraft:stone_bricks", "minecraft:stone_brick_stairs"), Map.entry("minecraft:polished_andesite", "minecraft:polished_andesite_stairs"),
			Map.entry("minecraft:polished_diorite", "minecraft:polished_diorite_stairs"), Map.entry("minecraft:polished_granite", "minecraft:polished_granite_stairs"),
			Map.entry("minecraft:deepslate_tiles", "minecraft:deepslate_tile_stairs"), Map.entry("minecraft:mud_bricks", "minecraft:mud_brick_stairs"));

	private Skin skinAt(int[][] cells, int y, Side in) {
		for (final int sign : new int[]{1, -1}) {
			for (final int[] c : cells) {
				final int id = space(c[0] + in.di * sign, y, c[1] + in.dk * sign);
				if (id > 0) {
					return rooms.get(id).skin();
				}
			}
		}
		return null;
	}

	/** The solid cells from one through the wall to the space each side, the outermost first; null when a side stays closed. */
	private int[][] through(int i, int y, int k, Side in) {
		final List<int[]> out = new ArrayList<>();
		out.add(new int[]{i, k});
		for (final int sign : new int[]{1, -1}) {
			int n = 1;
			while (n <= 5 && space(i + in.di * sign * n, y, k + in.dk * sign * n) == SOLID) {
				out.add(new int[]{i + in.di * sign * n, k + in.dk * sign * n});
				n++;
			}
			final int id = space(i + in.di * sign * n, y, k + in.dk * sign * n);
			if (n > 5 || id != OPEN && id < 0) {
				return null;
			}
		}
		// the side open to the street or the platforms is the outside; between two rooms, the side nearer the street
		out.sort((p, q) -> (p[0] - q[0]) * in.di + (p[1] - q[1]) * in.dk);
		final int[] last = out.get(out.size() - 1);
		if (space(last[0] + in.di, y, last[1] + in.dk) == OPEN && space(out.get(0)[0] - in.di, y, out.get(0)[1] - in.dk) != OPEN) {
			java.util.Collections.reverse(out);
		}
		return out.toArray(new int[0][]);
	}

	/** Free floor on both sides of a doorway. */
	private void keepFront(int[][] cells, int y, Side in) {
		for (final int[] c : cells) {
			for (int n = -4; n <= 4; n++) {
				final int ci = c[0] + in.di * n;
				final int ck = c[1] + in.dk * n;
				if (in(ci, y, ck)) {
					kept.set(at(ci, y, ck));
				}
			}
		}
	}

	/** Stone round an opening in both faces of its wall, with a sill under a window. */
	private void dress(int[][] wall, Cut cut, Side in, boolean across, int from) {
		final Skin skin = skinAt(wall, cut.y(), in);
		if (skin == null) {
			return;
		}
		dress(wall[0], skin, cut, across, from);
		dress(wall[wall.length - 1], skin, cut, across, from);
	}

	private void dress(int[] at, Skin skin, Cut cut, boolean across, int from) {
		final int fi = at[0];
		final int fk = at[1];
		for (int w = -1; w <= cut.wide(); w++) {
			for (int h = cut.open() > 0 ? 0 : -1; h <= cut.high(); h++) {
				final int ci = across ? from + w : fi;
				final int ck = across ? fk : from + w;
				final Piece was = piece(ci, cut.y() + h, ck);
				if (was != null && was.role() == Role.WALL && (was.block().equals(skin.wall()) || was.block().equals(skin.lining())) && space(ci, cut.y() + h, ck) == SOLID) {
					pieces[at(ci, cut.y() + h, ck)] = new Piece(Role.WALL, skin.trim(), was.front(), "", "");
				}
			}
		}
	}

	// Facing: what stands on or in front of a wall. It is set out on the side last named by {@link #facing}, the street's to begin with

	private Side face = Side.STREET;

	/** The side of the buildings that what follows is put on. */
	void facing(Side side) {
		face = side;
	}

	/** The cell line of the wall being faced, at a point on the outline: the last cell inside it on the far sides. */
	private int line(double a, double d) {
		return (face.di != 0 ? i(d) : k(a)) - (face == Side.TRACKS || face == Side.RIGHT ? 1 : 0);
	}

	/** The cell along the wall being faced, at a point. */
	private int along(double a, double d) {
		return face.di != 0 ? k(a) : i(d);
	}

	private int faceI(int line, int x, int out) {
		return face.di != 0 ? line + face.di * out : x;
	}

	private int faceK(int line, int x, int out) {
		return face.di != 0 ? x : line + face.dk * out;
	}

	private boolean wall(int line, int x, int y) {
		return space(faceI(line, x, 0), y, faceK(line, x, 0)) == SOLID;
	}

	/** A wall, or the edge of a porch's roof: anything a sign can be fixed to. */
	private boolean board(int line, int x, int y) {
		final Piece piece = piece(faceI(line, x, 0), y, faceK(line, x, 0));
		return wall(line, x, y) || piece != null && piece.role() == Role.BUILDING_ROOF;
	}

	/** One block {@code out} cells proud of the wall being faced, in the open air. */
	private void face(int line, int x, int out, int y, Role role, String block, String state) {
		fix(faceI(line, x, out), y, faceK(line, x, out), role, block, face, state);
	}

	/** A band one block out from an outline, at a height: a cornice of upside-down stairs, or a thin rib of slabs. */
	void cornice(boolean[] outline, int y, String stairs) {
		final boolean slab = stairs.endsWith("_slab");
		for (int i = 1; i < depth - 1; i++) {
			for (int k = 1; k < width - 1; k++) {
				if (outline[i * width + k] || space(i, y, k) != OPEN || piece(i, y, k) != null) {
					continue;
				}
				for (final Side side : Side.values()) {
					if (outline[(i + side.di) * width + k + side.dk] && space(i + side.di, y, k + side.dk) == SOLID) {
						final Side other = side.right();
						final Side opposite = other.opposite();
						final String shape = outline[(i + other.di) * width + k + other.dk] ? "inner_right" : outline[(i + opposite.di) * width + k + opposite.dk] ? "inner_left" : "straight";
						set(i, y, k, Role.WALL, stairs, side, slab ? "type=top" : "half=top,shape=" + shape);
						break;
					}
				}
				if (piece(i, y, k) == null) {
					// round an outer corner
					for (final Side side : Side.values()) {
						final Side turn = side.right();
						if (outline[(i + side.di + turn.di) * width + k + side.dk + turn.dk] && space(i + side.di + turn.di, y, k + side.dk + turn.dk) == SOLID) {
							set(i, y, k, Role.WALL, stairs, side, slab ? "type=top" : "half=top,shape=outer_right");
							break;
						}
					}
				}
			}
		}
	}

	/** Repaints a band of an outline's outer wall. */
	void band(boolean[] outline, int from, int to, String block) {
		final boolean[] inner = shrink(outline);
		for (int c = 0; c < outline.length; c++) {
			for (int y = from; y <= to && outline[c] && !inner[c]; y++) {
				final Piece was = piece(c / width, y, c % width);
				if (was != null && was.role() == Role.WALL) {
					pieces[at(c / width, y, c % width)] = new Piece(Role.WALL, block, was.front(), "", "");
				}
			}
		}
	}

	/** Piers one block proud of a wall, one each side of every opening {@link #row} or {@link #rowAcross} puts between the same two points. */
	void piers(double from, double to, double at, double pitch, int opening, int wide, int low, int high, String block, String cap) {
		final boolean front = face.di != 0;
		final int[] bays = front ? bays(k(from), k(to), pitch, opening) : bays(i(from), i(to), pitch, opening);
		final int line = line(at, at);
		final int step = bays.length > 1 ? bays[1] - bays[0] : (int) Math.round(pitch * S);
		for (int p = 0; p <= bays.length; p++) {
			final int x = bays[0] + p * step - (step - opening + wide) / 2;
			for (int w = 0; w < wide; w++) {
				for (int y = low; y <= high; y++) {
					if (wall(line, x + w, y)) {
						face(line, x + w, 1, y, Role.WALL, y == high ? cap : block, "");
					}
				}
			}
		}
	}

	/**
	 * Sets out one side of a building in bays, wherever it stands in the open: a window in each where a room is behind the wall, as low
	 * as whole wall and open air allow, and a pier between two, from the ground or the roof below up to the cornice.
	 */
	void bays(boolean[] outline, Side side, int low, Cut cut, double pitch, String pier, String cap) {
		final int top = tops.get(outline);
		final boolean across = side.dk != 0;
		final Side on = across ? Side.TRACKS : Side.RIGHT;
		for (int c = 0; c < outline.length; c++) {
			final int i = c / width;
			final int k = c % width;
			if (!edge(outline, i, k, side) || edge(outline, i - on.di, k - on.dk, side)) {
				continue;
			}
			int run = 1;
			while (edge(outline, i + run * on.di, k + run * on.dk, side)) {
				run++;
			}
			if (run < cut.wide() + 4) {
				continue;
			}
			final int[] first = bays(2, run - 2, pitch, cut.wide());
			for (int y = low; Math.min(cut.high(), top - 1 - y) >= 2; y++) {
				final Cut window = new Cut(cut.wide(), y, Math.min(cut.high(), top - 1 - y), 0, cut.head(), cut.dressed(), cut.light());
				final int from = y;
				final int[] whole = Arrays.stream(first).filter(x -> daylight(i + x * on.di, k + x * on.dk, on, side, from, window)).toArray();
				if (whole.length * 2 < first.length) {
					continue;
				}
				for (final int x : whole) {
					cut(i + (x + cut.wide() / 2) * on.di, k + (x + cut.wide() / 2) * on.dk, window, across);
				}
				break;
			}
			if (pier == null) {
				continue;
			}
			final int step = first.length > 1 ? first[1] - first[0] : (int) Math.round(pitch * S);
			for (int p = 0; p <= first.length; p++) {
				final int x = first[0] + p * step - (step - cut.wide() + 1) / 2;
				if (x >= 0 && x < run) {
					pier(i + x * on.di, k + x * on.dk, side, top - 2, pier, cap);
				}
			}
		}
	}

	private boolean edge(boolean[] outline, int i, int k, Side side) {
		return i > 0 && k > 0 && i < depth - 1 && k < width - 1 && outline[i * width + k] && !outline[(i + side.di) * width + k + side.dk];
	}

	/** Whether a window and its jambs can go into a wall: whole wall, open air before it, and a room behind with nothing against it. */
	private boolean daylight(int i, int k, Side on, Side side, int low, Cut cut) {
		for (int w = -1; w <= cut.wide(); w++) {
			for (int y = low - 1; y <= low + cut.high(); y++) {
				final int ci = i + w * on.di;
				final int ck = k + w * on.dk;
				if (!plain(ci, y, ck)) {
					return false;
				}
				for (int n = 1; n <= 2 && y >= low && y < low + cut.high(); n++) {
					if (space(ci + n * side.di, y, ck + n * side.dk) != OPEN || piece(ci + n * side.di, y, ck + n * side.dk) != null) {
						return false;
					}
				}
				if (w < 0 || w == cut.wide() || y < low || y == low + cut.high()) {
					continue;
				}
				int n = 1;
				while (n <= 5 && space(ci - n * side.di, y, ck - n * side.dk) == SOLID) {
					n++;
				}
				if (n > 5 || space(ci - n * side.di, y, ck - n * side.dk) <= 0 || piece(ci - n * side.di, y, ck - n * side.dk) != null) {
					return false;
				}
			}
		}
		return true;
	}

	/** One pier a block proud of a wall, on a base, under a cap; none where it would stand on nothing, on a platform or in a way to a door. */
	private void pier(int i, int k, Side side, int to, String block, String cap) {
		final int oi = i + side.di;
		final int ok = k + side.dk;
		int from = to + 1;
		while (from > 1 && plain(i, from - 1, k) && space(oi, from - 1, ok) == OPEN && piece(oi, from - 1, ok) == null) {
			from--;
		}
		final Piece under = piece(oi, from - 1, ok);
		if (to - from < 3 || kept.get(at(oi, from, ok)) || under != null && (under.role().platformFloor() || !under.state().isEmpty()) || from > 1 && under == null) {
			return;
		}
		for (int y = from; y <= to; y++) {
			fix(oi, y, ok, Role.WALL, y == from || y == to ? cap : block, side, "");
		}
	}

	/** A great glazed arch, a segment of a circle, its stone mullions running up between lights of {@code light} cells. */
	void greatWindow(double a, double d, int y, int wide, int high, int light) {
		cut(a, d, new Cut(wide, y, high, 0, Head.ROUND, false, light));
	}

	/** The orders of a deep doorway: rings of stone round an opening's sides and head, each standing a block further out than the one inside it. */
	void orders(double a, double d, Cut cut, int count, String stone, String between) {
		final int mid = along(a, d);
		final int line = line(a, d);
		for (int n = 1; n <= count; n++) {
			final Cut outer = new Cut(cut.wide() + 2 * n, cut.y(), cut.high() + n, 0, cut.head(), false, 0);
			final Cut inner = new Cut(outer.wide() - 2, cut.y(), outer.high() - 1, 0, cut.head(), false, 0);
			for (int w = 0; w < outer.wide(); w++) {
				final int to = rise(outer, w);
				final int from = w == 0 || w == outer.wide() - 1 ? 0 : rise(inner, w - 1);
				for (int h = from; h < to; h++) {
					final int x = mid - outer.wide() / 2 + w;
					for (int out = 1; out <= n && wall(line, x, cut.y() + h); out++) {
						face(line, x, out, cut.y() + h, Role.WALL, n == count ? stone : between, "");
					}
				}
			}
		}
	}

	/** The top of the wall being faced, at a cell along it. */
	private int wallTop(int line, int x, int from) {
		int y = from;
		while (wall(line, x, y + 1)) {
			y++;
		}
		return y;
	}

	/** A window as high as the gable over it leaves room for. */
	void gableWindow(double a, double d, int y, int wide, int light, Head head) {
		final int mid = along(a, d);
		final int line = line(a, d);
		final int odd = (wide - 1) / 2 * 2 + 1;
		for (int high = height; high >= 4 && odd >= 3; high--) {
			final Cut cut = new Cut(odd, y, high, 0, head, true, light);
			boolean room = true;
			for (int w = 0; w < odd && room; w++) {
				room = wallTop(line, mid - odd / 2 + w, y) >= y + rise(cut, w) + 2;
			}
			if (room) {
				cut(a, d, cut);
				return;
			}
		}
	}

	/** Stone along the rake of a gable, standing over the slate behind it, with a cross on its point. */
	void coping(double a, double d, double half, int eaves, String stone) {
		final int mid = along(a, d);
		final int line = line(a, d);
		final int wide = (int) Math.round(half * S);
		int peak = eaves;
		for (int w = -wide; w <= wide; w++) {
			final int x = mid + w;
			int from = eaves;
			while (from < eaves + 24 && !wall(line, x, from)) {
				from++; // over the head of a window that rises into the gable
			}
			if (!wall(line, x, from)) {
				continue;
			}
			final int top = wallTop(line, x, from);
			pieces[at(faceI(line, x, 0), top, faceK(line, x, 0))] = new Piece(Role.WALL, stone, face, "", "");
			solid(faceI(line, x, 0), top + 1, faceK(line, x, 0), Role.WALL, stone, face);
			for (int y = from; y < top; y++) {
				final Piece under = piece(faceI(line, x, 0), y, faceK(line, x, 0));
				if (under != null && under.role() == Role.BUILDING_ROOF) {
					// a covering two cells thick shows through the stone as a hole
					pieces[at(faceI(line, x, 0), y, faceK(line, x, 0))] = new Piece(Role.WALL, stone, face, "", "");
				}
			}
			peak = w == 0 ? top + 1 : peak;
		}
		stack(faceI(line, mid, 0), faceK(line, mid, 0), peak + 1, stone, "minecraft:sandstone_wall", "minecraft:lightning_rod");
	}

	/** A buttress in two stages, the lower two blocks deep, each with a sloped head, and a pinnacle on it over the eaves. */
	void buttress(double a, double d, int wide, int top, String block, String stone, boolean pinnacle) {
		final int x0 = along(a, d);
		final int line = line(a, d);
		final String step = STAIRS.get(stone);
		final int stage = top * 3 / 5;
		for (int w = 0; w < wide; w++) {
			for (int y = 1; y <= top && wall(line, x0 + w, y); y++) {
				for (int out = 1; out <= (y <= stage ? 2 : 1); out++) {
					final boolean head = out == 2 && y == stage || y == top;
					face(line, x0 + w, out, y, Role.WALL, head && !pinnacle || out == 2 && y == stage ? stone : block, "");
				}
				if (y == stage + 1 && step != null) {
					fix(faceI(line, x0 + w, 2), y, faceK(line, x0 + w, 2), Role.WALL, step, face.opposite(), "half=bottom,shape=straight");
				}
			}
			for (int n = 1; pinnacle && n <= 3; n++) {
				fix(faceI(line, x0 + w, 1), top + n, faceK(line, x0 + w, 1), Role.WALL, n == 3 ? stone : block, face, "");
			}
		}
		if (pinnacle) {
			fix(faceI(line, x0, 1), top + 4, faceK(line, x0, 1), Role.WALL, "minecraft:sandstone_wall", face, "");
		}
	}

	/** A pinnacle on each corner of a tower, at the foot of its spire. */
	void pinnacles(boolean[] outline, int y, String block, String stone) {
		final int[] b = bounds(outline, y);
		for (final int i : new int[]{b[0], b[1]}) {
			for (final int k : new int[]{b[2], b[3]}) {
				for (int n = 0; n < 4; n++) {
					final Piece was = piece(i, y + n, k);
					if (was == null || was.role() == Role.BUILDING_ROOF) {
						solid(i, y + n, k, Role.WALL, n == 3 ? stone : block, Side.STREET);
					}
				}
				fix(i, y + 4, k, Role.WALL, "minecraft:sandstone_wall", Side.STREET, "");
				fix(i, y + 5, k, Role.FIXTURE, "minecraft:lightning_rod", Side.STREET, "");
			}
		}
	}

	/**
	 * The ring of an arch standing out from a wall: between two radii, in cells, about the centre an arch
	 * {@code high} over its springing at {@code y} is struck from.
	 */
	void archivolt(double a, double d, int y, double inner, double outer, int high, int out, String stone) {
		final int mid = along(a, d);
		final int line = line(a, d);
		final double centre = y + high - inner;
		final int n = (int) Math.ceil(outer);
		for (int w = -n; w <= n; w++) {
			for (int h = y; h <= centre + outer; h++) {
				final double r = Math.hypot(w, h - centre);
				if (r < inner || r > outer || !wall(line, mid + w, h)) {
					continue;
				}
				for (int o = 1; o <= out; o++) {
					face(line, mid + w, o, h, Role.WALL, stone, "");
				}
			}
		}
	}

	/** Solid stone set into a window, standing on its sill: what a clock is mounted on. */
	void panel(double a, double d, int wide, int from, int to, String stone) {
		for (int w = 0; w < wide; w++) {
			for (int y = from; y <= to; y++) {
				solid(faceI(line(a, d), along(a, d) - wide / 2 + w, 0), y, faceK(line(a, d), along(a, d) - wide / 2 + w, 0), Role.WALL, stone, face);
			}
		}
	}

	/** A standing figure on a ledge: a robe, shoulders, a head. */
	void figure(double a, double d, int y, String stone) {
		final int line = line(a, d);
		final int x = along(a, d);
		for (int h = 0; h < 5; h++) {
			for (int w = -1; w <= 1; w++) {
				if (w == 0 || h < 2 || h == 3) {
					face(line, x + w, 0, y + h, Role.WALL, stone, "");
				}
			}
		}
	}

	private int highest(int i, int k) {
		int y = y0 + height - 1;
		while (y > y0 && piece(i, y, k) == null) {
			y--;
		}
		return y;
	}

	/** A robed figure five metres tall with a torch held up, on a pedestal, on whatever is highest at a point. */
	void statue(double a, double d, String stone) {
		final int i = i(d);
		final int k = k(a);
		final int y = highest(i, k);
		for (int h = 0; h <= 9; h++) {
			for (int di = -1; di <= 1; di++) {
				for (int dk = -1; dk <= 1; dk++) {
					final int off = Math.abs(di) + Math.abs(dk);
					// pedestal, robe, shoulders, head; the torch arm on one side
					if (off == 0 && h <= 7 || h <= 1 || off == 1 && h <= 4 || di == 0 && dk == 1 && h >= 6 || di == 0 && off == 1 && h == 6) {
						fix(i + di, y + h, k + dk, Role.WALL, stone, Side.STREET, "");
					}
				}
			}
		}
	}

	/** A tapering stone on a pedestal, on whatever is highest at a point: what ends a classical cornice. */
	void obelisk(double a, double d, String stone) {
		final int i = i(d);
		final int k = k(a);
		final int y = highest(i, k);
		final String slab = slabOf(stone);
		for (int di = -1; di <= 1; di++) {
			for (int dk = -1; dk <= 1; dk++) {
				fix(i + di, y, k + dk, Role.WALL, stone, Side.STREET, "");
				if (slab != null && (di != 0 || dk != 0)) {
					fix(i + di, y + 1, k + dk, Role.WALL, slab, Side.STREET, "type=bottom");
				}
			}
		}
		for (int h = 1; h <= 4; h++) {
			fix(i, y + h, k, Role.WALL, stone, Side.STREET, "");
		}
		fix(i, y + 5, k, Role.WALL, "minecraft:lightning_rod", Side.STREET, "facing=up");
	}

	/** Atlas under the globe, on a pedestal, on whatever is highest at a point. */
	void globe(double a, double d, String stone, String bronze) {
		final int i = i(d);
		final int k = k(a);
		final int y = highest(i, k);
		for (int di = -1; di <= 1; di++) {
			for (int dk = -2; dk <= 2; dk++) {
				fix(i + di, y, k + dk, Role.WALL, stone, Side.STREET, "");
				fix(i + di, y + 1, k + dk, Role.WALL, stone, Side.STREET, "");
				if (Math.abs(dk) < 2 && di == 0) {
					fix(i, y + 2, k + dk, Role.WALL, bronze, Side.STREET, "");
				}
			}
		}
		fix(i, y + 3, k, Role.WALL, bronze, Side.STREET, "");
		for (int dy = -2; dy <= 2; dy++) {
			for (int di = -2; di <= 2; di++) {
				for (int dk = -2; dk <= 2; dk++) {
					if (di * di + dk * dk + dy * dy <= 5) {
						fix(i + di, y + 6 + dy, k + dk, Role.WALL, bronze, Side.STREET, "");
					}
				}
			}
		}
	}

	/** A half-round column of the giant order: base and capital a cell wider than its shaft. */
	void column(double a, double d, int from, int to, int wide, String shaft, String stone) {
		final int x = along(a, d) - wide / 2;
		final int line = line(a, d);
		for (int y = from; y <= to; y++) {
			final boolean ends = y == from || y >= to - 1;
			for (int w = ends ? -1 : 0; w < (ends ? wide + 1 : wide); w++) {
				if (wall(line, x + w, y)) {
					face(line, x + w, 1, y, Role.WALL, ends ? stone : shaft, "");
				}
			}
			for (int w = 0; w < wide && ends; w++) {
				face(line, x + w, 2, y, Role.WALL, stone, "");
			}
		}
	}

	/** A plain projection from a wall, {@code out} blocks proud. */
	void block(double a, double d, int wide, int from, int to, int out, String stone) {
		final int x = along(a, d) - wide / 2;
		final int line = line(a, d);
		for (int n = 1; n <= out; n++) {
			for (int w = 0; w < wide; w++) {
				for (int y = from; y <= to; y++) {
					if (wall(line, x + w, y)) {
						face(line, x + w, n, y, Role.WALL, stone, "");
					}
				}
			}
		}
	}

	/** A raised frame with a low arched head round a group of windows. */
	void dressings(double a, double d, int half, int from, int to, String stone) {
		final int x = along(a, d);
		final int line = line(a, d);
		for (int w = -half; w <= half; w++) {
			final int head = to - (w * w) / (half * 2);
			for (int y = from; y <= head; y++) {
				if ((Math.abs(w) == half || y >= head - 1 || y == from) && wall(line, x + w, y)) {
					face(line, x + w, 1, y, Role.WALL, stone, "");
				}
			}
		}
	}

	/** A winged horse on a plinth: enough of one to be read from the square. */
	void horse(double a, double d, int y, String stone) {
		final int i = i(d);
		final int k = k(a);
		for (int di = 0; di < 3; di++) {
			for (int dk = -1; dk <= 1; dk++) {
				fix(i + di, y, k + dk, Role.WALL, stone, Side.STREET, "");
			}
		}
		final int[][] body = {{0, 1, 0}, {2, 1, 0}, {0, 2, 0}, {2, 2, 0}, {0, 3, 0}, {1, 3, 0}, {2, 3, 0}, {0, 4, 0}, {-1, 5, 0}, {0, 5, 0}, {1, 4, 0}, {1, 4, -1}, {1, 4, 1}, {1, 5, -1}, {1, 5, 1}, {2, 5, -1}, {2, 5, 1}, {2, 6, -1}, {2, 6, 1}};
		for (final int[] b : body) {
			fix(i + b[0], y + b[1], k + b[2], Role.WALL, stone, Side.STREET, "");
		}
	}

	/** Glass in place of a roof's covering over an area; the frame stays every fourth cell. */
	void skylight(boolean[] area, int from, String glass) {
		for (int c = 0; c < area.length; c++) {
			final int i = c / width;
			final int k = c % width;
			if (!area[c] || Math.floorMod(i, 4) == 0 || Math.floorMod(k, 9) == 0) {
				continue;
			}
			for (int y = from; y < y0 + height; y++) {
				final Piece was = piece(i, y, k);
				if (was != null && was.role() == Role.BUILDING_ROOF) {
					pieces[at(i, y, k)] = new Piece(Role.BUILDING_ROOF, glass, Side.TRACKS, "", "");
				}
			}
		}
	}

	/** Dressed stones up every outer corner of an outline, long and short by turns. */
	void quoins(boolean[] outline, int from, int to, String block) {
		for (int i = 1; i < depth - 1; i++) {
			for (int k = 1; k < width - 1; k++) {
				for (final Side side : Side.values()) {
					final Side turn = side.right();
					if (!outline[i * width + k] || outline[(i + side.di) * width + k + side.dk] || outline[(i + turn.di) * width + k + turn.dk]) {
						continue;
					}
					for (int y = from; y <= to; y++) {
						repaint(i, y, k, block);
						if (Math.floorMod(y, 4) < 2) {
							repaint(i - side.di, y, k - side.dk, block);
						} else {
							repaint(i - turn.di, y, k - turn.dk, block);
						}
					}
				}
			}
		}
	}

	/** Another tile in a floor that is laid. */
	void lay(int i, int y, int k, String block) {
		pieces[at(i, y, k)] = new Piece(Role.FLOOR, block, Side.TRACKS, "", "");
	}

	void repaint(int i, int y, int k, String block) {
		final Piece was = piece(i, y, k);
		if (was != null && was.role() == Role.WALL && space(i, y, k) == SOLID) {
			pieces[at(i, y, k)] = new Piece(Role.WALL, block, was.front(), "", "");
		}
	}

	/** A stepped gable on the wall line at {@code d}: a panel {@code shoulder} high over the eaves, then steps to a peak, coped in stone, a finial on top. */
	void gablet(double ca, double half, double d, int eaves, int shoulder, int rise, int step, String wall, String cope, String medallion) {
		gablet(ca, half, d, eaves, shoulder, rise, step, wall, cope, medallion, true);
	}

	/** The same, with or without its finial. */
	void gablet(double ca, double half, double d, int eaves, int shoulder, int rise, int step, String wall, String cope, String medallion, boolean finial) {
		final int i = i(d);
		final int mid = k(ca);
		final int wide = (int) Math.round(half * S);
		int peak = eaves;
		for (int w = -wide; w <= wide; w++) {
			final int up = shoulder + Math.min(rise, (wide - Math.abs(w)) * rise / wide / step * step + step);
			for (int y = eaves; y <= eaves + up; y++) {
				final boolean edge = y >= eaves + up - 1 || Math.abs(w) == wide;
				solid(i, y, mid + w, Role.WALL, edge ? cope : wall, Side.STREET);
			}
			peak = Math.max(peak, eaves + up);
		}
		if (medallion != null) {
			for (int w = -1; w <= 1; w++) {
				for (int h = 0; h < 3; h++) {
					solid(i, eaves + shoulder + h - 1, mid + w, Role.WALL, w == 0 && h == 1 ? medallion : cope, Side.STREET);
				}
			}
		}
		if (finial) {
			stack(i, mid, peak + 1, cope, "minecraft:sandstone_wall", "minecraft:lightning_rod");
		}
	}

	/** Blocks one on another on whatever is under them. */
	private void stack(int i, int k, int y, String... blocks) {
		for (int n = 0; n < blocks.length; n++) {
			fix(i, y + n, k, Role.FIXTURE, blocks[n], Side.STREET, "");
		}
	}

	/** An open lantern on a steep roof's flat top: four posts under a small spire. */
	void lantern(double ca, double cd, String stone, String post, String roof, String stairs) {
		final int i = i(cd);
		final int k = k(ca);
		int y = y0 + height - 1;
		while (y > y0 && piece(i, y, k) == null) {
			y--;
		}
		for (int di = -1; di <= 1; di++) {
			for (int dk = -1; dk <= 1; dk++) {
				final boolean corner = di != 0 && dk != 0;
				final Piece under = piece(i + di, y, k + dk);
				if (under != null && under.role() == Role.BUILDING_ROOF && !under.block().equals(roof)) {
					pieces[at(i + di, y, k + dk)] = new Piece(Role.BUILDING_ROOF, roof, under.front(), "", ""); // half a block of covering would leave a gap under it
				}
				fix(i + di, y + 1, k + dk, Role.WALL, stone, Side.STREET, "");
				if (corner || di == 0 && dk == 0) {
					fix(i + di, y + 2, k + dk, Role.WALL, corner ? post : stone, Side.STREET, "");
					fix(i + di, y + 3, k + dk, Role.WALL, corner ? post : stone, Side.STREET, "");
				}
				final Side in = di < 0 ? Side.TRACKS : di > 0 ? Side.STREET : dk < 0 ? Side.RIGHT : Side.LEFT;
				fix(i + di, y + 4, k + dk, Role.BUILDING_ROOF, di == 0 && dk == 0 ? roof : stairs, in, di == 0 && dk == 0 ? "" : corner
						? "half=bottom,shape=outer_" + (di < 0 == dk < 0 ? "right" : "left") : StationPlanner.PITCH_STATE);
			}
		}
		stack(i, k, y + 5, stone, post, post, "minecraft:lightning_rod");
	}

	/** A chimney stack through a roof, {@code rise} blocks over the slate it stands in, a stone cap and pots on it. */
	void chimney(double a, double d, int wide, int rise, String brick, String cap) {
		final int i = i(d);
		final int k = k(a);
		int y = y0 + height - 1;
		while (y > y0 && piece(i, y, k) == null) {
			y--;
		}
		if (piece(i, y, k) == null || piece(i, y, k).role() != Role.BUILDING_ROOF) {
			return;
		}
		for (int di = 0; di < wide; di++) {
			for (int dk = 0; dk <= wide; dk++) {
				int low = y + rise;
				while (low > y0 && piece(i + di, low - 1, k + dk) == null) {
					low--;
				}
				if (piece(i + di, low - 1, k + dk) != null && piece(i + di, low - 1, k + dk).role() == Role.BUILDING_ROOF) {
					set(i + di, low - 1, k + dk, Role.WALL, brick, Side.STREET, ""); // it comes through the slate, which may be half a block there
				}
				for (int q = low; q <= y + rise; q++) {
					fix(i + di, q, k + dk, Role.WALL, q == y + rise ? cap : brick, Side.STREET, "");
				}
				if (dk % 2 == 0) {
					fix(i + di, y + rise + 1, k + dk, Role.WALL, "minecraft:brick_wall", Side.STREET, "");
				}
			}
		}
	}

	/** Dormers in equal bays on a slope that falls to the street, each with a louvre, at the row {@code d}. */
	void dormers(double a0, double a1, double d, double pitch, String cheek, String louvre, String stairs, String slab) {
		for (final int k : bays(k(a0), k(a1), pitch, 1)) {
			final int i = i(d);
			int y = y0 + height - 1;
			while (y > y0 && piece(i, y, k) == null) {
				y--;
			}
			if (piece(i, y, k) == null || piece(i, y, k).role() != Role.BUILDING_ROOF || piece(i, y + 1, k - 1) != null || piece(i, y + 1, k + 1) != null) {
				continue;
			}
			for (int n = 0; n < 6; n++) {
				for (int w = -1; w <= 1; w++) {
					fix(i + n, y + 1, k + w, Role.WALL, w == 0 && n == 0 ? louvre : cheek, Side.STREET, "");
				}
				fix(i + n, y + 2, k, Role.WALL, n == 0 ? louvre : cheek, Side.STREET, "");
				fix(i + n, y + 2, k - 1, Role.BUILDING_ROOF, stairs, Side.RIGHT, StationPlanner.PITCH_STATE);
				fix(i + n, y + 2, k + 1, Role.BUILDING_ROOF, stairs, Side.LEFT, StationPlanner.PITCH_STATE);
				fix(i + n, y + 3, k, Role.BUILDING_ROOF, slab, Side.TRACKS, "type=bottom");
				if (piece(i + n + 1, y + 3, k) != null) {
					break;
				}
			}
		}
	}

	/** The farthest a strip of awning goes from a pier it hangs on. */
	private static final int BRACKET = 6;

	/** A painted board along a wall at a height, and under it an awning of slabs, two cells deep, in stripes; none where a door or a pier breaks the wall. */
	void fascia(double a0, double a1, double d, int y, String board, List<String> stripes) {
		final int line = line(a0, d);
		for (int x = k(a0); x < k(a1); x++) {
			if (!wall(line, x, y)) {
				continue;
			}
			repaint(faceI(line, x, 0), y, faceK(line, x, 0), board);
			// the awning hangs on the piers between the windows under the board
			int from = x;
			while (wall(line, from - 1, y) && !wall(line, from, y - 1) && x - from < BRACKET) {
				from--;
			}
			int to = x;
			while (wall(line, to + 1, y) && !wall(line, to, y - 1) && to - x < BRACKET) {
				to++;
			}
			for (int out = 1; out <= 2 && !stripes.isEmpty() && (wall(line, from, y - 1) || wall(line, to, y - 1)); out++) {
				// it slopes away from the wall: a step whose foot carries the slab before it
				final String slab = stripes.get(Math.floorMod(x, stripes.size()));
				fix(faceI(line, x, out), y - 1, faceK(line, x, out), Role.BUILDING_ROOF, out == 1 ? slab.replace("_slab", "_stairs") : slab, out == 1 ? face.opposite() : face, out == 1 ? StationPlanner.PITCH_STATE : "type=bottom");
			}
		}
	}

	/** A round dial on a wall that faces the street, in a raised ring of stone, the clock at its middle. */
	void dial(double a, double d, int high, double r, String ring, String stone, String clock) {
		if (r >= TOWER_DIAL && r < GREAT_DIAL && clock.equals(ANALOG)) {
			// a face as wide as its ring, which reads from the square
			dial(a, d, high, r, ring, ring, TOWER_CLOCK);
			return;
		}
		final int n = (int) Math.ceil(r);
		final int line = line(a, d);
		final int x = along(a, d);
		int y = high;
		while (y > high - 4 && !wall(line, x, y + n - 1)) {
			y--; // the wall it hangs on ends lower
		}
		for (int w = -n; w <= n; w++) {
			for (int h = -n; h <= n; h++) {
				if (w * w + h * h <= r * r + 0.5) {
					repaint(faceI(line, x + w, 0), y + h, faceK(line, x + w, 0), stone);
					if (Math.pow(Math.abs(w) + (Math.abs(w) >= Math.abs(h) ? 1 : 0), 2) + Math.pow(Math.abs(h) + (Math.abs(h) > Math.abs(w) ? 1 : 0), 2) > r * r + 0.5) {
						face(line, x + w, 1, y + h, Role.WALL, ring, "");
					}
				}
			}
		}
		face(line, x, 1, y, Role.FIXTURE, clock, "");
	}

	/** One fitting on a floor, wherever nothing is and no way to a door or a stair leads. */
	void stand(double a, double d, int floor, String block, String state) {
		if (free(i(d), floor + 1, k(a))) {
			set(i(d), floor + 1, k(a), Role.FIXTURE, block, Side.STREET, state);
		}
	}

	/** A square pillar from a floor to the ceiling over it, its foot and head in another stone. */
	void pillar(double a, double d, int wide, int floor, String block, String cap) {
		final int i = i(d);
		final int k = k(a);
		int top = floor + 1;
		while (in(i, top, k) && space(i, top, k) != SOLID) {
			top++;
		}
		if (piece(i, floor, k) == null || space(i, top, k) != SOLID || top < floor + 3) {
			faults.add("no room for a pillar at a" + a + " d" + d + " y" + floor);
			return;
		}
		if (space(i, floor + 1, k) > 0) {
			pillared.add(space(i, floor + 1, k));
		}
		for (int di = 0; di < wide; di++) {
			for (int dk = 0; dk < wide; dk++) {
				for (int y = floor + 1; y < top; y++) {
					solid(i + di, y, k + dk, Role.WALL, y == floor + 1 || y == top - 1 ? cap : block, Side.STREET);
				}
			}
		}
	}

	/** One block in the open air, where nothing is. */
	boolean fix(int i, int y, int k, Role role, String block, Side front, String state) {
		if (!in(i, y, k) || piece(i, y, k) != null || space(i, y, k) != OPEN) {
			return false;
		}
		return set(i, y, k, role, block, front, state);
	}

	/** The operator's sign with the station's name on the pavement by a way in, its faces towards {@code front}; none where it finds no footing. */
	void pylon(int i, int floor, int k, Side front, String name) {
		if (space(i, floor, k) == SOLID && fix(i, floor + 2, k, Role.FIXTURE, PlanUnderground.PYLON, front, "half=upper") && fix(i, floor + 1, k, Role.FIXTURE, PlanUnderground.PYLON, front, "")) {
			pieces[at(i, floor + 1, k)] = new Piece(Role.FIXTURE, PlanUnderground.PYLON, front, "", "NONE:" + name);
		}
	}

	/** A slab roof over a door, carried by the wall behind it, with a fascia. */
	void porch(double a0, double a1, double d0, double d1, int y, String block, String fascia) {
		for (int i = i(d0); i < i(d1); i++) {
			for (int k = k(a0); k < k(a1); k++) {
				final boolean rim = i == i(d0) || k == k(a0) || k == k(a1) - 1;
				fix(i, y, k, Role.BUILDING_ROOF, rim && fascia != null ? fascia : block, i == i(d0) ? Side.STREET : k == k(a0) ? Side.LEFT : Side.RIGHT, "");
			}
		}
	}

	/** Columns under the front edge of a porch at {@code y}, in equal bays, each on a base and under a capital. */
	void colonnade(double a0, double a1, double d, double pitch, int y, int wide, String shaft, String cap) {
		for (final int first : bays(k(a0), k(a1), pitch, wide)) {
			boolean clear = true;
			for (int c = 0; c < wide * wide && clear; c++) {
				final int k = first + c % wide;
				final int i = i(d) + c / wide;
				clear = piece(i, 0, k) != null && piece(i, y, k) != null;
				for (int q = 1; q < y && clear; q++) {
					clear = piece(i, q, k) == null && !kept.get(at(i, q, k));
				}
			}
			for (int c = 0; c < wide * wide && clear; c++) {
				for (int q = 1; q < y; q++) {
					fix(i(d) + c / wide, q, first + c % wide, q == y - 1 ? Role.COLUMN_CAP : Role.COLUMN, q == 1 || q == y - 1 ? cap : shaft, Side.STREET, "");
				}
			}
		}
	}

	/** The stretch of a wall or a fascia a name goes on, and a cell each side of it, in another material. */
	void nameboard(String text, double a, double d, int y, String block) {
		final int line = line(a, d);
		for (int x = along(a, d) - text.length() / 2 - 1; x <= along(a, d) + (text.length() + 1) / 2; x++) {
			final int i = faceI(line, x, 0);
			final int k = faceK(line, x, 0);
			if (board(line, x, y) && piece(i, y, k).state().isEmpty()) {
				pieces[at(i, y, k)] = new Piece(piece(i, y, k).role(), block, piece(i, y, k).front(), "", "");
			}
		}
	}

	/** A name in letters on a wall, centred, read from in front of it. */
	void lettering(String text, double a, double d, int y) {
		final String word = text.toLowerCase(java.util.Locale.ROOT);
		final int line = line(a, d);
		// a reader looks into the wall, so the words run towards that look's right hand
		final Side reads = face.opposite().right();
		final int step = reads.di + reads.dk;
		final int from = along(a, d) - step * (word.length() / 2);
		// one letter without a place would leave a name nobody can read, so the whole of it goes on one sign instead
		boolean letters = features.nameLetters();
		for (int n = 0; n < word.length() && letters; n++) {
			letters = word.charAt(n) == ' ' || lettered(line, from + step * n, y);
		}
		for (int n = 0; n < word.length(); n++) {
			final char c = word.charAt(n);
			final int x = from + step * n;
			if (!letters && lettered(line, x, y)) {
				sign(line, x, y, text);
			} else if (letters && (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') && board(line, x, y)) {
				face(line, x, 1, y, Role.FIXTURE, PlanFitOut.LETTER, "letter=" + c);
			}
		}
	}

	/** One cell of a plain band with the name on it; cells side by side join into one. */
	private void sign(int line, int x, int y, String text) {
		face(line, x, 1, y, Role.FIXTURE, PlanFitOut.LETTERING, "");
		written(faceI(line, x, 1), y, faceK(line, x, 1), text);
	}

	/** Whether a letter can hang on a wall or a fascia, with open air before it. */
	private boolean lettered(int line, int x, int y) {
		return board(line, x, y) && unhung(line, x, y);
	}

	/** Open air with nothing in it before a wall or a board. */
	private boolean unhung(int line, int x, int y) {
		return space(faceI(line, x, 1), y, faceK(line, x, 1)) == OPEN && piece(faceI(line, x, 1), y, faceK(line, x, 1)) == null;
	}

	/** A name in letters of blocks along the edge of a roof, centred, read from the street; false, and nothing built, where it is wider than {@code room} or has no letters. */
	boolean standing(String text, double a, double d, int y, double room, String block) {
		final List<int[]> cells = BigLetters.cells(text);
		final int wide = cells.stream().mapToInt(c -> c[0] + 1).max().orElse(0);
		if (wide == 0 || wide > room * S) {
			return false;
		}
		final Side reads = face.opposite().right();
		final int step = reads.di + reads.dk;
		final int line = line(a, d);
		final int from = along(a, d) - step * (wide / 2);
		for (final int[] c : cells) {
			fix(faceI(line, from + step * c[0], 0), y + c[1], faceK(line, from + step * c[0], 0), Role.WALL, block, face, "");
		}
		return true;
	}

	/** A name on a strip of its own that stands on a porch, one cell behind the porch's edge. */
	void placard(String text, double a, double d, int y, String board) {
		final int line = line(a, d);
		final int x = along(a, d);
		final int half = Math.max(2, (text.length() + 3) / 4);
		for (int w = -half; w <= half; w++) {
			if (fix(faceI(line, x + w, 0), y, faceK(line, x + w, 0), Role.WALL, board, face, "") && unhung(line, x + w, y)) {
				sign(line, x + w, y, text);
			}
		}
	}

	/** A shelf of slabs that shades the windows under it, {@code out} cells deep, along a whole wall. */
	void brow(double a0, double a1, double d, int y, int out, String slab) {
		final int line = line(a0, d);
		for (int x = k(a0); x < k(a1); x++) {
			for (int n = 1; n <= out && wall(line, x, y); n++) {
				face(line, x, n, y, Role.WALL, slab, "type=top");
			}
		}
	}

	void written(int i, int y, int k, String text) {
		final Piece p = piece(i, y, k);
		pieces[at(i, y, k)] = new Piece(p.role(), p.block(), p.front(), p.state(), text);
	}

	/** A sign over a way, in the room its passengers come from. */
	private record Label(int i, int y, int k, Side faces, int wide, String text) {
	}

	private final List<Label> labels = new ArrayList<>();

	/**
	 * Says over an opening what lies behind it, to those who come from the side the sign {@code faces}: an arrow's name and the words,
	 * as {@code NONE:Way out}. The place is a cell of the opening; without bare wall over it there is no sign.
	 */
	void over(double a, double d, int floor, Side faces, int wide, String text) {
		over(new int[]{i(d), k(a)}, floor, faces, wide, text);
	}

	void over(int[] opening, int floor, Side faces, int wide, String text) {
		labels.add(new Label(opening[0], floor + 2, opening[1], faces, wide / 2 * 2 + 1, text));
	}

	/** Blocks over a passenger's eyes up to which a sign can still be read. */
	private static final int LEGIBLE = 8;

	/** Puts a sign up: over the opening nearest to its place, as near as a {@link #cut} looks for its wall. */
	private void label(Label sign) {
		final Side on = sign.faces().right();
		for (int off = 0; off <= 4; off++) {
			for (int n = 0; n <= 3; n++) {
				for (final int side : new int[]{1, -1}) {
					for (final int back : new int[]{1, -1}) {
						final int i = sign.i() + side * off * on.di + back * n * on.dk;
						final int k = sign.k() + side * off * on.dk + back * n * on.di;
						if (label(sign, i, k)) {
							return;
						}
					}
				}
			}
		}
	}

	private boolean label(Label sign, int i, int k) {
		final Side on = sign.faces().right();
		int y = sign.y();
		while (y < sign.y() + LEGIBLE && in(i, y, k) && space(i, y, k) != SOLID) {
			y++;
		}
		for (int wide = sign.wide(); wide > 1 && y > sign.y(); wide -= 2) {
			boolean bare = true;
			for (int w = -wide / 2; w <= wide / 2 && bare; w++) {
				final int wi = i + w * on.di;
				final int wk = k + w * on.dk;
				final int fi = wi + sign.faces().di;
				final int fk = wk + sign.faces().dk;
				final Piece behind = in(wi, y, wk) ? piece(wi, y, wk) : null;
				bare = behind != null && behind.role() == Role.WALL && in(fi, y, fk) && piece(fi, y, fk) == null && space(fi, y, fk) >= OPEN && !kept.get(at(fi, y, fk));
			}
			for (int w = -wide / 2; w <= wide / 2 && bare; w++) {
				set(i + w * on.di + sign.faces().di, y, k + w * on.dk + sign.faces().dk, Role.FIXTURE, PlanFitOut.SHOP_SIGN, sign.faces(), "");
				written(i + w * on.di + sign.faces().di, y, k + w * on.dk + sign.faces().dk, sign.text());
			}
			if (bare) {
				return true;
			}
		}
		return false;
	}

	/** The station's name on a pillar beside its entrance, faced to the street: past {@code a} on its side of the middle, before the wall at {@code d}. */
	void pylon(String name, double a, double d) {
		final int step = a < 0 ? -1 : 1;
		for (int n = 1; n < 9; n++) {
			final int i = i(d) - 2;
			final int k = k(a) + step * n;
			if (in(i - 1, 1, k) && bare(i, i, k, k, 1, 3) && bare(i - 1, i - 1, k, k, 1, 2)) {
				set(i, 1, k, Role.FIXTURE, PlanUnderground.PYLON, Side.STREET, "half=lower");
				written(i, 1, k, "NONE:" + name);
				set(i, 2, k, Role.FIXTURE, PlanUnderground.PYLON, Side.STREET, "half=upper");
				return;
			}
		}
	}

	// Ways up

	/** Cells a flight is wide from which it has an escalator beside its steps, where escalators are asked for. */
	static final int MOVING = 4;

	/** The most steps a flight climbs without a landing, and the landing's cells. */
	private static final int REST = 9;
	private static final int LANDING = 3;

	/** Cells a flight takes along its slope, its landing included. */
	static int run(int rise) {
		return rise + (rise > REST ? LANDING : 0);
	}

	/** Steps climbed after so many cells of a flight. */
	static int climbed(int cells, int rise) {
		return rise <= REST || cells <= rise / 2 ? cells : Math.max(rise / 2, cells - LANDING);
	}

	/**
	 * A flight from the floor {@code from} to the floor {@code to}, {@code wide} cells across, its foot at the point and climbing
	 * towards {@code up}; closed underneath, open over the steps, railed where its sides are open. Long flights rest on a landing.
	 */
	void stairs(double a, double d, Side up, int from, int to, int wide, String block) {
		stairs(i(d), k(a), up, from, to, wide, block);
	}

	/**
	 * A flight in a walled shaft of its own from a doorway in a tunnel's wall at {@code a} up to the platform over it, climbing along
	 * the platform away from the tunnel, centred at {@code d}.
	 */
	void shaft(String name, double a, double d, Side up, int from, int to, int wide, Skin skin, String block) {
		shaft(name, a, d, up, from, to, wide, skin, block, false);
	}

	/** The same, with an escalator on the right of its steps where it is wide enough for both. Returns the middle cell of the way in. */
	int[] shaft(String name, double a, double d, Side up, int from, int to, int wide, Skin skin, String block, boolean moving) {
		final int belt = moving && wide >= MOVING ? 2 : 0;
		int wall = k(a);
		while (space(i(d), from + 1, wall) != SOLID && Math.abs(wall - k(a)) < 4) {
			wall += up.dk;
		}
		while (space(i(d), from + 1, wall + up.dk) == SOLID) {
			wall += up.dk;
		}
		final int i0 = i(d) - wide / 2 - 1;
		final int first = belt > 0 ? 3 : 2; // the level steps before an escalator climbs
		final int end = wall + up.dk * (run(to - from) + first);
		final boolean[] outline = new boolean[depth * width];
		for (int i = i0; i <= i0 + wide + 1; i++) {
			for (int k = Math.min(wall, end); k <= Math.max(wall, end); k++) {
				outline[i * width + k] = true;
			}
		}
		mass(outline, skin, to - 1, flat(0), storey(from, room(name, Use.PLAIN, null)));
		// the shaft's own end wall is the tunnel's
		cut(i0 + 1 + wide / 2, wall, door(wide, from + 1, 4), true);
		final int left = up == Side.RIGHT ? i0 + wide : i0 + 1;
		stairs(left, wall + first * up.dk, up, from, to, wide - belt, block);
		if (belt > 0) {
			// a long flight of steps has a landing and the escalator none: they end together at the top
			escalator(left + (wide - belt) * up.right().di, wall + (first - 2 + run(to - from) - (to - from)) * up.dk, up, from, to, true);
		}
		return new int[]{i0 + 1 + wide / 2, wall};
	}

	private void stairs(int i, int k, Side up, int from, int to, int wide, String block) {
		final Side right = up.right();
		final int rise = to - from;
		final int rest = rise > REST ? from + rise / 2 : Integer.MAX_VALUE;
		keep(i, from, k, up, right, wide, -4, -1);
		for (int y = from + 1; y <= to; y++) {
			step(i, y, k, right, wide, from, to, up, block);
			i += up.di;
			k += up.dk;
			if (y == rest) {
				for (int n = 0; n < LANDING; n++) {
					for (int w = 0; w < wide; w++) {
						final int ci = i + right.di * w;
						final int ck = k + right.dk * w;
						open(ci, y + 1, ck, 4);
						trodden.set(at(ci, y, ck));
						for (int q = from + 1; q <= y; q++) {
							solid(ci, q, ck, Role.FLOOR, fill(block), Side.TRACKS);
						}
					}
					i += up.di;
					k += up.dk;
				}
			}
		}
		keep(i, to, k, up, right, wide, 0, 3);
		if (space(i, to, k) != SOLID) {
			faults.add("stairs at " + where(i, k) + " lead to no floor at y" + to);
		}
	}

	private static final String CLADDING = "aurelia_transit_architecture:metro_steel_cladding";

	/** The steps and landings of every flight. */
	private final BitSet trodden = new BitSet();

	/** Panels up to the handrail beside every escalator whose side stands open, down to whatever is under it. */
	private void clad() {
		for (final int[] e : escalators) {
			final int i = e[0] + e[4];
			final int k = e[2] + e[5];
			if (piece(i, e[1], k) != null || space(i, e[1], k) == SOLID) {
				continue;
			}
			int foot = e[1] + 1;
			while (foot > e[3] && piece(i, foot, k) == null) {
				foot--;
			}
			if (trodden.get(at(i, foot, k))) {
				continue; // a flight with a landing climbs beside it, a little lower
			}
			for (int y = e[1] + 1; y > e[3] && piece(i, y, k) == null; y--) {
				solid(i, y, k, Role.WALL, CLADDING, Side.STREET);
			}
		}
	}

	/**
	 * An escalator of two cells from the floor {@code from} to the floor {@code to}, its lowest left cell at the point as one looks up
	 * it; two level steps at each end, closed underneath, open over the steps.
	 */
	void escalator(double a, double d, Side up, int from, int to, boolean runsUp) {
		escalator(i(d), k(a), up, from, to, runsUp);
	}

	private void escalator(int i, int k, Side up, int from, int to, boolean runsUp) {
		final Side right = up.right();
		keep(i, from, k, up, right, 2, -4, -1);
		for (int n = 0; n <= to - from + 2; n++) {
			final int y = from + Math.max(0, Math.min(to - from, n - 1));
			for (int w = 0; w < 2; w++) {
				final int ci = i + right.di * w;
				final int ck = k + right.dk * w;
				for (int q = from + 1; q < y; q++) {
					solid(ci, q, ck, Role.WALL, CLADDING, w == 0 ? right.opposite() : right);
				}
				escalators.add(new int[]{ci, y, ck, from, w == 0 ? -right.di : right.di, w == 0 ? -right.dk : right.dk});
				open(ci, y + 1, ck, y == to ? 3 : 4);
				solid(ci, y, ck, Role.ESCALATOR, StylePalette.MTR_ESCALATOR_STEP, up);
				final String half = w == 0 ? "left" : "right";
				pieces[at(ci, y, ck)] = new Piece(Role.ESCALATOR, StylePalette.MTR_ESCALATOR_STEP, up, "side=" + half + ",direction=" + runsUp + ",status=true", "");
				set(ci, y + 1, ck, Role.ESCALATOR, StylePalette.MTR_ESCALATOR_SIDE, up, "side=" + half);
			}
			i += up.di;
			k += up.dk;
		}
		keep(i, to, k, up, right, 2, 0, 3);
		if (space(i, to, k) != SOLID) {
			faults.add("an escalator at " + where(i, k) + " leads to no floor at y" + to);
		}
	}

	/** A cell as metres, for a fault. */
	private String where(int i, int k) {
		return "a" + Math.round((a0 + (k - MARGIN) / S) * 10) / 10.0 + " d" + Math.round((d0 + (i - MARGIN) / S) * 10) / 10.0;
	}

	private void step(int i, int y, int k, Side right, int wide, int from, int to, Side up, String block) {
		for (int w = 0; w < wide; w++) {
			final int ci = i + right.di * w;
			final int ck = k + right.dk * w;
			for (int q = from + 1; q < y; q++) {
				solid(ci, q, ck, Role.FLOOR, fill(block), Side.TRACKS);
			}
			open(ci, y + 1, ck, y == to ? 3 : 4); // a fourth cell to climb into, none at the top
			trodden.set(at(ci, y, ck));
			solid(ci, y, ck, Role.STAIR, block, up);
			pieces[at(ci, y, ck)] = new Piece(Role.STAIR, block, up, "", "");
		}
	}

	/** What closes a flight underneath: its own stone, or for the mod's steps what the site says. */
	private String fill(String block) {
		return !block.startsWith("minecraft:") ? stringer : STAIRS.entrySet().stream().filter(e -> e.getValue().equals(block)).map(Map.Entry::getKey).sorted().findFirst().orElse(stringer);
	}

	private String stringer = "aurelia_transit_architecture:metro_pale_concrete";

	/** What the site's flights are closed with underneath, where its steps are not of stone. */
	void stringer(String block) {
		stringer = block;
	}

	private void open(int i, int y, int k, int high) {
		for (int h = 0; h < high; h++) {
			if (in(i, y + h, k) && space(i, y + h, k) < 0) {
				final int cell = at(i, y + h, k);
				if (pieces[cell] != null && pieces[cell].role() == Role.WALL) {
					if (h < 3) {
						faults.add("a flight runs into a wall at " + where(i, k) + " y" + (y + h));
					}
					return;
				}
				pieces[cell] = null;
				space[cell] = DOORWAY;
			} else if (in(i, y + h, k) && space(i, y + h, k) == OPEN && pieces[at(i, y + h, k)] == null) {
				// out on a platform: nothing the railway adds later may stand over the flight
				space[at(i, y + h, k)] = DOORWAY;
			}
		}
	}

	/** Leaves a part of a floor free for people to walk on: nothing is stood there later. */
	void keepClear(boolean[] area, int floor) {
		for (int c = 0; c < area.length; c++) {
			for (int h = 1; h <= 2 && area[c]; h++) {
				kept.set(at(c / width, floor + h, c % width));
			}
		}
	}

	private void keep(int i, int floor, int k, Side up, Side right, int wide, int from, int to) {
		for (int n = from; n <= to; n++) {
			for (int w = -1; w <= wide; w++) {
				for (int h = 1; h <= 3; h++) {
					final int ci = i + up.di * n + right.di * w;
					final int ck = k + up.dk * n + right.dk * w;
					if (in(ci, floor + h, ck)) {
						kept.set(at(ci, floor + h, ck));
					}
				}
			}
		}
	}

	/**
	 * A glass lift: two cells wide and deep inside, its doors towards {@code door} at each floor listed; the point is the doors'
	 * left cell as seen from the landing. MTR's own parts, as {@link PlanLifts} sets them.
	 */
	void lift(double a, double d, Side door, String glass, String frame, String cap, int... floors) {
		final Side in = door.opposite();
		final Side right = in.right();
		final int i = i(d);
		final int k = k(a);
		final int low = floors[0];
		final int high = floors[floors.length - 1];
		final int top = high + 5;
		for (int y = low; y <= top; y++) {
			for (int n = 0; n <= 3; n++) {
				for (int w = -1; w <= 2; w++) {
					final int ci = i + in.di * n + right.di * w;
					final int ck = k + in.dk * n + right.dk * w;
					final boolean shell = n == 0 || n == 3 || w == -1 || w == 2;
					final boolean corner = (n == 0 || n == 3) && (w == -1 || w == 2);
					if (y == top) {
						solid(ci, y, ck, Role.BUILDING_ROOF, cap, Side.TRACKS);
					} else if (y == low) {
						if (!shell) {
							pieces[at(ci, y, ck)] = null;
							space[at(ci, y, ck)] = DOORWAY;
						}
					} else if (shell) {
						solid(ci, y, ck, Role.WALL, corner || n == 2 && w == -1 || isFloor(y, floors) ? frame : glass, n == 0 ? door : n == 3 ? in : w == -1 ? right.opposite() : right);
					} else {
						pieces[at(ci, y, ck)] = null;
						space[at(ci, y, ck)] = DOORWAY;
					}
				}
			}
		}
		for (int y = low + 1; y <= high + 2; y++) {
			set(i + 2 * in.di, y, k + 2 * in.dk, Role.LIFT, isFloor(y - 1, floors) ? StylePalette.MTR_LIFT_FLOOR : StylePalette.MTR_LIFT_TRACK, right.opposite(), "");
		}
		for (final int floor : floors) {
			for (int w = 0; w <= 1; w++) {
				for (int h = 1; h <= 2; h++) {
					set(i + right.di * w, floor + h, k + right.dk * w, Role.LIFT, StylePalette.MTR_LIFT_DOOR, in,
							"half=" + (h == 1 ? "lower" : "upper") + ",side=" + (w == 0 ? "left" : "right") + ",unlocked=true");
					space[at(i + right.di * w, floor + h, k + right.dk * w)] = DOORWAY;
				}
			}
			keep(i, floor, k, in, right, 2, -4, -1);
			for (int w = 0; w <= 1; w++) {
				for (int h = 1; h <= 3; h++) {
					if (space(i - in.di + right.di * w, floor + h, k - in.dk + right.dk * w) == SOLID) {
						faults.add("a lift opens onto a wall at a" + a + " d" + d + " y" + floor);
					}
				}
			}
			boolean called = false;
			for (final int w : new int[]{2, -1}) { // beside the doors on the right, or on the left
				final int bi = i - in.di + w * right.di;
				final int bk = k - in.dk + w * right.dk;
				if (!called && piece(bi, floor + 2, bk) == null) {
					set(bi, floor + 2, bk, Role.LIFT, StylePalette.MTR_LIFT_BUTTONS, in, "unlocked=true");
					called = true;
				}
			}
			if (!called) {
				faults.add("no room for a lift button at a" + a + " d" + d + " y" + floor);
			}
		}
	}

	private static boolean isFloor(int y, int[] floors) {
		return Arrays.stream(floors).anyMatch(f -> f == y);
	}

	// Roofs over platforms

	/** A shed roof's line between its feet: arched, pointed, a pitched roof to each two feet, or one straight pitch from the first foot to the last with the others under it. */
	enum Curve {
		ROUND, POINTED, GABLED, STRAIGHT
	}

	/** A canopy's section: how high its underside is over a point across it, and whether that point is glazed. */
	record Vault(double[] feet, double spring, double rise, double lantern, double[] glazed, Curve curve) {
	}

	/**
	 * A train shed over {@code a0..a1} and {@code d0..d1} with one vault between each two feet, which are distances across the
	 * tracks ({@code across} true: the vaults run along the front) or along the front (false: they run away from the street).
	 * Ribs every {@code bay} metres stand on posts at each foot; the sheet between them is glazed in the given share of each span.
	 */
	void shed(double a0, double a1, double d0, double d1, boolean along, Vault vault, double bay, String rib, String sheet, String glass, boolean startScreen, boolean endScreen) {
		shed(a0, a1, d0, d1, along, vault, bay, rib, sheet, null, glass, startScreen, endScreen);
	}

	/** The same with boarding ({@code lining}, or null) under the sheet between its glass. */
	void shed(double a0, double a1, double d0, double d1, boolean along, Vault vault, double bay, String rib, String sheet, String lining, String glass, boolean startScreen, boolean endScreen) {
		final int from = along ? k(a0) : i(d0);
		final int to = (along ? k(a1) : i(d1)) - 1;
		final int bays = Math.max(1, (int) Math.round((to - from) / (bay * S)));
		final int[] ribs = new int[bays + 1];
		for (int b = 0; b <= bays; b++) {
			ribs[b] = from + (int) Math.round((double) b * (to - from) / bays);
		}
		shed(a0, a1, d0, d1, along, vault, ribs, rib, sheet, lining, glass, startScreen, endScreen);
	}

	/** The same with its ribs, and the posts under them, in given rows or columns. */
	private void shed(double a0, double a1, double d0, double d1, boolean along, Vault vault, int[] ribs, String rib, String sheet, String lining, String glass, boolean startScreen, boolean endScreen) {
		final int i0 = i(d0);
		final int i1 = i(d1) - 1;
		final int k0 = k(a0);
		final int k1 = k(a1) - 1;
		final int[] feet = Arrays.stream(vault.feet()).mapToInt(f -> along ? i(f) : k(f)).toArray();
		feet[feet.length - 1]--;
		final int from = along ? k0 : i0;
		final int to = along ? k1 : i1;
		final int across0 = along ? i0 : k0;
		final int across1 = along ? i1 : k1;
		final int[] top = new int[across1 - across0 + 1];
		final boolean[] clear = new boolean[top.length];
		// purlins every five cells up from each foot, so each strip of the sheet rests on the one below it
		final boolean[] purlins = new boolean[top.length];
		for (int x = across0; x <= across1; x++) {
			int s = 0;
			while (s + 2 < feet.length && x >= feet[s + 1]) {
				s++;
			}
			final double q = Math.max(-1, Math.min(1, 2.0 * (x - feet[s]) / (feet[s + 1] - feet[s]) - 1));
			purlins[x - across0] = Math.min(x - feet[s], feet[s + 1] - x) % 5 == 0 || x == (feet[s] + feet[s + 1]) / 2;
			final double wide = (double) (feet[s + 1] - feet[s]) / widest(feet);
			final double curve = vault.curve() == Curve.STRAIGHT ? 1 - Math.abs(2.0 * (x - feet[0]) / (feet[feet.length - 1] - feet[0]) - 1) : vault.curve() == Curve.GABLED ? 1 - Math.abs(q) : vault.curve() == Curve.POINTED ? Math.sqrt(Math.max(0, 1 - Math.pow((Math.abs(q) + 0.45) / 1.45, 2))) / Math.sqrt(1 - Math.pow(0.45 / 1.45, 2)) : Math.sqrt(1 - q * q);
			top[x - across0] = (int) Math.round(vault.spring() + vault.rise() * (vault.curve() == Curve.STRAIGHT ? 1 : wide) * curve + (Math.abs(q) < vault.lantern() ? 2 : 0));
			for (int g = 0; g + 1 < vault.glazed().length; g += 2) {
				clear[x - across0] |= Math.abs(q) >= vault.glazed()[g] && Math.abs(q) <= vault.glazed()[g + 1];
			}
		}
		// and wherever the sheet dips between two of them
		for (int x = across0; x <= across1; x++) {
			boolean held = false;
			for (int n = Math.max(across0, x - 4); n <= Math.min(across1, x + 4) && !held; n++) {
				held = purlins[n - across0] && lowest(top, n - across0) <= top[x - across0];
			}
			// a canopy's sheet is a few pixels deep, so a step in it is open to the sky unless a purlin closes it
			final int low = lowest(top, x - across0);
			purlins[x - across0] |= !held || sheet.contains("canopy") && (x > across0 && top[x - across0 - 1] < low || x < across1 && top[x - across0 + 1] < low);
		}
		for (int l = from; l <= to; l++) {
			final int row = l;
			final boolean onRib = Arrays.stream(ribs).anyMatch(r -> r == row);
			boolean rested = true;
			for (int x = across0; x <= across1; x++) {
				final int t = top[x - across0];
				final int low = lowest(top, x - across0);
				// two cells deep under a slope, and as far in from the sheet where that stands steep
				int foot = low;
				for (int n = Math.max(across0, x - 2); n <= Math.min(across1, x + 2); n++) {
					foot = Math.min(foot, lowest(top, n - across0) + 1);
				}
				final int i = along ? x : l;
				final int k = along ? l : x;
				final boolean purlin = purlins[x - across0];
				int sill = low;
				final boolean boarded = lining != null && !clear[x - across0];
				final String bar = boarded ? lining : rib;
				final boolean plate = !rested; // the first place past a wall, whose boards rest on it as others do on a purlin
				if (!onRib && (purlin || !rested)) {
					// on a building's cornice as a wall plate at the foot of the sheet, or further on where neither fits
					rested = fix(i, low - 1, k, Role.RIB, bar, along ? Side.RIGHT : Side.TRACKS, "")
							|| t > low && fix(i, sill++, k, Role.RIB, rib, along ? Side.RIGHT : Side.TRACKS, "");
					if (!rested && sill == low && piece(i, low - 1, k) != null && piece(i, low - 1, k).role() == Role.BUILDING_ROOF) {
						fix(i, sill++, k, Role.RIB, rib, along ? Side.RIGHT : Side.TRACKS, ""); // as an upstand as far as it lies on a flat roof
					}
				}
				// a kerb of the ribs' iron round the glass of a boarded roof
				final boolean kerb = lining != null && !clear[x - across0] && (x > across0 && clear[x - across0 - 1] || x < across1 && clear[x - across0 + 1]);
				for (int y = sill; y <= t; y++) {
					fix(i, y, k, clear[x - across0] ? Role.ROOF_LIGHT : Role.ROOF, clear[x - across0] ? glass : kerb ? rib : sheet, Side.TRACKS, "");
				}
				if (onRib) {
					for (int y = low - 1; y >= Math.min(low, foot) - 2; y--) {
						fix(i, y, k, Role.RIB, rib, along ? Side.TRACKS : Side.RIGHT, "");
					}
				}
				if (boarded && !onRib) {
					if (purlin || plate && rested) {
						fix(i, low - 2, k, Role.RIB, lining, along ? Side.RIGHT : Side.TRACKS, "");
					}
					// down to the boards of the lower column beside it, so no step shows the back of the slates
					final int beside = Math.min(x > across0 ? lowest(top, x - across0 - 1) : low, x < across1 ? lowest(top, x - across0 + 1) : low);
					for (int y = low - 1; y >= Math.max(beside, low - 9); y--) {
						fix(i, y, k, Role.ROOF, lining, Side.TRACKS, "");
					}
					fix(i, low - 1, k, Role.ROOF, lining, Side.TRACKS, "");
				}
				if (l == from && startScreen || l == to && endScreen) {
					// over people's heads even where the roof springs from the ground
					final int screenSill = Math.max(8, (int) vault.spring()) + 1;
					for (int y = screenSill; y < low - 1; y++) {
						final boolean frame = y == screenSill || Math.floorMod(x - across0, 5) == 2;
						fix(i, y, k, frame ? Role.RIB : Role.ROOF_LIGHT, frame ? rib : glass, along ? Side.RIGHT : Side.TRACKS, "");
					}
				}
			}
			if (onRib) {
				for (final int foot : feet) {
					post(along ? foot : l, along ? l : foot, top[foot - across0] - 1, rib);
				}
				// the ribs come down the walls beside the tracks as iron piers
				for (final int side : new int[]{across0 - 1, across0, across1, across1 + 1}) {
					final int i = along ? side : l;
					final int k = along ? l : side;
					for (int y = 1; y <= vault.spring() && in(i, y, k) && flanks.get(at(i, y, k)); y++) {
						solid(i, y, k, Role.WALL, rib, piece(i, y, k).front());
					}
				}
			}
		}
	}

	/** The lowest cell of a curved sheet in one of its columns, down to the next column's. */
	private static int lowest(int[] top, int x) {
		return Math.min(top[x], Math.min(x > 0 ? top[x - 1] : top[x], x + 1 < top.length ? top[x + 1] : top[x]) + 1);
	}

	/** A hall of glass across the tracks: one vault away from the street, on posts that stand on the platforms, in the rows given. */
	void crossHall(double half, double d0, double d1, double[] rows, double spring, double rise, String rib, String sheet, String glass) {
		shed(-half, half, d0, d1, false, new Vault(new double[]{-half, half}, spring, rise, 0, new double[]{0, .85}, Curve.ROUND), Arrays.stream(rows).mapToInt(this::i).toArray(), rib, sheet, null, glass, false, false);
		for (final double a : new double[]{-half, half}) {
			for (int i = i(d0); i < i(d1); i++) {
				curtain(i, a < 0 ? k(a) : k(a) - 1, (int) spring, Math.floorMod(i - i(d0), 5) == 0, rib, glass, Side.RIGHT);
			}
		}
		for (final double d : new double[]{d0, d1}) {
			for (int k = k(-half); k < k(half); k++) {
				final double q = (k + .5 - (k(-half) + k(half)) / 2.0) / ((k(half) - k(-half)) / 2.0);
				curtain(d == d0 ? i(d) : i(d) - 1, k, (int) Math.round(spring + rise * Math.sqrt(Math.max(0, 1 - q * q))), Math.floorMod(k - k(0), 5) == 0, rib, glass, Side.TRACKS);
			}
		}
	}

	/** Glass from the top of the roof or the wall that stands in a column up to a height, or a bar of its frame; none over open track or a platform. */
	private void curtain(int i, int k, int top, boolean bar, String rib, String glass, Side front) {
		int low = top;
		while (low > y0 && piece(i, low, k) != null) {
			low--;
		}
		while (low > y0 && piece(i, low, k) == null) {
			low--;
		}
		if (piece(i, low, k) == null || low < 1) {
			return;
		}
		for (int y = low + 1; y < top; y++) {
			final boolean rail = Math.floorMod(y - top, 6) == 0;
			fix(i, y, k, bar || rail ? Role.RIB : Role.ROOF_LIGHT, bar || rail ? rib : glass, front, "");
		}
	}

	private static int widest(int[] feet) {
		int w = 1;
		for (int f = 0; f + 1 < feet.length; f++) {
			w = Math.max(w, feet[f + 1] - feet[f]);
		}
		return w;
	}

	/** A post from the floor under a point up to {@code y}; it stands on a wall when one is under it. */
	private void post(int i, int k, int y, String block) {
		if (space(i, y + 1, k) != OPEN) {
			return; // a building stands where the roof would be
		}
		int low = y;
		// under the rib it carries
		while (low > y0 && piece(i, low - 1, k) != null && piece(i, low - 1, k).role() == Role.RIB) {
			low--;
		}
		while (low > y0 && piece(i, low - 1, k) == null && space(i, low - 1, k) != DOORWAY) {
			low--;
		}
		if (low == y0) {
			faults.add("a post over " + i + "," + k + " finds no ground");
			return;
		}
		if (piece(i, low - 1, k) == null || piece(i, y, k) != null && piece(i, y, k).role() != Role.RIB) {
			return;
		}
		final boolean column = piece(i, low - 1, k).role() == Role.PLATFORM_SURFACE || piece(i, low - 1, k).role() == Role.FLOOR;
		for (int q = low; q <= y; q++) {
			set(i, q, k, !column ? Role.RIB : q == y ? Role.COLUMN_CAP : Role.COLUMN, block, Side.TRACKS, "");
		}
		if (piece(i, y + 1, k) == null) {
			faults.add("a post at " + i + "," + k + " carries nothing");
		}
	}

	/** A platform canopy along the front: {@link #canopy(double, double, double, double, boolean, int, double, double[], String, String, String, String, CanopyShape)} with a flat roof. */
	void canopy(double a0, double a1, double d0, double d1, int y, double bay, double[] rows, String post, String beam, String sheet, String edge) {
		canopy(a0, a1, d0, d1, true, y, bay, rows, post, beam, sheet, null, edge, CanopyShape.FLAT);
	}

	/**
	 * A platform canopy: posts in rows, a beam across them at every post and one along each row, a roof and a hanging valance.
	 * It runs along the front, or away from the street ({@code along} false); the rows are distances across it. The roof is flat,
	 * or slopes up from its edges to a ridge, or up to its edges from a gutter in the middle. The {@code strip} along its middle is of another
	 * sheet between the beams, if any.
	 */
	void canopy(double a0, double a1, double d0, double d1, boolean along, int y, double bay, double[] rows, String post, String beam, String sheet, String strip, String edge, CanopyShape shape) {
		final int x0 = along ? i(d0) : k(a0);
		final int x1 = (along ? i(d1) : k(a1)) - 1;
		final int l0 = along ? k(a0) : i(d0);
		final int l1 = (along ? k(a1) : i(d1)) - 1;
		final Side low = along ? Side.STREET : Side.LEFT;
		final Side start = along ? Side.LEFT : Side.STREET;
		final int[] up = new int[x1 - x0 + 1];
		for (int x = x0; x <= x1; x++) {
			final int in = Math.min(x - x0, x1 - x);
			final int inner = Math.max(x0 + 1, Math.min(x1 - 1, x));
			// one block up in two cells, from the cell inside the edge
			up[x - x0] = shape == CanopyShape.FLAT || x1 - x0 < 6 ? 0 : shape == CanopyShape.GABLE ? Math.min(2, in / 2) : Math.min(2, Math.abs(2 * inner - x0 - x1) / 4);
		}
		for (int x = x0; x <= x1; x++) {
			for (int n = 1; n <= l1 - l0 + 1; n++) {
				final int l = n > l1 - l0 ? l0 : l0 + n; // the first row last, as each end hangs on the row inside it
				final int inside = l == l0 ? l0 + 1 : l1 - 1;
				final Piece next = piece(along ? x : inside, y + up[x - x0], along ? inside : x);
				if ((l == l0 || l == l1) && l0 < l1 && (next == null || !next.role().roofPart())) {
					continue; // a building stands there
				}
				boolean housed = false; // a stair's hall has a roof of its own
				for (int q = y - 1; q <= y + 2; q++) {
					final Piece roof = piece(along ? x : l, q, along ? l : x);
					housed |= roof != null && roof.role() == Role.BUILDING_ROOF;
				}
				if (housed) {
					continue;
				}
				final boolean rim = x == x0 || x == x1 || l == l0 || l == l1;
				final Side out = x == x0 ? low : x == x1 ? low.opposite() : l == l0 ? start : start.opposite();
				fix(along ? x : l, y + up[x - x0], along ? l : x, rim ? Role.ROOF_EDGE : Role.ROOF, rim ? edge : strip != null && Math.abs(2 * x - x0 - x1) <= 1 && (l - l0) % 4 != 2 ? strip : sheet, rim ? out : Side.TRACKS, "");
			}
		}
		for (int l = l0; l <= l1; l++) { // no strip one block wide between a stair's hall and the platform's edge
			for (final int x : new int[]{x0, x1}) {
				final int in = x == x0 ? x + 1 : x - 1;
				final Piece edging = piece(along ? x : l, y + up[x - x0], along ? l : x);
				final Piece next = piece(along ? in : l, y + up[in - x0], along ? l : in);
				if (edging != null && edging.role() == Role.ROOF_EDGE && (next == null || !next.role().roofPart())) {
					pieces[at(along ? x : l, y + up[x - x0], along ? l : x)] = null;
				}
			}
		}
		final int n = Math.max(1, (int) Math.round((l1 - l0 - 4) / (bay * S)));
		for (int p = 0; p <= n; p++) {
			// a beam whose posts would all stand in a doorway's or a stair's way moves along the roof until one is clear
			int l = l0 + 2 + p * (l1 - l0 - 4) / n;
			boolean any = false;
			for (final int off : new int[]{0, -1, 1, -2, 2, -3, 3}) {
				final int at = l + off;
				if (any || at <= l0 || at >= l1) {
					continue;
				}
				for (final double row : rows) {
					final int x = along ? i(row) : k(row);
					final int i = along ? x : at;
					final int k = along ? at : x;
					final int top = y + up[Math.max(0, Math.min(up.length - 1, x - x0))];
					boolean clear = piece(i, 0, k) != null && piece(i, top, k) != null && piece(i, top, k).role().roofPart();
					for (int q = 1; q < top; q++) {
						clear &= piece(i, q, k) == null && space(i, q, k) == OPEN && !kept.get(at(i, Math.min(q, 3), k));
					}
					if (!clear) {
						continue;
					}
					any = true;
					for (int q = 1; q < top; q++) {
						set(i, q, k, q == top - 1 ? Role.COLUMN_CAP : Role.COLUMN, post, Side.TRACKS, "");
					}
				}
				if (any) {
					l = at;
				}
			}
			for (int x = x0 + 1; x < x1; x++) { // where no post can stand the long beams carry it
				fix(along ? x : l, y + up[x - x0] - 1, along ? l : x, Role.RIB, beam, along ? Side.TRACKS : Side.RIGHT, "");
			}
		}
		for (int x = x0 + 1; x < x1; x++) { // where the roof steps up, a strip of glass between short trusses stands on the lower part and carries the upper one
			for (int l = l0; l <= l1 && Math.min(up[x - x0 - 1], up[x - x0 + 1]) < up[x - x0]; l++) {
				final Piece over = piece(along ? x : l, y + up[x - x0], along ? l : x);
				if (over != null && over.role().roofPart()) {
					final boolean bar = (l - l0) % 4 == 2;
					fix(along ? x : l, y + up[x - x0] - 1, along ? l : x, bar ? Role.RIB : Role.ROOF, bar ? beam : "minecraft:glass", along ? Side.TRACKS : Side.RIGHT, "");
				}
			}
		}
		final int[] beams = java.util.stream.IntStream.concat(Arrays.stream(rows).mapToInt(row -> along ? i(row) : k(row)), java.util.stream.IntStream.of(x0 + 1, (x0 + x1) / 2, x1 - 1)).toArray(); // the middle one under the ridge or the gutter
		for (final int x : beams) {
			for (int l = l0 + 1; l < l1; l++) {
				fix(along ? x : l, y + up[x - x0] - 1, along ? l : x, Role.RIB, beam, along ? Side.RIGHT : Side.TRACKS, "");
			}
		}
	}

	// Fare line

	/** Keeps a way through a room clear of pillars and furniture, up to people's heads. */
	void lane(boolean[] area, int floor) {
		for (int c = 0; c < area.length; c++) {
			for (int y = floor + 1; y <= floor + 3 && area[c]; y++) {
				kept.set(at(c / width, y, c % width));
			}
		}
	}

	/** One gate, which opens only for those who walk the way it faces: on to the side that is paid for, or {@code out} from it. */
	private void gate(int i, int y, int k, Side paid, boolean out) {
		set(i, y, k, Role.GATE, out ? StylePalette.MTR_BARRIER_EXIT : StylePalette.MTR_BARRIER_ENTRANCE, out ? paid.opposite() : paid, "");
	}

	/** Whether the fare line is open: poles to check in at in place of gates, and nothing between them. */
	private boolean open;

	void openFares(boolean open) {
		this.open = open;
	}

	/** Every how many cells a pole stands. */
	private static final int POLES = 3;

	private void poles(int i, int k, int di, int dk, int floor, int count, Side paid) {
		for (int n = 0; n <= count; n += POLES) {
			if (free(i + n * di, floor + 1, k + n * dk)) {
				set(i + n * di, floor + 1, k + n * dk, Role.FIXTURE, PlanPlatforms.CARD_READER, paid.opposite(), "");
			}
		}
	}

	/** Gates across a room from wall to wall at a distance from the street: in and out by turns, glass where they end. */
	void gates(double a0, double a1, double d, int floor, int count) {
		final int i = i(d);
		int from = k(a0);
		int to = k(a1);
		while (piece(i, floor + 1, from) != null) {
			from++;
		}
		while (piece(i, floor + 1, to) != null) {
			to--;
		}
		final int first = (from + to - count) / 2;
		if (open) {
			poles(i, first, 0, 1, floor, count, Side.TRACKS);
			return;
		}
		headers.add(new Header(space(i, floor + 1, first), true, i, first, count, floor, Side.STREET));
		for (int k = from; k <= to; k++) {
			final int n = k - first;
			if (piece(i, floor + 1, k) != null) {
				continue;
			}
			if (n >= 0 && n < count) {
				final boolean out = n >= count / 2;
				gate(i, floor + 1, k, Side.TRACKS, out);
			} else {
				set(i, floor + 1, k, Role.BARRIER, PlanState.MTR_FENCE, Side.TRACKS, "half=lower,number=1");
				set(i, floor + 2, k, Role.BARRIER, PlanState.MTR_FENCE, Side.TRACKS, "half=upper,number=1");
			}
			for (int n2 = -3; n2 <= 3; n2++) {
				for (int h = 1; h <= 2; h++) {
					kept.set(at(i + n2, floor + h, k));
				}
			}
		}
	}

	/** Gates across a room the other way, from its street wall to its far one, for passengers who go on to its left or right. */
	void gatesAcross(double a, double d0, double d1, int floor, int count) {
		final int k = k(a);
		int from = i(d0);
		int to = i(d1);
		while (piece(from, floor + 1, k) != null) {
			from++;
		}
		while (piece(to, floor + 1, k) != null || space(to, floor + 1, k) == OPEN) {
			to--;
		}
		final Side on = a < 0 ? Side.LEFT : Side.RIGHT;
		final int first = (from + to - count) / 2;
		if (open) {
			poles(first, k, 1, 0, floor, count, on);
			return;
		}
		headers.add(new Header(space(first, floor + 1, k), false, k, first, count, floor, on.opposite()));
		for (int i = from; i <= to; i++) {
			final int n = i - first;
			if (n >= 0 && n < count) {
				gate(i, floor + 1, k, on, n >= count / 2);
			} else {
				set(i, floor + 1, k, Role.BARRIER, PlanState.MTR_FENCE, on, "half=lower,number=1");
				set(i, floor + 2, k, Role.BARRIER, PlanState.MTR_FENCE, on, "half=upper,number=1");
			}
			for (int off = -3; off <= 3; off++) {
				kept.set(at(i, floor + 1, k + off));
				kept.set(at(i, floor + 2, k + off));
			}
		}
	}

	/** A door from a room to a platform with a fare gate in each of its three lanes: in, out, in. */
	void gatedDoor(double a, double d, int floor) {
		cut(a, d, door(3, floor + 1, 4));
		for (int w = -1; w <= 1; w++) {
			for (int n = -3; n <= 3; n++) {
				if (space(i(d) + n, floor + 1, k(a) + w) == DOORWAY && piece(i(d) + n, floor + 1, k(a) + w) == null) {
					gate(i(d) + n, floor + 1, k(a) + w, Side.TRACKS, w == 0);
					break;
				}
			}
		}
	}

	// Fittings

	/** What a room's fittings are made of. */
	record Kit(String bench, String lamp, String counter, String machine, String accent, RoomDecor.Finish finish) {

		Kit(String bench, String lamp, String counter, String machine) {
			this(bench, lamp, counter, machine, null, null);
		}
	}

	/** The cells over the floor of every room of a use, room by room, whatever stands in them. */
	List<List<int[]>> floors(Use use) {
		final List<List<int[]>> out = new ArrayList<>();
		for (final Room room : rooms) {
			final List<int[]> cells = new ArrayList<>();
			final int y = room.floor() + 1;
			for (int c = 0; c < width * depth && room.id() > 0 && room.use() == use; c++) {
				if (space(c / width, y, c % width) == room.id() && space(c / width, y - 1, c % width) == SOLID) {
					cells.add(new int[]{c / width, y, c % width});
				}
			}
			if (!cells.isEmpty()) {
				out.add(cells);
			}
		}
		return out;
	}

	/** Fits out every room for its use: light, then what stands along the walls, then what stands free, never in a kept cell. */
	void furnish(Kit kit) {
		finish = kit.finish();
		decor = finish == null ? null : new RoomDecor(this, finish);
		line();
		clad();
		squares.forEach(square -> setOut(square, kit));
		final boolean ticketOffice = rooms.stream().anyMatch(room -> room.use() == Use.TICKETS);
		// one staffed place to buy a ticket in the biggest hall of a station without a ticket office
		final Room main = rooms.stream().filter(room -> room.use() == Use.HALL).max(java.util.Comparator.comparingInt(room -> floorOf(room).size())).orElse(null);
		for (final Room room : List.copyOf(rooms)) {
			if (room.id() == 0) {
				continue;
			}
			final List<int[]> floor = floorOf(room);
			if (floor.isEmpty()) {
				continue;
			}
			frame(room, floor);
			panel(room, floor);
			if (decor != null) {
				decor.surfaces(room, floor);
				decor.notices(room, floor);
			}
			light(room, floor, kit);
			switch (room.use()) {
				case HALL -> {
					board(room, floor);
					if (room == main && !ticketOffice) {
						counter(room, floor, kit);
					}
					middle(room, floor, kit);
					along(room, floor, machines(floor, 12), 4, List.of(kit.machine()), 2, "half=lower", "half=upper");
					if (room == main && machinesFirst) {
						island(room, floor, kit);
					}
					if (room == main) {
						kiosk(room, floor);
					}
					hang(room, floor, 9, 2, "aurelia_transit_architecture:information_case", 7);
					clocks(room, floor, 4);
					if (decor != null) {
						// along the hall, in view of its boards; its end walls are for plants and posters
						along(room, floor.stream().filter(this::facesAlong).toList(), 9, 3, List.of(kit.bench()), 1, "", "");
						decor.greenery(room, floor);
					}
					benches(room, floor, kit, 15);
				}
				case WAITING -> {
					posters(room, floor);
					// one way of sitting to a room: islands of benches back to back, or where there is no room to walk round one, seats along the walls
					final int[] rows = decor == null ? null : islands(room, floor);
					if (rows == null) {
						along(room, floor, 5, 3, List.of(kit.bench()), 1, "", "");
					}
					hang(room, floor, 11, 2, "aurelia_transit_architecture:information_case", 5);
					clocks(room, floor, 3);
					if (rows != null) {
						benches(room, floor, kit, ROWS, ISLANDS, rows[0], rows[1]);
					} else if (decor == null) {
						benches(room, floor, kit, 7);
					}
				}
				case TICKETS -> {
					counter(room, floor, kit);
					posters(room, floor);
					along(room, floor, machines(floor, 14), 4, List.of(kit.machine()), 2, "half=lower", "half=upper");
					hang(room, floor, 7, 2, "aurelia_transit_architecture:information_case", 3);
					clocks(room, floor, 3);
					if (decor != null) {
						along(room, floor, 6, 3, List.of(kit.bench()), 1, "", "");
						decor.greenery(room, floor);
					}
					benches(room, floor, kit, 9);
				}
				case SHOP -> {
					if (decor == null) {
						shop(room, floor, kit);
					} else {
						new RoomTrades(this, kit).shop(room, floor);
					}
				}
				case CAFE -> {
					if (decor == null) {
						cafe(room, floor, kit);
					} else {
						new RoomTrades(this, kit).cafe(room, floor);
					}
				}
				case LOUNGE -> lounge(room, floor);
				case OFFICE -> office(room, floor);
				case TOILETS -> toilets(room, floor);
				case PASSAGE -> {
					posters(room, floor);
					hang(room, floor, 12, 2, "aurelia_transit_architecture:information_case", 6);
					if (decor != null) {
						along(room, floor, 12, 3, List.of(kit.bench()), 1, "", "");
					}
				}
				case PLAIN -> {
				}
			}
		}
		labels.forEach(this::label); // on what the departure boards leave of the walls
	}

	/** The finishes of the look being fitted out, or null where a site has none. */
	private RoomDecor.Finish finish;
	private RoomDecor decor;

	/** Lines the outside of one part of a building where another part's room now stands against it: its face and its stone courses. */
	private void line() {
		for (int y = y0; y < y0 + height; y++) {
			for (int i = 1; i < depth - 1; i++) {
				for (int k = 1; k < width - 1; k++) {
					final Piece was = piece(i, y, k);
					if (was == null || was.role() != Role.WALL || space(i, y, k) != SOLID) {
						continue;
					}
					Skin skin = null;
					boolean indoors = true;
					boolean opening = false;
					for (int di = -1; di <= 1; di++) {
						for (int dk = -1; dk <= 1; dk++) {
							final int beside = space(i + di, y, k + dk);
							indoors &= beside != OPEN;
							opening |= beside == DOORWAY || in(i, y - 1, k) && space(i + di, y - 1, k + dk) == DOORWAY;
							if (beside > 0 && (di == 0 || dk == 0)) {
								skin = rooms.get(beside).skin();
							}
						}
					}
					if (opening && indoors && skin == null) { // the middle of a wall, in sight beside a doorway
						for (final Side side : Side.values()) {
							final int near = space(i + 2 * side.di, y, k + 2 * side.dk);
							skin = near > 0 ? rooms.get(near).skin() : skin;
						}
					}
					if (indoors && skin != null && skin.lining() != null && (was.block().equals(skin.wall()) || was.block().equals(skin.plinth()) || was.block().equals(skin.trim()) && !opening)) {
						pieces[at(i, y, k)] = new Piece(Role.WALL, skin.lining(), was.front(), "", "");
					}
				}
			}
		}
	}

	/** The axis of a hall set out as a nave, in cells, and the head of the arches between its columns; by the hall's name. */
	private record Nave(int axis, int from, int to, Head head, String shaft) {
	}

	private final Map<String, Nave> naves = new HashMap<>();

	/** Sets a hall out from the street towards the tracks: a clear way down its middle from the doors at {@code a}, an aisle on both sides behind a row of columns. */
	void nave(String room, double a, double from, double to, Head head, String shaft) {
		naves.put(room, new Nave(k(a), k(from), k(to), head, shaft));
	}

	boolean isNave(Room room) {
		return naves.containsKey(room.name());
	}

	private static final String ANALOG = "aurelia_transit_architecture:station_analog_clock";
	private static final String TOWER_CLOCK = "aurelia_transit_architecture:station_tower_clock";
	/** From this radius a dial has room for the tower clock's three blocks, up to the one it would be lost on. */
	private static final double TOWER_DIAL = 2;
	private static final double GREAT_DIAL = 3.5;

	/** Bays of a nave along its length, and how wide it is between its columns at least and at most. */
	private static final int NAVE_BAY = 6;
	private static final int NARROW = 6;
	private static final int BROAD = 15;
	/** How wide the aisle behind a row of columns is: they stand by the wall and leave the hall whole. */
	private static final int AISLE = 5;

	/** Whether a column of a nave can stand at a cell, with room to walk round it. */
	private boolean footing(Room room, int i, int k) {
		final int top = ceiling(room, i, k);
		boolean clear = top - room.floor() > 6 && shaftClear(room, i, k, top) && solidFloor(room, i, k);
		for (int di = -1; di <= 1 && clear; di++) {
			for (int dk = -1; dk <= 1 && clear; dk++) {
				clear = free(i + di, room.floor() + 1, k + dk) && space(i + di, room.floor(), k + dk) == SOLID;
			}
		}
		return clear;
	}

	private boolean nave(Room room, List<int[]> floor, Nave nave) {
		int i0 = depth, i1 = 0, k0 = width, k1 = 0;
		for (final int[] c : floor) {
			i0 = Math.min(i0, c[0]);
			i1 = Math.max(i1, c[0]);
			k0 = Math.min(k0, c[2]);
			k1 = Math.max(k1, c[2]);
		}
		final int half = Math.min(nave.axis() - Math.max(k0, nave.from()), Math.min(k1, nave.to()) - nave.axis());
		if (i1 - i0 < NAVE_BAY + 4) {
			return false;
		}
		final int n = (i1 - i0 + 1) / NAVE_BAY;
		final double bay = (i1 - i0 + 1) / (double) n;
		final int off = Math.max(NARROW, Math.min(BROAD, half - AISLE));
		final boolean aisled = half - off >= 4;
		final String beam = finish == null ? room.skin().trim() : finish.beam();
		final String stone = room.skin().trim();
		final List<int[]> feet = new ArrayList<>();
		int high = 0;
		for (final int[] c : floor) {
			high = Math.max(high, ceiling(room, c[0], c[2]) - room.floor());
		}
		final int left = nave.axis() - off;
		final int right = nave.axis() + off - 1;
		// a column has its fellow across the hall, or neither is there; and one pair alone is no colonnade
		final List<Integer> rows = new ArrayList<>();
		for (int b = 1; b < n && aisled; b++) {
			final int i = Math.min(i1, i0 + (int) Math.round(b * bay));
			if (footing(room, i, left) && footing(room, i, right)) {
				rows.add(i);
			}
		}
		if (rows.size() < 2) {
			rows.clear();
		}
		for (int b = 0; b <= n; b++) {
			final int i = Math.min(i1, i0 + (int) Math.round(b * bay));
			if (rows.contains(i)) {
				for (final int k : new int[]{left, right}) {
					final int top = ceiling(room, i, k); // a column carries the ceiling itself, the truss stops against it
					for (int y = room.floor() + 1; y < top; y++) {
						solid(i, y, k, y == top - 1 ? Role.COLUMN_CAP : Role.COLUMN, y == room.floor() + 1 || y == room.floor() + 7 || y >= top - 2 ? stone : nave.shaft(), Side.STREET);
					}
					feet.add(new int[]{i, k, top});
				}
			}
			// a truss from wall to wall
			for (int k = k0; k <= k1; k++) {
				final int top = ceiling(room, i, k);
				for (int y = top - 1; y >= top - (top - room.floor() >= 12 ? 2 : 1) && top - room.floor() > 5 && piece(i, y, k) == null; y--) {
					solid(i, y, k, Role.WALL, beam, Side.TRACKS);
				}
			}
		}
		// the way itself is paved between two lines of another stone
		for (final int[] c : floor) {
			final Piece laid = piece(c[0], room.floor(), c[2]);
			final int away = c[2] < nave.axis() ? nave.axis() - 1 - c[2] : c[2] - nave.axis();
			if (finish != null && laid != null && laid.role() == Role.FLOOR && away == NARROW - 2) {
				lay(c[0], room.floor(), c[2], finish.border());
			}
		}
		// arches from column to column, struck under the ceiling
		for (final int[] p : feet) {
			for (final int[] q : feet) {
				if (p[1] != q[1] || q[0] <= p[0] || q[0] - p[0] > NAVE_BAY + 2) {
					continue;
				}
				final int span = q[0] - p[0] - 1;
				for (int w = 0; w < span; w++) {
					final int top = ceilingOver(p[0] + 1 + w, p[2] - 5, p[1]);
					final int drop = nave.head() == Head.FLAT ? 1 : 1 + 4 - rise(new Cut(span, 0, 4, 0, nave.head(), false, 0), w);
					for (int y = top - 1; y >= top - drop && y > room.floor() + 4 && piece(p[0] + 1 + w, y, p[1]) == null; y--) {
						solid(p[0] + 1 + w, y, p[1], Role.WALL, nave.head() == Head.FLAT ? beam : stone, Side.STREET);
					}
				}
			}
		}
		return true;
	}

	/** Cells between two beams of a ceiling, and the widest a beam goes without a pillar under it. */
	private static final int FRAME = 9;
	private static final int LOW = 9;
	private static final int SPAN = 14;

	/**
	 * What holds the ceiling up: a beam across the room every six metres, a pilaster under each end where the wall is whole, and
	 * rows of pillars where the room is wider than a beam can span. The beams are set out where most of them meet whole wall.
	 */
	private void frame(Room room, List<int[]> floor) {
		if (naves.containsKey(room.name()) && nave(room, floor, naves.get(room.name()))) {
			return;
		}
		int i0 = depth, k0 = width, i1 = 0, k1 = 0;
		for (final int[] c : floor) {
			i0 = Math.min(i0, c[0]);
			i1 = Math.max(i1, c[0]);
			k0 = Math.min(k0, c[2]);
			k1 = Math.max(k1, c[2]);
		}
		final boolean along = k1 - k0 >= i1 - i0; // the beams run from the street towards the tracks
		final int from = along ? k0 : i0;
		final int to = along ? k1 : i1;
		final int near = along ? i0 : k0;
		final int far = along ? i1 : k1;
		if (room.use() == Use.PLAIN && far - near < SPAN || to - from < FRAME || far - near < 5) {
			return;
		}
		int best = -1;
		int offset = 0;
		final int spare = (to - from) % FRAME;
		for (int o = 0; o < FRAME; o++) {
			int whole = 0;
			for (int l = from + 1 + o; l < to; l += FRAME) {
				whole += pilaster(room, l, near, far, along, false);
			}
			whole = whole * 4 - Math.abs(o + 1 - spare / 2);
			if (whole > best) {
				best = whole;
				offset = o;
			}
		}
		int high = 0;
		for (final int[] c : floor) {
			high = Math.max(high, ceiling(room, c[0], c[2]) - room.floor());
		}
		// a great hall is spanned clear, by beams as deep as their span asks for
		final boolean clear = high >= 20 || high >= 14 && room.use() == Use.HALL;
		final int rows = pillared.contains(room.id()) || lines.containsKey(room.id()) || clear ? 0 : (far - near) / SPAN;
		final int deep = clear ? 1 + (far - near) / SPAN : 1;
		final String beam = finish == null ? room.skin().trim() : finish.beam();
		final String thin = finish == null ? null : slabOf(beam); // under a low ceiling a beam is half as deep
		for (int l = from + 1 + offset; l < to; l += FRAME) {
			pilaster(room, l, near, far, along, true);
			for (int r = 1; r <= rows; r++) {
				final int x = near + r * (far - near + 1) / (rows + 1);
				final int top = ceiling(room, along ? x : l, along ? l : x);
				if (top > room.floor() && shaftClear(room, along ? x : l, along ? l : x, top) && solidFloor(room, along ? x : l, along ? l : x)) {
					for (int y = room.floor() + 1; y < top; y++) {
						solid(along ? x : l, y, along ? l : x, Role.WALL, room.skin().trim(), Side.STREET);
					}
				}
			}
			for (int x = near; x <= far; x++) {
				final int i = along ? x : l;
				final int k = along ? l : x;
				final int top = ceiling(room, i, k);
				if (thin != null && top - room.floor() <= LOW) {
					if (top - room.floor() > 3 && free(i, top - 1, k)) {
						set(i, top - 1, k, Role.WALL, thin, Side.TRACKS, "type=top");
					}
					continue;
				}
				// under a gallery, as under any low ceiling, a beam of a tall room's depth would hang like a box
				final int depth = top - room.floor() < COURSED ? 1 : deep;
				for (int y = top - 1; y >= top - depth && top - room.floor() > 5 && piece(i, y, k) == null; y--) {
					solid(i, y, k, Role.WALL, beam, Side.TRACKS);
				}
			}
		}
		// thin ribs between the beams, which make bays of a wide flat ceiling
		final String slab = slab(room);
		for (int l = from + 1 + offset - FRAME; l < to && slab != null && high >= MOULDED && (room.use() == Use.HALL || room.use() == Use.WAITING || room.use() == Use.TICKETS); l += FRAME) {
			for (final int at : new int[]{l + FRAME / 3, l + FRAME * 2 / 3}) {
				for (int x = near; x <= far && at > from && at < to; x++) {
					final int i = along ? x : at;
					final int k = along ? at : x;
					final int top = ceiling(room, i, k);
					final Piece over = piece(i, top, k);
					// short of the moulding along the walls
					if (over != null && !over.block().isEmpty() && top - room.floor() >= MOULDED && free(i, top - 1, k) && Arrays.stream(Side.values()).noneMatch(side -> beside(i, top - 1, k, side))) {
						set(i, top - 1, k, Role.WALL, slab, Side.TRACKS, "type=top");
					}
				}
			}
		}
	}

	/** Blocks from floor to ceiling from which a public room has a moulding standing out under its ceiling, and a string course as well. */
	private static final int MOULDED = 6;
	private static final int COURSED = 10;

	/** A dado round the public rooms' plastered walls and a moulding under their ceilings, in the building's stone. */
	private void panel(Room room, List<int[]> floor) {
		final String plaster = room.skin().lining();
		final String trim = room.skin().trim();
		if (plaster == null || room.use() != Use.HALL && room.use() != Use.WAITING && room.use() != Use.LOUNGE && room.use() != Use.TICKETS && room.use() != Use.CAFE) {
			return;
		}
		bays(room, floor);
		final int tier = tier(room, floor);
		for (final int[] c : floor) {
			final int top = ceilingOver(c[0], c[1], c[2]) - 1;
			final int high = top - c[1];
			for (final Side side : Side.values()) {
				for (final int y : high >= TIERED ? new int[]{c[1], c[1] + tier, top} : high >= COURSED ? new int[]{c[1], c[1] + high * 2 / 3, top} : new int[]{c[1], top}) {
					final Piece wall = piece(c[0] + side.di, y, c[2] + side.dk);
					if (wall != null && wall.role() == Role.WALL && wall.block().equals(plaster) && high >= 3) {
						repaint(c[0] + side.di, y, c[2] + side.dk, trim);
					}
				}
			}
			if (high >= MOULDED && STAIRS.containsKey(trim) && space(c[0], top, c[2]) == room.id()) {
				moulding(c[0], top, c[2], STAIRS.get(trim));
			}
		}
		upper(room, floor, tier);
	}

	/** Blocks from the floor of a tall room to the course that divides its walls, and how tall a room has one. */
	private static final int TIER = 7;
	private static final int TIERED = 12;

	/** The upper walls of a tall room: a moulded course over the doors and boards, and pilasters from it to the ceiling, between the windows. */
	private void upper(Room room, List<int[]> all, int tier) {
		final String slab = slab(room);
		final java.util.Set<Integer> cells = new java.util.HashSet<>();
		final int y0 = room.floor() + 1 + tier;
		// not over a gallery, whose people stand where the course would run
		final List<int[]> floor = all.stream().filter(c -> decor == null || java.util.stream.IntStream.rangeClosed(room.floor() + 1, y0).noneMatch(y -> space(c[0], y, c[2]) == SOLID)).toList();
		for (final int[] c : floor) {
			cells.add(c[0] * width + c[2]);
		}
		for (final int[] c : floor) {
			if (ceilingOver(c[0], y0, c[2]) - room.floor() <= TIERED) {
				continue;
			}
			if (slab != null && free(c[0], y0, c[2]) && Arrays.stream(Side.values()).anyMatch(side -> stretch(c[0] + side.di, y0, c[2] + side.dk, side.right()))) {
				set(c[0], y0, c[2], Role.WALL, slab, Side.TRACKS, "type=top");
			}
			for (final Side side : Side.values()) {
				final Side on = side.right();
				if (!bare(cells, c[0], y0 + 1, c[2], side) || bare(cells, c[0] - on.di, y0 + 1, c[2] - on.dk, side)) {
					continue;
				}
				int run = 1;
				while (bare(cells, c[0] + run * on.di, y0 + 1, c[2] + run * on.dk, side)) {
					run++;
				}
				final boolean between = run >= 2 && run <= BAY && opening(c[0] - on.di, y0 + 2, c[2] - on.dk, side) && opening(c[0] + run * on.di, y0 + 2, c[2] + run * on.dk, side);
				final int n = between ? 1 : run / (BAY + 1);
				for (int b = 1; b <= n; b++) {
					final int at = (int) Math.round(b * (run + 1) / (n + 1.0)) - 1;
					final int i = c[0] + at * on.di;
					final int k = c[2] + at * on.dk;
					final int top = ceilingOver(i, y0 + 1, k);
					for (int y = y0 + 1; y < top; y++) {
						solid(i, y, k, Role.WALL, room.skin().trim(), Side.STREET);
					}
				}
			}
		}
	}

	/** Whether plain wall goes on for three cells or more at a cell: more than a post between two windows. */
	private boolean stretch(int i, int y, int k, Side on) {
		int run = 0;
		for (int n = -2; n <= 2 && run < 3; n++) {
			run = plain(i + n * on.di, y, k + n * on.dk) ? run + 1 : 0;
		}
		return run >= 3 && plain(i, y, k);
	}

	/** The height over the floor at which a tall room's course meets the fewest arches and windows, over people's reach. */
	private int tier(Room room, List<int[]> floor) {
		int best = TIER;
		int most = 0;
		for (int t = TIER; t <= TIER + 4; t++) {
			final int y = room.floor() + 1 + t;
			final int whole = (int) floor.stream().filter(c -> ceilingOver(c[0], room.floor() + 1, c[2]) > y + 4 && Arrays.stream(Side.values()).anyMatch(side -> plain(c[0] + side.di, y, c[2] + side.dk))).count();
			if (whole > most * 1.1) {
				most = whole;
				best = t;
			}
		}
		return best;
	}

	/** The slab that goes with a room's stone, or null. */
	private static String slab(Room room) {
		return slabOf(room.skin().trim());
	}

	/** The slab the game has for a stone or for planks, or null. */
	static String slabOf(String block) {
		final String stairs = STAIRS.get(block);
		return stairs != null ? stairs.replace("_stairs", "_slab") : block.startsWith("minecraft:") && block.endsWith("_planks") ? block.replace("_planks", "_slab") : null;
	}

	private boolean opening(int i, int y, int k, Side side) {
		final int beside = space(i + side.di, y, k + side.dk);
		return beside == DOORWAY || beside == PANE;
	}

	/** Whether the wall beside a cell is whole and plain from a height to the ceiling, with nothing in front of it. */
	private boolean bare(java.util.Set<Integer> cells, int i, int from, int k, Side side) {
		if (!in(i, from, k) || !cells.contains(i * width + k)) {
			return false;
		}
		final int top = ceilingOver(i, from, k);
		for (int y = from; y < top; y++) {
			if (!plain(i + side.di, y, k + side.dk)) {
				return false;
			}
		}
		return top - from >= 4;
	}

	/** Cells between two pilasters on a high blank wall. */
	private static final int BAY = 6;

	/** Pilasters that divide the high blank walls of a room into bays, the same distance apart along each whole length of wall. */
	private void bays(Room room, List<int[]> floor) {
		final java.util.Set<Integer> cells = new java.util.HashSet<>();
		for (final int[] c : floor) {
			cells.add(c[0] * width + c[2]);
		}
		for (final Side side : Side.values()) {
			final Side on = side.right();
			for (final int[] c : floor) {
				if (!blank(cells, room, c[0], c[2], side) || blank(cells, room, c[0] - on.di, c[2] - on.dk, side)) {
					continue;
				}
				int run = 1;
				while (blank(cells, room, c[0] + run * on.di, c[2] + run * on.dk, side)) {
					run++;
				}
				final int n = run / (BAY + 1);
				for (int b = 1; b <= n; b++) {
					final int at = (int) Math.round(b * (run + 1) / (n + 1.0)) - 1;
					final int i = c[0] + at * on.di;
					final int k = c[2] + at * on.dk;
					final int top = ceilingOver(i, room.floor() + 1, k);
					for (int y = room.floor() + 1; y < top; y++) {
						solid(i, y, k, Role.WALL, room.skin().trim(), Side.STREET);
					}
				}
			}
		}
	}

	/** Whether a floor cell has a whole plain wall beside it, from the floor to a high ceiling, and nothing in front of it. */
	private boolean blank(java.util.Set<Integer> cells, Room room, int i, int k, Side side) {
		if (!in(i, room.floor() + 1, k) || !cells.contains(i * width + k)) {
			return false;
		}
		final int top = ceilingOver(i, room.floor() + 1, k);
		for (int y = room.floor() + 1; y < top; y++) {
			if (!plain(i + side.di, y, k + side.dk) || !free(i, y, k)) {
				return false;
			}
		}
		return top - room.floor() > COURSED && in(i, top, k);
	}

	/** A length of moulding against the wall beside a cell, or round a corner of it; {@link #mitre} turns its ends. */
	private void moulding(int i, int y, int k, String stairs) {
		for (final Side side : Side.values()) {
			if (plain(i + side.di, y, k + side.dk)) {
				set(i, y, k, Role.WALL, stairs, side, "half=top,shape=straight");
				return;
			}
		}
		final Piece over = piece(i, y + 1, k);
		if (over != null && over.block().endsWith("_slab")) {
			return; // a corner piece hangs from the ceiling alone, and a rib of slabs does not reach down to it
		}
		for (final Side side : Side.values()) {
			final Side turn = side.right();
			if (plain(i + side.di + turn.di, y, k + side.dk + turn.dk)) {
				set(i, y, k, Role.WALL, stairs, side, "half=top,shape=straight");
				return;
			}
		}
	}

	boolean beside(int i, int y, int k, Side side) {
		return plain(i + side.di, y, k + side.dk) || plain(i + side.di + side.right().di, y, k + side.dk + side.right().dk);
	}

	private boolean plain(int i, int y, int k) {
		final Piece wall = piece(i, y, k);
		return space(i, y, k) == SOLID && wall != null && wall.role() == Role.WALL && wall.state().isEmpty();
	}

	/** Turns the corner of every run of stair blocks the way the game does once a block beside it changes, so what is planned is what stands. */
	private void mitre() {
		for (int y = y0; y < y0 + height; y++) {
			for (int i = 0; i < depth; i++) {
				for (int k = 0; k < width; k++) {
					final Piece p = piece(i, y, k);
					if (stair(p)) {
						pieces[at(i, y, k)] = new Piece(p.role(), p.block(), p.front(), p.state().replaceAll("shape=\\w+", "shape=" + shape(p, i, y, k)), p.text());
					}
				}
			}
		}
	}

	private String shape(Piece p, int i, int y, int k) {
		final Side front = p.front();
		for (final Side to : new Side[]{front, front.opposite()}) {
			final Piece beside = piece(i + to.di, y, k + to.dk);
			if (stair(beside) && half(beside).equals(half(p)) && beside.front() != front && beside.front() != front.opposite()) {
				final Side past = to == front ? beside.front().opposite() : beside.front();
				final Piece run = piece(i + past.di, y, k + past.dk);
				if (!stair(run) || run.front() != front || !half(run).equals(half(p))) {
					return (to == front ? "outer_" : "inner_") + (beside.front() == front.right() ? "right" : "left");
				}
			}
		}
		return "straight";
	}

	private static boolean stair(Piece p) {
		return p != null && p.state().contains("shape=");
	}

	private static String half(Piece p) {
		return p.state().contains("half=top") ? "top" : "bottom";
	}

	/** Rooms whose pillars a site sets out itself. */
	private final java.util.Set<Integer> pillared = new java.util.HashSet<>();

	/** The height of the flat ceiling over a cell of a room's floor; that of the floor itself where there is none, below ground as above it. */
	int ceiling(Room room, int i, int k) {
		int y = room.floor() + 1;
		while (space(i, y, k) == room.id() && piece(i, y, k) == null) {
			y++;
		}
		final Piece over = piece(i, y, k);
		return y > room.floor() + 1 && over != null && space(i, y, k) == SOLID && (over.role() == Role.BUILDING_ROOF || over.role() == Role.FLOOR) && over.state().isEmpty() ? y : room.floor();
	}

	private boolean shaftClear(Room room, int i, int k, int top) {
		for (int y = room.floor() + 1; y < top; y++) {
			if (!free(i, y, k)) {
				return false;
			}
		}
		return true;
	}

	/** Whether a room's floor is whole under a cell: not where stairs or a shaft go through it. */
	private boolean solidFloor(Room room, int i, int k) {
		return space(i, room.floor(), k) == SOLID && piece(i, room.floor(), k).role().flatFloor();
	}

	/** Pilasters at both ends of a beam's line, counted; each only where the wall behind it is whole from floor to ceiling. */
	private int pilaster(Room room, int l, int near, int far, boolean along, boolean build) {
		int n = 0;
		for (final int x : new int[]{near, far}) {
			final int i = along ? x : l;
			final int k = along ? l : x;
			final int out = x == near ? -1 : 1;
			final int top = ceiling(room, i, k);
			boolean whole = top > room.floor() && shaftClear(room, i, k, top) && solidFloor(room, i, k);
			for (int y = room.floor() + 1; y < top && whole; y++) {
				whole = space(along ? i + out : i, y, along ? k : k + out) == SOLID;
			}
			// it narrows no way past a lift or a stair that stands in the room
			for (int n1 = 1; n1 <= 2 && whole; n1++) {
				for (int side = -1; side <= 1 && whole; side++) {
					whole = free(along ? i - n1 * out : i + side, room.floor() + 1, along ? k + side : k - n1 * out);
				}
			}
			if (whole) {
				n++;
				for (int y = room.floor() + 1; y < top && build; y++) {
					solid(i, y, k, Role.WALL, room.skin().trim(), Side.STREET);
				}
			}
		}
		return n;
	}

	/** The cells a passenger can stand in, on the room's own floor. */
	private List<int[]> floorOf(Room room) {
		final List<int[]> out = new ArrayList<>();
		final int y = room.floor() + 1;
		for (int i = 0; i < depth; i++) {
			for (int k = 0; k < width; k++) {
				if (space(i, y, k) == room.id() && piece(i, y, k) == null && space(i, y - 1, k) == SOLID && piece(i, y - 1, k).role().flatFloor()) {
					out.add(new int[]{i, y, k});
				}
			}
		}
		return out;
	}

	/** The cells a passenger can stand in on every floor of a room: its own, its galleries, its landings. */
	private List<int[]> floorsOf(Room room) {
		final List<int[]> out = new ArrayList<>();
		final int[] box = extents.getOrDefault(room.id(), new int[]{room.floor(), 0, -1, 0, -1});
		for (int y = room.floor() + 1; y <= Math.min(box[0], y0 + height - 2); y++) {
			for (int i = box[1]; i <= box[2]; i++) {
				for (int k = box[3]; k <= box[4]; k++) {
					if (space(i, y, k) == room.id() && piece(i, y, k) == null && space(i, y - 1, k) == SOLID && piece(i, y - 1, k).role().flatFloor()) {
						out.add(new int[]{i, y, k});
					}
				}
			}
		}
		return out;
	}

	boolean free(int i, int y, int k) {
		return in(i, y, k) && piece(i, y, k) == null && space(i, y, k) > 0 && !kept.get(at(i, y, k));
	}

	Side wallBehind(int i, int y, int k) {
		for (final Side side : Side.values()) {
			if (space(i + side.di, y, k + side.dk) == SOLID && piece(i + side.di, y, k + side.dk) != null && piece(i + side.di, y, k + side.dk).role() == Role.WALL) {
				return side;
			}
		}
		return null;
	}

	/** The most groups of ticket machines a room has, however long its walls. */
	private static final int MACHINES = 6;

	/** Cells from one group of ticket machines to the next along a room's walls. */
	private int machines(List<int[]> floor, int least) {
		return Math.max(least, (int) floor.stream().filter(c -> wallBehind(c[0], c[1], c[2]) != null).count() / MACHINES);
	}

	/** Groups of a fitting along the walls: {@code group} in a row, a group every {@code pitch} cells, clear of windows when tall; never one of a group on its own. */
	void along(Room room, List<int[]> floor, int pitch, int group, List<String> blocks, int high, String lower, String upper) {
		final Map<List<Object>, List<int[]>> groups = new java.util.LinkedHashMap<>();
		for (final int[] c : floor) {
			final Side wall = wallBehind(c[0], c[1], c[2]);
			final int run = wall == null ? 0 : wall.di != 0 ? c[2] : c[0];
			if (wall != null && Math.floorMod(run, pitch) < group) {
				groups.computeIfAbsent(List.of(wall, wall.di != 0 ? c[0] : c[2], Math.floorDiv(run, pitch)), g -> new ArrayList<>()).add(c);
			}
		}
		int placed = 0;
		for (final Map.Entry<List<Object>, List<int[]>> entry : groups.entrySet()) {
			final Side wall = (Side) entry.getKey().get(0);
			final List<int[]> cells = entry.getValue().stream().filter(c -> free(c[0], c[1], c[2]) && passes(c, wall.opposite()) && !counterBehind(c, wall)
					&& (high == 1 || free(c[0], c[1] + 1, c[2]) && space(c[0] + wall.di, c[1] + 1, c[2] + wall.dk) == SOLID)).toList();
			if (cells.size() < Math.min(group, 2)) {
				continue;
			}
			for (final int[] c : cells) {
				final String block = blocks.get(placed++ % blocks.size());
				set(c[0], c[1], c[2], block.equals(blockBench) ? Role.BENCH : Role.FIXTURE, block, wall.opposite(), lower);
				if (high > 1) {
					set(c[0], c[1] + 1, c[2], Role.FIXTURE, block, wall.opposite(), upper);
				}
			}
		}
	}

	/** Whether a cell is where people stand at a counter's windows. */
	boolean counterBehind(int[] c, Side wall) {
		for (int w = -1; w <= 1; w++) {
			final Piece behind = piece(c[0] + wall.di + w * wall.dk, c[1] + 1, c[2] + wall.dk + w * wall.di);
			if (behind != null && behind.role() == Role.FIXTURE) {
				return true;
			}
		}
		return false;
	}

	/** Whether the wall behind a cell runs with the street. */
	private boolean facesAlong(int[] c) {
		final Side wall = wallBehind(c[0], c[1], c[2]);
		return wall != null && wall.di != 0;
	}

	/** Cells left clear before a fitting on a wall: room for one who uses it and for one who walks by. */
	private static final int CLEAR = 3;

	private boolean passes(int[] c, Side front) {
		for (int n = 1; n <= CLEAR; n++) {
			if (piece(c[0] + n * front.di, c[1], c[2] + n * front.dk) != null) {
				return false;
			}
		}
		return true;
	}

	private String blockBench = "";

	/** A flat fitting on the walls at a height, one every {@code pitch} cells. */
	private int hang(Room room, List<int[]> floor, int pitch, int up, String block, int phase) {
		int placed = 0;
		for (final int[] c : floor) {
			final Side wall = wallBehind(c[0], c[1] + up - 1, c[2]);
			final int y = c[1] + up - 1;
			if (wall == null || !broad(c[0], y, c[2], wall) || Math.floorMod(wall.di != 0 ? c[2] : c[0], pitch) != phase % pitch || piece(c[0], y, c[2]) != null || space(c[0], y, c[2]) != room.id()
					|| piece(c[0], y - 1, c[2]) != null || kept.get(at(c[0], Math.min(y, c[1] + 2), c[2]))) {
				continue;
			}
			set(c[0], y, c[2], Role.FIXTURE, block, wall.opposite(), "");
			placed++;
		}
		return placed;
	}

	/** Whether the wall beside a cell goes on to both sides of it, so what hangs there hangs on a wall and not on the end of a screen. */
	private boolean broad(int i, int y, int k, Side wall) {
		for (int w = -1; w <= 1; w++) {
			if (space(i + wall.di + w * wall.dk, y, k + wall.dk + w * wall.di) != SOLID) {
				return false;
			}
		}
		return true;
	}

	/** One passenger information kiosk, flush against the wall people face. */
	private void kiosk(Room room, List<int[]> floor) {
		final Stretch s = stretch(floor, 1, (i, k, wall) -> free(i, room.floor() + 1, k) && free(i, room.floor() + 2, k) && plain(i + wall.di, room.floor() + 1, k + wall.dk) && plain(i + wall.di, room.floor() + 2, k + wall.dk));
		if (s != null) {
			set(s.i(), room.floor() + 1, s.k(), Role.FIXTURE, PlanState.KIOSK, s.wall().opposite(), "half=lower,offset=flush_back");
			set(s.i(), room.floor() + 2, s.k(), Role.FIXTURE, PlanState.KIOSK, s.wall().opposite(), "half=upper,offset=flush_back");
		}
	}

	/** Posters round a lit advertisement, together on the middle of each wall that is long and bare enough. */
	private void posters(Room room, List<int[]> floor) {
		if (decor == null) {
			return; // a measured station keeps to what hangs in it
		}
		final int y = room.floor() + 2;
		for (final Side wall : Side.values()) {
			final List<int[]> along = floor.stream().filter(c -> wallBehind(c[0], y, c[2]) == wall).toList();
			final Stretch s = along.isEmpty() ? null : stretch(along, POSTERS, (i, k, on) -> on == wall && piece(i, y, k) == null && space(i, y, k) == room.id() && !kept.get(at(i, y, k))
					&& broad(i, y, k, on) && plain(i + on.di, y, k + on.dk));
			for (int w = 0; s != null && w < POSTERS; w++) {
				set(s.i() + w * wall.right().di, y, s.k() + w * wall.right().dk, Role.FIXTURE, w == POSTERS / 2 ? "aurelia_transit_architecture:ad_screen" : "aurelia_transit_architecture:information_case", wall.opposite(), "");
			}
		}
	}

	private static final int POSTERS = 3;

	/** Clocks along a big room's walls, or one in the middle of a small room's. */
	private void clocks(Room room, List<int[]> floor, int up) {
		final String clock = "aurelia_transit_architecture:station_analog_clock";
		final int y = room.floor() + up;
		if (hang(room, floor, 40, up, clock, 11) == 0) {
			final Stretch s = stretch(floor, 1, (i, k, wall) -> free(i, y, k) && space(i, y, k) == room.id() && broad(i, y, k, wall));
			if (s != null) {
				set(s.i(), y, s.k(), Role.FIXTURE, clock, s.wall().opposite(), "");
			}
		}
	}

	/** Ticket windows in the wall between a hall and the clerks' room, the clerks on the {@code staff} side. */
	void ticketWindows(double a, double d, int wide, int floor, Side staff) {
		final boolean across = staff == Side.LEFT || staff == Side.RIGHT;
		cut(i(d), k(a), window(wide, floor + 2, 1), across);
		for (int off = -5; off <= 5; off++) {
			for (int w = -wide / 2; w < wide - wide / 2; w++) {
				final int i = i(d) + (across ? w : off);
				final int k = k(a) + (across ? off : w);
				if (space(i, floor + 2, k) == PANE) {
					set(i, floor + 2, k, Role.FIXTURE, "aurelia_transit_architecture:booth_window", staff.opposite(), "");
				}
			}
		}
	}

	/** Whether one place along a wall suits a fitting: a floor cell in front of the wall on a side. */
	@FunctionalInterface
	interface Place {
		boolean suits(int i, int k, Side wall);
	}

	/**
	 * The stretch of {@code length} places along a wall nearest to the middle of a room, the wall people face as they come in
	 * from the street first; null where there is none.
	 */
	private Stretch stretch(List<int[]> floor, int length, Place place) {
		long si = 0;
		long sk = 0;
		for (final int[] c : floor) {
			si += c[0];
			sk += c[2];
		}
		final double mi = (double) si / floor.size();
		final double mk = (double) sk / floor.size();
		for (final Side wall : new Side[]{Side.TRACKS, Side.LEFT, Side.RIGHT, Side.STREET}) {
			final Side along = wall.right();
			Stretch best = null;
			double nearest = Double.MAX_VALUE;
			for (final int[] c : floor) {
				boolean fits = true;
				for (int w = 0; w < length && fits; w++) {
					fits = place.suits(c[0] + w * along.di, c[2] + w * along.dk, wall);
				}
				final double off = Math.abs(c[0] + (length - 1) / 2.0 * along.di - mi) + Math.abs(c[2] + (length - 1) / 2.0 * along.dk - mk);
				if (fits && off < nearest) {
					nearest = off;
					best = new Stretch(c[0], c[2], wall);
				}
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	private record Stretch(int i, int k, Side wall) {
	}

	/** The first cell of the best run of wall for something {@code length} cells long, and which side the wall is on; null where there is none. */
	int[] wallRun(List<int[]> floor, int length, Place place) {
		final Stretch s = stretch(floor, length, place);
		return s == null ? null : new int[]{s.i(), s.k(), s.wall().ordinal()};
	}

	/** A departure board on a hall's wall over people's heads, as wide as the wall allows. */
	private void board(Room room, List<int[]> floor) {
		if (!features.departureBoards()) {
			return;
		}
		final int low = room.floor() + 4;
		for (final int size : new int[]{9, 7, 5, 3, -9, -7, -5, -3}) {
			final int wide = Math.abs(size);
			final Stretch s = stretch(floor, wide, (i, k, wall) -> {
				final Piece under = piece(i + wall.di, room.floor() + 1, k + wall.dk);
				if (size > 0 && (under == null || under.role() == Role.GATE)) {
					return false; // over the gates only where there is no wall for it: they have their own signs on their beam
				}
				for (int y = room.floor() + 1; y < low; y++) {
					if (piece(i, y, k) != null && climbs(piece(i, y, k))) {
						return false;
					}
				}
				for (int y = low; y < low + 2; y++) {
					if (!free(i, y, k) || space(i, y, k) != room.id() || space(i + wall.di, y, k + wall.dk) != SOLID) {
						return false;
					}
				}
				return true;
			});
			if (s != null) {
				for (int w = 0; w < wide; w++) {
					for (int y = low; y < low + 2; y++) {
						set(s.i() + w * s.wall().right().di, y, s.k() + w * s.wall().right().dk, Role.FIXTURE, PlanFurniture.CONCOURSE_BOARD, s.wall().opposite(), "");
					}
				}
				return;
			}
		}
	}

	/** The staffed ticket windows: a counter with glass over it between two piers, the clerks' space behind it open at one end. */
	private void counter(Room room, List<int[]> floor, Kit kit) {
		for (final int wide : new int[]{11, 9, 7, 5}) {
			final Stretch s = stretch(floor, wide, (i, k, wall) -> {
				if (space(i + wall.di, room.floor() + 1, k + wall.dk) != SOLID) {
					return false;
				}
				for (int n = 0; n < 5; n++) {
					if (space(i - n * wall.di, room.floor(), k - n * wall.dk) != SOLID) {
						return false; // not over the well of a stair
					}
					for (int y = room.floor() + 1; y <= room.floor() + 3; y++) {
						if (!free(i - n * wall.di, y, k - n * wall.dk) || space(i - n * wall.di, y, k - n * wall.dk) != room.id()) {
							return false;
						}
					}
				}
				return true;
			});
			if (s == null) {
				continue;
			}
			final Side front = s.wall().opposite();
			final Side along = s.wall().right();
			// the staff's way in, at the end that is not in a corner of the room
			boolean before = true;
			boolean after = true;
			for (int n = 1; n <= 5; n++) {
				before &= passable(room, s.i() - along.di + n * front.di, s.k() - along.dk + n * front.dk);
				after &= passable(room, s.i() + wide * along.di + n * front.di, s.k() + wide * along.dk + n * front.dk);
			}
			if (!before && !after) {
				continue;
			}
			final int way = before ? 0 : wide - 1;
			for (int n = 1; n < 5; n++) { // nothing is stood in it later
				final int i = s.i() + (way == 0 ? -1 : wide) * along.di + n * front.di;
				final int k = s.k() + (way == 0 ? -1 : wide) * along.dk + n * front.dk;
				if (in(i, room.floor() + 2, k)) {
					kept.set(at(i, room.floor() + 1, k));
					kept.set(at(i, room.floor() + 2, k));
				}
			}
			for (int w = 0; w < wide; w++) {
				for (int n = 0; n < 3; n++) {
					final int i = s.i() + w * along.di + n * front.di;
					final int k = s.k() + w * along.dk + n * front.dk;
					final boolean end = w == 0 || w == wide - 1;
					if (n < 2 && !end) {
						kept.set(at(i, room.floor() + 1, k));
						continue;
					}
					if (w == way && n == 1) {
						kept.set(at(i, room.floor() + 1, k));
						kept.set(at(i, room.floor() + 2, k));
						continue;
					}
					solid(i, room.floor() + 3, k, Role.WALL, finish == null ? room.skin().trim() : kit.accent() != null ? kit.accent() : finish.beam(), front);
					if (end || n == 2 && wide >= 8 && w % 4 == 0 && w < wide - 2) { // posts between the clerks of a long counter
						solid(i, room.floor() + 1, k, Role.WALL, room.skin().trim(), front);
						solid(i, room.floor() + 2, k, Role.WALL, room.skin().trim(), front);
					} else {
						solid(i, room.floor() + 1, k, Role.WALL, finish == null ? kit.counter() : finish.dado(), front);
						set(i, room.floor() + 2, k, Role.FIXTURE, "aurelia_transit_architecture:booth_window", front, "");
					}
				}
			}
			return;
		}
	}

	/** Whether a cell of a room's floor is free at people's feet and at their heads, where a map may hang already. */
	private boolean passable(Room room, int i, int k) {
		return free(i, room.floor() + 1, k) && free(i, room.floor() + 2, k) && space(i, room.floor(), k) == SOLID;
	}

	/** Cells from the axis of a hall to anything that stands free in it. */
	private static final int WAY = 5;
	/** Floor cells of a hall for each thing that stands free in it, and the most of those. */
	private static final int STAND_ALONE = 260;
	private static final int STANDS = 5;
	/** The most that stands in the open floor of the largest hall. */
	private static final int GROUPS = 8;

	/** What stands free in a big hall, clear of every way through it: an information desk in the middle, then kiosks and planters round it. */
	private void middle(Room room, List<int[]> floor, Kit kit) {
		final int count = decor == null ? Math.min(STANDS, floor.size() / STAND_ALONE) : Math.min(3 * STANDS, floor.size() / (STAND_ALONE / 4));
		if (count == 0) {
			return;
		}
		final double mi = floor.stream().mapToInt(c -> c[0]).average().orElse(0);
		final double mk = floor.stream().mapToInt(c -> c[2]).average().orElse(0);
		final int apart = decor == null ? 13 : 10;
		final Nave nave = naves.get(room.name());
		final List<int[]> near = new ArrayList<>(floor);
		near.sort(java.util.Comparator.comparingDouble(c -> Math.abs(c[0] - mi) * 2 + Math.abs(Math.abs(c[2] - mk) - (count > 2 ? 0 : 7))));
		if (nave != null) {
			// a way as wide as the doors stays open from the street to the trains; what stands free stands beside it
			near.removeIf(c -> Math.abs(c[2] - nave.axis()) < WAY);
		}
		final List<int[]> placed = new ArrayList<>();
		if (decor != null) {
			paired(room, near, nave == null ? (int) Math.round(mk + .5) : nave.axis(), apart, count, kit, placed);
			return;
		}
		for (final int[] c : near) {
			if (placed.size() >= count) {
				return;
			}
			if (placed.stream().allMatch(p -> Math.abs(p[0] - c[0]) >= apart || Math.abs(p[2] - c[2]) >= apart) && open(room, c, 5)) {
				if (count > 2 && placed.isEmpty()) {
					desk(c, room, kit);
				} else if (placed.size() % 2 == (count > 2 ? 1 : 0)) {
					kiosk(c, room, placed.size(), kit.accent());
				} else {
					planter(c[0], c[1], c[2], room.skin().trim(), false);
				}
				placed.add(c);
			}
		}
	}

	/** The same laid out: in twos either side of the hall's axis, in rows across it and lines along it, so that the ways between stay straight. */
	private void paired(Room room, List<int[]> near, int axis, int apart, int count, Kit kit, List<int[]> placed) {
		for (final int reach : new int[]{4, 3}) {
			for (final int[] c : near) {
				final int off = c[2] - axis;
				final int[] fellow = {c[0], c[1], axis - 1 - off};
				if (placed.size() + 1 >= Math.max(2, Math.min(GROUPS, count)) || off < WAY || !placed.isEmpty() && (reach == 3 || placed.stream().noneMatch(p -> p[0] == c[0] || p[2] == c[2]))) {
					continue;
				}
				if (placed.stream().anyMatch(p -> Math.abs(p[0] - c[0]) < apart && Math.abs(p[2] - c[2]) < apart || p[0] != c[0] && Math.abs(p[0] - c[0]) < apart)
						|| !open(room, c, reach) || !open(room, fellow, reach)) {
					continue;
				}
				if (count > 2 && placed.isEmpty() && reach == 4) {
					desk(fellow, room, kit);
					kiosk(c, room, 1, kit.accent());
				} else {
					decor.seats(c, room, kit.bench());
					decor.seats(fellow, room, kit.bench());
				}
				placed.add(c);
				placed.add(fellow);
			}
		}
		for (final int[] c : near) {
			if (placed.isEmpty() && open(room, c, 3)) {
				// a hall whose ways through leave no room for two still has seats between them
				decor.seats(c, room, kit.bench());
				placed.add(c);
			}
		}
	}

	/**
	 * Ticket machines back to back in the open floor between the doors and the gates, one stand each side of the way through, no wall
	 * between them: the first thing a passenger without a ticket comes to.
	 */
	private void island(Room room, List<int[]> floor, Kit kit) {
		final int gate = headers.stream().filter(h -> h.room() == room.id() && h.along()).mapToInt(Header::line).min().orElse(-1);
		final List<int[]> before = floor.stream().filter(c -> c[0] < gate).toList();
		if (before.size() < STAND_ALONE / 2 || before.stream().filter(c -> piece(c[0], c[1], c[2]) != null && piece(c[0], c[1], c[2]).block().equals(kit.machine())).count() >= 2) {
			return; // machines along a wall leave the floor clear
		}
		final double mi = before.stream().mapToInt(c -> c[0]).average().orElse(0);
		final double mk = before.stream().mapToInt(c -> c[2]).average().orElse(0);
		int[] first = null;
		for (final int[] c : before.stream().sorted(java.util.Comparator.comparingDouble((int[] c) -> Math.abs(c[0] - mi) * 2 + Math.abs(Math.abs(c[2] - mk) - 7))).toList()) {
			if (first != null && Math.abs(first[2] + c[2] - 2 * mk) > 1.5 || first != null && first[0] != c[0] || !stand(room, c)) {
				continue;
			}
			for (int dk = -1; dk <= 1; dk++) {
				for (int y = 0; y < 2; y++) {
					set(c[0], c[1] + y, c[2] + dk, Role.FIXTURE, kit.machine(), Side.STREET, y == 0 ? "half=lower" : "half=upper");
					set(c[0] + 1, c[1] + y, c[2] + dk, Role.FIXTURE, kit.machine(), Side.TRACKS, y == 0 ? "half=lower" : "half=upper");
				}
			}
			if (first != null) {
				return;
			}
			first = c;
		}
	}

	/** Whether a stand of machines and the queue on both sides of it have room at a cell. */
	private boolean stand(Room room, int[] c) {
		for (int di = -3; di <= 3; di++) {
			for (int dk = -4; dk <= 4; dk++) {
				final boolean own = Math.abs(di) <= 1 && Math.abs(dk) <= 2;
				if (space(c[0] + di, c[1] - 1, c[2] + dk) != SOLID || space(c[0] + di, c[1], c[2] + dk) != room.id() || piece(c[0] + di, c[1], c[2] + dk) != null) {
					return false;
				}
				for (int y = c[1]; y < c[1] + 4 && own; y++) {
					if (!free(c[0] + di, y, c[2] + dk)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** A line of gates: the room it stands in, its row, its first cell and how many. */
	private record Header(int room, boolean along, int line, int first, int count, int floor, Side front) {
	}

	private final List<Header> headers = new ArrayList<>();

	/** The most gates between two posts of the beam over them. */
	private static final int GROUP = 9;

	/** Whether tickets are sold in the open floor before the gates; a measured station keeps to what stands in it. */
	private boolean machinesFirst;

	/** A beam over every line of gates on a post at each end and between long groups, the boards on it facing those who come. */
	void overGates(Kit kit) {
		machinesFirst = true;
		for (final Header h : headers) {
			final Room room = rooms.get(h.room());
			final int di = h.along() ? 0 : 1;
			final int dk = 1 - di;
			final int i0 = h.along() ? h.line() : h.first();
			final int k0 = h.along() ? h.first() : h.line();
			boolean clear = true;
			for (int n = -1; n <= h.count() && clear; n++) {
				for (int y = h.floor() + 3; y <= h.floor() + 6 && clear; y++) {
					clear = space(i0 + n * di, y, k0 + n * dk) == h.room() && piece(i0 + n * di, y, k0 + n * dk) == null;
				}
			}
			if (!clear) {
				continue;
			}
			final int spans = (h.count() + GROUP - 1) / GROUP;
			for (int p = 0; p <= spans; p++) {
				final int n = -1 + p * (h.count() + 1) / spans;
				for (int y = 1; y <= 3; y++) {
					solid(i0 + n * di, h.floor() + y, k0 + n * dk, Role.WALL, room.skin().trim(), h.front());
				}
			}
			for (int n = -1; n <= h.count(); n++) {
				for (int y = 4; y <= 5; y++) {
					solid(i0 + n * di, h.floor() + y, k0 + n * dk, Role.WALL, kit.accent() != null && y == 5 ? kit.accent() : room.skin().trim(), h.front());
				}
			}
		}
	}

	/** Whether nothing but light stands on or over the floor within {@code n} of a cell, up to a kiosk's roof. */
	private boolean open(Room room, int[] c, int n) {
		for (int di = -n; di <= n; di++) {
			for (int dk = -n; dk <= n; dk++) {
				if (space(c[0] + di, c[1] - 1, c[2] + dk) != SOLID || kept.get(at(c[0] + di, c[1], c[2] + dk))) {
					return false;
				}
				for (int y = c[1]; y < c[1] + 4; y++) {
					final Piece p = piece(c[0] + di, y, c[2] + dk);
					if (space(c[0] + di, y, c[2] + dk) != room.id() || p != null && !p.block().equals(PlanRoofs.CANOPY_LIGHT)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** A square counter with a clock on a pillar in its middle; the staff's way in is on the side away from the street. */
	private void desk(int[] c, Room room, Kit kit) {
		for (int di = -2; di <= 2; di++) {
			for (int dk = -2; dk <= 2; dk++) {
				final int far = Math.max(Math.abs(di), Math.abs(dk));
				if (far == 2 && (di != 2 || dk != 0)) {
					set(c[0] + di, c[1], c[2] + dk, Role.FIXTURE, "aurelia_transit_architecture:service_counter", Side.STREET, "");
				} else if (far == 1) {
					kept.set(at(c[0] + di, c[1], c[2] + dk));
				}
			}
		}
		for (int y = 0; y < 3; y++) {
			set(c[0], c[1] + y, c[2], Role.FIXTURE, room.skin().trim(), Side.STREET, "");
		}
		for (final Side side : Side.values()) {
			set(c[0] + side.di, c[1] + 2, c[2] + side.dk, Role.FIXTURE, "aurelia_transit_architecture:station_analog_clock", side, "");
		}
	}

	private static final String[] FASCIAS = {"green", "red", "blue", "orange"};

	/** A stall of five cells by three: a counter to the street, shelves at its back, a roof on four posts, its way in at one end. */
	private void kiosk(int[] c, Room room, int n, String accent) {
		final String fascia = accent != null ? accent : "aurelia_transit_architecture:shop_fascia_" + FASCIAS[Math.floorMod(n / 2 + c[2], FASCIAS.length)];
		for (int di = -1; di <= 1; di++) {
			for (int dk = -2; dk <= 2; dk++) {
				final int i = c[0] + di;
				final int k = c[2] + dk;
				final boolean post = di != 0 && Math.abs(dk) == 2;
				final boolean rim = di != 0 || Math.abs(dk) == 2;
				for (int y = 0; y < 2; y++) {
					if (post) {
						set(i, c[1] + y, k, Role.FIXTURE, "minecraft:stripped_dark_oak_log", Side.STREET, "axis=y");
					} else if (di == 1) {
						set(i, c[1] + y, k, Role.FIXTURE, SHELVES.get(Math.floorMod(dk + y + n, SHELVES.size())), Side.STREET, "");
					} else if (y == 0 && (di == -1 || dk == -2)) {
						set(i, c[1], k, Role.FIXTURE, "minecraft:dark_oak_planks", Side.STREET, "");
					} else {
						kept.set(at(i, c[1] + y, k));
					}
				}
				if (rim) {
					set(i, c[1] + 2, k, Role.FIXTURE, fascia, Side.STREET, "");
				} else {
					pieces[at(i, c[1] + 2, k)] = null;
				}
				set(i, c[1] + 3, k, Role.FIXTURE, "minecraft:dark_oak_slab", Side.STREET, "type=bottom");
			}
		}
	}

	/** The cells three across and {@code length} along the middle of a platform, row by row, or null where anything stands or passes. */
	private int[][] middle(double a, double d, boolean along, int length) {
		final int[][] cells = new int[length * 3][];
		for (int n = 0; n < cells.length; n++) {
			final int l = n / 3 - length / 2;
			final int w = n % 3 - 1;
			final int i = i(d) + (along ? w : l);
			final int k = k(a) + (along ? l : w);
			if (!clearFloor(i, k)) {
				return null;
			}
			cells[n] = new int[]{i, k};
		}
		return cells;
	}

	/** A pillar in the middle of a platform with train times on one side and help on the other; false, and nothing built, where anything stands or passes. */
	boolean pillar(double a, double d, boolean along, String stone) {
		final int[][] cells = middle(a, d, along, 3);
		if (cells == null) {
			return false;
		}
		for (int y = 1; y <= 3; y++) {
			set(cells[4][0], y, cells[4][1], Role.FIXTURE, stone, Side.STREET, "");
		}
		set(cells[1][0], 1, cells[1][1], Role.FIXTURE, PlanState.KIOSK, along ? Side.LEFT : Side.STREET, "half=lower,offset=flush_back");
		set(cells[1][0], 2, cells[1][1], Role.FIXTURE, PlanState.KIOSK, along ? Side.LEFT : Side.STREET, "half=upper,offset=flush_back");
		set(cells[7][0], 1, cells[7][1], Role.FIXTURE, StationPlanner.HELP_POINT, along ? Side.RIGHT : Side.TRACKS, "");
		return true;
	}

	/** A stall in the middle of a platform, open to both edges: shelves back to back behind two counters, under a roof on four posts; false, and nothing built, where anything stands or passes. */
	boolean stall(double a, double d, boolean along, Kit kit, String goods) {
		final int[][] cells = middle(a, d, along, 7);
		if (cells == null || Arrays.stream(cells).anyMatch(c -> piece(c[0], 4, c[1]) != null)) {
			return false;
		}
		final String roof = slabOf(kit.counter());
		for (int n = 3; n < cells.length - 3; n++) { // a row more is left free at each end
			final int i = cells[n][0];
			final int k = cells[n][1];
			final int w = n % 3 - 1;
			final boolean end = n < 6 || n >= cells.length - 6;
			final Side out = w == 0 && end ? along ? n < 6 ? Side.LEFT : Side.RIGHT : n < 6 ? Side.STREET : Side.TRACKS : along ? w < 0 || w == 0 && n % 2 == 0 ? Side.STREET : Side.TRACKS : w < 0 || w == 0 && n % 2 == 0 ? Side.LEFT : Side.RIGHT;
			for (int y = 1; y <= 3; y++) {
				if (w != 0 && (end || y == 1)) {
					set(i, y, k, Role.FIXTURE, kit.counter(), out, "");
				} else if (w == 0) {
					set(i, y, k, Role.FIXTURE, goods, out, "");
				}
			}
			set(i, 4, k, Role.FIXTURE, roof == null ? kit.counter() : roof, out, roof == null ? "" : "type=bottom");
		}
		return true;
	}

	/** Seats on both sides of a low wall that ends in a shrub each way, on a platform; false, and nothing built, where anything stands or passes. */
	boolean screen(double a, double d, boolean along, String stone, String bench) {
		final int[][] cells = middle(a, d, along, SCREEN);
		if (cells == null) {
			return false;
		}
		final String cap = slabOf(stone);
		for (int n = 0; n < cells.length; n++) {
			final int i = cells[n][0];
			final int k = cells[n][1];
			final int w = n % 3 - 1;
			final boolean end = n < 3 || n >= cells.length - 3;
			if (w == 0) {
				set(i, 1, k, Role.FIXTURE, stone, Side.STREET, "");
				if (end) {
					set(i, 2, k, Role.FIXTURE, "minecraft:flowering_azalea_leaves", Side.STREET, "persistent=true");
				} else if (cap != null) {
					set(i, 2, k, Role.FIXTURE, cap, Side.STREET, "type=bottom");
				}
			} else if (!end) {
				set(i, 1, k, Role.BENCH, bench, along ? w < 0 ? Side.STREET : Side.TRACKS : w < 0 ? Side.LEFT : Side.RIGHT, "");
			}
		}
		return true;
	}

	/**
	 * A moving walkway each way beside each other in the middle of a platform, let into its floor; false, and nothing built, where
	 * anything stands or passes. Both are MTR's left halves, so each has its balustrade on its outer side.
	 */
	boolean walkway(double a, double d, boolean along, int length) {
		final int i0 = i(d);
		final int k0 = k(a);
		for (int n = -1; n <= length; n++) {
			for (int w = -1; w <= 2; w++) {
				final int i = i0 + (along ? w : n);
				final int k = k0 + (along ? n : w);
				if (!clearFloor(i, k)) {
					return false;
				}
			}
		}
		for (int n = 0; n < length; n++) {
			for (int w = 0; w < 2; w++) {
				final int i = i0 + (along ? w : n);
				final int k = k0 + (along ? n : w);
				moving(i, k, along ? w == 0 ? Side.LEFT : Side.RIGHT : w == 0 ? Side.TRACKS : Side.STREET, true);
			}
		}
		return true;
	}

	/** The same along both sides of a platform with something down its middle: each two cells wide, one each way, {@code half} of a cell short of the middle's strip. */
	boolean walkways(double a, double d, boolean along, int length) {
		final int i0 = i(d);
		final int k0 = k(a);
		for (final boolean build : new boolean[]{false, true}) {
			for (final int lane : new int[]{-1, 1}) {
				for (int n = build ? 0 : -1; n < length + (build ? 0 : 1); n++) {
					for (int w = 0; w < 2; w++) {
						final int off = lane < 0 ? -3 + w : 2 + w;
						final int i = i0 + (along ? off : n);
						final int k = k0 + (along ? n : off);
						if (build) {
							final Side way = along ? lane < 0 ? Side.LEFT : Side.RIGHT : lane < 0 ? Side.TRACKS : Side.STREET;
							// the left half is on the left of one who rides it
							final boolean left = along ? way.right().di * (w == 0 ? 1 : -1) > 0 : way.right().dk * (w == 0 ? 1 : -1) > 0;
							moving(i, k, way, left);
						} else if (!clearFloor(i, k)) {
							return false;
						}
					}
				}
			}
		}
		return true;
	}

	private boolean clearFloor(int i, int k) {
		if (piece(i, 0, k) == null || !piece(i, 0, k).role().platformFloor()) {
			return false;
		}
		for (int y = 1; y <= 4; y++) {
			if (piece(i, y, k) != null || space(i, y, k) != OPEN || kept.get(at(i, y, k))) {
				return false;
			}
		}
		return true;
	}

	private void moving(int i, int k, Side way, boolean left) {
		final String side = left ? "side=left" : "side=right";
		pieces[at(i, 0, k)] = new Piece(Role.ESCALATOR, StylePalette.MTR_ESCALATOR_STEP, way, side + ",direction=true,status=true", "");
		set(i, 1, k, Role.ESCALATOR, StylePalette.MTR_ESCALATOR_SIDE, way, side);
	}

	/** How long a screen with its tubs is, in cells. */
	private static final int SCREEN = 7;

	/** Greenery in a stone box of three cells square, with a tree in it out of doors. */
	void planter(int i, int y, int k, String stone, boolean tree) {
		for (int di = -1; di <= 1; di++) {
			for (int dk = -1; dk <= 1; dk++) {
				final boolean middle = di == 0 && dk == 0;
				set(i + di, y, k + dk, Role.FIXTURE, middle ? "minecraft:rooted_dirt" : stone, Side.STREET, "");
				if (!middle && !tree) {
					set(i + di, y + 1, k + dk, Role.FIXTURE, (di + dk & 1) == 0 ? "minecraft:azalea_leaves" : "minecraft:flowering_azalea_leaves", Side.STREET, "persistent=true");
				}
			}
		}
		if (!tree) {
			set(i, y + 1, k, Role.FIXTURE, "minecraft:azalea_leaves", Side.STREET, "persistent=true");
			set(i, y + 2, k, Role.FIXTURE, "minecraft:azalea_leaves", Side.STREET, "persistent=true");
			return;
		}
		tree(i, y, k);
	}

	/** A tree of the station's kind out of the ground at a level. */
	void tree(int i, int y, int k) {
		tree(i, y, k, finish == null ? "birch" : finish.tree());
	}

	/** A street tree in a box at a level: a round crown on a bare stem, a fir, or a palm. */
	private void tree(int i, int y, int k, String wood) {
		final boolean palm = wood.equals("jungle");
		final boolean fir = wood.equals("spruce");
		final int stem = palm ? 7 : fir ? 8 : 5;
		for (int h = 1; h <= stem; h++) {
			set(i, y + h, k, Role.FIXTURE, "minecraft:" + wood + "_log", Side.STREET, "axis=y");
		}
		for (int h = palm ? stem : 3; h <= stem + 2; h++) {
			final double r = palm ? h == stem + 1 ? 3.1 : h == stem ? 0 : 1.1 : fir ? h < 4 ? 0 : (h & 1) == 0 ? (stem + 4 - h) * .45 : (stem + 2 - h) * .4 : new double[]{0, 2.3, 2.9, 2.3, 1.5}[h - 3];
			for (int di = -3; di <= 3; di++) {
				for (int dk = -3; dk <= 3; dk++) {
					if (Math.hypot(di, dk) <= r && (!palm || h != stem + 1 || di == 0 || dk == 0 || Math.abs(di) == 1 && Math.abs(dk) == 1)) {
						fix(i + di, y + h, k + dk, Role.FIXTURE, "minecraft:" + wood + "_leaves", Side.STREET, "persistent=true");
					}
				}
			}
		}
		for (final Side side : palm ? Side.values() : new Side[0]) { // the fronds hang at their ends
			if (piece(i + 3 * side.di, y + stem + 1, k + 3 * side.dk) == null) {
				continue;
			}
			fix(i + 3 * side.di, y + stem, k + 3 * side.dk, Role.FIXTURE, "minecraft:jungle_leaves", Side.STREET, "persistent=true");
		}
	}

	/** The square before a station, to be set out alike on both sides of the way to its doors, which is {@code axis}. */
	void square(double a0, double a1, double d0, double d1, double axis, int y) {
		square(a0, a1, d0, d1, axis, y, 11);
	}

	/** The same with no tree nearer than {@code clear} cells to the way, so the front stands in sight. */
	void square(double a0, double a1, double d0, double d1, double axis, int y, int clear) {
		squares.add(new int[]{i(d0), i(d1) - 1, k(a0), k(a1) - 1, y + 1, k(axis), Math.max(11, clear)});
	}

	/** Trees, lamps and seats in a row between the kerb and the building, bollards along the kerb, bicycles by the far ends of the front. */
	private void setOut(int[] s, Kit kit) {
		final int row = s[0] + 5;
		for (final int side : new int[]{-1, 1}) {
			for (int n = s[6]; ; n += 7) {
				final int k = s[5] + side * n;
				if (k - 3 < s[2] || k + 3 > s[3]) {
					break;
				}
				if ((n - s[6]) % 14 == 0) {
					if (bare(row - 1, row + 1, k - 1, k + 1, s[4], 9)) {
						planter(row, s[4], k, SQUARE_STONE, true);
						if (bare(row + 2, row + 2, k - 1, k + 1, s[4], 2)) {
							set(row + 2, s[4], k - 1, Role.BENCH, kit.bench(), Side.TRACKS, "");
							set(row + 2, s[4], k + 1, Role.BENCH, kit.bench(), Side.TRACKS, "");
						}
					}
				} else if (bare(row, row, k, k, s[4], 6)) {
					for (int h = 0; h < 4; h++) {
						set(row, s[4] + h, k, Role.FIXTURE, "aurelia_transit_architecture:sign_pole", Side.STREET, "");
					}
					set(row, s[4] + 4, k, Role.LAMP, "aurelia_transit_architecture:platform_lamp", Side.STREET, "");
					if (bare(row + 1, row + 1, k, k, s[4], 2)) {
						set(row + 1, s[4], k, Role.BIN, "aurelia_transit_architecture:waste_bin", Side.TRACKS, "");
					}
				}
			}
			for (int n = 2; ; n += 4) {
				final int k = s[5] + side * n;
				if (k < s[2] || k > s[3]) {
					break;
				}
				if (bare(s[0] + 1, s[0] + 1, k, k, s[4], 2)) {
					set(s[0] + 1, s[4], k, Role.FIXTURE, "aurelia_transit_architecture:bollard", Side.STREET, "");
				}
			}
			int racks = 0;
			for (int k = side < 0 ? s[2] + 2 : s[3] - 2; Math.abs(k - s[5]) > 14 && racks < 8; k -= side) {
				if (bare(s[1] - 2, s[1], k, k, s[4], 3)) {
					set(s[1] - 1, s[4], k, Role.FIXTURE, "aurelia_transit_architecture:bicycle_rack", Side.STREET, "bike=" + (racks % 3 != 1));
					racks++;
				}
			}
		}
	}

	private static final String SQUARE_STONE = "minecraft:smooth_stone";

	/** Whether paving lies bare under the open sky, up to {@code high}, and no way to a door leads over it. */
	private boolean bare(int i0, int i1, int k0, int k1, int y, int high) {
		for (int i = i0; i <= i1; i++) {
			for (int k = k0; k <= k1; k++) {
				if (piece(i, y - 1, k) == null || piece(i, y - 1, k).role() != Role.FLOOR || kept.get(at(i, y, k))) {
					return false;
				}
				for (int h = 0; h < high; h++) {
					if (piece(i, y + h, k) != null || space(i, y + h, k) != OPEN) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** Rows of three or four benches back to back in the open middle of a big room, never one on its own. */
	private void benches(Room room, List<int[]> floor, Kit kit, int spare) {
		benches(room, floor, kit, spare, 8, 4, 1);
	}

	/** Cells from one row of a waiting room's benches to the next, and from one island to the one beside it: as near as people pass between them. */
	private static final int ROWS = 5;
	private static final int ISLANDS = 6;

	/** Where the rows and the islands of a waiting room begin so that they seat the most people; null where not even one fits. */
	private int[] islands(Room room, List<int[]> floor) {
		final int[] seats = new int[ROWS * ISLANDS];
		for (final int[] c : floor) {
			if (seat(room, c, 0) && seat(room, c, 1) && (seat(room, c, -1) || seat(room, c, 2))) {
				seats[Math.floorMod(c[0], ROWS) * ISLANDS + Math.floorMod(c[2], ISLANDS)]++;
			}
		}
		int best = 0;
		for (int n = 1; n < seats.length; n++) {
			best = seats[n] > seats[best] ? n : best;
		}
		return seats[best] == 0 ? null : new int[]{best / ISLANDS, best % ISLANDS};
	}

	private void benches(Room room, List<int[]> floor, Kit kit, int spare, int apart, int row, int column) {
		for (final int[] c : floor) {
			// the second place of a row, which every row has
			if (Math.floorMod(c[0], spare) != row || Math.floorMod(c[2], apart) != column || !seat(room, c, 0) || !seat(room, c, 1)) {
				continue;
			}
			final boolean before = seat(room, c, -1);
			final boolean after = seat(room, c, 2);
			if (before || after) {
				for (int n = before ? -1 : 0; n <= (after ? 2 : 1); n++) {
					set(c[0], c[1], c[2] + n, Role.BENCH, kit.bench(), Side.STREET, "");
					set(c[0] + 1, c[1], c[2] + n, Role.BENCH, kit.bench(), Side.TRACKS, "");
				}
			}
		}
	}

	/** Whether benches {@code n} along from a cell leave people room to walk all round them. */
	private boolean seat(Room room, int[] c, int n) {
		for (int i = c[0] - 3; i <= c[0] + 4; i++) {
			for (int k = c[2] + n - 2; k <= c[2] + n + 2; k++) {
				if (!in(i, c[1], k) || space(i, c[1], k) != room.id() || space(i, c[1] - 1, k) != SOLID || kept.get(at(i, c[1], k)) || piece(i, c[1], k) != null) {
					return false;
				}
			}
		}
		return true;
	}

	private static final List<String> SHELVES = List.of("aurelia_transit_architecture:shop_shelf_news", "aurelia_transit_architecture:shop_shelf_snacks",
			"aurelia_transit_architecture:shop_shelf_files", "aurelia_transit_architecture:shop_shelf_flowers");

	private void shop(Room room, List<int[]> floor, Kit kit) {
		along(room, floor, 1, 1, SHELVES, 1, "", "");
		for (final int[] c : floor) {
			if (Math.floorMod(c[0], 5) == 2 && Math.floorMod(c[2], 9) < 6 && around(room, c, 2)) {
				set(c[0], c[1], c[2], Role.FIXTURE, SHELVES.get(Math.floorMod(c[2] / 3, SHELVES.size())), Side.STREET, "");
			}
		}
	}

	private void cafe(Room room, List<int[]> floor, Kit kit) {
		along(room, floor, 14, 7, List.of("aurelia_transit_architecture:shop_shelf_coffee", "aurelia_transit_architecture:shop_shelf_bakery"), 1, "", "");
		for (final int[] c : floor) {
			if (Math.floorMod(c[0], 5) == 2 && Math.floorMod(c[2], 5) == 2 && around(room, c, 2)) {
				set(c[0], c[1], c[2], Role.FIXTURE, "minecraft:dark_oak_fence", Side.STREET, "");
				set(c[0], c[1] + 1, c[2], Role.FIXTURE, "minecraft:dark_oak_pressure_plate", Side.STREET, "");
				set(c[0], c[1], c[2] - 1, Role.FIXTURE, "minecraft:dark_oak_stairs", Side.LEFT, "half=bottom,shape=straight");
				set(c[0], c[1], c[2] + 1, Role.FIXTURE, "minecraft:dark_oak_stairs", Side.RIGHT, "half=bottom,shape=straight");
			}
		}
	}

	/** Desks in rows with a chair at each, shelves of files along the walls. */
	/** A drawing room: books along the walls and pairs of sofas on a rug, a low table between them. */
	private void lounge(Room room, List<int[]> floor) {
		for (final int[] c : floor) {
			final Side wall = wallBehind(c[0], c[1], c[2]);
			if (wall == null || Math.floorMod(wall.di != 0 ? c[2] : c[0], 17) >= 4 || !free(c[0], c[1], c[2]) || !free(c[0], c[1] + 1, c[2])) {
				continue;
			}
			final int i = c[0] + wall.di;
			final int k = c[2] + wall.dk;
			final Side on = wall.right();
			if (space(i, c[1] + 1, k) == SOLID && space(i + on.di, c[1], k + on.dk) == SOLID && space(i - on.di, c[1], k - on.dk) == SOLID) {
				set(c[0], c[1], c[2], Role.FIXTURE, "minecraft:bookshelf", Side.STREET, "");
				set(c[0], c[1] + 1, c[2], Role.FIXTURE, "minecraft:bookshelf", Side.STREET, "");
			}
		}
		final List<int[]> groups = new ArrayList<>();
		for (final int[] c : floor) {
			if (!around(room, c, 3) || groups.stream().anyMatch(g -> Math.abs(g[0] - c[0]) < 8 && Math.abs(g[2] - c[2]) < 8)) {
				continue;
			}
			groups.add(c);
			for (int di = -2; di <= 2; di++) {
				for (int dk = -2; dk <= 2; dk++) {
					pieces[at(c[0] + di, c[1] - 1, c[2] + dk)] = new Piece(Role.FLOOR, "minecraft:red_wool", Side.STREET, "", "");
				}
			}
			for (int dk = -1; dk <= 1; dk++) {
				set(c[0] - 2, c[1], c[2] + dk, Role.FIXTURE, "minecraft:dark_oak_stairs", Side.STREET, "half=bottom,shape=straight");
				set(c[0], c[1], c[2] + dk, Role.FIXTURE, "minecraft:dark_oak_slab", Side.STREET, "type=bottom");
				set(c[0] + 2, c[1], c[2] + dk, Role.FIXTURE, "minecraft:dark_oak_stairs", Side.TRACKS, "half=bottom,shape=straight");
			}
		}
	}

	private void office(Room room, List<int[]> floor) {
		along(room, floor, 9, 3, List.of("aurelia_transit_architecture:shop_shelf_files", "minecraft:bookshelf"), 1, "", "");
		for (final int[] c : floor) {
			if (Math.floorMod(c[0], 6) == 3 && Math.floorMod(c[2], 6) == 3 && around(room, c, 2)) {
				set(c[0], c[1], c[2], Role.FIXTURE, "minecraft:spruce_stairs", Side.LEFT, "half=top,shape=straight");
				set(c[0], c[1], c[2] + 1, Role.FIXTURE, "minecraft:spruce_stairs", Side.RIGHT, "half=top,shape=straight");
				set(c[0] + 1, c[1], c[2], Role.FIXTURE, "minecraft:spruce_stairs", Side.TRACKS, "half=bottom,shape=straight");
			}
		}
	}

	/** Cubicles against the walls that face along the front, basins on the others. */
	private void toilets(Room room, List<int[]> floor) {
		for (final int[] c : floor) {
			final Side wall = wallBehind(c[0], c[1], c[2]);
			if (wall == null || !free(c[0], c[1], c[2])) {
				continue;
			}
			if (wall == Side.TRACKS && free(c[0] - 1, c[1], c[2]) && free(c[0] - 2, c[1], c[2])) {
				if (Math.floorMod(c[2], 3) == 0) {
					for (int n = 0; n < 2; n++) {
						for (int h = 0; h < 2; h++) {
							set(c[0] - n, c[1] + h, c[2], Role.FIXTURE, "aurelia_transit_architecture:steel_panel", Side.LEFT, "");
						}
					}
				} else if (Math.floorMod(c[2], 3) == 1) {
					set(c[0], c[1], c[2], Role.FIXTURE, "minecraft:quartz_stairs", Side.TRACKS, "half=bottom,shape=straight");
				}
			} else if (wall == Side.STREET && Math.floorMod(c[2], 2) == 0) {
				set(c[0], c[1], c[2], Role.FIXTURE, "aurelia_transit_architecture:wash_basin", Side.TRACKS, "");
			}
		}
	}

	/** True when a cell and every one within {@code n} of it are free floor of the room. */
	boolean around(Room room, int[] c, int n) {
		for (int di = -n; di <= n; di++) {
			for (int dk = -n; dk <= n; dk++) {
				if (!free(c[0] + di, c[1], c[2] + dk) || space(c[0] + di, c[1], c[2] + dk) != room.id() || space(c[0] + di, c[1] - 1, c[2] + dk) != SOLID) {
					return false;
				}
			}
		}
		return true;
	}

	/** Lights: set into a low ceiling, or hung on rods under a high one. */
	private void light(Room room, List<int[]> floor, Kit kit) {
		blockBench = kit.bench();
		if (lines.containsKey(room.id())) {
			brighten(room, new ArrayList<>(lines.get(room.id())));
			return;
		}
		int i0 = depth, k0 = width, i1 = 0, k1 = 0;
		for (final int[] c : floor) {
			i0 = Math.min(i0, c[0]);
			i1 = Math.max(i1, c[0]);
			k0 = Math.min(k0, c[2]);
			k1 = Math.max(k1, c[2]);
		}
		final int pitch = room.skin() != null && tall(room, floor) ? 14 : 7;
		// along a passage the lights lead the way, one line of them down its middle
		final boolean way = room.use() == Use.PASSAGE && Math.min(i1 - i0, k1 - k0) < 2 * pitch;
		final int ni = Math.max(1, (i1 - i0 + 4) / (way && i1 - i0 > k1 - k0 ? STRIP : pitch));
		final int nk = Math.max(1, (k1 - k0 + 4) / (way && k1 - k0 > i1 - i0 ? STRIP : pitch));
		final List<int[]> lamps = new ArrayList<>();
		for (int p = 0; p < ni; p++) {
			for (int q = 0; q < nk; q++) {
				int i = i0 + (2 * p + 1) * (i1 - i0) / (2 * ni);
				int k = k0 + (2 * q + 1) * (k1 - k0) / (2 * nk);
				// beside a beam, not on it
				for (int n = 0; n < 3 && ceiling(room, i, k) == room.floor(); n++) {
					i += i < i1 ? 1 : 0;
					k += k < k1 ? 1 : 0;
				}
				lamp(room, i, room.floor(), k, kit, lamps);
			}
		}
		// the corners an even grid misses in a room that is not a plain rectangle, and the floor of a hall whose chandeliers hang high
		for (final int[] c : floorsOf(room)) {
			if (lamps.stream().noneMatch(l -> Math.abs(l[0] - c[0]) + Math.abs(l[1] - c[1]) + Math.abs(l[2] - c[2]) <= LIT)) {
				final int y = c[1] + 4;
				if (ceilingOver(c[0], c[1], c[2]) - c[1] < TALL) {
					lamp(room, c[0], c[1] - 1, c[2], kit, lamps);
				} else if (piece(c[0], y, c[2]) == null) {
					set(c[0], y, c[2], Role.FIXTURE, PlanRoofs.CANOPY_LIGHT, Side.TRACKS, PlanRoofs.CANOPY_LIGHT_STATE);
					lamps.add(new int[]{c[0], y, c[2]});
				}
			}
		}
		brighten(room, lamps);
	}

	/** Cells from one light to the next down a passage. */
	private static final int STRIP = 4;

	/** Steps from a light within which a floor is bright enough to read a timetable by. */
	private static final int BRIGHT = 7;

	/** Unseen light between the lamps, wherever they leave a room's floor or a tall hall's walls dim. */
	private void brighten(Room room, List<int[]> lamps) {
		for (final int[] c : floorsOf(room)) {
			final int y = c[1] + 3;
			if (piece(c[0], y, c[2]) == null && space(c[0], y, c[2]) == room.id()
					&& lamps.stream().noneMatch(l -> Math.abs(l[0] - c[0]) + Math.abs(l[1] - c[1]) + Math.abs(l[2] - c[2]) <= BRIGHT)) {
				set(c[0], y, c[2], Role.FIXTURE, PlanRoofs.CANOPY_LIGHT, Side.TRACKS, PlanRoofs.CANOPY_LIGHT_STATE);
				lamps.add(new int[]{c[0], y, c[2]});
			}
		}
		// the walls of a hall too tall for its lamps, up to its ceiling
		final int[] box = extents.getOrDefault(room.id(), new int[]{room.floor(), 0, -1, 0, -1});
		for (int y = room.floor() + TALL / 2; y <= box[0] && box[0] - room.floor() >= TALL; y++) {
			for (int i = box[1]; i <= box[2]; i++) {
				for (int k = box[3]; k <= box[4]; k++) {
					final int[] c = {i, y, k};
					if (space(i, y, k) == room.id() && piece(i, y, k) == null && washes(room, i, y, k)
							&& lamps.stream().noneMatch(l -> Math.abs(l[0] - c[0]) + Math.abs(l[1] - c[1]) + Math.abs(l[2] - c[2]) <= WASH)) {
						set(i, y, k, Role.FIXTURE, PlanRoofs.CANOPY_LIGHT, Side.TRACKS, PlanRoofs.CANOPY_LIGHT_STATE);
						lamps.add(c);
					}
				}
			}
		}
	}

	/** Steps between the lights along a tall wall, and how far they stand off it: any wider or nearer and each shows as a spot. */
	private static final int WASH = 5;
	private static final int OFF_WALL = 3;

	private boolean washes(Room room, int i, int y, int k) {
		if (piece(i, y - 1, k) != null || piece(i, y - 2, k) != null) {
			// over a stair or a gallery it would stand in the way
			return false;
		}
		for (final Side side : Side.values()) {
			int n = 1;
			while (n < OFF_WALL && space(i + side.di * n, y, k + side.dk * n) == room.id()) {
				n++;
			}
			if (n == OFF_WALL && space(i + side.di * n, y, k + side.dk * n) == SOLID && piece(i + side.di * n, y, k + side.dk * n).role() == Role.WALL) {
				return true;
			}
		}
		return false;
	}

	/** Blocks from floor to ceiling past which a pendant cannot light the floor: the lamps are fewer and grander and the light is set apart. */
	private static final int TALL = 15;

	private boolean tall(Room room, List<int[]> floor) {
		return floor.stream().filter(c -> ceilingOver(c[0], c[1], c[2]) - c[1] >= TALL).count() * 2 > floor.size();
	}

	/** The height of the first piece over a passenger's feet, or of the site's top where the sky is. */
	int ceilingOver(int i, int feet, int k) {
		int y = feet;
		while (in(i, y, k) && piece(i, y, k) == null) {
			y++;
		}
		return y;
	}

	/** Steps from a lamp within which a floor counts as lit. */
	private static final int LIT = 11;

	/** The great lamps hung so far, and their rooms: what they light needs no other lamp. */
	private final List<int[]> chandeliers = new ArrayList<>();

	/** A lamp over a floor cell, on a rod where the ceiling is high; none where the sky is above. */
	private void lamp(Room room, int i, int floor, int k, Kit kit, List<int[]> lamps) {
		if (space(i, floor + 1, k) != room.id() || chandeliers.stream().anyMatch(l -> l[3] == room.id() && Math.abs(l[0] - i) + Math.abs(l[2] - k) < 12)) {
			return;
		}
		final int y = ceilingOver(i, floor + 1, k);
		final Piece over = piece(i, y, k);
		if (over == null || over.role() != Role.BUILDING_ROOF && over.role() != Role.FLOOR) {
			return;
		}
		if (y - floor <= 7) {
			set(i, y - 1, k, Role.FIXTURE, kit.lamp(), Side.TRACKS, "");
			lamps.add(new int[]{i, y - 1, k});
		} else {
			final int low = Math.max(floor + 6, y - 12);
			if (decor != null && y - low > 3 && room.use() == Use.HALL && decor.chandelier(i, low, k, kit.accent() != null)) {
				chandeliers.add(new int[]{i, low, k, room.id()});
			} else if (chandeliers.stream().anyMatch(l -> l[3] == room.id())) {
				return; // a single shade on a long rod among the great lamps looks left over
			} else {
				set(i, low, k, Role.FIXTURE, kit.lamp(), Side.TRACKS, "");
			}
			for (int h = low + 1; h < y; h++) {
				set(i, h, k, Role.FIXTURE, PlanState.DROP_ROD, Side.RIGHT, PlanState.PLAIN_ROD);
			}
			lamps.add(new int[]{i, low, k});
		}
	}

	// Safety and proof

	/** Whether a passenger can stand in a cell: nothing solid at foot or head height and something to stand on. */
	private boolean stands(int i, int y, int k) {
		return clear(i, y, k) && clear(i, y + 1, k) && piece(i, y - 1, k) != null && bears(piece(i, y - 1, k));
	}

	private boolean clear(int i, int y, int k) {
		final Piece p = piece(i, y, k);
		return in(i, y, k) && (p == null || p.role() == Role.GATE || p.role() == Role.ESCALATOR && !moving(p) || p.role() == Role.LIFT && !p.block().equals(StylePalette.MTR_LIFT_FLOOR)
				|| FLAT_ON_WALL.contains(p.block()));
	}

	private static final java.util.Set<String> FLAT_ON_WALL = java.util.Set.of("aurelia_transit_architecture:information_case", "aurelia_transit_architecture:station_analog_clock", PlanFitOut.LETTER);

	private static boolean bears(Piece p) {
		return p.role().flatFloor() || climbs(p) || p.role() == Role.WALL || p.role() == Role.BUILDING_ROOF;
	}

	/** An escalator's step, as against its handrail. */
	private static boolean moving(Piece p) {
		return p.role() == Role.ESCALATOR && p.block().equals(StylePalette.MTR_ESCALATOR_STEP);
	}

	/** A step, which a passenger goes up or down a block by. */
	private static boolean climbs(Piece p) {
		return p.role() == Role.STAIR || moving(p);
	}

	/** Rails along every drop of two blocks or more beside a floor people reach, at the edge of that floor. */
	void guard(double a, double d, int floor, String rail) {
		walk(a, d, floor);
		final List<int[]> rails = new ArrayList<>();
		for (int y = y0 + 1; y < y0 + height - 3; y++) {
			for (int i = 1; i < depth - 1; i++) {
				for (int k = 1; k < width - 1; k++) {
					if (!reach.get(at(i, y, k)) || piece(i, y, k) != null || piece(i, y - 1, k).role() == Role.PLATFORM_SURFACE && !wellBeside(i, y, k)) {
						continue;
					}
					for (final Side side : Side.values()) {
						final int ni = i + side.di;
						final int nk = k + side.dk;
						if (clear(ni, y, nk) && clear(ni, y - 1, nk) && clear(ni, y - 2, nk) && space(ni, y - 1, nk) != OPEN
								|| drops(ni, y, nk, buried ? y0 : floor) && !(buried && y == floor + 1 && earth(ni, floor, nk))) { // the ground lies level with its street
							rails.add(new int[]{i, y, k});
							break;
						}
					}
				}
			}
		}
		for (final int[] r : rails) {
			if (piece(r[0], r[1] - 1, r[2]).role() != Role.STAIR || sideOpen(r)) {
				set(r[0], r[1], r[2], Role.RAILING, rail, Side.TRACKS, "");
				if (piece(r[0], r[1] - 1, r[2]).role() == Role.STAIR) {
					climb(r, rail, 1);
					climb(r, rail, -1);
				}
			}
		}
		reach = null;
	}

	/** Carries a rail on from one step of a flight to the end of it, up or down: half a rail along a stair helps nobody. */
	private void climb(int[] r, String rail, int rise) {
		final Side up = piece(r[0], r[1] - 1, r[2]).front();
		for (int n = 1; ; n++) {
			final int i = r[0] + rise * n * up.di;
			final int y = r[1] + rise * n;
			final int k = r[2] + rise * n * up.dk;
			final Piece step = in(i, y, k) && in(i, y - 1, k) ? piece(i, y - 1, k) : null;
			if (step == null || step.role() != Role.STAIR || step.front() != up || piece(i, y, k) != null) {
				return;
			}
			set(i, y, k, Role.RAILING, rail, Side.TRACKS, "");
		}
	}

	/** A drop of two blocks or more out of doors, where the ground lies at the street's floor. */
	private boolean drops(int i, int y, int k, int ground) {
		return clear(i, y, k) && clear(i, y - 1, k) && clear(i, y - 2, k) && y - 3 >= Math.max(y0, ground) && piece(i, y - 3, k) == null;
	}

	/** A stairwell's opening beside a platform cell, as against the platform's own edge over the track. */
	private boolean wellBeside(int i, int y, int k) {
		for (final Side side : Side.values()) {
			if (space(i + side.di, y - 1, k + side.dk) == DOORWAY) {
				return true;
			}
		}
		return false;
	}

	/** True for the outer column of a flight wide enough to keep a way up beside the rail. */
	private boolean sideOpen(int[] r) {
		final Side up = piece(r[0], r[1] - 1, r[2]).front();
		final Side right = up.right();
		int wide = 1;
		for (final int sign : new int[]{1, -1}) {
			for (int n = 1; n < 12 && piece(r[0] + sign * n * right.di, r[1] - 1, r[2] + sign * n * right.dk) != null
					&& piece(r[0] + sign * n * right.di, r[1] - 1, r[2] + sign * n * right.dk).role() == Role.STAIR; n++) {
				wide++;
			}
		}
		return wide >= 3;
	}

	/** Every cell a passenger reaches on foot from a point; lifts are not counted, so a floor they alone serve is reported. */
	void walk(double a, double d, int floor) {
		reach = new BitSet();
		final ArrayDeque<int[]> queue = new ArrayDeque<>();
		final int[] start = {i(d), floor + 1, k(a)};
		if (!stands(start[0], start[1], start[2])) {
			faults.add("the walk cannot start at a" + a + " d" + d);
			return;
		}
		queue.add(start);
		reach.set(at(start[0], start[1], start[2]));
		while (!queue.isEmpty()) {
			final int[] c = queue.poll();
			final boolean onStair = climbs(piece(c[0], c[1] - 1, c[2]));
			for (final Side side : Side.values()) {
				for (int dy = -1; dy <= 1; dy++) {
					final int i = c[0] + side.di;
					final int y = c[1] + dy;
					final int k = c[2] + side.dk;
					if (!in(i, y - 1, k) || !in(i, y + 1, k) || reach.get(at(i, y, k)) || !stands(i, y, k)
							|| dy != 0 && !onStair && !climbs(piece(i, y - 1, k))) {
						continue;
					}
					reach.set(at(i, y, k));
					queue.add(new int[]{i, y, k});
				}
			}
		}
	}

	/** Rooms nobody reaches, pieces that hang on nothing and hollow cells no room or loft accounts for; the walk starts at a point. */
	void prove(double a, double d, int floor) {
		walk(a, d, floor);
		final int[] seen = new int[rooms.size()];
		final int[] all = new int[rooms.size()];
		final String[] missed = new String[rooms.size()];
		for (int y = y0 + 1; y < y0 + height - 1; y++) {
			for (int i = 0; i < depth; i++) {
				for (int k = 0; k < width; k++) {
					final int cell = at(i, y, k);
					final int id = space[cell];
					if (id > 0 && stands(i, y, k) && (piece(i, y - 1, k).role().flatFloor() || piece(i, y - 1, k).role() == Role.STAIR)) {
						all[id]++;
						if (reach.get(cell)) {
							seen[id]++;
						} else {
							missed[id] = "a" + Math.round(a0 + (k - MARGIN) / S) + " d" + Math.round(d0 + (i - MARGIN) / S) + " y" + (y - 1);
						}
					}
				}
			}
		}
		for (final Room room : rooms) {
			if (room.id() > 0 && seen[room.id()] * 10 < all[room.id()] * 9) {
				faults.add(room.name() + ": " + seen[room.id()] + " of " + all[room.id()] + " floor cells reached, not " + missed[room.id()]);
			}
		}
		loose();
	}

	/** A fault when no passenger on foot reaches the platform round a point, by the walk {@link #prove} made. */
	void proveReached(double a, double d, String what) {
		proveReached(a, d, 0, what);
	}

	void proveReached(double a, double d, int level, String what) {
		for (int i = i(d) - 2; i <= i(d) + 2; i++) {
			for (int k = k(a) - 20; k <= k(a) + 20; k++) {
				if (in(i, level + 1, k) && reach.get(at(i, level + 1, k)) && piece(i, level, k).role() == Role.PLATFORM_SURFACE) {
					return;
				}
			}
		}
		faults.add(what + " is not reached on foot from the street");
	}

	/** Pieces that touch nothing that stands on the ground. */
	private void loose() {
		final BitSet seen = new BitSet();
		final ArrayDeque<Integer> queue = new ArrayDeque<>();
		for (int cell = 0; cell < pieces.length; cell++) {
			final Piece p = pieces[cell];
			if (p != null && (p.role() == Role.PLATFORM_SURFACE || p.role() == Role.FLOOR && y0 + cell / (depth * width) <= 0 || p.role() == Role.FOUNDATION || buried && cell < depth * width)) {
				seen.set(cell);
				queue.add(cell);
			}
		}
		spread(queue, seen);
		int groups = 0;
		for (int cell = 0; cell < pieces.length; cell++) {
			if (pieces[cell] != null && !seen.get(cell) && !pieces[cell].block().equals(PlanRoofs.CANOPY_LIGHT)) {
				seen.set(cell);
				queue.add(cell);
				final int size = spread(queue, seen);
				if (groups++ < 6) {
					faults.add(size + " loose blocks, as " + pieces[cell].block() + " at " + cell / width % depth + "," + (y0 + cell / (depth * width)) + "," + cell % width);
				}
			}
		}
	}

	private int spread(ArrayDeque<Integer> queue, BitSet seen) {
		int n = 0;
		final int layer = depth * width;
		final int[] touching = {1, -1, width, -width, layer, -layer};
		// the courses of a vault bear on each other along their edges
		final int[] vaulted = {1, -1, width, -width, layer, -layer, layer + 1, layer - 1, layer + width, layer - width, -layer + 1, -layer - 1, -layer + width, -layer - width};
		while (!queue.isEmpty()) {
			final int c = queue.poll();
			n++;
			for (final int step : buried ? vaulted : touching) {
				final int next = c + step;
				if (next >= 0 && next < pieces.length && pieces[next] != null && !seen.get(next)) {
					seen.set(next);
					queue.add(next);
				}
			}
		}
		return n;
	}

	/**
	 * The rooms' and doorways' cells as a few boxes {@code {0, y, i0, i1, k0, k1, high}}, so the ground a station is put into is
	 * dug out of them. A box may take in planned pieces, which win over the digging.
	 */
	private List<int[]> hollows() {
		final List<int[]> out = new ArrayList<>();
		final BitSet done = new BitSet();
		for (int y = y0; y < y0 + height; y++) {
			for (int i = 0; i < depth; i++) {
				for (int k = 0; k < width; k++) {
					if (done.get(at(i, y, k)) || !hollow(i, y, k)) {
						continue;
					}
					int k1 = k;
					while (diggable(i, y, k1 + 1)) {
						k1++;
					}
					while (!hollow(i, y, k1)) {
						k1--;
					}
					int i1 = i;
					while (diggable(i1 + 1, i1 + 1, y, y, k, k1)) {
						i1++;
					}
					int y1 = y;
					while (diggable(i, i1, y1 + 1, y1 + 1, k, k1)) {
						y1++;
					}
					for (int by = y; by <= y1; by++) {
						for (int bi = i; bi <= i1; bi++) {
							done.set(at(bi, by, k), at(bi, by, k1) + 1);
						}
					}
					out.add(new int[]{0, y, i, i1, k, k1, y1 - y + 1});
				}
			}
		}
		return out;
	}

	private boolean hollow(int i, int y, int k) {
		return piece(i, y, k) == null && (space(i, y, k) > 0 || space(i, y, k) == DOORWAY);
	}

	private boolean diggable(int i, int y, int k) {
		return in(i, y, k) && (space(i, y, k) > 0 || space(i, y, k) == DOORWAY || piece(i, y, k) != null && !piece(i, y, k).block().isEmpty());
	}

	/** Whether a whole box may be dug, some of it hollow. */
	private boolean diggable(int i0, int i1, int y0, int y1, int k0, int k1) {
		boolean any = false;
		for (int y = y0; y <= y1; y++) {
			for (int i = i0; i <= i1; i++) {
				for (int k = k0; k <= k1; k++) {
					if (!diggable(i, y, k)) {
						return false;
					}
					any |= hollow(i, y, k);
				}
			}
		}
		return any;
	}

	// Under the ground

	/** A height over each column of the plan. */
	@FunctionalInterface
	interface Level {
		int at(int i, int k);
	}

	/** What a dug space is lined with, cell by cell; {@code role} says whether the cell is its floor, wall or ceiling. */
	@FunctionalInterface
	interface Lining {
		String at(int i, int y, int k, Role role);
	}

	/** Lights set into ceilings in lines, by room: such a room gets no lamps of its own. */
	private final Map<Integer, List<int[]>> lines = new HashMap<>();

	/**
	 * A space of any section, dug column by column: open between the floor and the ceiling given for each column, and lined
	 * wherever it meets earth. What was built before stays, so spaces that meet are joined by openings like any others. A floor
	 * below the room's own level is a track's bed; below the site it is left out.
	 */
	void dig(String name, Use use, int level, Skin skin, boolean[] area, Level floor, Level ceiling, Lining lining) {
		final int id = named(name, use, level, skin).id();
		final List<int[]> dug = new ArrayList<>();
		buried = true;
		for (int c = 0; c < area.length; c++) {
			final int i = c / width;
			final int k = c % width;
			if (!area[c]) {
				continue;
			}
			final int low = floor.at(i, k);
			final int high = ceiling.at(i, k);
			for (int y = Math.max(low, y0); y <= high; y++) {
				if (!earth(i, y, k)) {
					continue;
				}
				if (y == low || y == high) {
					final Role role = y > low ? Role.BUILDING_ROOF : y < level ? Role.TRACK_BED : Role.FLOOR;
					line(i, y, k, role, lining.at(i, y, k, role), Side.TRACKS);
					if (y == low) {
						dug.add(new int[]{i, y, k});
					}
				} else {
					inside(id, i, y, k);
					dug.add(new int[]{i, y, k});
				}
			}
		}
		for (final int[] c : dug) {
			for (final Side side : Side.values()) {
				if (earth(c[0] + side.di, c[1], c[2] + side.dk)) {
					line(c[0] + side.di, c[1], c[2] + side.dk, Role.WALL, lining.at(c[0] + side.di, c[1], c[2] + side.dk, Role.WALL), side.opposite());
				}
			}
			if (space(c[0], c[1], c[2]) > 0 && earth(c[0], c[1] + 1, c[2])) {
				line(c[0], c[1] + 1, c[2], Role.BUILDING_ROOF, lining.at(c[0], c[1] + 1, c[2], Role.BUILDING_ROOF), Side.TRACKS);
			}
		}
	}

	/** One block of a dug space's lining; glass in it is a window. */
	private void line(int i, int y, int k, Role role, String block, Side front) {
		final boolean glass = role != Role.FLOOR && role != Role.TRACK_BED && block.contains("glass");
		solid(i, y, k, glass ? Role.WINDOW : role, block, front);
	}

	/** Whether the site is dug into the ground, so that its lowest walls stand on earth. */
	private boolean buried;

	/** Whether a cell is still as it was before anything was built. */
	boolean earth(int i, int y, int k) {
		return in(i, y, k) && space(i, y, k) == OPEN && piece(i, y, k) == null;
	}

	/** A slab under every trench a track runs in, wherever the space at rail level has no floor, and in under the platforms' lips beside it. */
	void invert(String block) {
		for (int i = 1; i < depth - 1; i++) {
			for (int k = 0; k < width; k++) {
				if (earth(i, -1, k) && (trench(i, k) || space(i, 0, k) == SOLID && (trench(i - 1, k) || trench(i + 1, k)))) {
					solid(i, -1, k, Role.TRACK_BED, block, Side.TRACKS);
				}
			}
		}
	}

	private boolean trench(int i, int k) {
		return space(i, 0, k) > 0 && piece(i, 0, k) == null;
	}

	/** Takes the floor and the end walls out of a track's way through a room, and gives the way to the room. */
	void trackway(String name, int i0, int i1, int k0, int k1, int y0, int y1) {
		final int id = named(name, Use.PLAIN, y0, null).id();
		for (int y = y0; y <= y1; y++) {
			for (int i = Math.max(0, i0); i <= Math.min(depth - 1, i1); i++) {
				for (int k = Math.max(0, k0); k <= Math.min(width - 1, k1); k++) {
					if (space(i, y, k) != OPEN) {
						pieces[at(i, y, k)] = null;
						inside(id, i, y, k);
					}
				}
			}
		}
	}

	/**
	 * Escalators side by side from one floor to another, two cells wide each: the first cell is the lowest on the left as one
	 * looks up. Two steps lie level at each end and take the place of the floor there; a soffit one block thick hangs under
	 * the slope. The last one runs down, or with {@code n} 1 up.
	 */
	void escalators(int i, int k, Side up, int from, int to, int n, String soffit) {
		final Side right = up.right();
		final int rise = to - from;
		keep(i, from, k, up, right, 2 * n, -4, -1);
		for (int s = 0; s <= rise + 2; s++) {
			final int y = from + Math.max(0, Math.min(rise, s - 1));
			for (int w = 0; w < 2 * n; w++) {
				final int ci = i + up.di * s + right.di * w;
				final int ck = k + up.dk * s + right.dk * w;
				final String half = w % 2 == 0 ? "left" : "right";
				open(ci, y + 1, ck, y == to ? 3 : 4);
				solid(ci, y, ck, Role.ESCALATOR, StylePalette.MTR_ESCALATOR_STEP, up);
				pieces[at(ci, y, ck)] = new Piece(Role.ESCALATOR, StylePalette.MTR_ESCALATOR_STEP, up, "side=" + half + ",direction=" + (n == 1 || w < 2 * n - 2) + ",status=true", "");
				set(ci, y + 1, ck, Role.ESCALATOR, StylePalette.MTR_ESCALATOR_SIDE, up, "side=" + half);
				if (w == 0 || w == 2 * n - 1) { // panels beside the bank up to its handrail, down to the floor where nobody can walk under them
					final int out = w == 0 ? -1 : 1;
					escalators.add(new int[]{ci, y, ck, y - from <= 5 ? from : y - 2, out * right.di, out * right.dk});
				}
				// the soffit, and under the lowest steps, where nobody can walk, a casing down to the floor
				for (int q = y - 1; q > (y - from <= 5 ? from : y - 2); q--) {
					if (piece(ci, q, ck) == null) {
						solid(ci, q, ck, Role.WALL, soffit, up);
					}
				}
			}
		}
		final int hi = i + up.di * (rise + 3);
		final int hk = k + up.dk * (rise + 3);
		keep(hi, to, hk, up, right, 2 * n, 0, 3);
		if (space(hi, to, hk) != SOLID) {
			faults.add("escalators at " + where(hi, hk) + " lead to no floor at y" + to);
		}
	}

	/** A post from a floor to whatever is over it, where a passenger's way and the fittings leave room; false where not. */
	boolean post(int i, int k, int wide, int floor, String shaft, String cap) {
		int top = floor + 1;
		while (in(i, top, k) && space(i, top, k) > 0 && piece(i, top, k) == null) {
			top++;
		}
		if (top < floor + 4) {
			return false;
		}
		for (int c = 0; c < wide * wide; c++) {
			final int ci = i + c / wide;
			final int ck = k + c % wide;
			if (space(ci, floor, ck) != SOLID || piece(ci, floor, ck).role() == Role.STAIR || space(ci, top, ck) != SOLID || kept.get(at(ci, floor + 1, ck))) {
				return false;
			}
			for (int y = floor + 1; y < top; y++) {
				if (space(ci, y, ck) <= 0 || piece(ci, y, ck) != null) {
					return false;
				}
			}
		}
		for (int c = 0; c < wide * wide; c++) {
			for (int y = floor + 1; y < top; y++) {
				solid(i + c / wide, y, k + c % wide, Role.WALL, y == floor + 1 || y == top - 1 ? cap : shaft, Side.STREET);
			}
		}
		return true;
	}

	/** Posts one over another, each from a floor to what is over it, from one level up to another; none where the first does not fit. */
	void posts(int i, int k, int wide, int from, int to, String shaft, String cap) {
		int floor = from;
		while (floor < to && post(i, k, wide, floor, shaft, cap)) {
			do {
				floor++;
			} while (space(i, floor + 1, k) == SOLID && floor < to);
		}
	}

	/** A beam two blocks high from wall to wall across a room; none where it would meet anything or come down on a passenger's head. */
	void strut(int i0, int i1, int y, int k, String block) {
		for (int i = i0; i <= i1; i++) {
			for (int h = -4; h <= 2; h++) {
				final Piece p = piece(i, y + h, k);
				if (p != null && (h >= 0 && h < 2 && p.role() != Role.WALL || climbs(p) || p.role() == Role.ESCALATOR) || kept.get(at(i, y + h, k))) {
					return;
				}
			}
			if (space(i, y, k) <= 0 && piece(i, y, k) == null) {
				return;
			}
		}
		for (int i = i0; i <= i1; i++) {
			for (int h = 0; h < 2; h++) {
				if (piece(i, y + h, k) == null) {
					solid(i, y + h, k, Role.WALL, block, Side.LEFT);
				}
			}
		}
	}

	/** A post under something that hangs in a room, down to the floor; none where a passenger walks or a train runs under it. */
	void prop(int i, int y, int k, String shaft) {
		int low = y;
		while (in(i, low, k) && space(i, low, k) > 0 && piece(i, low, k) == null && !kept.get(at(i, low, k))) {
			low--;
		}
		if (space(i, low, k) != SOLID || !piece(i, low, k).role().flatFloor() || low + 2 > y) {
			return;
		}
		for (int h = low + 1; h <= y; h++) {
			solid(i, h, k, Role.WALL, shaft, Side.STREET);
		}
	}

	/** A line of lights in the ceiling over a stretch of floor, a cell in every {@code pitch}, {@code run} of them together. */
	void lightLine(int i0, int i1, int k0, int k1, int feet, int pitch, int run, String light) {
		for (int i = i0; i <= i1; i++) {
			for (int k = k0; k <= k1; k++) {
				final int id = space(i, feet, k);
				if (id <= 0 || Math.floorMod(k1 - k0 >= i1 - i0 ? k - k0 : i - i0, pitch) >= run) {
					continue;
				}
				final int y = ceilingOver(i, feet, k);
				final Piece over = piece(i, y, k);
				if (over != null && over.role() == Role.BUILDING_ROOF && over.state().isEmpty()) {
					pieces[at(i, y, k)] = new Piece(Role.LIGHT_PANEL, light, Side.TRACKS, "", "");
					lines.computeIfAbsent(id, r -> new ArrayList<>()).add(new int[]{i, y, k});
				}
			}
		}
	}

	/** Another covering for the roof over an area, from a height up, laid in whole blocks; null leaves what is there. */
	void reroof(boolean[] area, int from, Lining lining) {
		for (int y = from; y < y0 + height; y++) {
			for (int c = 0; c < area.length; c++) {
				final Piece was = area[c] ? piece(c / width, y, c % width) : null;
				final String block = was == null || was.role() != Role.BUILDING_ROOF ? null : lining.at(c / width, y, c % width, was.role());
				if (block != null) {
					pieces[at(c / width, y, c % width)] = new Piece(Role.BUILDING_ROOF, block, was.front(), "", "");
				}
			}
		}
	}

	/** A small light on the underside of whatever is over a cell. */
	void star(int i, int y, int k, String block, String state) {
		final int over = ceilingOver(i, y, k);
		if (space(i, over - 1, k) > 0 && piece(i, over - 1, k) == null && piece(i, over, k) != null && piece(i, over, k).role() == Role.BUILDING_ROOF) {
			set(i, over - 1, k, Role.FIXTURE, block, Side.TRACKS, state);
		}
	}

	/** Lets a room do without lamps: what lights it is set by hand, and unseen light fills what stays dim. */
	void unlit(String name) {
		lines.computeIfAbsent(named(name, Use.PLAIN, 0, null).id(), r -> new ArrayList<>());
	}

	/** A block in a room, or against its wall, where nothing is; false where something is. */
	boolean stand(int i, int y, int k, Role role, String block, Side front, String state) {
		if (space(i, y, k) <= 0 || piece(i, y, k) != null || kept.get(at(i, y, k))) {
			return false;
		}
		return set(i, y, k, role, block, front, state);
	}

	/** Another block in place of a wall's, a ceiling's or a floor's. */
	void reface(int i, int y, int k, String block) {
		repaint(i, y, k, block);
	}

	/** A name in letters inside a room, on the wall towards {@code wall}, centred on a cell; nothing where it does not fit. */
	void inscribe(String text, int i, int y, int k, Side wall) {
		final String word = text.toLowerCase(java.util.Locale.ROOT);
		final Side reads = wall.right();
		final int n = word.length();
		for (int pass = 0; pass < 2; pass++) {
			for (int c = 0; c < n; c++) {
				final int ci = i + reads.di * (c - n / 2);
				final int ck = k + reads.dk * (c - n / 2);
				final char ch = word.charAt(c);
				if (pass == 0) {
					if (space(ci, y, ck) <= 0 || piece(ci, y, ck) != null || space(ci + wall.di, y, ck + wall.dk) != SOLID) {
						return;
					}
				} else if (ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9') {
					set(ci, y, ck, Role.FIXTURE, PlanFitOut.LETTER, wall.opposite(), "letter=" + ch);
				}
			}
		}
	}

	/** Gates across a room's way along the front, from wall to wall between two rows; the paid side is towards {@code paid}. */
	void gatesAcross(int i0, int i1, int k, int floor, int count, Side paid) {
		final int first = (i0 + i1 + 1 - count) / 2;
		if (open) {
			poles(first, k, 1, 0, floor, count, paid);
			return;
		}
		for (int i = i0; i <= i1; i++) {
			if (piece(i, floor + 1, k) != null || space(i, floor + 1, k) <= 0 && space(i, floor + 1, k) != DOORWAY) {
				continue;
			}
			if (i >= first && i < first + count) {
				gate(i, floor + 1, k, paid, i - first >= count / 2);
			} else {
				set(i, floor + 1, k, Role.BARRIER, PlanState.MTR_FENCE, paid, "half=lower,number=1");
				set(i, floor + 2, k, Role.BARRIER, PlanState.MTR_FENCE, paid, "half=upper,number=1");
			}
			for (int n = -3; n <= 3; n++) {
				for (int h = 1; h <= 2; h++) {
					if (in(i, floor + h, k + n)) {
						kept.set(at(i, floor + h, k + n));
					}
				}
			}
		}
	}

	/** As {@link #lift}, its shaft walled where it passes through earth and glazed only where it can be seen. */
	void shaftLift(double a, double d, Side door, String glass, String frame, String cap, String wall, int... floors) {
		lift(a, d, door, glass, frame, cap, floors);
		final Side in = door.opposite();
		final Side right = in.right();
		for (int y = floors[0]; y < floors[floors.length - 1] + 5; y++) {
			for (int n = 0; n <= 3; n++) {
				for (int w = -1; w <= 2; w++) {
					final int i = i(d) + in.di * n + right.di * w;
					final int k = k(a) + in.dk * n + right.dk * w;
					final Piece p = piece(i, y, k);
					if (p == null || !p.block().equals(glass)) {
						continue;
					}
					final Side out = n == 0 ? door : n == 3 ? in : w == -1 ? right.opposite() : right;
					final int beside = space(i + out.di, y, k + out.dk);
					if (beside == SOLID || beside == OPEN && y < floors[floors.length - 1]) {
						pieces[at(i, y, k)] = new Piece(Role.WALL, wall, p.front(), "", "");
					}
				}
			}
		}
	}

	/** Whether a cell is one of the two in front of a doorway, which a bench on the platform may not take. */
	private boolean beforeDoor(int i, int y, int k) {
		for (final Side side : Side.values()) {
			for (int n = 1; n <= 2; n++) {
				if (in(i + side.di * n, y, k + side.dk * n) && space(i + side.di * n, y, k + side.dk * n) == DOORWAY) {
					return true;
				}
			}
		}
		return false;
	}

	/** What the player has switched off. */
	private StationFeatures features = StationFeatures.DEFAULTS;

	void features(StationFeatures features) {
		this.features = features;
	}

	/** Every piece and kept opening, in the plan's own columns. */
	void build(PlanState plan, Way way) {
		final boolean own = plan.spec.options().gates() == StationOptions.GateStyle.ATA;
		mitre();
		final Map<Side, LocalDir> turned = new HashMap<>();
		turned.put(Side.STREET, way.street);
		turned.put(Side.TRACKS, way.street.opposite());
		turned.put(Side.LEFT, way.left);
		turned.put(Side.RIGHT, way.left.opposite());
		for (int y = y0; y < y0 + height; y++) {
			for (int i = 0; i < depth; i++) {
				for (int k = 0; k < width; k++) {
					final int cell = at(i, y, k);
					final int u = way.u(i, k, this);
					final int v = way.v(i, k, this);
					final Piece p = pieces[cell];
					if (p == null) {
						if (space[cell] == DOORWAY) {
							plan.keepClear(u, y, v);
						} else if (beforeDoor(i, y, k)) {
							plan.doorsteps.add(new StationPlanner.Cell(u, y, v));
						}
					} else if (own && p.role() == Role.GATE) {
						// its front is the side people come in from, whichever way a lane of the game's own would open
						final Side in = p.block().equals(StylePalette.MTR_BARRIER_EXIT) ? p.front() : p.front().opposite();
						plan.gate(u, y, v, turned.get(in), "kind=gate", false);
					} else if (!p.block().isEmpty()) {
						if (p.text().isEmpty()) {
							plan.put(p.role(), u, y, v, turned.get(p.front()), p.block(), p.state());
						} else {
							plan.putText(p.role(), u, y, v, turned.get(p.front()), p.block(), p.text());
						}
					}
				}
			}
		}
		for (final int[] b : hollows()) {
			plan.extraHeadroom.add(way.box(b[2], b[3], b[4], b[5], b[1], b[1] + b[6] - 1, this));
		}
		// raised ground is filled down from its top; the rooms under it stay hollow
		for (int c = 0; c < depth * width && y0 < -2; c++) {
			boolean used = false;
			for (int y = y0; y < -2 && !used; y++) {
				used = pieces[(y - y0) * depth * width + c] != null && pieces[(y - y0) * depth * width + c].role() != Role.WALL || space[(y - y0) * depth * width + c] > 0;
			}
			// and nothing is filled up where nothing stands, round a terminus's forecourt
			boolean bare = way == Way.HEAD && depth - 1 - c / width >= plan.layout.platformLength();
			for (int y = y0; y <= 0 && bare; y++) {
				bare = pieces[(y - y0) * depth * width + c] == null;
			}
			used |= bare;
			if (used) {
				final int u = way.u(c / width, c % width, this);
				final int v = way.v(c / width, c % width, this);
				plan.holes.add(new StationPlanner.Cell(u, -1, v));
				plan.holes.add(new StationPlanner.Cell(u, -2, v));
			}
		}
		final Map<Integer, int[]> merged = new LinkedHashMap<>();
		for (final int[] g : grounds) {
			merged.merge(g[4], g, (x, z) -> new int[]{Math.min(x[0], z[0]), Math.max(x[1], z[1]), Math.min(x[2], z[2]), Math.max(x[3], z[3]), x[4]});
		}
		for (final int[] g : merged.values()) {
			plan.extraSupport.add(way.box(g[0], g[1], g[2], g[3], g[4] - 1, g[4] - 1, this));
		}
	}

	/** How a model lies in its plan: its tracks along its front, away from its street, or along its front with the street on the plan's far side, so that tracks that end at buffers end on its left. */
	enum Way {
		THROUGH(LocalDir.MINUS_U, LocalDir.PLUS_V), HEAD(LocalDir.PLUS_V, LocalDir.PLUS_U), TURNED(LocalDir.PLUS_U, LocalDir.MINUS_V);

		private final LocalDir street;
		private final LocalDir left;

		Way(LocalDir street, LocalDir left) {
			this.street = street;
			this.left = left;
		}

		int u(int i, int k, RoomModel m) {
			return this == HEAD ? m.width - 1 - k : this == TURNED ? m.depth - 1 - i : i;
		}

		int v(int i, int k, RoomModel m) {
			return this == HEAD ? m.depth - 1 - i : this == TURNED ? k : m.width - 1 - k;
		}

		Box box(int i0, int i1, int k0, int k1, int y0, int y1, RoomModel m) {
			return new Box(Math.min(u(i0, k0, m), u(i1, k1, m)), y0, Math.min(v(i0, k0, m), v(i1, k1, m)), Math.max(u(i0, k0, m), u(i1, k1, m)), y1, Math.max(v(i0, k0, m), v(i1, k1, m)));
		}
	}
}
