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
 */
public record RideInfo(String destination, String routeName, int routeColor, long speedKmh, String currentStop, String nextStop,
					   List<String> laterStops, boolean arriving) {

	public boolean onRoute() {
		return !routeName.isEmpty() && !nextStop.isEmpty();
	}
}
