package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.aurelia.client.FareQuoteClient;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.fare.DistanceFare;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fare zones at a glance: every station drawn where it stands, seen from above, coloured by its zone, with its name and
 * zones beside it, and how many stations each zone has. Zones are set on each station in MTR's station editor; this
 * screen only shows them. Kept plain; the layout may be restyled.
 */
public final class FareZonesScreen extends Screen {

	private static final int MARGIN = 10;
	private static final int TOP = 40;
	private static final int LEGEND_WIDTH = 120;
	private static final int[] COLOURS = {0xFF9E9E9E, 0xFF2E86DE, 0xFF27AE60, 0xFFF39C12, 0xFFC0392B, 0xFF8E44AD, 0xFF16A085, 0xFFD35400, 0xFF2C3E50, 0xFFE84393};

	private record Spot(String name, long zone1, long zone2, long zone3, double x, double z) {
	}

	private final List<Spot> spots = new ArrayList<>();
	private final Map<Long, Integer> perZone = new TreeMap<>();
	private int zoned;

	public FareZonesScreen() {
		super(Text.translatable("gui.aurelia.fare.zones_title"));
	}

	@Override
	protected void init() {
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
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close()).dimensions(width / 2 - 75, height - 26, 150, 20).build());
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 10, AureliaPalette.TEXT);
		final DistanceFare rules = FareQuoteClient.rules();
		final Text summary = zoned == 0
				? Text.translatable("gui.aurelia.fare.zones_none", spots.size())
				: Text.translatable("gui.aurelia.fare.zones_some", zoned, spots.size());
		context.drawCenteredTextWithShadow(textRenderer, summary, width / 2, 22, AureliaPalette.TEXT_DIM);
		if (spots.isEmpty()) {
			return;
		}
		final int mapLeft = MARGIN;
		final int mapRight = width - MARGIN - LEGEND_WIDTH - MARGIN;
		final int mapTop = TOP;
		final int mapBottom = height - 34;
		context.fill(mapLeft, mapTop, mapRight, mapBottom, 0x40000000);
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (final Spot spot : spots) {
			minX = Math.min(minX, spot.x);
			maxX = Math.max(maxX, spot.x);
			minZ = Math.min(minZ, spot.z);
			maxZ = Math.max(maxZ, spot.z);
		}
		final double scale = Math.min((mapRight - mapLeft - 80) / Math.max(1, maxX - minX), (mapBottom - mapTop - 20) / Math.max(1, maxZ - minZ));
		final Spot hovered = hovered(mouseX, mouseY, mapLeft, mapTop, minX, minZ, scale);
		for (final Spot spot : spots) {
			final int x = mapLeft + 10 + (int) Math.round((spot.x - minX) * scale);
			final int y = mapTop + 10 + (int) Math.round((spot.z - minZ) * scale);
			context.fill(x - 3, y - 3, x + 4, y + 4, colour(spot.zone1));
			if (spots.size() <= 40 || spot == hovered) {
				context.drawText(textRenderer, Text.translatable("gui.aurelia.fare.zones_station", spot.name, spot.zone1), x + 6, y - 4, AureliaPalette.TEXT, true);
			}
		}
		if (hovered != null) {
			context.drawTooltip(textRenderer, Text.translatable("gui.aurelia.fare.zones_hover", hovered.name, hovered.zone1, hovered.zone2, hovered.zone3), mouseX, mouseY);
		}
		int y = mapTop;
		final int legendX = width - MARGIN - LEGEND_WIDTH;
		for (final Map.Entry<Long, Integer> zone : perZone.entrySet()) {
			if (y > mapBottom - 10) {
				break;
			}
			context.fill(legendX, y + 1, legendX + 7, y + 8, colour(zone.getKey()));
			context.drawText(textRenderer, Text.translatable("gui.aurelia.fare.zones_legend", zone.getKey(), zone.getValue()), legendX + 11, y, AureliaPalette.TEXT, false);
			y += 11;
		}
		if (rules != null && y < mapBottom - 24) {
			context.drawText(textRenderer, Text.translatable("gui.aurelia.fare.zones_mode." + rules.mode().name().toLowerCase(java.util.Locale.ROOT)), legendX, y + 6, AureliaPalette.TEXT_DIM, false);
		}
	}

	private Spot hovered(int mouseX, int mouseY, int mapLeft, int mapTop, double minX, double minZ, double scale) {
		for (final Spot spot : spots) {
			final int x = mapLeft + 10 + (int) Math.round((spot.x - minX) * scale);
			final int y = mapTop + 10 + (int) Math.round((spot.z - minZ) * scale);
			if (Math.abs(mouseX - x) <= 4 && Math.abs(mouseY - y) <= 4) {
				return spot;
			}
		}
		return null;
	}

	private static int colour(long zone) {
		return COLOURS[(int) Math.floorMod(zone, (long) COLOURS.length)];
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
