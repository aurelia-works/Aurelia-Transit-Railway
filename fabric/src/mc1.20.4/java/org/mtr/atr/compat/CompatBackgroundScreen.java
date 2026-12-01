package org.mtr.atr.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The Minecraft 1.20.4 side of {@code src/mc1.20.1/java}'s {@code CompatBackgroundScreen}: the background takes the pointer and frame time. */
public abstract class CompatBackgroundScreen extends Screen {

	protected CompatBackgroundScreen(Text title) {
		super(title);
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		renderOverBackground(context);
	}

	/** Drawn right after the background, under every widget. */
	protected void renderOverBackground(DrawContext context) {
	}
}
