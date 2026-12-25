package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;

/** The steps to a first train line as the stops of a line: the ones done are joined up, the train stands at the one to do now. */
final class LineProgress extends ClickableWidget {

	private static final int STEPS = 5;
	private final int step;

	LineProgress(int step) {
		super(0, 0, 100, 32, Text.translatable("gui.aurelia.home.step." + (step + 1)));
		this.step = step;
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final TextRenderer textRenderer = AureliaFont.ui();
		final int y = getY() + 9;
		final int each = width / STEPS;
		context.fill(stop(0), y - 2, stop(STEPS - 1), y + 2, AureliaPalette.OUTLINE);
		context.fill(stop(0), y - 2, stop(step), y + 2, AureliaPalette.SUCCESS);
		boolean room = true;
		for (int i = 0; i < STEPS; i++) {
			room &= textRenderer.getWidth(name(i)) <= each - 2;
		}
		for (int i = 0; i < STEPS; i++) {
			final int x = stop(i);
			final int colour = i <= step ? AureliaPalette.SUCCESS : AureliaPalette.OUTLINE;
			context.fill(x - 4, y - 4, x + 4, y + 4, colour);
			context.fill(x - 2, y - 2, x + 2, y + 2, i < step ? AureliaPalette.TEXT : AureliaPalette.SURFACE);
			if (i == step) {
				// a slow pulse: this is where you are
				final int grow = (int) (AureliaMotion.now() / 600 % 2);
				context.fill(x - 5 - grow, y - 5 - grow, x + 5 + grow, y + 5 + grow, AureliaPalette.TEXT);
				context.fill(x - 3, y - 3, x + 3, y + 3, AureliaPalette.SUCCESS);
			}
			if (room || i == step) {
				final Text name = name(i);
				final int half = textRenderer.getWidth(name) / 2;
				final int middle = Math.max(getX() + half, Math.min(getX() + width - half, x));
				context.drawText(textRenderer, name, middle - half, y + 11, i == step ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			}
		}
	}

	private int stop(int index) {
		return getX() + width / STEPS * index + width / STEPS / 2;
	}

	private static Text name(int index) {
		return Text.translatable("gui.aurelia.home.step." + (index + 1));
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		appendDefaultNarrations(builder);
	}
}
