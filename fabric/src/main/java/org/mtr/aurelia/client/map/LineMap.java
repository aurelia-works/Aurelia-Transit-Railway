package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.RotationAxis;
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
 * The railway as a line map: every line in its own colour between the stations it calls at, lines that share a stretch side
 * by side, a white ring where lines meet, and the names. {@link #read} works the shape out once from the network data;
 * drawing only places it on the screen.
 */
public final class LineMap {

	/** Where a map widget is and what it looks at. The last {@code buttons} pixels on the right are under its buttons: no names there. */
	public record View(int left, int top, int width, int height, double centerX, double centerZ, double scale, int buttons) {

		public View(int left, int top, int width, int height, double centerX, double centerZ, double scale) {
			this(left, top, width, height, centerX, centerZ, scale, 0);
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
		private final Set<Integer> colours = new LinkedHashSet<>();
		private final Set<Long> routes = new LinkedHashSet<>();

		private Stop(@Nullable Station station, String name, double x, double z, double size, double... area) {
			this.station = station;
			this.name = name;
			this.x = x;
			this.z = z;
			this.size = size;
			this.area = area;
		}
	}

	private record Pair(Stop from, Stop to) {
	}

	/** One stretch between two dots: the routes over it by colour, in the order they were found. */
	private static final class Link {

		private final Stop from;
		private final Stop to;
		private final Map<Integer, Set<Long>> lines = new java.util.LinkedHashMap<>();

		private Link(Stop from, Stop to) {
			this.from = from;
			this.to = to;
		}
	}

	private static final int CASING = 0xFF05070B;
	private static final int PLATE = 0xC00A0D13;
	/** A station wider than this on screen shows as its own area instead of a dot. */
	private static final int AREA_FROM = 26;
	/** From this zoom in platforms and buildings are what the map is about, so the lines step back. */
	private static final double NEAR = 4;
	private static final int PLATE_HEIGHT = 11;
	private static final int MAX_LABELS = 96;
	private static final int REACH = 7;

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
		// names are given out in this order: where lines meet first
		stops.sort(Comparator.<Stop>comparingInt(stop -> -stop.colours.size()).thenComparing(stop -> stop.name));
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
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		for (final Stop stop : stops) {
			if (stop == pointed || stop.station != null && stop.station.getId() == station) {
				label(context, view, font, stop, true);
			}
		}
		for (final Stop stop : stops) {
			if (route == 0 || stop.routes.contains(route)) {
				label(context, view, font, stop, false);
			}
		}
	}

	private static void link(DrawContext context, View view, Link link, long route, boolean quiet) {
		final double x1 = view.x(link.from.x);
		final double y1 = view.y(link.from.z);
		final double x2 = view.x(link.to.x);
		final double y2 = view.y(link.to.z);
		if (Math.max(x1, x2) < view.left || Math.min(x1, x2) > view.left + view.width || Math.max(y1, y2) < view.top || Math.min(y1, y2) > view.top + view.height) {
			return;
		}
		final int length = (int) Math.ceil(Math.hypot(x2 - x1, y2 - y1));
		final int count = link.lines.size();
		final int each = count > 1 ? 2 : 3;
		final int start = -(count * each) / 2;
		context.getMatrices().push();
		context.getMatrices().translate(x1, y1, 0);
		context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(y2 - y1, x2 - x1)));
		final boolean faded = route == 0 ? quiet : link.lines.values().stream().noneMatch(routes -> routes.contains(route));
		context.fill(0, start - 1, length, start + count * each + 1, faded ? 0x60000000 : CASING);
		int at = start;
		for (final Map.Entry<Integer, Set<Long>> line : link.lines.entrySet()) {
			final boolean aside = route == 0 ? quiet : !line.getValue().contains(route);
			context.fill(0, at, length, at + each, aside ? AureliaChrome.fade(AureliaPalette.visible(line.getKey()), 0.35F) : AureliaPalette.visible(line.getKey()));
			at += each;
		}
		context.getMatrices().pop();
	}

	private void dot(DrawContext context, View view, boolean picture, Stop stop, boolean aside, boolean marked) {
		final int x = (int) Math.round(view.x(stop.x));
		final int y = (int) Math.round(view.y(stop.z));
		if (!view.shows(x, y, 8) || !picture && stop.size * view.scale >= AREA_FROM) {
			return;
		}
		dots.add(new int[]{x, y, 5});
		final int lines = stop.colours.size();
		if (marked) {
			disc(context, x, y, 6, CASING);
			disc(context, x, y, 5, AureliaPalette.TEXT);
			disc(context, x, y, 3, CASING);
			disc(context, x, y, 2, AureliaPalette.ACCENT_LIGHT);
		} else if (lines > 1) {
			disc(context, x, y, 5, CASING);
			disc(context, x, y, 4, aside ? AureliaPalette.TEXT_DISABLED : AureliaPalette.TEXT);
			disc(context, x, y, 2, CASING);
		} else if (lines == 1) {
			disc(context, x, y, 4, CASING);
			disc(context, x, y, 3, aside ? AureliaPalette.TEXT_DISABLED : AureliaPalette.TEXT);
			disc(context, x, y, 1, AureliaPalette.visible(stop.colours.iterator().next()));
		} else {
			disc(context, x, y, 3, CASING);
			disc(context, x, y, 2, AureliaPalette.TEXT_DIM);
		}
	}

	/** A small round dot, {@code 2 * radius} pixels wide, with its corners taken off. */
	private static void disc(DrawContext context, int x, int y, int radius, int colour) {
		final int cut = radius >= 5 ? 2 : radius >= 2 ? 1 : 0;
		context.fill(x - radius, y - radius + cut, x + radius, y + radius - cut, colour);
		context.fill(x - radius + cut, y - radius, x + radius - cut, y - radius + cut, colour);
		context.fill(x - radius + cut, y + radius - cut, x + radius - cut, y + radius, colour);
		if (cut == 2) {
			context.fill(x - radius + 1, y - radius + 1, x + radius - 1, y + radius - 1, colour);
		}
	}

	/** Writes a name where it covers no dot, no other name and no line: under the station, above it, beside it or at a corner. */
	private void label(DrawContext context, View view, TextRenderer font, Stop stop, boolean always) {
		if (stop.name.isEmpty() || labelCount == MAX_LABELS) {
			return;
		}
		final boolean dot = stop.size * view.scale < AREA_FROM;
		final int x = (int) Math.round(view.x(stop.x));
		final int y = (int) Math.round(view.y(stop.z));
		final int x1 = dot ? x - 5 : (int) Math.max(view.left, view.x(stop.area[0]));
		final int y1 = dot ? y - 5 : (int) Math.max(view.top, view.y(stop.area[1]));
		final int x2 = dot ? x + 5 : (int) Math.min(view.left + view.width - view.buttons, view.x(stop.area[2]));
		final int y2 = dot ? y + 5 : (int) Math.min(view.top + view.height, view.y(stop.area[3]));
		if (dot ? !view.shows(x, y, 0) : x1 >= x2 || y1 >= y2) {
			return;
		}
		final String name = always ? stop.name : font.trimToWidth(stop.name, 110);
		final String shown = name.length() < stop.name.length() ? name.stripTrailing() + "…" : name;
		final int width = font.getWidth(shown) + 4;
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
		if (best < 0 && !always) {
			return;
		}
		final int left = best >= 0 ? places[best][0] : Math.max(view.left + 1, Math.min(view.left + view.width - width - 1, middle));
		final int top = best >= 0 ? places[best][1] : Math.max(view.top + 1, Math.min(view.top + view.height - PLATE_HEIGHT - 1, y2 + 1));
		labels[labelCount * 4] = left;
		labels[labelCount * 4 + 1] = top;
		labels[labelCount * 4 + 2] = left + width;
		labels[labelCount * 4 + 3] = top + PLATE_HEIGHT;
		labelCount++;
		context.fill(left, top, left + width, top + PLATE_HEIGHT, always ? CASING : PLATE);
		context.drawText(font, shown, left + 2, top + 2, AureliaPalette.TEXT, false);
	}

	/** How many lines a name would cover at a place, or {@link Integer#MAX_VALUE} where it cannot stand. */
	private int crossed(View view, int left, int top, int width) {
		final int right = left + width;
		final int bottom = top + PLATE_HEIGHT;
		if (left < view.left + 1 || top < view.top + 1 || right > view.left + view.width - view.buttons - 1 || bottom > view.top + view.height - 1) {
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
			if (cuts(view.x(link.from.x), view.y(link.from.z), view.x(link.to.x), view.y(link.to.z), left - 2, top - 2, right + 2, bottom + 2)) {
				crossed++;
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
				final double away = Math.max(Math.abs(view.x(stop.x) - x), Math.abs(view.y(stop.z) - y));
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
			final double x1 = view.x(link.from.x);
			final double y1 = view.y(link.from.z);
			final double dx = view.x(link.to.x) - x1;
			final double dy = view.y(link.to.z) - y1;
			final double length = Math.hypot(dx, dy);
			if (length < 1) {
				continue;
			}
			final double along = ((x - x1) * dx + (y - y1) * dy) / length;
			final double side = ((y - y1) * dx - (x - x1) * dy) / length;
			final int count = link.lines.size();
			final int each = count > 1 ? 2 : 3;
			final double start = -(count * each) / 2;
			if (along >= 0 && along <= length && side >= start - 2 && side <= start + count * each + 2) {
				final int index = Math.max(0, Math.min(count - 1, (int) Math.floor((side - start) / each)));
				return new ArrayList<>(new ArrayList<>(link.lines.values()).get(index));
			}
		}
		return List.of();
	}
}
