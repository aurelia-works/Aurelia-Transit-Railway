package org.mtr.perfbench.mixin;

import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A bench or picture run works in the background, so it never moves, hides or holds the mouse of whoever uses the computer. */
@Mixin(value = InputUtil.class, remap = false)
public class QuietCursorMixin {

	@Inject(method = "setCursorParameters", at = @At("HEAD"), cancellable = true)
	private static void leaveTheMouseAlone(long handler, int inputModeValue, double x, double y, CallbackInfo ci) {
		// not in the passenger demo, which is played by hand
		if (System.getProperty("atr.perfbench.scene") != null) {
			ci.cancel();
		}
	}
}
