package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.core.data.Lift;

/** A lift's cabin from above, to scale, one square a block, with its doors. */
final class CabinPlan extends PictureWidget {

	private static final int LARGEST_CELL = 14;

	private final Lift lift;

	CabinPlan(Lift lift) {
		super(66, Text.translatable("gui.aurelia.block.lift.size"));
		this.lift = lift;
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		context.fill(getX(), getY(), getX() + width, getY() + height, AureliaPalette.FIELD);
		final int cell = Math.max(2, Math.min(LARGEST_CELL, (int) Math.min((width - 60) / lift.getWidth(), (height - 22) / lift.getDepth())));
		final int w = (int) Math.round(lift.getWidth() * cell);
		final int d = (int) Math.round(lift.getDepth() * cell);
		final int x = getX() + (width - w) / 2;
		final int y = getY() + 4 + (height - 18 - d) / 2;
		context.fill(x, y, x + w, y + d, 0xFF2A313D);
		for (int column = 1; column * cell < w; column++) {
			context.fill(x + column * cell, y, x + column * cell + 1, y + d, 0xFF39424F);
		}
		for (int row = 1; row * cell < d; row++) {
			context.fill(x, y + row * cell, x + w, y + row * cell + 1, 0xFF39424F);
		}
		AureliaChrome.frame(context, x - 2, y - 2, w + 4, d + 4, 0xFF8C97AB);
		doors(context, x, y + d, w);
		if (lift.getIsDoubleSided()) {
			doors(context, x, y - 2, w);
		}
		final String size = trim(lift.getWidth()) + " × " + trim(lift.getDepth());
		context.drawText(font(), size, getX() + (width - font().getWidth(size)) / 2, getY() + height - 10, AureliaPalette.TEXT_DIM, false);
	}

	/** The door opening in the front wall, its two leaves a little apart. */
	private static void doors(DrawContext context, int x, int y, int w) {
		final int opening = Math.max(6, w * 3 / 5);
		final int left = x + (w - opening) / 2;
		context.fill(left, y, left + opening, y + 2, AureliaPalette.FIELD);
		context.fill(left, y, left + opening / 2 - 1, y + 2, AureliaPalette.LINE_BUILD);
		context.fill(left + opening / 2 + 1, y, left + opening, y + 2, AureliaPalette.LINE_BUILD);
	}

	private static String trim(double value) {
		return value == Math.floor(value) ? String.valueOf((int) value) : String.valueOf(value);
	}
}
