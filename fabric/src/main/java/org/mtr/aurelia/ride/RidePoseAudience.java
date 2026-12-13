package org.mtr.aurelia.ride;

import java.util.UUID;

/**
 * Who is sent a rider's pose: the players in the rider's world close enough to track the rider, and the players who hold a
 * seat on the same vehicle. Minecraft tracks a player up to one chunk past the server's view distance, so the square used
 * here, that far on each side, holds everyone who can see the rider. A player who comes near later gets the pose within a
 * few seconds, because a riding client repeats its pose every 5 seconds and a pose is forgotten after
 * {@link RidePose.Others#EXPIRE_MILLIS}.
 */
public final class RidePoseAudience {

	private final SeatClaims seatClaims;
	private final double riderX;
	private final double riderZ;
	private final double reach;
	private final long seatVehicleId;

	/**
	 * @param viewDistance  the server's view distance, in chunks
	 * @param seatVehicleId the vehicle the rider holds a seat on, or 0
	 */
	public RidePoseAudience(SeatClaims seatClaims, double riderX, double riderZ, int viewDistance, long seatVehicleId) {
		this.seatClaims = seatClaims;
		this.riderX = riderX;
		this.riderZ = riderZ;
		reach = (viewDistance + 1) * 16;
		this.seatVehicleId = seatVehicleId;
	}

	/**
	 * Whether a player in the rider's world at that position should get the pose.
	 */
	public boolean includes(UUID uuid, double x, double z, long nowMillis) {
		if (Math.abs(x - riderX) <= reach && Math.abs(z - riderZ) <= reach) {
			return true;
		}
		return seatVehicleId != 0 && seatClaims.holdsSeatOn(uuid, seatVehicleId, nowMillis);
	}
}
