package org.mtr.atr.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * A screen that draws something of its own on top of its background and under its widgets, through
 * {@link #renderOverBackground}. Minecraft 1.20.4 draws the background inside {@code render} and gives
 * {@code renderBackground} the pointer and frame time; the 1.20.4 side of this class hooks that one instead.
 */
public abstract class CompatBackgroundScreen extends Screen {

	protected CompatBackgroundScreen(Text title) {
		super(title);
	}

	@Override
	public void renderBackground(DrawContext context) {
		super.renderBackground(context);
		renderOverBackground(context);
	}

	/** Drawn right after the background, under every widget. */
	protected void renderOverBackground(DrawContext context) {
	}
}
