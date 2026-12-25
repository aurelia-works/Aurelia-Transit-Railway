package org.mtr.aurelia.dashboard;

import net.minecraft.client.gui.widget.ClickableWidget;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * What the MTR 4.1-style dashboard layout needs from MTR's dashboard screen, implemented by {@code Dashboard41Mixin}.
 */
public interface Dashboard41Access {

	/** {@link Dashboard41#PINS_NONE}, {@link Dashboard41#PINS_HOMES} or {@link Dashboard41#PINS_LANDMARKS}. */
	int atr$pinTab();

	/** Shows ATR's home or landmark list over MTR's list, or MTR's list again with {@link Dashboard41#PINS_NONE}. */
	void atr$setPinTab(int pinTab);

	/** Right edge of the last top tab, after Stations through Landmarks have been fitted. */
	int atr$tabsEnd();

	/** Fits Stations, Routes, Depots, Homes and Landmarks into the gap before the map controls. */
	void atr$placeTopTabs(ClickableWidget homes, ClickableWidget landmarks);

	/** Where MTR's buttons start in the bottom bar, so ATR's buttons stop short of them. */
	int atr$bottomRight();

	/** The open tab: {@link Dashboard41#TAB_STATIONS} to {@link Dashboard41#TAB_LANDMARKS}. */
	int atr$openTab();

	/** The button of the open tab when it is one of MTR's, else null. */
	@Nullable
	ClickableWidget atr$openTabButton();

	/** Whether MTR shows "Add Station", "Add Route" or "Add Depot" under the list. */
	boolean atr$hasAddButton();

	WidgetMapCameraAccess atr$camera();

	/** Whether the map's right-click menu is open. */
	boolean atr$mapMenuOpen();

	/** MTR's own answers to its list's Edit, Draw area (or edit stops) and Delete buttons. */
	Consumer<DashboardListItem> atr$edit();

	Consumer<DashboardListItem> atr$redraw();

	Consumer<DashboardListItem> atr$delete();

	/** MTR's station, route or depot list on the left, in either layout. */
	org.mtr.mod.screen.DashboardList atr$dashboardList();
}
