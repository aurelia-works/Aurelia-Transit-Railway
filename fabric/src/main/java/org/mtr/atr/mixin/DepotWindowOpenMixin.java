package org.mtr.atr.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.mtr.aurelia.client.screen.DepotWindowScreen;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.core.data.Depot;
import org.mtr.mod.screen.EditDepotScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * When MTR opens its depot screen, ATR's depot window opens in its place while the "Depot window" Look switch is on.
 * Both edit the same depot, so turning the switch off brings MTR's screen back unchanged.
 */
@Mixin(MinecraftClient.class)
public abstract class DepotWindowOpenMixin {

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen atr$openDepotWindow(Screen screen) {
		if (screen instanceof EditDepotScreen && AureliaUiSettings.enabled(AureliaUiSettings.ScreenId.DEPOT_WINDOW)
				&& ((EditNameColorScreenBaseAccessor) screen).atr$data() instanceof Depot depot) {
			final org.mtr.mapping.holder.Screen previous = ((MtrScreenBaseAccessor) screen).atr$previousScreen();
			return new DepotWindowScreen(depot, (EditDepotScreen) screen, previous == null ? null : previous.data);
		}
		return screen;
	}
}
