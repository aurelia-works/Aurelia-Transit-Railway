package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Where a platform is on every line that stops at it: the stop before and the stop after it, on the line's own colour. */
final class StopsNearby extends PictureWidget {

	private static final int ROW = 34;

	/** One time a line calls at the platform. */
	private record Call(Route route, @Nullable Text before, @Nullable Text after) {
	}

	private final List<Call> calls = new ArrayList<>();

	StopsNearby(Platform platform, List<Route> routes) {
		super(1, Text.translatable("gui.aurelia.edit.platform.lines"));
		for (final Route route : routes) {
			final List<RoutePlatformData> stops = route.getRoutePlatforms();
			for (int i = 0; i < stops.size(); i++) {
				if (stops.get(i).platform != null && stops.get(i).platform.getId() == platform.getId()) {
					calls.add(new Call(route, i == 0 ? null : station(stops.get(i - 1).platform), i == stops.size() - 1 ? null : station(stops.get(i + 1).platform)));
				}
			}
		}
		height = Math.max(1, calls.size() * ROW);
	}

	private static Text station(@Nullable Platform platform) {
		if (platform == null) {
			return Text.translatable("gui.aurelia.stops.missing_platform");
		}
		return platform.area == null ? Text.translatable("gui.aurelia.stops.no_station") : Text.literal(MtrBridge.displayName(platform.area.getName()));
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		for (int i = 0; i < calls.size(); i++) {
			final Call call = calls.get(i);
			final int y = getY() + i * ROW;
			final int colour = TrainStrip.visible(0xFF000000 | call.route.getColor());
			place(new Box(getX(), y, width, ROW - 2), mouseX, mouseY, NetworkRows.title(call.route), null);
			LineBadges.badge(context, getX(), y, fitted(LineBadges.name(call.route), width - 10), colour);

			final int line = y + 17;
			final int first = getX() + width / 8;
			final int middle = getX() + width / 2;
			final int last = getX() + width - width / 8;
			// a line that goes on runs to the edge and fades; one that ends here stops here
			if (call.before != null) {
				context.fill(first, line - 1, middle, line + 2, colour);
				fade(context, first, -1, line, colour);
			}
			if (call.after != null) {
				context.fill(middle, line - 1, last, line + 2, colour);
				fade(context, last, 1, line, colour);
			}
			stop(context, call.before, first, line, false, colour);
			stop(context, call.after, last, line, false, colour);
			stop(context, Text.empty(), middle, line, true, colour);
		}
	}

	private void fade(DrawContext context, int from, int way, int line, int colour) {
		for (int i = 0; i < width / 8; i += 3) {
			final int x = from + way * i;
			context.fill(Math.min(x, x + way * 3), line - 1, Math.max(x, x + way * 3), line + 2, AureliaChrome.fade(colour, 1 - i * 8F / width));
		}
	}

	private void stop(DrawContext context, @Nullable Text name, int x, int line, boolean mine, int colour) {
		if (name == null) {
			return;
		}
		final int r = mine ? 4 : 2;
		context.fill(x - r, line - r, x + r + 1, line + r + 1, AureliaPalette.TEXT);
		context.fill(x - r + 1, line - r + 1, x + r, line + r, mine ? colour : AureliaPalette.SURFACE);
		final String shown = fitted(name, width / 2 - 8);
		final int w = font().getWidth(shown);
		context.drawText(font(), shown, Math.max(getX(), Math.min(getX() + width - w, x - w / 2)), line + 6, mine ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
	}
}
