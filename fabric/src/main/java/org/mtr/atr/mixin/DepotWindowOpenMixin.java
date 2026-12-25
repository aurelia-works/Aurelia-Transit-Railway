package org.mtr.atr.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.mtr.aurelia.client.screen.AureliaEditors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * When MTR opens one of its editors, ATR's screen for it opens in its place while its Look switch is on (see
 * {@link AureliaEditors}). Both edit the same data, so turning the switch off brings MTR's screen back unchanged.
 */
@Mixin(MinecraftClient.class)
public abstract class DepotWindowOpenMixin {

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen atr$openDepotWindow(Screen screen) {
		return AureliaEditors.replace(screen);
	}
}
