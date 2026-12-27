package org.mtr.atr.compat;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;

/** The Minecraft 1.20.4 side of {@code src/mc1.20.1/java}'s {@code CompatScreen}: the vertical wheel amount goes on. */
public abstract class CompatScreen extends Screen {

	/** ATR's letters, in place of the field of this name that Minecraft fills with its own. */
	protected final TextRenderer textRenderer = AureliaFont.ui();

	/** The frame whose background is already drawn. */
	private long backgroundFrame = -1;

	protected CompatScreen(Text title) {
		super(title);
	}

	/**
	 * Draws the background once a frame. ATR screens draw it first themselves (as on 1.20.1) and then call
	 * {@code super.render}, which on 1.20.4 draws it again and would cover what the screen drew in between.
	 */
	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		final long frame = net.minecraft.client.MinecraftClient.getInstance().getRenderTime();
		if (frame != backgroundFrame) {
			backgroundFrame = frame;
			super.renderBackground(context, mouseX, mouseY, delta);
		}
	}

	/** Leaves the world in sight this frame: {@code super.render} would lay the background over it and the panel. */
	protected final void skipBackground() {
		backgroundFrame = net.minecraft.client.MinecraftClient.getInstance().getRenderTime();
	}

	@Override
	public final boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return onMouseScrolled(mouseX, mouseY, verticalAmount);
	}

	/** Vanilla's handling: the hovered child gets the turn. */
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		return super.mouseScrolled(mouseX, mouseY, 0, amount);
	}
}
