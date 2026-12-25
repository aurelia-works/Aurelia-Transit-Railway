package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Route;

import javax.annotation.Nullable;
import java.util.List;

/** The lines a depot runs, as badges in their own colours and in the order trains run them. A press chooses others. */
final class LineBadges extends PictureWidget {

	static final int ROW = 15;
	private static final int MOST_ROWS = 4;

	private final List<Route> routes;
	private final Runnable choose;

	LineBadges(List<Route> routes, int width, Runnable choose) {
		super(1, Text.translatable("gui.aurelia.depot_window.edit_instructions"));
		this.routes = routes;
		this.choose = choose;
		setWidth(width);
		height = Math.min(MOST_ROWS, flow(null) + 1) * ROW + 3;
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		final Box all = new Box(getX(), getY(), width, height);
		final boolean hot = place(all, mouseX, mouseY, Text.translatable("gui.aurelia.depot_window.edit_instructions.help"), choose);
		context.fill(all.x(), all.y(), all.right(), all.bottom(), hot ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
		if (routes.isEmpty()) {
			context.drawText(font(), fitted(Text.translatable("gui.aurelia.depot_window.lines.add"), width - 10), getX() + 5, getY() + (height - 8) / 2, hot ? AureliaPalette.TEXT : AureliaPalette.CAUTION, false);
			return;
		}
		flow(context);
	}

	/** Lays the badges out row by row, drawing them when there is something to draw on. Returns the last row used. */
	private int flow(@Nullable DrawContext context) {
		int x = 3;
		int row = 0;
		for (int i = 0; i < routes.size(); i++) {
			final Route route = routes.get(i);
			final String name = fitted(name(route), Math.min(140, width - 20));
			final int w = badgeWidth(name);
			if (x + w > width - 3 && x > 3) {
				x = 3;
				row++;
			}
			if (context != null) {
				if (row >= MOST_ROWS) {
					break;
				}
				badge(context, getX() + x, getY() + 3 + row * ROW, name, TrainStrip.visible(0xFF000000 | route.getColor()));
				if (i < routes.size() - 1) {
					context.drawText(font(), "›", getX() + x + w + 2, getY() + 5 + row * ROW, AureliaPalette.TEXT_DIM, false);
				}
			}
			x += w + 9;
		}
		return row;
	}

	/** What a line is called; one without a name is a new line. */
	static Text name(Route route) {
		final String shown = MtrBridge.displayName(route.getName());
		return shown.isBlank() ? Text.translatable("gui.aurelia.edit.route.new") : Text.literal(shown);
	}

	static int badgeWidth(String name) {
		return font().getWidth(name) + 7;
	}

	/** A name on its line's colour, in white or black, whichever reads better. */
	static void badge(DrawContext context, int x, int y, String name, int colour) {
		final int w = badgeWidth(name);
		context.fill(x, y, x + w, y + 12, colour);
		context.fill(x, y, x + w, y + 1, AureliaChrome.mix(colour, 0xFFFFFFFF, 0.3F));
		context.drawText(font(), name, x + 4, y + 2, on(colour), false);
	}

	/** Text that can be read on {@code colour}. */
	static int on(int colour) {
		return (colour >> 16 & 0xFF) * 0.3 + (colour >> 8 & 0xFF) * 0.59 + (colour & 0xFF) * 0.11 > 140 ? 0xFF101319 : 0xFFFFFFFF;
	}
}
