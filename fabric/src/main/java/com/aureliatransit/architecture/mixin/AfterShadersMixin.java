package com.aureliatransit.architecture.mixin;

import com.aureliatransit.architecture.client.AfterShaders;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris finishes a shader pack's picture at the end of WorldRenderer.render; this comes right after it. */
@Mixin(GameRenderer.class)
public abstract class AfterShadersMixin {

	@Inject(method = "renderWorld", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/client/render/WorldRenderer;render(Lnet/minecraft/client/util/math/MatrixStack;FJZLnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/GameRenderer;Lnet/minecraft/client/render/LightmapTextureManager;Lorg/joml/Matrix4f;)V"))
	private void atr$worldDrawn(CallbackInfo ci) {
		AfterShaders.worldDrawn();
	}
}
