package org.mtr.aurelia.ride;

import java.util.List;

/**
 * What the riding info box shows about the vehicle the player rides, copied out of MTR's client data by
 * {@code MtrBridge.rideInfo}. Names are already the plain English part of MTR's names.
 *
 * @param destination   last stop of the route, empty when the vehicle is not on a route
 * @param routeName     the route's name, empty when the vehicle is not on a route
 * @param routeColor    the route's colour, RGB
 * @param speedKmh      current speed
 * @param currentStop   the station whose platform the train stands at with its doors open, empty otherwise
 * @param nextStop      the next stop, empty when there is none
 * @param laterStops    the stops after {@code nextStop}, in order
 * @param arriving      the next stop is close: within {@code AnnouncerLogic}'s "arriving" distance
 * @param metresToNext  straight-line distance from the train's head to the middle of the next platform, NaN when unknown
 * @param changes       other lines that call at the next stop, one per route, without this route
 */
public record RideInfo(String destination, String routeName, int routeColor, long speedKmh, String currentStop, String nextStop,
					   List<String> laterStops, boolean arriving, double metresToNext, List<Change> changes) {

	/** A line the passenger can change to: its name and colour (RGB). */
	public record Change(String routeName, int color) {
	}

	public boolean onRoute() {
		return !routeName.isEmpty();
	}
}
