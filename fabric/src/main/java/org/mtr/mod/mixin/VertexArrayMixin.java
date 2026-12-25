package org.mtr.mod.mixin;

import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mod.render.MtrFrameStats;
import org.mtr.mod.render.VehicleInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches tagged vehicle draws and counts actual submissions for the F3 lines. The draw lives in the Minecraft-Mappings library. */
@Mixin(value = VertexArray.class, remap = false)
public abstract class VertexArrayMixin implements VehicleInstances.Target {

	@Unique
	private VehicleInstances.Batch atr$batch;

	@Override
	public void atr$setVehicleBatch(VehicleInstances.Batch batch) {
		atr$batch = batch;
	}

	@Inject(method = "draw", at = @At("HEAD"), cancellable = true, require = 1)
	private void atr$countDraw(CallbackInfo ci) {
		if (atr$batch != null && atr$batch.draw()) {
			ci.cancel();
		} else {
			MtrFrameStats.INSTANCE.draw();
		}
	}
}
