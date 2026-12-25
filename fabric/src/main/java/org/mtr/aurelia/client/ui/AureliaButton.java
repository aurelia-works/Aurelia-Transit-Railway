package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;

/** A button in an {@link AureliaFrame}: plain, or the green one for the thing to do. A message with a colour of its own keeps it (red for what cannot be undone). */
public final class AureliaButton extends ButtonWidget {

	private boolean primary;

	public AureliaButton(Box box, Text message, boolean primary, Runnable press) {
		super(box.x(), box.y(), box.w(), box.h(), message, button -> press.run(), DEFAULT_NARRATION_SUPPLIER);
		this.primary = primary;
	}

	/** Makes it the green one or a plain one, for a screen whose first action changes. */
	public void primary(boolean primary) {
		this.primary = primary;
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final TextRenderer textRenderer = MinecraftClient.getInstance().textRenderer;
		final boolean focused = isFocused() && AureliaUi.keyboardNavigation();
		if (primary) {
			AureliaChrome.primaryButton(context, getX(), getY(), width, height, isHovered(), active, focused);
		} else {
			AureliaChrome.button(context, getX(), getY(), width, height, isHovered(), active, focused);
		}
		final TextColor color = getMessage().getStyle().getColor();
		context.drawCenteredTextWithShadow(textRenderer, OptionList.fitted(textRenderer, getMessage().getString(), width - 6), getX() + width / 2, getY() + (height - 8) / 2, active && color != null ? 0xFF000000 | color.getRgb() : AureliaChrome.labelColor(active));
	}
}
