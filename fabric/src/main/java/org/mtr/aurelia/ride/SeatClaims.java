package org.mtr.aurelia.ride;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Which player holds which seat, on the server: one rider per seat. A seated rider's client repeats its claim with the ride
 * pose every few seconds, so a claim older than {@link RidePose.Others#EXPIRE_MILLIS} is let go (the player left, or logged
 * out seated).
 */
public final class SeatClaims {

	/** No seat: sitting anywhere, or standing. */
	public static final int NONE = -1;
	/** Sent back to a rider whose seat someone else holds. */
	public static final int DENIED = -2;
	public static final SeatClaims SERVER = new SeatClaims();
	/** Seats a player may not take: booked by someone else who is on the train (seat booking sets this). Never null. */
	public static volatile Reserved reserved = (uuid, vehicleId, car, seat) -> false;

	private final Map<UUID, Claim> claims = new HashMap<>();

	/**
	 * @return {@code false} when another player holds that seat. The player's earlier seat is kept then, so the caller's
	 * {@link #release} still says which vehicle it was on and the seat mates there hear that it is free
	 */
	public synchronized boolean claim(UUID uuid, long vehicleId, int car, int seat, long nowMillis) {
		if (reserved.against(uuid, vehicleId, car, seat)) {
			return false;
		}
		final Iterator<Map.Entry<UUID, Claim>> iterator = claims.entrySet().iterator();
		boolean taken = false;
		while (iterator.hasNext()) {
			final Map.Entry<UUID, Claim> entry = iterator.next();
			final Claim claim = entry.getValue();
			if (nowMillis - claim.millis > RidePose.Others.EXPIRE_MILLIS) {
				iterator.remove();
			} else if (!entry.getKey().equals(uuid) && claim.vehicleId == vehicleId && claim.car == car && claim.seat == seat) {
				taken = true;
			}
		}
		if (taken) {
			return false;
		}
		claims.put(uuid, new Claim(vehicleId, car, seat, nowMillis));
		return true;
	}

	/**
	 * @return the vehicle the player held a seat on, or 0
	 */
	public synchronized long release(UUID uuid) {
		final Claim claim = claims.remove(uuid);
		return claim == null ? 0 : claim.vehicleId;
	}

	/**
	 * Who sits in that seat, or {@code null}.
	 */
	public synchronized UUID holder(long vehicleId, int car, int seat, long nowMillis) {
		for (final Map.Entry<UUID, Claim> entry : claims.entrySet()) {
			final Claim claim = entry.getValue();
			if (claim.vehicleId == vehicleId && claim.car == car && claim.seat == seat && nowMillis - claim.millis <= RidePose.Others.EXPIRE_MILLIS) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * Whether that player holds a seat on that vehicle.
	 */
	public synchronized boolean holdsSeatOn(UUID uuid, long vehicleId, long nowMillis) {
		final Claim claim = claims.get(uuid);
		return claim != null && claim.vehicleId == vehicleId && nowMillis - claim.millis <= RidePose.Others.EXPIRE_MILLIS;
	}

	@FunctionalInterface
	public interface Reserved {
		boolean against(UUID uuid, long vehicleId, int car, int seat);
	}

	private record Claim(long vehicleId, int car, int seat, long millis) {
	}
}
