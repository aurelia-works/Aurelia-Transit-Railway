package org.mtr.atr.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import org.mtr.aurelia.sim.ClientPauseState;
import org.mtr.aurelia.sim.PauseDetector;
import org.mtr.core.Main;
import org.mtr.core.simulation.Simulator;
import org.mtr.mod.engine.EngineLag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Times each simulator tick for the Engine tab's lag readout.
 * <p>
 * In single player it also skips a pause (see {@link PauseDetector}) before the tick, so the engine doesn't catch up on it.
 * Dedicated servers never pause, so a long gap there is a lag spike and is still caught up as before.
 */
@Mixin(value = Simulator.class, remap = false)
public abstract class EngineLagMixin {

	@Unique
	private static final boolean atr$singlePlayer = FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;

	@Unique
	private long atr$tickStart;
	@Unique
	private final PauseDetector atr$pauseDetector = new PauseDetector();

	@Inject(method = "tick()V", at = @At("HEAD"), cancellable = true)
	private void atr$startTiming(CallbackInfo callback) {
		if (atr$singlePlayer) {
			final long now = System.currentTimeMillis();
			if (ClientPauseState.isPaused()) {
				ClientPauseState.markPaused(now);
				final long pausedDelta = atr$pauseDetector.onPausedTick(now);
				if (pausedDelta > 0) {
					((Simulator) (Object) this).skipTime(pausedDelta);
				}
				callback.cancel();
				return;
			}
			final long skipMillis = atr$pauseDetector.onTick(now, ClientPauseState.lastPausedMillis());
			if (skipMillis > 0) {
				final Simulator simulator = (Simulator) (Object) this;
				simulator.skipTime(skipMillis);
				Main.LOGGER.info("[ATR] Skipped {} ms of paused time in {}", skipMillis, simulator.dimension);
			}
		}
		atr$tickStart = System.nanoTime();
	}

	@Inject(method = "tick()V", at = @At("RETURN"))
	private void atr$stopTiming(CallbackInfo callback) {
		EngineLag.record(((Simulator) (Object) this).dimension, System.nanoTime() - atr$tickStart);
	}
}
