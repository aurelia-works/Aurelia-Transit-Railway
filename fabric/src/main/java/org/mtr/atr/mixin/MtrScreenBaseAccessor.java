package org.mtr.atr.mixin;

import org.mtr.mapping.holder.Screen;
import org.mtr.mod.screen.MTRScreenBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The screen an MTR editor goes back to when it closes, so a screen ATR opens in its place goes back there too. */
@Mixin(value = MTRScreenBase.class, remap = false)
public interface MtrScreenBaseAccessor {

	@Accessor("previousScreen")
	Screen atr$previousScreen();
}
