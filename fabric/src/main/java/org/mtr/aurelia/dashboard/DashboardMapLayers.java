package org.mtr.aurelia.dashboard;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.RotationAxis;
import org.mtr.aurelia.client.map.MapGround;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.ServerTiles;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;
import org.mtr.mod.client.MinecraftClientData;

import java.util.List;

/**
 * What ATR adds to MTR's dashboard map ({@code WidgetMap}), drawn through {@code DashboardMapMixin}: the explored ground
 * of the whole world under MTR's overlays, in place of MTR's picture of the loaded chunks only; and, zoomed out, a dot and
 * a name for each station too small on screen for MTR to name, so stations far away can still be found; and the
 * player's home and landmark pins, which a right-click on the map sets and removes.
 */
public final class DashboardMapLayers {

	/** A station narrower than this on screen gets a dot; MTR's own rectangle is too small to see. */
	private static final int DOT_BELOW = 6;
	/** MTR names a station once it is this wide on screen ({@code WidgetMap.canDrawAreaText}). */
	private static final int MTR_LABEL_WIDTH = 80;
	private static final int MAX_LABELS = 64;
	private static final int OUTLINE = 0xFF000000;
	private static final int LINE = 9;
	/** Screen boxes of the names drawn this frame, four ints each, so names never overlap. */
	private static final int[] LABELS = new int[MAX_LABELS * 4];

	private DashboardMapLayers() {
	}

	public static void ground(DrawContext context, int left, int top, int width, int height, double centerX, double centerZ, double scale) {
		context.enableScissor(left, top, left + width, top + height);
		MapGround.draw(context, left, top, width, height, centerX, centerZ, scale);
		ServerTiles.askInView(width, height, centerX, centerZ, scale);
		context.disableScissor();
	}

	public static void farStations(DrawContext context, int left, int top, int width, int height, double centerX, double centerZ, double scale) {
		final TextRenderer text = MinecraftClient.getInstance().textRenderer;
		int labels = 0;
		context.enableScissor(left, top, left + width, top + height);
		for (final Station station : MinecraftClientData.getDashboardInstance().stations) {
			if (!AreaBase.validCorners(station)) {
				continue;
			}
			final double screenSize = Math.max(station.getMaxX() - station.getMinX(), station.getMaxZ() - station.getMinZ()) * scale;
			if (screenSize >= MTR_LABEL_WIDTH) {
				continue;
			}
			final int x = (int) Math.round(left + width / 2.0 + ((station.getMinX() + station.getMaxX()) / 2.0 - centerX) * scale);
			final int y = (int) Math.round(top + height / 2.0 + ((station.getMinZ() + station.getMaxZ()) / 2.0 - centerZ) * scale);
			if (x < left - MTR_LABEL_WIDTH || x > left + width + MTR_LABEL_WIDTH || y < top - 8 || y > top + height + 8) {
				continue;
			}
			if (screenSize < DOT_BELOW) {
				context.fill(x - 3, y - 3, x + 3, y + 3, OUTLINE);
				context.fill(x - 2, y - 2, x + 2, y + 2, 0xFF000000 | station.getColor());
			}
			if (labels < MAX_LABELS) {
				final String name = firstLanguage(station.getName());
				final int labelWidth = text.getWidth(name);
				final int labelX = x - labelWidth / 2;
				final int labelY = y + 4;
				if (!overlaps(labels, labelX, labelY, labelWidth)) {
					LABELS[labels * 4] = labelX;
					LABELS[labels * 4 + 1] = labelY;
					LABELS[labels * 4 + 2] = labelX + labelWidth;
					LABELS[labels * 4 + 3] = labelY + LINE;
					labels++;
					context.drawTextWithShadow(text, name, labelX, labelY, 0xFFFFFFFF);
				}
			}
		}
		context.disableScissor();
	}

	/** Marks what is picked in the list: a frame round a station or depot, or a line through a route's stops. */
	public static void picked(DrawContext context, int left, int top, int width, int height, double centerX, double centerZ, double scale) {
		final NameColorDataBase picked = NetworkPanel.onMap();
		if (picked == null) {
			return;
		}
		final double midX = left + width / 2.0 - centerX * scale;
		final double midY = top + height / 2.0 - centerZ * scale;
		context.enableScissor(left, top, left + width, top + height);
		if (picked instanceof AreaBase<?, ?> area && AreaBase.validCorners(area)) {
			final int x = (int) Math.floor(midX + area.getMinX() * scale);
			final int y = (int) Math.floor(midY + area.getMinZ() * scale);
			final int w = Math.max(6, (int) Math.ceil((area.getMaxX() - area.getMinX()) * scale));
			final int h = Math.max(6, (int) Math.ceil((area.getMaxZ() - area.getMinZ()) * scale));
			AureliaChrome.frame(context, x - 2, y - 2, w + 4, h + 4, OUTLINE);
			AureliaChrome.frame(context, x - 1, y - 1, w + 2, h + 2, 0xFFFFFFFF);
		} else if (picked instanceof Route route) {
			final List<Position> stops = NetworkPanel.stops(route);
			final int colour = 0xFF000000 | route.getColor();
			for (int i = 1; i < stops.size(); i++) {
				line(context, midX + (stops.get(i - 1).getX() + 0.5) * scale, midY + (stops.get(i - 1).getZ() + 0.5) * scale, midX + (stops.get(i).getX() + 0.5) * scale, midY + (stops.get(i).getZ() + 0.5) * scale, colour);
			}
			for (final Position stop : stops) {
				final int x = (int) Math.round(midX + (stop.getX() + 0.5) * scale);
				final int y = (int) Math.round(midY + (stop.getZ() + 0.5) * scale);
				context.fill(x - 4, y - 4, x + 4, y + 4, OUTLINE);
				context.fill(x - 3, y - 3, x + 3, y + 3, 0xFFFFFFFF);
			}
		}
		context.disableScissor();
	}

	private static void line(DrawContext context, double x1, double y1, double x2, double y2, int colour) {
		context.getMatrices().push();
		context.getMatrices().translate(x1, y1, 0);
		context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(y2 - y1, x2 - x1)));
		final int length = (int) Math.ceil(Math.hypot(x2 - x1, y2 - y1));
		context.fill(0, -2, length, 2, OUTLINE);
		context.fill(0, -1, length, 1, colour);
		context.getMatrices().pop();
	}

	/** The player's home and landmark pins, over everything MTR draws. */
	public static void pins(DrawContext context, int left, int top, int width, int height, double centerX, double centerZ, double scale) {
		context.enableScissor(left, top, left + width, top + height);
		MapPinLayer.draw(context, left, top, width, height, centerX, centerZ, scale);
		context.disableScissor();
	}

	/** MTR writes a name in several languages as {@code first|second}; the first part is enough for a map label. */
	private static String firstLanguage(String name) {
		final int bar = name.indexOf('|');
		return bar < 0 ? name : name.substring(0, bar);
	}

	private static boolean overlaps(int labels, int x, int y, int width) {
		for (int i = 0; i < labels; i++) {
			if (x < LABELS[i * 4 + 2] + 2 && x + width + 2 > LABELS[i * 4] && y < LABELS[i * 4 + 3] && y + LINE > LABELS[i * 4 + 1]) {
				return true;
			}
		}
		return false;
	}
}
