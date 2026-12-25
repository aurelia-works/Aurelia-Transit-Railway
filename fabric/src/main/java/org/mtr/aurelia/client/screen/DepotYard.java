package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Siding;

import java.util.List;
import java.util.function.Consumer;

/** A depot's yard from the side: every siding with the train that stands in it. A press opens the siding. */
final class DepotYard extends PictureWidget {

	private static final int ROW = 18;
	private static final int ONE_COLUMN = 5;
	private static final int COLUMN = 130;

	private final List<Siding> sidings;
	private final Consumer<Siding> open;
	private final int columns;

	DepotYard(List<Siding> sidings, int width, Consumer<Siding> open) {
		super(rows(sidings.size(), columns(sidings.size(), width)) * ROW, Text.translatable("gui.aurelia.depot_window.yard"));
		this.sidings = sidings;
		this.open = open;
		columns = columns(sidings.size(), width);
	}

	private static int columns(int sidings, int width) {
		return sidings <= ONE_COLUMN ? 1 : Math.max(1, Math.min(4, width / COLUMN));
	}

	private static int rows(int sidings, int columns) {
		return Math.max(1, (sidings + columns - 1) / columns);
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		int numbers = 0;
		for (final Siding siding : sidings) {
			numbers = Math.max(numbers, Math.min(40, font().getWidth(siding.getName())));
		}
		for (int i = 0; i < sidings.size(); i++) {
			final Siding siding = sidings.get(i);
			final int cars = siding.getVehicleCars().size();
			final int left = getX() + (i % columns) * (width + 4) / columns;
			final int right = getX() + (i % columns + 1) * (width + 4) / columns - 4;
			final Box row = new Box(left, getY() + i / columns * ROW, right - left, ROW - 1);
			final Text named = Text.translatable("gui.aurelia.edit.siding.board", siding.getName());
			final boolean hot = place(row, mouseX, mouseY, cars == 0 ? Text.translatable("gui.aurelia.depot_window.yard.empty", named)
					: Text.translatable("gui.aurelia.depot_window.yard.train", named, cars(cars)), () -> open.accept(siding));
			if (hot) {
				context.fill(row.x(), row.y(), row.right(), row.bottom(), AureliaPalette.RAISED_HOVER);
			}
			context.drawText(font(), fitted(Text.literal(siding.getName()), 40), row.x() + 3, row.y() + 5, hot ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			final Box track = new Box(row.x() + numbers + 9, row.y() + 1, row.w() - numbers - 12, ROW - 3);
			if (cars == 0) {
				TrainStrip.track(context, track);
				context.drawText(font(), fitted(Text.translatable("gui.aurelia.depot_window.siding_empty.add"), track.w() - 8), track.x() + 5, row.y() + 3, hot ? AureliaPalette.TEXT : AureliaPalette.CAUTION, false);
			} else {
				TrainStrip.train(context, siding, track);
			}
		}
	}

	static Text cars(int cars) {
		return Text.translatable(cars == 1 ? "gui.aurelia.depot_window.siding_car" : "gui.aurelia.depot_window.siding_cars", cars);
	}
}
