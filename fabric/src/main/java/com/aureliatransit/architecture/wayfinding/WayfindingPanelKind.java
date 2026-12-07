package com.aureliatransit.architecture.wayfinding;

/**
 * Which consumer draws a wayfinding panel. Layout code uses it to decide which fields show and how.
 */
public enum WayfindingPanelKind {
	/** Tall entrance totem: station name, lines, entrance/exit label. */
	ENTRANCE_PYLON,
	/** Wall directional sign: arrow, destination, lines, service label. */
	WALL_DIRECTION,
	/** Hanging directional sign (same content as wall). */
	HANGING_DIRECTION,
	/** Street / landmark / connection blade. */
	STREET,
	/** Small pictogram sign with a short caption. */
	PICTOGRAM,
	/** Platform/track sign: platform, direction, destination, lines. */
	PLATFORM,
	/** Exit sign: exit label and exit destinations. */
	EXIT,
	/** Bus stop / e-paper header: stop name, routes. */
	BUS_STOP,
	/** Passenger information terminal (1.2): its metadata feeds the terminal UI; the idle face shows the station name. */
	TERMINAL,
	/** Station information board (1.3): one of the {@link BoardView}s, laid out by {@link StationBoardLayout}. */
	BOARD,
	/** Line diagram over a platform (StationSticker port): the stops of the line from this platform on, drawn from MTR. */
	LINE_DIAGRAM,
	/** Network map board (StationSticker port): every line of the station's network, this station marked. */
	NETWORK_MAP,
	/** Next stations sign (StationSticker port): where trains from each side of the platform go next. */
	NEXT_STATIONS,
	/** Next train display (StationSticker port): the next service from the nearest platform and its minutes. */
	NEXT_TRAIN;

	/**
	 * Whether the panel draws itself from MTR's routes and the sign's position, with nothing to edit.
	 */
	public boolean automatic() {
		return this == LINE_DIAGRAM || this == NETWORK_MAP || this == NEXT_STATIONS || this == NEXT_TRAIN;
	}

	public static WayfindingPanelKind byOrdinal(int ordinal) {
		final WayfindingPanelKind[] values = values();
		return ordinal >= 0 && ordinal < values.length ? values[ordinal] : WALL_DIRECTION;
	}
}
