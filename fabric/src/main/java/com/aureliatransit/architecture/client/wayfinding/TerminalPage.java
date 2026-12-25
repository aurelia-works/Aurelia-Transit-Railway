package com.aureliatransit.architecture.client.wayfinding;

import java.util.Locale;

/**
 * The pages of the passenger information terminal, in tab order. Service notices and accessibility are part of the station's page.
 */
public enum TerminalPage {
	HOME,
	DEPARTURES,
	MAP,
	STATION,
	PLAN;

	/** Language key suffix of the tab title ({@code screen.<mod>.term_tab.<id>}). */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}
}
