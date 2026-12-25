package org.mtr.mod.screen;

import org.mtr.core.data.AreaBase;
import org.mtr.core.data.SavedRailBase;

/** Hands ATR's editors what MTR's screens were opened with. */
public final class AtrScreenData {

	private AtrScreenData() {
	}

	public static <T extends SavedRailBase<T, U>, U extends AreaBase<U, T>> T savedRail(SavedRailScreenBase<T, U> screen) {
		return screen.savedRailBase;
	}

	/** False for transport that never stops, such as a cable car: it has no waiting times or train numbers. */
	public static boolean hasSchedule(SavedRailScreenBase<?, ?> screen) {
		return screen.showScheduleControls;
	}

	public static org.mtr.mapping.holder.BlockPos pos(TrainSensorScreenBase screen) {
		return screen.blockPos;
	}
}
