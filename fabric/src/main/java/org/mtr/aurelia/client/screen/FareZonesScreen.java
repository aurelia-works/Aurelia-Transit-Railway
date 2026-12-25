package org.mtr.aurelia.client.screen;

import org.mtr.aurelia.client.map.MapView;
import org.mtr.aurelia.client.map.LineMap;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.FareQuoteClient;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.MapGround;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.fare.DistanceFare;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fare zones at a glance: every station drawn where it stands, seen from above, coloured by its zone, with its name and
 * zones beside it, and how many stations each zone has. Zones are set on each station in MTR's station editor; this
 * screen only shows them.
 */
public final class FareZonesScreen extends AureliaFrame {

	private static final int[] COLOURS = {0xFF9E9E9E, 0xFF2E86DE, 0xFF27AE60, 0xFFF39C12, 0xFFC0392B, 0xFF8E44AD, 0xFF16A085, 0xFFD35400, 0xFF2C3E50, 0xFFE84393};
	/** With more stations than this only the one under the pointer is named. */
	private static final int NAMED = 40;
	private static final int ROW = 20;

	private record Spot(String name, long zone1, long zone2, long zone3, double x, double z) {
	}

	private final List<Spot> spots = new ArrayList<>();
	private final Map<Long, Integer> perZone = new TreeMap<>();
	private int zoned;
	@Nullable
	private Spot hovered;
	/** The zone under the pointer in the legend: its stations stand out. */
	@Nullable
	private Long shown;

	public FareZonesScreen() {
		super(Text.translatable("gui.aurelia.fare.zones_title"), null);
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected void build() {
		spots.clear();
		perZone.clear();
		zoned = 0;
		for (final Station station : MtrBridge.dashboardData().stations) {
			final Position centre = station.getCenter();
			spots.add(new Spot(station.getName().replace('|', ' '), station.getZone1(), station.getZone2(), station.getZone3(), centre.getX(), centre.getZ()));
			perZone.merge(station.getZone1(), 1, Integer::sum);
			if (DistanceFare.zonesSet(station.getZone1(), station.getZone2(), station.getZone3())) {
				zoned++;
			}
		}
	}

	@Override
	protected Text hint() {
		if (hovered != null) {
			return Text.translatable("gui.aurelia.fare.zones_hover", hovered.name, hovered.zone1, hovered.zone2, hovered.zone3);
		}
		final Text summary = Text.translatable(zoned == 0 ? "gui.aurelia.fare.zones_none" : "gui.aurelia.fare.zones_some", zoned == 0 ? spots.size() : zoned, spots.size());
		final DistanceFare rules = FareQuoteClient.rules();
		return rules == null || zoned == 0 ? summary : summary.copy().append(" ").append(Text.translatable("gui.aurelia.fare.zones_mode." + rules.mode().name().toLowerCase(Locale.ROOT)));
	}

	/** The legend down the right side, the stations in what is left. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		hovered = null;
		if (spots.isEmpty()) {
			AureliaChrome.wrapped(context, textRenderer, Text.translatable("gui.aurelia.fare.zones_empty"), body.x() + body.w() / 2, body.y() + body.h() / 3, body.w() - 16, true, AureliaPalette.TEXT_DIM);
			return;
		}
		final int row = perZone.size() * ROW <= body.h() ? ROW : 12;
		int legendWidth = 0;
		for (final Map.Entry<Long, Integer> zone : perZone.entrySet()) {
			legendWidth = Math.max(legendWidth, row + 6 + textRenderer.getWidth(legend(zone, row)));
		}
		legendWidth = Math.min(legendWidth, body.w() / 2);
		final int at = (mouseY - body.y()) / row;
		shown = mouseX >= body.right() - legendWidth && mouseX < body.right() && mouseY >= body.y() && at < perZone.size() ? List.copyOf(perZone.keySet()).get(at) : null;
		final int mapRight = body.right() - legendWidth - 8;
		context.fill(body.x(), body.y(), mapRight, body.bottom(), AureliaPalette.FIELD);
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (final Spot spot : spots) {
			minX = Math.min(minX, spot.x);
			maxX = Math.max(maxX, spot.x);
			minZ = Math.min(minZ, spot.z);
			maxZ = Math.max(maxZ, spot.z);
		}
		final int mapWidth = mapRight - body.x();
		final double scale = Math.min((mapWidth - 40) / Math.max(1, maxX - minX), (body.h() - 24) / Math.max(1, maxZ - minZ));
		final double left = body.x() + (mapWidth - (maxX - minX) * scale) / 2 - minX * scale;
		final double top = body.y() + (body.h() - (maxZ - minZ) * scale) / 2 - minZ * scale;
		final LineMap.View view = new LineMap.View(body.x(), body.y(), mapWidth, body.h(), (body.x() + mapWidth / 2.0 - left) / scale, (body.y() + body.h() / 2.0 - top) / scale, scale);
		context.enableScissor(body.x(), body.y(), mapRight, body.bottom());
		MapView.sheet(context, view);
		MapGround.draw(context, body.x(), body.y(), mapWidth, body.h(), (body.x() + mapWidth / 2.0 - left) / scale, (body.y() + body.h() / 2.0 - top) / scale, scale);
		MapView.wash(context, view);
		for (final Spot spot : spots) {
			if (Math.abs(mouseX - (int) Math.round(left + spot.x * scale)) <= 4 && Math.abs(mouseY - (int) Math.round(top + spot.z * scale)) <= 4) {
				hovered = spot;
			}
		}
		for (final Spot spot : spots) {
			final int x = (int) Math.round(left + spot.x * scale);
			final int y = (int) Math.round(top + spot.z * scale);
			final boolean quiet = shown != null && spot.zone1 != shown;
			final int size = spot == hovered || shown != null && !quiet ? 5 : 4;
			AureliaChrome.smooth(context, x - size - 1, y - size - 1, 2 * size + 2, 2 * size + 2, size + 1, quiet ? AureliaPalette.INK_DIM : AureliaPalette.INK);
			AureliaChrome.smooth(context, x - size + 1, y - size + 1, 2 * size - 2, 2 * size - 2, size - 1, quiet ? AureliaPalette.PAPER : colour(spot.zone1));
		}
		drawNames(context, mapRight, left, top, scale);
		context.disableScissor();
		int y = body.y();
		for (final Map.Entry<Long, Integer> zone : perZone.entrySet()) {
			if (y + row > body.bottom()) {
				break;
			}
			final boolean pointed = zone.getKey().equals(shown);
			AureliaChrome.smooth(context, mapRight + 8, y, row - 2, row - 2, 3, colour(zone.getKey()));
			if (pointed) {
				AureliaChrome.roundedFrame(context, mapRight + 7, y - 1, row, row, 4, AureliaPalette.ACCENT);
			}
			final String number = Long.toString(zone.getKey());
			if (row == ROW) {
				context.drawText(textRenderer, number, mapRight + 7 + (row - textRenderer.getWidth(number)) / 2 + 1, y + 6, 0xFFFFFFFF, true);
			}
			context.drawText(textRenderer, textRenderer.trimToWidth(legend(zone, row).getString(), legendWidth - row - 2), mapRight + 10 + row, y + (row - 9) / 2, pointed ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			y += row;
		}
	}

	/** The pointed-at station's name always; the others only where they cover no name already there. */
	private void drawNames(DrawContext context, int mapRight, double left, double top, double scale) {
		final List<Box> taken = new ArrayList<>();
		final List<Spot> named = new ArrayList<>(spots.size() <= NAMED ? spots : List.of());
		if (hovered != null) {
			named.remove(hovered);
			named.add(0, hovered);
		}
		for (final Spot spot : named) {
			final int x = (int) Math.round(left + spot.x * scale);
			final int y = (int) Math.round(top + spot.z * scale);
			final Text zone = Text.translatable("gui.aurelia.fare.zones_station", "", spot.zone1);
			// under half the map, so it fits on one side of its station wherever that stands
			final int room = (mapRight - body.x()) / 2 - 6 - textRenderer.getWidth(zone);
			final String label = (textRenderer.getWidth(spot.name) <= room ? spot.name : textRenderer.trimToWidth(spot.name, room - textRenderer.getWidth("…")) + "…") + zone.getString();
			final int width = textRenderer.getWidth(label);
			// right of its station, or else left of it, or else a line lower or higher
			for (int place = 0; place < 6; place++) {
				final int at = place % 2 == 0 ? x + 6 : x - 6 - width;
				final int middle = y + new int[]{0, 10, -10}[place / 2];
				final Box box = new Box(at, middle - 5, width, 10);
				if (box.y() >= body.y() && box.bottom() <= body.bottom() && at >= body.x() && box.right() <= mapRight && taken.stream().noneMatch(other -> box.x() < other.right() && other.x() < box.right() && box.y() < other.bottom() && other.y() < box.bottom())) {
					context.drawText(textRenderer, label, at, middle - 4, AureliaPalette.INK, false);
					taken.add(box);
					break;
				}
			}
		}
	}

	/** The number is on the colour when the row is high enough for it. */
	private static Text legend(Map.Entry<Long, Integer> zone, int row) {
		return row == ROW ? Text.translatable(zone.getValue() == 1 ? "gui.aurelia.fare.zones_one" : "gui.aurelia.fare.zones_count", zone.getValue()) : Text.translatable("gui.aurelia.fare.zones_legend", zone.getKey(), zone.getValue());
	}

	private static int colour(long zone) {
		return COLOURS[(int) Math.floorMod(zone, (long) COLOURS.length)];
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
