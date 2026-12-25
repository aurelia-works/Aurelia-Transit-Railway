package org.mtr.aurelia.client.map;

import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.RotationAxis;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.ClientData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The railway as a printed line map: every line in its own colour between the stations it calls at, running straight or at
 * 45 degrees the way transport maps are drawn, lines that share a stretch side by side, a larger ring where lines meet, and
 * the names in ink on the paper. {@link #read} works the shape out once from the network data; drawing only places it.
 */
public final class LineMap {

	/**
	 * Where a map widget is and what it looks at. The first {@code covered} pixels on the left lie under a panel and the last
	 * {@code buttons} on the right under the map's buttons: no names there.
	 */
	public record View(int left, int top, int width, int height, double centerX, double centerZ, double scale, int covered, int buttons) {

		public View(int left, int top, int width, int height, double centerX, double centerZ, double scale) {
			this(left, top, width, height, centerX, centerZ, scale, 0, 0);
		}

		public double x(double worldX) {
			return left + width / 2.0 + (worldX - centerX) * scale;
		}

		public double y(double worldZ) {
			return top + height / 2.0 + (worldZ - centerZ) * scale;
		}

		boolean shows(double x, double y, int margin) {
			return x >= left - margin && y >= top - margin && x <= left + width + margin && y <= top + height + margin;
		}
	}

	/** How much of the map to draw: faded lines under something else, a small picture, the map itself with its names, or that with faded lines while something is edited on it. */
	public enum Detail {FADED, PICTURE, FULL, EDITING}

	/** One dot: a station, or a platform that belongs to none. */
	private static final class Stop {

		@Nullable
		private final Station station;
		private final String name;
		private final double x;
		private final double z;
		private final double size;
		private final double[] area;
		/** Where it goes on a map too small to show the station itself: in line with its neighbours, see {@link #straighten}. */
		private double lineX;
		private double lineZ;
		/** The length of its shortest stretch: how far it may move. */
		private double reach = Double.MAX_VALUE;
		private final Set<Integer> colours = new LinkedHashSet<>();
		private final Set<Long> routes = new LinkedHashSet<>();

		private Stop(@Nullable Station station, String name, double x, double z, double size, double... area) {
			this.station = station;
			this.name = name;
			this.x = x;
			this.z = z;
			lineX = x;
			lineZ = z;
			this.size = size;
			this.area = area;
		}

		/** 1 while it is only a dot, 0 once its own area shows, so it slides to its true place while the map comes closer. */
		private double inLine(View view) {
			return Math.max(0, Math.min(1, 2 - 2 * size * view.scale / AREA_FROM));
		}

		private double x(View view) {
			return view.x(x + (lineX - x) * inLine(view));
		}

		private double y(View view) {
			return view.y(z + (lineZ - z) * inLine(view));
		}
	}

	private record Pair(Stop from, Stop to) {
	}

	/** One stretch between two dots: the routes over it by colour, in the order they were found. */
	private static final class Link {

		private final Stop from;
		private final Stop to;
		private final Map<Integer, Set<Long>> lines = new java.util.LinkedHashMap<>();

		/** The way from one to the other on the screen as x, y, x, y..., for the view it was asked for last. */
		private double[] way = {};

		private Link(Stop from, Stop to) {
			this.from = from;
			this.to = to;
		}

		/** Straight, a slant in the middle, straight. */
		private double[] way(View view) {
			final double x1 = from.x(view);
			final double y1 = from.y(view);
			final double x2 = to.x(view);
			final double y2 = to.y(view);
			final double dx = x2 - x1;
			final double dy = y2 - y1;
			final double slant = Math.min(Math.abs(dx), Math.abs(dy));
			final double straight = (Math.max(Math.abs(dx), Math.abs(dy)) - slant) / 2;
			// as good as straight or as good as a slant: a kink would only be noise
			if (slant < 0.04 * Math.max(Math.abs(dx), Math.abs(dy)) || straight < 0.02 * slant) {
				return way = new double[]{x1, y1, x2, y2};
			}
			final boolean along = Math.abs(dx) >= Math.abs(dy);
			final double x = x1 + (along ? Math.signum(dx) * straight : 0);
			final double y = y1 + (along ? 0 : Math.signum(dy) * straight);
			return way = new double[]{x1, y1, x, y, x + Math.signum(dx) * slant, y + Math.signum(dy) * slant, x2, y2};
		}
	}

	/** A station wider than this on screen shows as its own area instead of a dot. */
	private static final int AREA_FROM = 26;
	/** From this zoom in platforms and buildings are what the map is about, so the lines step back. */
	private static final double NEAR = 4;
	private static final int PLATE_HEIGHT = 12;
	private static final int MAX_LABELS = 96;
	private static final int REACH = 7;
	private static final int EDGE = 4;
	/** Stations this much off one line, as a part of the way between them, are drawn in one line. */
	private static final double IN_LINE = 0.2;

	private final List<Stop> stops = new ArrayList<>();
	private final List<Link> links = new ArrayList<>();
	private final int[] labels = new int[MAX_LABELS * 4];
	private int labelCount;
	/** The dots on the screen, as centre and radius: names keep clear of them. */
	private final List<int[]> dots = new ArrayList<>();

	/** Takes the network in again. {@code mode} null takes every kind of transport. */
	public void read(ClientData data, @Nullable TransportMode mode) {
		stops.clear();
		links.clear();
		final Map<Object, Stop> known = new HashMap<>();
		for (final Station station : data.stations) {
			if (!AreaBase.validCorners(station)) {
				continue;
			}
			double x = 0;
			double z = 0;
			int count = 0;
			for (final Platform platform : station.savedRails) {
				final Position middle = platform.getMidPosition();
				x += middle.getX() + 0.5;
				z += middle.getZ() + 0.5;
				count++;
			}
			final Stop stop = new Stop(station, MtrBridge.displayName(station.getName()),
					count == 0 ? (station.getMinX() + station.getMaxX() + 1) / 2.0 : x / count,
					count == 0 ? (station.getMinZ() + station.getMaxZ() + 1) / 2.0 : z / count,
					Math.max(station.getMaxX() - station.getMinX(), station.getMaxZ() - station.getMinZ()) + 1,
					station.getMinX(), station.getMinZ(), station.getMaxX() + 1, station.getMaxZ() + 1);
			known.put(station.getId(), stop);
			stops.add(stop);
		}
		final Map<Pair, Link> pairs = new HashMap<>();
		for (final Route route : data.routes) {
			if (mode != null && !route.isTransportMode(mode)) {
				continue;
			}
			final int colour = 0xFF000000 | route.getColor();
			Stop last = null;
			for (final RoutePlatformData routePlatform : route.getRoutePlatforms()) {
				final Platform platform = routePlatform.platform;
				if (platform == null) {
					continue;
				}
				Stop stop = platform.area == null ? null : known.get(platform.area.getId());
				if (stop == null) {
					stop = known.computeIfAbsent(platform, key -> {
						final Position middle = platform.getMidPosition();
						final Stop lone = new Stop(null, "", middle.getX() + 0.5, middle.getZ() + 0.5, 1);
						stops.add(lone);
						return lone;
					});
				}
				stop.colours.add(colour);
				stop.routes.add(route.getId());
				if (last != null && last != stop) {
					final Stop from = last;
					final Stop to = stop;
					Link link = pairs.get(new Pair(to, from));
					if (link == null) {
						link = pairs.computeIfAbsent(new Pair(from, to), key -> {
							final Link made = new Link(from, to);
							links.add(made);
							return made;
						});
					}
					link.lines.computeIfAbsent(colour, key -> new LinkedHashSet<>()).add(route.getId());
				}
				last = stop;
			}
		}
		straighten(true);
		straighten(false);
		// names are given out in this order: where lines meet first
		stops.sort(Comparator.<Stop>comparingInt(stop -> -stop.colours.size()).thenComparing(stop -> stop.name));
	}

	/** Puts stations that are nearly in one line across or down exactly in one, as a printed map does, where none has to move far for it. */
	private void straighten(boolean across) {
		final Map<Stop, List<Stop>> groups = new HashMap<>();
		for (final Link link : links) {
			final double length = Math.hypot(link.to.x - link.from.x, link.to.z - link.from.z);
			link.from.reach = Math.min(link.from.reach, length);
			link.to.reach = Math.min(link.to.reach, length);
		}
		final List<Link> level = new ArrayList<>(links);
		level.removeIf(link -> link.from.station == null || link.to.station == null || off(link, across) > IN_LINE);
		level.sort(Comparator.comparingDouble(link -> off(link, across)));
		for (final Link link : level) {
			final List<Stop> one = groups.computeIfAbsent(link.from, stop -> new ArrayList<>(List.of(stop)));
			final List<Stop> other = groups.computeIfAbsent(link.to, stop -> new ArrayList<>(List.of(stop)));
			if (one == other) {
				continue;
			}
			final List<Stop> both = new ArrayList<>(one);
			both.addAll(other);
			final double middle = both.stream().mapToDouble(stop -> across ? stop.z : stop.x).average().orElse(0);
			if (both.stream().allMatch(stop -> Math.abs((across ? stop.z : stop.x) - middle) <= IN_LINE * stop.reach)) {
				both.forEach(stop -> {
					groups.put(stop, both);
					if (across) {
						stop.lineZ = middle;
					} else {
						stop.lineX = middle;
					}
				});
			}
		}
	}

	/** How far from level (or upright) a stretch runs, 0 for not at all. */
	private static double off(Link link, boolean across) {
		final double dx = Math.abs(link.to.x - link.from.x);
		final double dz = Math.abs(link.to.z - link.from.z);
		return across ? dz / Math.max(1, dx) : dx / Math.max(1, dz);
	}

	public boolean isEmpty() {
		return stops.isEmpty();
	}

	/** The whole network as {@code minX, minZ, maxX, maxZ}, or null when there is none. */
	@Nullable
	public double[] bounds() {
		if (stops.isEmpty()) {
			return null;
		}
		final double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
		for (final Stop stop : stops) {
			box[0] = Math.min(box[0], stop.x - stop.size / 2);
			box[1] = Math.min(box[1], stop.z - stop.size / 2);
			box[2] = Math.max(box[2], stop.x + stop.size / 2);
			box[3] = Math.max(box[3], stop.z + stop.size / 2);
		}
		return box;
	}

	/**
	 * @param route   the line to bring forward, the others fade; 0 for none
	 * @param station the station to ring, or 0
	 */
	public void draw(DrawContext context, View view, long route, long station, double mouseX, double mouseY, Detail detail) {
		draw(context, view, route, station, mouseX, mouseY, detail, List::of);
	}

	/** @param signs draws other signs over the lines and under the stations, and says where they are as centre and radius: names keep clear of them */
	public void draw(DrawContext context, View view, long route, long station, double mouseX, double mouseY, Detail detail, Supplier<List<int[]>> signs) {
		final boolean quiet = detail == Detail.FADED || detail == Detail.EDITING || view.scale >= NEAR && detail == Detail.FULL;
		labelCount = 0;
		dots.clear();
		context.draw(() -> {
			for (final Link link : links) {
				link(context, view, link, route, quiet);
			}
		});
		if (detail == Detail.FADED) {
			return;
		}
		dots.addAll(signs.get());
		final Stop pointed = stopAt(view, mouseX, mouseY);
		context.draw(() -> {
			for (int i = stops.size() - 1; i >= 0; i--) {
				final Stop stop = stops.get(i);
				dot(context, view, detail == Detail.PICTURE, stop, route != 0 && !stop.routes.contains(route), stop == pointed || stop.station != null && stop.station.getId() == station);
			}
		});
		if (detail == Detail.PICTURE) {
			return;
		}
		final TextRenderer font = AureliaFont.ui();
		for (final Stop stop : stops) {
			if (stop == pointed || stop.station != null && stop.station.getId() == station) {
				label(context, view, font, stop, true);
			}
		}
		for (final Stop stop : stops) {
			final boolean named = stop == pointed || stop.station != null && stop.station.getId() == station;
			if (!named && (route == 0 || stop.routes.contains(route))) {
				label(context, view, font, stop, false);
			}
		}
	}

	/** How wide one line is, in GUI pixels: thinner where many share a stretch, and far out. */
	private static double lane(View view, int count) {
		final double full = view.scale < 0.08 ? 2.5 : view.scale < 0.25 ? 3 : 4;
		return count == 1 ? full : Math.max(2, Math.min(full - 1, 12.0 / count));
	}

	private static void link(DrawContext context, View view, Link link, long route, boolean quiet) {
		final double[] shown = link.way(view);
		final double x1 = shown[0];
		final double y1 = shown[1];
		final double x2 = shown[shown.length - 2];
		final double y2 = shown[shown.length - 1];
		if (Math.max(x1, x2) < view.left || Math.min(x1, x2) > view.left + view.width || Math.max(y1, y2) < view.top || Math.min(y1, y2) > view.top + view.height) {
			return;
		}
		final int pixels = AureliaChrome.pixels();
		final double[] way = new double[shown.length];
		for (int i = 0; i < way.length; i++) {
			way[i] = shown[i] * pixels;
		}
		final int count = link.lines.size();
		final int lane = (int) Math.round(lane(view, count) * pixels);
		context.getMatrices().push();
		context.getMatrices().scale(1F / pixels, 1F / pixels, 1);
		// the paper shows round a line, so two that cross stay apart
		stroke(context, way, 0, count * lane + 2 * pixels, AureliaPalette.PAPER);
		int at = 0;
		for (final Map.Entry<Integer, Set<Long>> line : link.lines.entrySet()) {
			final boolean aside = route == 0 ? quiet : !line.getValue().contains(route);
			stroke(context, way, (at - (count - 1) / 2.0) * lane, lane, aside ? AureliaChrome.mix(AureliaPalette.PAPER, line.getKey(), 0.28F) : onPaper(line.getKey()));
			at++;
		}
		context.getMatrices().pop();
	}

	/** A line's own colour, darkened when it is so light that the paper would swallow it. */
	private static int onPaper(int colour) {
		final int light = ((colour >> 16 & 0xFF) * 3 + (colour >> 8 & 0xFF) * 6 + (colour & 0xFF)) / 10;
		return light <= 200 ? colour : AureliaChrome.mix(colour, AureliaPalette.INK, (light - 200) / 110F + 0.08F);
	}

	/** One line of even width through the points, {@code aside} pixels to the side of them, with round corners. */
	private static void stroke(DrawContext context, double[] way, double aside, int width, int colour) {
		final int points = way.length / 2;
		final double[] at = new double[way.length];
		for (int i = 0; i < points; i++) {
			double nx = 0;
			double ny = 0;
			double keep = 1;
			if (i > 0) {
				final double length = Math.max(1E-6, Math.hypot(way[i * 2] - way[i * 2 - 2], way[i * 2 + 1] - way[i * 2 - 1]));
				nx -= (way[i * 2 + 1] - way[i * 2 - 1]) / length;
				ny += (way[i * 2] - way[i * 2 - 2]) / length;
			}
			if (i < points - 1) {
				final double length = Math.max(1E-6, Math.hypot(way[i * 2 + 2] - way[i * 2], way[i * 2 + 3] - way[i * 2 + 1]));
				nx -= (way[i * 2 + 3] - way[i * 2 + 1]) / length;
				ny += (way[i * 2 + 2] - way[i * 2]) / length;
			}
			if (i > 0 && i < points - 1) {
				// the corner of a line beside another lies on the line between both directions
				keep = 2 / Math.max(0.5, nx * nx + ny * ny);
			}
			at[i * 2] = way[i * 2] + nx * aside * keep;
			at[i * 2 + 1] = way[i * 2 + 1] + ny * aside * keep;
		}
		for (int i = 0; i + 1 < points; i++) {
			final double dx = at[i * 2 + 2] - at[i * 2];
			final double dy = at[i * 2 + 3] - at[i * 2 + 1];
			final int length = (int) Math.ceil(Math.hypot(dx, dy));
			if (length == 0) {
				continue;
			}
			context.getMatrices().push();
			context.getMatrices().translate(at[i * 2], at[i * 2 + 1], 0);
			context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(dy, dx)));
			if (Math.abs(dx) > 1 && Math.abs(dy) > 1) {
				// its edges fade out over one pixel: each layer is a little narrower and covers its share of what is left
				for (int layer = 0; layer < EDGE; layer++) {
					context.getMatrices().push();
					context.getMatrices().scale(1, width + 1 - 2F * (layer + 0.5F) / EDGE, 1);
					context.getMatrices().translate(0, -0.5F, 0);
					context.fill(0, 0, length, 1, AureliaChrome.fade(colour, 1F / (EDGE - layer)));
					context.getMatrices().pop();
				}
			} else {
				context.getMatrices().translate(0, -width / 2F, 0);
				context.fill(0, 0, length, width, colour);
			}
			context.getMatrices().pop();
			if (i > 0) {
				AureliaChrome.pixelSmooth(context, (int) Math.round(at[i * 2] - width / 2.0), (int) Math.round(at[i * 2 + 1] - width / 2.0), width, width, width / 2, colour);
			}
		}
	}

	private void dot(DrawContext context, View view, boolean picture, Stop stop, boolean aside, boolean marked) {
		final int x = (int) Math.round(stop.x(view));
		final int y = (int) Math.round(stop.y(view));
		if (!view.shows(x, y, 8) || !picture && stop.size * view.scale >= AREA_FROM) {
			return;
		}
		final int lines = stop.colours.size();
		// on the paper only ink and white: the lines have the colour
		final double size = picture ? 2.5 : lines > 1 ? 5 : lines == 1 ? 3.5 : 2.5;
		dots.add(new int[]{x, y, (int) Math.ceil(size) + 1});
		if (marked) {
			disc(context, view, stop, size + 5, AureliaChrome.fade(AureliaPalette.ACCENT, 0.45F));
			disc(context, view, stop, size + 2.5, AureliaPalette.ACCENT);
		} else {
			disc(context, view, stop, size + 1, AureliaPalette.PAPER);
		}
		disc(context, view, stop, size, aside ? AureliaChrome.mix(AureliaPalette.PAPER, AureliaPalette.INK, 0.4F) : AureliaPalette.INK);
		if (lines > 0) {
			disc(context, view, stop, size - (lines > 1 ? 1.75 : 1.25), 0xFFFFFFFF);
		}
	}

	/** A round dot on a station's place, to the screen pixel. */
	private static void disc(DrawContext context, View view, Stop stop, double radius, int colour) {
		final int pixels = AureliaChrome.pixels();
		final int r = Math.max(1, (int) Math.round(radius * pixels));
		context.getMatrices().push();
		context.getMatrices().scale(1F / pixels, 1F / pixels, 1);
		AureliaChrome.pixelSmooth(context, (int) Math.round(stop.x(view) * pixels) - r, (int) Math.round(stop.y(view) * pixels) - r, 2 * r, 2 * r, r, colour);
		context.getMatrices().pop();
	}

	/** Writes a name where it covers no dot, no other name and no line: under the station, above it, beside it or at a corner. */
	private void label(DrawContext context, View view, TextRenderer font, Stop stop, boolean always) {
		if (stop.name.isEmpty() || labelCount == MAX_LABELS) {
			return;
		}
		final boolean dot = stop.size * view.scale < AREA_FROM;
		final int x = (int) Math.round(stop.x(view));
		final int y = (int) Math.round(stop.y(view));
		final int x1 = dot ? x - 6 : (int) Math.max(view.left + view.covered, view.x(stop.area[0]));
		final int y1 = dot ? y - 6 : (int) Math.max(view.top, view.y(stop.area[1]));
		final int x2 = dot ? x + 6 : (int) Math.min(view.left + view.width - view.buttons, view.x(stop.area[2]));
		final int y2 = dot ? y + 6 : (int) Math.min(view.top + view.height, view.y(stop.area[3]));
		if (dot ? !view.shows(x, y, 0) : x1 >= x2 || y1 >= y2) {
			return;
		}
		final String name = always ? stop.name : font.trimToWidth(stop.name, 110);
		final String shown = name.length() < stop.name.length() ? name.stripTrailing() + "…" : name;
		final int width = font.getWidth(shown) + 6;
		final int middle = (x1 + x2 - width) / 2;
		final int beside = (y1 + y2 - PLATE_HEIGHT) / 2;
		final int[][] places = {{middle, y2 + 1}, {middle, y1 - PLATE_HEIGHT - 1}, {x2 + 1, beside}, {x1 - width - 1, beside},
				{x2 - 1, y2 - 1}, {x1 - width + 1, y2 - 1}, {x2 - 1, y1 - PLATE_HEIGHT + 1}, {x1 - width + 1, y1 - PLATE_HEIGHT + 1}, {middle, beside}};
		int best = -1;
		int least = Integer.MAX_VALUE;
		for (int i = 0; i < places.length && least > 0; i++) {
			// on top of the station itself only when that is an area, not a dot
			if (i < 8 || !dot) {
				final int crossed = crossed(view, places[i][0], places[i][1], width);
				if (crossed < least) {
					least = crossed;
					best = i;
				}
			}
		}
		// a name over two lines hides more than it says
		if (!always && (best < 0 || least > 1)) {
			return;
		}
		final int left = best >= 0 ? places[best][0] : Math.max(view.left + view.covered + 1, Math.min(view.left + view.width - width - 1, middle));
		final int top = best >= 0 ? places[best][1] : Math.max(view.top + 1, Math.min(view.top + view.height - PLATE_HEIGHT - 1, y2 + 1));
		labels[labelCount * 4] = left;
		labels[labelCount * 4 + 1] = top;
		labels[labelCount * 4 + 2] = left + width;
		labels[labelCount * 4 + 3] = top + PLATE_HEIGHT;
		labelCount++;
		if (always || least == 0) {
			AureliaChrome.smooth(context, left, top, width, PLATE_HEIGHT, 3, always ? AureliaPalette.INK : AureliaChrome.fade(AureliaPalette.PAPER, 0.8F));
		} else {
			// over a line only an edge of paper round the letters, so the line goes on between them
			for (int i = 0; i < 9; i++) {
				if (i != 4) {
					context.drawText(font, shown, left + 2 + i % 3, top + 1 + i / 3, AureliaPalette.PAPER, false);
				}
			}
		}
		context.drawText(font, shown, left + 3, top + 2, always ? AureliaPalette.TEXT : AureliaPalette.INK, false);
	}

	/** How many lines a name would cover at a place, or {@link Integer#MAX_VALUE} where it cannot stand. */
	private int crossed(View view, int left, int top, int width) {
		final int right = left + width;
		final int bottom = top + PLATE_HEIGHT;
		if (left < view.left + view.covered + 1 || top < view.top + 1 || right > view.left + view.width - view.buttons - 1 || bottom > view.top + view.height - 1) {
			return Integer.MAX_VALUE;
		}
		for (int i = 0; i < labelCount; i++) {
			if (left < labels[i * 4 + 2] + 2 && right + 2 > labels[i * 4] && top < labels[i * 4 + 3] + 1 && bottom + 1 > labels[i * 4 + 1]) {
				return Integer.MAX_VALUE;
			}
		}
		for (final int[] dot : dots) {
			if (left < dot[0] + dot[2] && right > dot[0] - dot[2] && top < dot[1] + dot[2] && bottom > dot[1] - dot[2]) {
				return Integer.MAX_VALUE;
			}
		}
		int crossed = 0;
		for (final Link link : links) {
			for (int i = 0; i + 3 < link.way.length; i += 2) {
				if (cuts(link.way[i], link.way[i + 1], link.way[i + 2], link.way[i + 3], left - 2, top - 1, right + 2, bottom + 1)) {
					crossed++;
					break;
				}
			}
		}
		return crossed;
	}

	/** Whether the stretch between two points runs through a box. */
	private static boolean cuts(double x1, double y1, double x2, double y2, double left, double top, double right, double bottom) {
		double from = 0;
		double to = 1;
		final double[][] sides = {{x1 - x2, x1 - left}, {x2 - x1, right - x1}, {y1 - y2, y1 - top}, {y2 - y1, bottom - y1}};
		for (final double[] side : sides) {
			if (side[0] == 0) {
				if (side[1] < 0) {
					return false;
				}
			} else if (side[0] < 0) {
				from = Math.max(from, side[1] / side[0]);
			} else {
				to = Math.min(to, side[1] / side[0]);
			}
		}
		return from <= to;
	}

	@Nullable
	private Stop stopAt(View view, double x, double y) {
		if (!view.shows(x, y, 0)) {
			return null;
		}
		Stop best = null;
		double nearest = REACH;
		for (final Stop stop : stops) {
			if (stop.station != null && stop.size * view.scale < AREA_FROM) {
				final double away = Math.max(Math.abs(stop.x(view) - x), Math.abs(stop.y(view) - y));
				if (away < nearest) {
					nearest = away;
					best = stop;
				}
			}
		}
		return best;
	}

	/** The station whose dot is at a point of the screen. */
	@Nullable
	public Station stationAt(View view, double x, double y) {
		final Stop stop = stopAt(view, x, y);
		return stop == null ? null : stop.station;
	}

	/** The routes of the coloured line at a point of the screen, for picking one; empty beside every line. */
	public List<Long> routesAt(View view, double x, double y) {
		for (final Link link : links) {
			final int count = link.lines.size();
			final double lane = lane(view, count);
			final double[] way = link.way(view);
			for (int i = 0; i + 3 < way.length; i += 2) {
				final double x1 = way[i];
				final double y1 = way[i + 1];
				final double dx = way[i + 2] - x1;
				final double dy = way[i + 3] - y1;
				final double length = Math.hypot(dx, dy);
				if (length < 1) {
					continue;
				}
				final double along = ((x - x1) * dx + (y - y1) * dy) / length;
				final double side = ((y - y1) * dx - (x - x1) * dy) / length + count * lane / 2;
				if (along >= 0 && along <= length && side >= -2 && side <= count * lane + 2) {
					final int index = Math.max(0, Math.min(count - 1, (int) Math.floor(side / lane)));
					return new ArrayList<>(new ArrayList<>(link.lines.values()).get(index));
				}
			}
		}
		return List.of();
	}
}
