package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;

import java.time.LocalTime;

/** Sidebar header and clock. */
public final class PanelHome {

	private PanelHome() {
	}

	public record Rect(int x, int y, int w, int h) {
		public int centerX() {
			return x + w / 2;
		}
	}

	public static void draw(DrawContext context, TextRenderer renderer, MinecraftClient client, PanelWindow.Frame frame, int width) {
		final int x = frame.x() - width;
		final int y = frame.y();
		AureliaChrome.rounded(context, x, y, width, frame.h(), 3, AureliaPalette.SURFACE);
		final int minutes = minutesOfDay(client);
		final String clock = (minutes < 600 ? "0" : "") + minutes / 60 + ":" + (minutes % 60 < 10 ? "0" : "") + minutes % 60;
		if (width > 30) {
			context.drawText(renderer, renderer.trimToWidth(Text.translatable("gui.aurelia.panel.title").getString(), width - 12), x + 6, y + 7, AureliaPalette.TEXT, false);
		} else {
			PanelIcons.draw(context, PanelIcons.TRAIN, x + 9, y + 5, AureliaPalette.ACCENT_LIGHT);
		}
		context.fill(x + 4, y + 19, frame.x() - 4, y + 20, AureliaPalette.LINE);
		context.drawCenteredTextWithShadow(renderer, clock, x + width / 2, y + frame.h() - 13, AureliaPalette.ACCENT_LIGHT);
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
}
