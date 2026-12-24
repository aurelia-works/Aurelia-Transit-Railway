package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;

import java.time.LocalTime;
import java.util.List;

/**
 * Signal-Box window layout and chrome for {@code AureliaPanelScreen}: crisp top header bar with brand + 4 top-level
 * tabs + clock pill, optional single-row sub-section chips, content region, and bottom footer bar. Zero banner images.
 */
public final class PanelWindow {

	public static final int PAD = 10;
	public static final int HEADER = 22;
	public static final int FOOTER = 24;
	private static final int MAX_WIDTH = 420;
	private static final int MAX_HEIGHT = 250;
	private static final int MARGIN = 6;
	private static final int CHIP_HEIGHT = 14;
	private static final int CHIP_GAP = 3;
	private static final int STATUS = 14;

	private PanelWindow() {
	}

	public record Rect(int x, int y, int w, int h) {
		public int centerX() {
			return x + w / 2;
		}
	}

	/** Window bounds, sub-chip strip Y, and where the active section's controls start. */
	public record Frame(int x, int y, int w, int h, int chipsY, int contentTop) {
	}

	/** Centred cleanly from 427x240 (854x480 @ GUI 2) up to 1920x1080. */
	public static Frame frame(int screenWidth, int screenHeight, boolean hasChips) {
		final int w = Math.min(MAX_WIDTH, screenWidth - 2 * MARGIN);
		final int h = Math.min(MAX_HEIGHT, screenHeight - 2 * MARGIN);
		final int x = (screenWidth - w) / 2;
		final int y = (screenHeight - h) / 2;
		final int chipsY = y + HEADER + 4;
		final int contentTop = hasChips ? chipsY + CHIP_HEIGHT + STATUS : y + HEADER + 6;
		return new Frame(x, y, w, h, chipsY, contentTop);
	}

	/** Single horizontal row of sub-section chips; padding tightens cleanly so 6–7 chips fit at 427px wide. */
	public static Rect[] chips(TextRenderer textRenderer, Frame frame, List<Text> names) {
		final int room = frame.w() - 2 * PAD;
		int textWidth = 0;
		for (final Text name : names) {
			textWidth += textRenderer.getWidth(name);
		}
		final int gaps = (names.size() - 1) * CHIP_GAP;
		final int pad = Math.max(2, Math.min(6, (room - textWidth - gaps) / Math.max(1, 2 * names.size())));
		final Rect[] rects = new Rect[names.size()];
		int x = frame.x() + PAD;
		final boolean fitsNaturally = textWidth + gaps + 2 * pad * names.size() <= room;
		for (int i = 0; i < names.size(); i++) {
			final int natural = textRenderer.getWidth(names.get(i)) + 2 * pad;
			final int w = fitsNaturally ? natural : Math.max(24, (room - gaps) / names.size());
			rects[i] = new Rect(x, frame.chipsY(), w, CHIP_HEIGHT);
			x += w + CHIP_GAP;
		}
		return rects;
	}

	/** Draws the window body, top chrome bar, brand square, right-aligned clock pill where the tabs leave room, and footer bar. */
	public static void draw(DrawContext context, TextRenderer textRenderer, MinecraftClient client, Frame f, boolean clockFits) {
		AureliaChrome.shadow(context, f.x(), f.y(), f.w(), f.h(), 1);
		context.fill(f.x(), f.y(), f.x() + f.w(), f.y() + f.h(), AureliaPalette.SURFACE);
		// Top chrome bar
		context.fill(f.x() + 1, f.y() + 1, f.x() + f.w() - 1, f.y() + HEADER, AureliaPalette.CHROME);
		context.fill(f.x() + 1, f.y() + HEADER, f.x() + f.w() - 1, f.y() + HEADER + 1, AureliaPalette.LINE);
		// Brand: blue square + title
		context.fill(f.x() + PAD, f.y() + 8, f.x() + PAD + 6, f.y() + 14, AureliaPalette.ACCENT);
		context.fill(f.x() + PAD, f.y() + 14, f.x() + PAD + 6, f.y() + 15, AureliaPalette.ACCENT_EDGE);
		context.drawText(textRenderer, Text.translatable("gui.aurelia.panel.title"), f.x() + PAD + 10, f.y() + 7, AureliaPalette.TEXT, false);
		// Right-aligned clock pill
		if (clockFits) {
			final String clock = clockText(client);
			final int pillW = textRenderer.getWidth(clock) + 10;
			AureliaChrome.pill(context, textRenderer, f.x() + f.w() - PAD - pillW, f.y() + 4, Text.literal(clock),
					0xFF0C2416, 0xFF166534, 0xFF4ADE80);
		}
		// Footer chrome bar
		final int footerTop = f.y() + f.h() - FOOTER;
		context.fill(f.x() + 1, footerTop, f.x() + f.w() - 1, f.y() + f.h() - 1, AureliaPalette.CHROME);
		context.fill(f.x() + 1, footerTop, f.x() + f.w() - 1, footerTop + 1, AureliaPalette.LINE);
		// Outer 1px frame
		AureliaChrome.frame(context, f.x(), f.y(), f.w(), f.h(), AureliaPalette.OUTLINE);
	}

	/** Draws one sub-section chip: ATA blue when open, lifted dark surface on hover. */
	public static void drawChip(DrawContext context, TextRenderer textRenderer, Text name, Rect r, boolean open, boolean hovered) {
		if (open) {
			AureliaChrome.accentButton(context, r.x(), r.y(), r.w(), r.h(), hovered, true, false);
		} else {
			AureliaChrome.button(context, r.x(), r.y(), r.w(), r.h(), hovered, true, false);
		}
		final String label = textRenderer.trimToWidth(name.getString(), Math.max(8, r.w() - 4));
		context.drawCenteredTextWithShadow(textRenderer, label, r.centerX(), r.y() + (r.h() - 8) / 2, open || hovered ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM);
	}

	private static String clockText(MinecraftClient client) {
		final int minutes = minutesOfDay(client);
		return (minutes < 600 ? "0" : "") + minutes / 60 + ":" + (minutes % 60 < 10 ? "0" : "") + minutes % 60;
	}

	/** Minutes since midnight: the world's time of day (tick 0 is 06:00), or the computer's clock. */
	public static int minutesOfDay(MinecraftClient client) {
		if (PanelSettings.realClock() || client == null || client.world == null) {
			final LocalTime now = LocalTime.now();
			return now.getHour() * 60 + now.getMinute();
		}
		final long ticks = Math.floorMod(client.world.getTimeOfDay(), 24000L);
		return (int) ((ticks * 60 / 1000 + 6 * 60) % (24 * 60));
	}
}
