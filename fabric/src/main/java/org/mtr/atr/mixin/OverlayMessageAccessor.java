package org.mtr.atr.mixin;

import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What the action bar holds, so a feature can take its own message off it without wiping another's. */
@Mixin(InGameHud.class)
public interface OverlayMessageAccessor {

	@Accessor("overlayMessage")
	Text atr$overlayMessage();
}
