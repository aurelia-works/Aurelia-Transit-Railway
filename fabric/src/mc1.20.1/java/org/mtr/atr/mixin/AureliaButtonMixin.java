package org.mtr.atr.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TexturedButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaSwitch;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.mod.screen.WidgetColorSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flat buttons. {@code ButtonWidget} does not declare {@code renderButton}; {@code PressableWidget} does, and MTR's
 * button calls it. Textured buttons and the colour selector draw themselves. An On/Off button gets a slide switch
 * ({@link AureliaSwitch}) whose knob slides when the value changes.
 */
@Mixin(PressableWidget.class)
public abstract class AureliaButtonMixin {

	/** Where the switch knob was drawn last frame (0 off, 1 on); below 0 until the first frame. */
	@Unique
	private float atr$knob = -1;
	@Unique
	private long atr$knobAt;

	@Inject(method = "renderButton(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At("HEAD"), cancellable = true)
	private void atr$flatButton(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!AureliaUi.active() || (Object) this instanceof TexturedButtonWidget || (Object) this instanceof WidgetColorSelector) {
			return;
		}
		final PressableWidget widget = (PressableWidget) (Object) this;
		final int w = widget.getWidth();
		final int h = widget.getHeight();
		if (!widget.visible || w <= 0 || h <= 0) {
			return;
		}
		final int x = widget.getX();
		final int y = widget.getY();
		AureliaChrome.button(context, x, y, w, h, widget.isHovered(), widget.active, widget.isFocused() && AureliaUi.keyboardNavigation());
		final Text message = ((AureliaWidgetText) (Object) this).atr$message();
		final AureliaSwitch.Toggle toggle = AureliaSwitch.read(message);
		if (toggle != null) {
			AureliaSwitch.draw(context, MinecraftClient.getInstance().textRenderer, toggle, atr$knob(toggle.on()), x, y, w, h, widget.active);
		} else if (message != null) {
			AureliaWidgetText.atr$drawScrollableText(context, MinecraftClient.getInstance().textRenderer, message, x + 2, y, x + w - 2, y + h, AureliaChrome.labelColor(widget.active));
		}
		ci.cancel();
	}

	/** Moves the knob toward {@code on} over {@link AureliaSwitch#SLIDE_MILLIS}; the first frame shows it in place. */
	@Unique
	private float atr$knob(boolean on) {
		final float target = on ? 1 : 0;
		final long now = AureliaMotion.now();
		if (atr$knob < 0) {
			atr$knob = target;
		} else if (atr$knob != target) {
			final float step = Math.max(0, now - atr$knobAt) / (float) AureliaSwitch.SLIDE_MILLIS;
			atr$knob = target > atr$knob ? Math.min(target, atr$knob + step) : Math.max(target, atr$knob - step);
		}
		atr$knobAt = now;
		// eased toward whichever end it is heading for
		return on ? AureliaMotion.easeOutStrong(atr$knob) : 1 - AureliaMotion.easeOutStrong(1 - atr$knob);
	}
}
