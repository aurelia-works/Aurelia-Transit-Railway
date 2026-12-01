package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;

import javax.annotation.Nullable;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The panel's first page: a greeting with the player's name and the time, then one tile per part of ATR in a grid.
 * This class only lays out and draws; the panel screen owns the widgets and what a tile opens.
 */
public final class PanelHome {

	/** Space at the top for the greeting. */
	public static final int GREETING = 40;
	/** Space at the bottom for the Done button. */
	public static final int FOOTER = 28;
	private static final int MARGIN = 12;
	private static final int GAP = 6;
	private static final int MAX_TILE_WIDTH = 150;
	private static final int MAX_TILE_HEIGHT = 96;
	private static final int TILE_RADIUS = 4;
	private static final int APP = 20;

	private PanelHome() {
	}

	/**
	 * What a tile shows. {@code master}: the section's own on/off switch, or null when it has none, then
	 * {@code status} (a short count) sits in its place. {@code canSwitch}: false greys the switch (server settings
	 * for operators only).
	 */
	public record Tile(String id, String[] icon, int color, @Nullable Master master, @Nullable Supplier<Text> status) {
	}

	public record Master(BooleanSupplier get, Runnable flip, BooleanSupplier canSwitch) {
	}

	public record Rect(int x, int y, int w, int h) {
		public boolean contains(double px, double py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}

		public int centerX() {
			return x + w / 2;
		}

		public int centerY() {
			return y + h / 2;
		}
	}

	/** Four columns (two when the window is narrow), centred, every tile the same size. */
	public static Rect[] layout(int width, int height, int count) {
		final int columns = width >= 300 ? 4 : 2;
		final int rows = (count + columns - 1) / columns;
		final int tileW = Math.min(MAX_TILE_WIDTH, (width - 2 * MARGIN - (columns - 1) * GAP) / columns);
		final int tileH = Math.max(40, Math.min(MAX_TILE_HEIGHT, (height - GREETING - FOOTER - (rows - 1) * GAP) / rows));
		final int gridW = columns * tileW + (columns - 1) * GAP;
		final int gridH = rows * tileH + (rows - 1) * GAP;
		final int left = (width - gridW) / 2;
		final int top = GREETING + Math.max(0, (height - GREETING - FOOTER - gridH) / 2);
		final Rect[] rects = new Rect[count];
		for (int i = 0; i < count; i++) {
			rects[i] = new Rect(left + (i % columns) * (tileW + GAP), top + (i / columns) * (tileH + GAP), tileW, tileH);
		}
		return rects;
	}

	/** Where a tile's switch sits, bottom left. */
	public static Rect switchRect(Rect tile) {
		return new Rect(tile.x() + 8, tile.y() + tile.h() - 8 - 10, 18, 10);
	}

	/** "Good evening, Jah" on the left, the clock on the right with which clock it is under it. */
	public static void drawGreeting(DrawContext context, TextRenderer textRenderer, MinecraftClient client, int width) {
		final int minutes = minutesOfDay(client);
		final String name = client.player != null ? client.player.getGameProfile().getName() : client.getSession().getUsername();
		final Text greeting = Text.translatable("gui.aurelia.panel.greeting." + partOfDay(minutes), name);
		final Text clock = Text.literal(String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60));
		final Text clockName = Text.translatable(PanelSettings.realClock() || client.world == null ? "gui.aurelia.panel.clock.real" : "gui.aurelia.panel.clock.minecraft");
		final int clockW = textRenderer.getWidth(clock) * 2;
		final boolean big = textRenderer.getWidth(greeting) * 2 + clockW + 3 * MARGIN <= width;
		final int left = layoutLeft(width);
		final int right = width - left;
		if (big) {
			drawScaled(context, textRenderer, greeting, left, 9, 2, AureliaPalette.TEXT);
			drawScaled(context, textRenderer, clock, right - clockW, 9, 2, AureliaPalette.TEXT);
		} else {
			context.drawTextWithShadow(textRenderer, greeting, left, 12, AureliaPalette.TEXT);
			context.drawTextWithShadow(textRenderer, clock, right - textRenderer.getWidth(clock), 12, AureliaPalette.TEXT);
		}
		context.drawTextWithShadow(textRenderer, Text.translatable("gui.aurelia.panel.title"), left, big ? 27 : 23, AureliaPalette.TEXT_DIM);
		context.drawTextWithShadow(textRenderer, clockName, right - textRenderer.getWidth(clockName), big ? 27 : 23, AureliaPalette.TEXT_DIM);
	}

	/** The grid's left edge, so the greeting lines up with the tiles. */
	private static int layoutLeft(int width) {
		final Rect first = layout(width, 240, 8)[0];
		return Math.max(MARGIN, first.x());
	}

	/** Minutes since midnight: the world's time of day (tick 0 is 06:00), or the computer's clock. */
	public static int minutesOfDay(MinecraftClient client) {
		if (PanelSettings.realClock() || client.world == null) {
			final LocalTime now = LocalTime.now();
			return now.getHour() * 60 + now.getMinute();
		}
		final long ticks = Math.floorMod(client.world.getTimeOfDay(), 24000L);
		return (int) ((ticks * 60 / 1000 + 6 * 60) % (24 * 60));
	}

	static String partOfDay(int minutes) {
		final int hour = minutes / 60;
		return hour >= 5 && hour < 12 ? "morning" : hour >= 12 && hour < 18 ? "afternoon" : hour >= 18 && hour < 22 ? "evening" : "night";
	}

	/**
	 * One tile: an app-style icon, the name, one plain line (two when there is room), and at the foot the switch or a
	 * short status on the left and the cog on the right. Hover lifts the tile and lights its edge.
	 */
	public static void drawTile(DrawContext context, TextRenderer textRenderer, Tile tile, Rect r, boolean hovered, boolean focused, float knob) {
		AureliaChrome.rounded(context, r.x(), r.y(), r.w(), r.h(), TILE_RADIUS, hovered || focused ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.OUTLINE);
		AureliaChrome.rounded(context, r.x() + 1, r.y() + 1, r.w() - 2, r.h() - 2, TILE_RADIUS - 1, hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
		final int app = r.h() >= 90 ? APP : 14;
		AureliaChrome.rounded(context, r.x() + 8, r.y() + 8, app, app, 4, tile.color());
		PanelIcons.draw(context, tile.icon(), r.x() + 8 + (app - PanelIcons.SIZE) / 2, r.y() + 8 + (app - PanelIcons.SIZE) / 2, AureliaPalette.TEXT);
		final int nameY = r.y() + 8 + app + 5;
		context.drawTextWithShadow(textRenderer, Text.translatable("gui.aurelia.panel.group." + tile.id()), r.x() + 8, nameY, AureliaPalette.TEXT);
		final int footY = r.y() + r.h() - 18;
		final int lineRoom = (footY - 2 - (nameY + 11)) / 10;
		if (lineRoom > 0) {
			final List<OrderedText> lines = textRenderer.wrapLines(Text.translatable("gui.aurelia.panel.tile." + tile.id()), r.w() - 16);
			final int shown = Math.min(lineRoom, lines.size());
			for (int i = 0; i < shown; i++) {
				final boolean cut = i == shown - 1 && shown < lines.size();
				context.drawText(textRenderer, cut ? AureliaChrome.ellipsis(textRenderer, lines.get(i), r.w() - 16) : lines.get(i), r.x() + 8, nameY + 11 + i * 10, AureliaPalette.TEXT_DIM, false);
			}
		}
		if (tile.master() != null) {
			final Rect s = switchRect(r);
			org.mtr.aurelia.client.ui.AureliaSwitch.track(context, s.x(), s.y(), knob, tile.master().canSwitch().getAsBoolean());
		} else if (tile.status() != null) {
			context.drawText(textRenderer, tile.status().get(), r.x() + 8, footY + 4, AureliaPalette.TEXT_DIM, false);
		}
		PanelIcons.draw(context, PanelIcons.COG, r.x() + r.w() - 8 - PanelIcons.COG_SIZE, footY + 4, hovered || focused ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM);
	}

	private static void drawScaled(DrawContext context, TextRenderer textRenderer, Text text, int x, int y, float scale, int color) {
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(scale, scale, 1);
		context.drawTextWithShadow(textRenderer, text, 0, 0, color);
		context.getMatrices().pop();
	}
}
