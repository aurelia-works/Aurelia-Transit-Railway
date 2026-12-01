package org.mtr.atr.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ATR's screens grow in when they open: scale from {@link #START_SCALE} to full size around the screen's centre over
 * {@link #MILLIS}, with a strong ease-out. Only the first frame a screen object is drawn counts as opening, so going
 * back to a screen or resizing the window does not replay it. The panel's "Windows pop in" switch turns it off, and
 * vanilla and add-on screens are never touched. Clicks work the whole time; the motion is too short to aim through.
 */
@Mixin(Screen.class)
public abstract class AureliaPopInMixin {

	@Unique
	private static final long MILLIS = 160;
	@Unique
	private static final float START_SCALE = 0.96F;

	@Shadow
	public int width;

	@Shadow
	public int height;

	@Unique
	private long atr$openedAt;
	@Unique
	private boolean atr$scaled;

	@Inject(method = "renderWithTooltip", at = @At("HEAD"))
	private void atr$popInStart(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		atr$scaled = false;
		if (atr$openedAt == 0) {
			atr$openedAt = AureliaMotion.now();
		}
		final float t = AureliaMotion.progress(atr$openedAt, MILLIS);
		if (t >= 1 || !PanelSettings.popIn() || !AureliaUi.enabled((Screen) (Object) this)) {
			return;
		}
		final float scale = START_SCALE + (1 - START_SCALE) * AureliaMotion.easeOutStrong(t);
		context.getMatrices().push();
		context.getMatrices().translate(width / 2F, height / 2F, 0);
		context.getMatrices().scale(scale, scale, 1);
		context.getMatrices().translate(-width / 2F, -height / 2F, 0);
		atr$scaled = true;
	}

	@Inject(method = "renderWithTooltip", at = @At("TAIL"))
	private void atr$popInEnd(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (atr$scaled) {
			context.getMatrices().pop();
			atr$scaled = false;
		}
	}
}
