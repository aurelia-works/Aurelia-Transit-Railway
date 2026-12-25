package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.map.MapCamera;
import org.mtr.core.tool.Vector;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.packet.PacketFetchNetworkData;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Draws a map view into a screen rectangle: the explored ground, then the rails, stations and trains the Map tab
 * switches on, then the player's home and landmark pins, then the player. Every map screen draws through here, so they all agree.
 */
public final class MapView {

	/** How much of the paper lies over the ground: just enough for the lines and names to stand out from the real land. */
	private static final float WASH = 0.3F;
	/** From this zoom in the ground itself is looked at, so the paper thins out. */
	private static final double CLEAR_FROM = 0.5;
	private static final int PLATFORM = AureliaPalette.INK;
	private static final int SIDING = 0xFF9AA0A6;
	private static final int BOAT = 0xFF4AA3DF;
	private static final int RUNWAY = 0xFF6B7078;
	private static final int OUTLINE = AureliaPalette.PAPER;
	/** Station names show from this zoom in. */
	private static final double LABEL_SCALE = 0.5;
	/** From this zoom in the track itself shows where the lines go, so the coloured lines make way for it. */
	private static final double TRACK_SCALE = 1;
	/** Trains carry their number from this zoom in; further out they are dots. */
	private static final double NUMBER_SCALE = 0.1;
	private static final LineMap LINES = new LineMap();
	private static final long LINES_MILLIS = 2000;
	private static long linesAt = Long.MIN_VALUE / 2;

	private MapView() {
	}

	/** @param station the station to mark, or 0; {@code mouseX, mouseY} show the name of the one under the pointer */
	public static void draw(DrawContext context, int left, int top, int width, int height, int covered, MapCamera camera, long station, boolean names, double mouseX, double mouseY) {
		LiveNetwork.ask();
		final SeenNetwork network = MapClient.network();
		final MinecraftClient client = MinecraftClient.getInstance();
		context.enableScissor(left, top, left + width, top + height);
		final LineMap.View view = new LineMap.View(left, top, width, height, camera.centerX(), camera.centerZ(), camera.scale(), covered, MapButton.SIZE + 6);
		sheet(context, view);
		MapGround.draw(context, left, top, width, height, camera.centerX(), camera.centerZ(), camera.scale());
		wash(context, view);
		final boolean lines = MapSettings.lines() && camera.scale() < TRACK_SCALE && readLines();
		if (network != null) {
			if (MapSettings.stations()) {
				drawStations(context, AureliaFont.ui(), network, left, top, width, height, camera, false);
			}
			if (MapSettings.rails()) {
				drawRails(context, network, left, top, width, height, camera, 2);
			}
			if (names && MapSettings.stations() && !lines && camera.scale() >= LABEL_SCALE) {
				// after the rails, and above the middle, where the track usually runs
				drawStations(context, AureliaFont.ui(), network, left, top, width, height, camera, true);
			}
			if (lines) {
				LINES.draw(context, view, 0, station, mouseX, mouseY, names && MapSettings.stations() ? LineMap.Detail.FULL : LineMap.Detail.PICTURE);
			}
			if (MapSettings.stations() && MapSettings.busy()) {
				drawBusy(context, AureliaFont.ui(), network, left, top, width, height, camera);
			}
		}
		if (MapSettings.trains()) {
			drawTrains(context, left, top, width, height, camera, 4);
		}
		MapPinLayer.draw(context, left, top, width, height, camera.centerX(), camera.centerZ(), camera.scale());
		if (client.player != null) {
			drawPlayer(context, client.player, camera, left, top, width, height);
		}
		context.disableScissor();
	}

	/** Lays the paper thinly over the ground that is already drawn. */
	public static void wash(DrawContext context, LineMap.View view) {
		final double close = Math.max(0, Math.min(1, Math.log(view.scale() / CLEAR_FROM) / Math.log(8)));
		context.fill(view.left(), view.top(), view.left() + view.width(), view.top() + view.height(), AureliaChrome.fade(AureliaPalette.PAPER, (float) (WASH * (1 - close))));
	}

	/** The empty map: a sheet of squares, so a map nobody has walked yet still shows its size and moves under the hand. */
	public static void sheet(DrawContext context, LineMap.View view) {
		final int right = view.left() + view.width();
		final int bottom = view.top() + view.height();
		context.fill(view.left(), view.top(), right, bottom, AureliaPalette.PAPER);
		final double step = Math.pow(2, Math.ceil(Math.log(40 / view.scale()) / Math.log(2)));
		for (double x = Math.ceil((view.centerX() - view.width() / 2.0 / view.scale()) / step) * step; view.x(x) < right; x += step) {
			final int at = (int) Math.round(view.x(x));
			context.fill(at, view.top(), at + 1, bottom, AureliaPalette.PAPER_GRID);
		}
		for (double z = Math.ceil((view.centerZ() - view.height() / 2.0 / view.scale()) / step) * step; view.y(z) < bottom; z += step) {
			final int at = (int) Math.round(view.y(z));
			context.fill(view.left(), at, right, at + 1, AureliaPalette.PAPER_GRID);
		}
	}

	/** The whole railway as {@code minX, minZ, maxX, maxZ}, or null while there is none. */
	@Nullable
	static double[] network() {
		return readLines() ? LINES.bounds() : null;
	}

	/** The lines from the network the server sent, read again every two seconds; false while there are none. */
	private static boolean readLines() {
		if (AureliaMotion.now() - linesAt > LINES_MILLIS) {
			linesAt = AureliaMotion.now();
			PacketFetchNetworkData.ensureLoaded();
			LINES.read(MinecraftClientData.getDashboardInstance(), null);
		}
		return !LINES.isEmpty();
	}

	private static void drawRails(DrawContext context, SeenNetwork network, int left, int top, int width, int height, MapCamera camera, int thickness) {
		final int track = MapSettings.railColor();
		final double viewMinX = camera.worldX(left, left, width) - 2;
		final double viewMaxX = camera.worldX(left + width, left, width) + 2;
		final double viewMinZ = camera.worldZ(top, top, height) - 2;
		final double viewMaxZ = camera.worldZ(top + height, top, height) + 2;
		for (final SeenNetwork.Line line : network.rails()) {
			if (line.points().length < 4 || line.maxX() < viewMinX || line.minX() > viewMaxX || line.maxZ() < viewMinZ || line.minZ() > viewMaxZ) {
				continue;
			}
			final int color = switch (line.kind()) {
				case PLATFORM -> PLATFORM;
				case SIDING -> SIDING;
				case BOAT -> BOAT;
				case RUNWAY -> RUNWAY;
				default -> track;
			};
			final float[] points = line.points();
			double lastX = camera.screenX(points[0], left, width);
			double lastY = camera.screenY(points[1], top, height);
			for (int i = 2; i + 1 < points.length; i += 2) {
				final double x = camera.screenX(points[i], left, width);
				final double y = camera.screenY(points[i + 1], top, height);
				if (inView(lastX, lastY, left, top, width, height) || inView(x, y, left, top, width, height)) {
					segment(context, lastX, lastY, x, y, thickness, color);
				}
				lastX = x;
				lastY = y;
			}
		}
	}

	private static void drawStations(DrawContext context, TextRenderer text, SeenNetwork network, int left, int top, int width, int height, MapCamera camera, boolean names) {
		final Map<Box, String> written = new LinkedHashMap<>();
		for (final SeenNetwork.Area area : network.stations()) {
			final int x1 = (int) Math.floor(camera.screenX(area.minX(), left, width));
			final int y1 = (int) Math.floor(camera.screenY(area.minZ(), top, height));
			final int x2 = (int) Math.ceil(camera.screenX(area.maxX() + 1, left, width));
			final int y2 = (int) Math.ceil(camera.screenY(area.maxZ() + 1, top, height));
			if (x2 < left || y2 < top || x1 > left + width || y1 > top + height) {
				continue;
			}
			if (names) {
				final String name = area.name().split("\\|", 2)[0];
				final int w = text.getWidth(name) + 6;
				Box plate = new Box((x1 + x2 - w) / 2, Math.max(y1, (y1 + y2) / 2 - 12) - 2, w, 12);
				// up past the names of stations that share the place; the same name there once is enough
				Box other = under(written, plate);
				while (other != null && !name.equals(written.get(other))) {
					plate = new Box(plate.x(), other.y() - 13, w, 12);
					other = under(written, plate);
				}
				if (other != null) {
					continue;
				}
				written.put(plate, name);
				final int nameY = plate.y() + 2;
				AureliaChrome.smooth(context, plate.x(), plate.y(), w, 12, 3, AureliaChrome.fade(AureliaPalette.PAPER, 0.8F));
				context.drawText(text, name, (x1 + x2 - w) / 2 + 3, nameY, AureliaPalette.INK, false);
			} else {
				context.fill(x1, y1, Math.max(x1 + 2, x2), Math.max(y1 + 2, y2), 0x60000000 | area.color() & 0xFFFFFF);
			}
		}
	}

	@Nullable
	private static Box under(Map<Box, String> written, Box plate) {
		for (final Box other : written.keySet()) {
			if (plate.x() < other.right() && plate.right() > other.x() && plate.y() < other.bottom() && plate.bottom() > other.y()) {
				return other;
			}
		}
		return null;
	}

	/**
	 * A three-bar meter and "Quiet", "Busy" or "Packed" under each station's name; zoomed out, a dot in the colour of the
	 * level at the station's corner.
	 */
	private static void drawBusy(DrawContext context, TextRenderer text, SeenNetwork network, int left, int top, int width, int height, MapCamera camera) {
		final Map<Long, BusyMeter.Level> levels = BusyMeter.levels();
		if (levels.isEmpty()) {
			return;
		}
		final boolean labels = camera.scale() >= LABEL_SCALE;
		network.stationsById().forEach((id, area) -> {
			final BusyMeter.Level level = levels.get(id);
			if (level == null) {
				return;
			}
			final int x1 = (int) Math.floor(camera.screenX(area.minX(), left, width));
			final int y1 = (int) Math.floor(camera.screenY(area.minZ(), top, height));
			final int x2 = (int) Math.ceil(camera.screenX(area.maxX() + 1, left, width));
			final int y2 = (int) Math.ceil(camera.screenY(area.maxZ() + 1, top, height));
			if (x2 < left || y2 < top || x1 > left + width || y1 > top + height) {
				return;
			}
			if (labels) {
				final String word = Text.translatable(level.key).getString();
				final int pillWidth = text.getWidth(word) + 20;
				final int pillX = (x1 + x2) / 2 - pillWidth / 2;
				final int pillY = Math.max(y1, (y1 + y2) / 2 - 4) + 11;
				AureliaChrome.smooth(context, pillX, pillY, pillWidth, 12, 3, AureliaPalette.INK);
				for (int bar = 0; bar < 3; bar++) {
					final int barHeight = 3 + bar * 2;
					context.fill(pillX + 4 + bar * 3, pillY + 9 - barHeight, pillX + 6 + bar * 3, pillY + 9, bar < level.bars ? level.color : 0x50FFFFFF);
				}
				context.drawText(text, word, pillX + 16, pillY + 2, 0xFFFFFFFF, false);
			} else {
				final int size = 4;
				final int dotX = Math.max(x1, Math.min(x2, x1 + (x2 - x1) * 3 / 4));
				context.fill(dotX - size / 2 - 1, y1 - size / 2 - 1, dotX - size / 2 + size + 1, y1 - size / 2 + size + 1, OUTLINE);
				context.fill(dotX - size / 2, y1 - size / 2, dotX - size / 2 + size, y1 - size / 2 + size, level.color);
			}
		});
	}

	/** A train as on AureliaMap: a pill in the colour of its line with its number, ringed in white, or in grey while it stands. */
	private static void pill(DrawContext context, int left, int top, int width, int height, MapCamera camera, LiveNetwork.Train train) {
		final int x = (int) Math.round(camera.screenX(train.x(), left, width));
		final int y = (int) Math.round(camera.screenY(train.z(), top, height));
		if (!inView(x, y, left, top, width, height)) {
			return;
		}
		final TextRenderer font = AureliaFont.strong();
		final boolean named = !train.number.isEmpty() && train.number.length() <= 5 && camera.scale() >= NUMBER_SCALE;
		final int w = named ? Math.max(11, font.getWidth(train.number) + 6) : 6;
		final int h = named ? 11 : 6;
		final int x1 = x - w / 2;
		final int y1 = y - h / 2;
		context.getMatrices().push();
		// over the names of the stations
		context.getMatrices().translate(0, 0, 0.5F);
		AureliaChrome.smooth(context, x1 - 2, y1 - 2, w + 4, h + 4, h / 2 + 2, AureliaPalette.INK);
		AureliaChrome.smooth(context, x1 - 1, y1 - 1, w + 2, h + 2, h / 2 + 1, train.moving ? 0xFFFFFFFF : SIDING);
		AureliaChrome.smooth(context, x1, y1, w, h, h / 2, train.colour);
		if (named) {
			final boolean light = (train.colour >> 16 & 0xFF) * 0.3 + (train.colour >> 8 & 0xFF) * 0.59 + (train.colour & 0xFF) * 0.11 > 150;
			context.drawText(font, train.number, x - font.getWidth(train.number) / 2, y1 + 2, light ? AureliaPalette.INK : 0xFFFFFFFF, false);
		}
		context.getMatrices().pop();
	}

	/** Every train of the dimension where the server tells of them, else those near the player. */
	public static void drawTrains(DrawContext context, int left, int top, int width, int height, MapCamera camera, int size) {
		final Collection<LiveNetwork.Train> trains = LiveNetwork.trains();
		if (trains != null) {
			trains.forEach(train -> pill(context, left, top, width, height, camera, train));
			return;
		}
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			final Vector head = vehicle.getHeadPosition();
			if (head == null) {
				continue;
			}
			final int x = (int) Math.round(camera.screenX(head.x, left, width));
			final int y = (int) Math.round(camera.screenY(head.z, top, height));
			if (!inView(x, y, left, top, width, height)) {
				continue;
			}
			final int routeColor = vehicle.vehicleExtraData.getThisRouteColor() & 0xFFFFFF;
			AureliaChrome.smooth(context, x - size / 2 - 2, y - size / 2 - 2, size + 4, size + 4, 3, OUTLINE);
			AureliaChrome.smooth(context, x - size / 2 - 1, y - size / 2 - 1, size + 2, size + 2, 2, AureliaPalette.INK);
			AureliaChrome.smooth(context, x - size / 2, y - size / 2, size, size, 1, 0xFF000000 | (routeColor == 0 ? 0xFFFFFF : routeColor));
		}
	}

	/** An arrow pointing where the player looks; north is up. */
	public static void drawPlayer(DrawContext context, ClientPlayerEntity player, MapCamera camera, int left, int top, int width, int height) {
		final double x = camera.screenX(player.getX(), left, width);
		final double y = camera.screenY(player.getZ(), top, height);
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(player.getYaw() - 180));
		for (int row = 0; row < 6; row++) {
			final int half = row / 2 + 1;
			context.fill(-half - 1, row - 4, half + 1, row - 3, OUTLINE);
		}
		for (int row = 0; row < 5; row++) {
			final int half = row / 2;
			context.fill(-half, row - 3, half + 1, row - 2, AureliaPalette.INK);
		}
		context.getMatrices().pop();
	}

	private static void segment(DrawContext context, double x1, double y1, double x2, double y2, int thickness, int color) {
		final double length = Math.hypot(x2 - x1, y2 - y1);
		final int steps = Math.max(1, (int) Math.ceil(length / Math.max(1, thickness * 0.75)));
		final int half = thickness / 2;
		for (int i = 0; i <= steps; i++) {
			final int x = (int) Math.round(x1 + (x2 - x1) * i / steps);
			final int y = (int) Math.round(y1 + (y2 - y1) * i / steps);
			context.fill(x - half, y - half, x - half + thickness, y - half + thickness, color);
		}
	}

	private static boolean inView(double x, double y, int left, int top, int width, int height) {
		return x >= left - 8 && y >= top - 8 && x <= left + width + 8 && y <= top + height + 8;
	}
}
