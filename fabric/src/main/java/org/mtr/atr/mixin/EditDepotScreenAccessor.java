package org.mtr.atr.mixin;

import org.mtr.core.data.Depot;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongAVLTreeMap;
import org.mtr.mod.screen.EditDepotScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Hands ATR's depot window what MTR's depot screen knows: which controls the transport mode shows, MTR's own path
 * status and trains-per-hour wording, and the map of refreshes in progress that the status reads.
 */
@Mixin(value = EditDepotScreen.class, remap = false)
public interface EditDepotScreenAccessor {

	@Accessor("showScheduleControls")
	boolean atr$showScheduleControls();

	@Accessor("showCruisingAltitude")
	boolean atr$showCruisingAltitude();

	@Accessor("DEPOT_GENERATION_START_TIME")
	static Long2LongAVLTreeMap atr$generationStartTimes() {
		throw new AssertionError();
	}

	@Invoker("getSuccessfulSegmentsText")
	static String atr$pathStatus(Depot depot) {
		throw new AssertionError();
	}

	@Invoker("getSliderString")
	static String atr$frequencyText(int value) {
		throw new AssertionError();
	}
}
