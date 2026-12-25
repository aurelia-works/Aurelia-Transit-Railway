package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Siding;

/** One siding and the train on it. A press goes to the trains. */
final class StandingTrain extends PictureWidget {

	private final Siding siding;
	private final Runnable choose;

	StandingTrain(Siding siding, Runnable choose) {
		super(30, Text.translatable("gui.aurelia.edit.siding.choose"));
		this.siding = siding;
		this.choose = choose;
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		final Box all = new Box(getX(), getY(), width, height);
		final boolean empty = siding.getVehicleCars().isEmpty();
		final boolean hot = place(all, mouseX, mouseY, Text.translatable(empty ? "gui.aurelia.edit.siding.hint_empty" : "gui.aurelia.edit.siding.change.help"), choose);
		context.fillGradient(all.x(), all.y(), all.right(), all.bottom(), hot ? 0xFF243049 : 0xFF182136, AureliaPalette.FIELD);
		final Box track = new Box(all.x() + 5, all.y() + 7, all.w() - 10, all.h() - 11);
		if (empty) {
			TrainStrip.track(context, track);
			context.drawCenteredTextWithShadow(font(), fitted(Text.translatable("gui.aurelia.depot_window.siding_empty.add"), width - 8), all.x() + width / 2, all.y() + 9, hot ? AureliaPalette.TEXT : AureliaPalette.CAUTION);
		} else {
			TrainStrip.train(context, siding, track);
		}
		// a buffer stop at each end of the siding
		for (final int x : new int[]{track.x() - 2, track.right()}) {
			context.fill(x, track.bottom() - 7, x + 2, track.bottom() - 1, AureliaPalette.DANGER);
		}
		AureliaChrome.frame(context, all.x(), all.y(), all.w(), all.h(), hot ? AureliaPalette.CONTROL_BORDER : AureliaPalette.LINE);
	}
}
