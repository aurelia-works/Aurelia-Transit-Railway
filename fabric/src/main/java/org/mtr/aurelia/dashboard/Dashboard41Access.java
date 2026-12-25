package org.mtr.aurelia.dashboard;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * What the MTR 4.1-style dashboard layout needs from MTR's dashboard screen, implemented by {@code Dashboard41Mixin}.
 */
public interface Dashboard41Access {

	/** {@link Dashboard41#PINS_NONE} or {@link Dashboard41#PINS_PLACES}. */
	int atr$pinTab();

	/** Shows ATR's list of the player's places over MTR's list, or MTR's list again with {@link Dashboard41#PINS_NONE}. */
	void atr$setPinTab(int pinTab);

	/** The tabs of the top bar from left to right: MTR's three, then {@code places}. */
	ClickableWidget[] atr$tabs(ClickableWidget places);

	/** MTR's buttons that are not about the map, for the menu: the system map, operations, the resource pack creator, options. */
	List<ButtonWidget> atr$menuButtons();

	/** The buttons at the foot of the list: Add for each tab and Done. */
	List<ClickableWidget> atr$addButtons();

	/** The open tab: {@link Dashboard41#TAB_STATIONS} to {@link Dashboard41#TAB_PLACES}. */
	int atr$openTab();

	/** Opens a tab as if its button were pressed. */
	void atr$openTab(int tab);

	/** The button of the open tab when it is one of MTR's, else null. */
	@Nullable
	ClickableWidget atr$openTabButton();

	/** Whether MTR shows "Add Station", "Add Route" or "Add Depot" under the list. */
	boolean atr$hasAddButton();

	/** Whether the map shows the level the player stands on instead of the ground from above. */
	boolean atr$levelView();

	void atr$setLevelView(boolean level);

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
