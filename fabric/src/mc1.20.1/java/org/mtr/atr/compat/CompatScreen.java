package org.mtr.atr.compat;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;

/**
 * A screen that takes mouse-wheel turns through {@link #onMouseScrolled}. Minecraft 1.20.4 adds a horizontal amount to
 * {@code mouseScrolled}, which ATR's screens do not use; the 1.20.4 side of this class passes the vertical amount on.
 */
public abstract class CompatScreen extends Screen {

	/** ATR's letters, in place of the field of this name that Minecraft fills with its own. */
	protected final TextRenderer textRenderer = AureliaFont.ui();

	protected CompatScreen(Text title) {
		super(title);
	}

	/** For 1.20.4, where {@code super.render} draws the background. Here a screen that asks for none gets none. */
	protected final void skipBackground() {
	}

	@Override
	public final boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		return onMouseScrolled(mouseX, mouseY, amount);
	}

	/** Vanilla's handling: the hovered child gets the turn. */
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		return super.mouseScrolled(mouseX, mouseY, amount);
	}
}
