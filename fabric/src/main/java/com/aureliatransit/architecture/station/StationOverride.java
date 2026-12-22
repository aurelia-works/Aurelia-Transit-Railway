package com.aureliatransit.architecture.station;

import java.util.Objects;

/**
 * One player edit of a planned cell, saved with the station: the block to stand there instead of the planner's choice. The
 * override is applied after every planning rule, so a fine edit never changes the rest of the plan.
 *
 * @param blockId a namespaced block id, or {@code minecraft:air} to clear the cell
 * @param front   where the block's front points
 * @param state   extra block state properties, empty for none
 * @param over    the {@link Role} the plan had in the cell when it was edited, {@link #AIR} for none, empty for an edit saved before this was
 */
public record StationOverride(String blockId, LocalDir front, String state, String over) {

	/** What an edit of a cell the plan left empty stands on. */
	public static final String AIR = "AIR";

	public StationOverride {
		Objects.requireNonNull(blockId, "blockId");
		Objects.requireNonNull(front, "front");
		Objects.requireNonNull(state, "state");
		Objects.requireNonNull(over, "over");
	}

	public StationOverride(String blockId, LocalDir front) {
		this(blockId, front, "", "");
	}

	/** This edit, made over a cell the plan had given to {@code over}. */
	public StationOverride over(String over) {
		return new StationOverride(blockId, front, state, over);
	}
}
