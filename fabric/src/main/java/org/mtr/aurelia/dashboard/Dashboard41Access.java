package org.mtr.aurelia.dashboard;

/**
 * What the MTR 4.1-style dashboard layout needs from MTR's dashboard screen, implemented by {@code Dashboard41Mixin}.
 */
public interface Dashboard41Access {

	/** {@link Dashboard41#PINS_NONE}, {@link Dashboard41#PINS_HOMES} or {@link Dashboard41#PINS_LANDMARKS}. */
	int atr$pinTab();

	/** Shows ATR's home or landmark list over MTR's list, or MTR's list again with {@link Dashboard41#PINS_NONE}. */
	void atr$setPinTab(int pinTab);

	/** Where MTR's Stations / Routes / Depots tabs end in the top bar, so ATR's Homes and Landmarks tabs follow them. */
	int atr$tabsEnd();

	/** Where MTR's buttons start in the bottom bar, so ATR's buttons stop short of them. */
	int atr$bottomRight();

	/** Centres the map on a world position, keeping the zoom. */
	void atr$centerMap(double x, double z);
}
