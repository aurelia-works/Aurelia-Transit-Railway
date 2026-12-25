package org.mtr.atr.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A text field as a flat, round-cornered face instead of Minecraft's black box in a white frame; the text, caret and
 * selection are untouched. A field that draws no background sits inside a shape its screen draws, so it is left alone.
 */
@Mixin(TextFieldWidget.class)
public abstract class AureliaFieldMixin {

	@Redirect(method = "renderButton(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V", ordinal = 0), require = 0)
	private void atr$face(DrawContext context, int x1, int y1, int x2, int y2, int color) {
		if (AureliaUi.active()) {
			AureliaChrome.field(context, x1, y1, x2 - x1, y2 - y1, ((ClickableWidget) (Object) this).isFocused());
		} else {
			context.fill(x1, y1, x2, y2, color);
		}
	}

	@Redirect(method = "renderButton(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V", ordinal = 1), require = 0)
	private void atr$noInside(DrawContext context, int x1, int y1, int x2, int y2, int color) {
		if (!AureliaUi.active()) {
			context.fill(x1, y1, x2, y2, color);
		}
	}
}
