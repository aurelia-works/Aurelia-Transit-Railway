package org.mtr.aurelia.ride;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/**
 * A rider's pose goes to the players who can see the rider and to the rider's seat mates, not to the whole world. A gap
 * here leaves a nearby rider drawn standing while seated, or a seat drawn free while held.
 */
public final class RidePoseAudienceTest {

	private static final UUID MATE = new UUID(0, 1);
	private static final UUID STRANGER = new UUID(0, 2);
	private static final long VEHICLE = 42;
	private static final long NOW = 1_000_000;

	@Test
	public void playersWhoCanSeeTheRiderGetThePose() {
		// View distance 10: a player is tracked up to 11 chunks (176 blocks) away on each axis
		final RidePoseAudience audience = new RidePoseAudience(new SeatClaims(), 1000.5, -2000.5, 10, 0);
		Assertions.assertTrue(audience.includes(STRANGER, 1000.5, -2000.5, NOW));
		Assertions.assertTrue(audience.includes(STRANGER, 1176.5, -1824.5, NOW));
		Assertions.assertTrue(audience.includes(STRANGER, 824.5, -2176.5, NOW));
	}

	@Test
	public void farPlayersDoNotGetThePose() {
		final RidePoseAudience audience = new RidePoseAudience(new SeatClaims(), 1000.5, -2000.5, 10, 0);
		Assertions.assertFalse(audience.includes(STRANGER, 1177, -2000.5, NOW));
		Assertions.assertFalse(audience.includes(STRANGER, 1000.5, -1823, NOW));
		Assertions.assertFalse(audience.includes(STRANGER, 50_000, 50_000, NOW));
	}

	@Test
	public void seatMatesOnALongTrainGetThePoseFromAnyDistance() {
		final SeatClaims seatClaims = new SeatClaims();
		Assertions.assertTrue(seatClaims.claim(MATE, VEHICLE, 9, 3, NOW));
		final RidePoseAudience audience = new RidePoseAudience(seatClaims, 0, 0, 2, VEHICLE);
		Assertions.assertTrue(audience.includes(MATE, 300, 0, NOW));
		Assertions.assertFalse(audience.includes(STRANGER, 300, 0, NOW));
		// A mate on another train, or one who stood up, is a stranger again
		Assertions.assertFalse(new RidePoseAudience(seatClaims, 0, 0, 2, VEHICLE + 1).includes(MATE, 300, 0, NOW));
		seatClaims.release(MATE);
		Assertions.assertFalse(audience.includes(MATE, 300, 0, NOW));
	}

	@Test
	public void aRiderStandingUpStillReachesFarSeatMates() {
		final SeatClaims seatClaims = new SeatClaims();
		Assertions.assertTrue(seatClaims.claim(MATE, VEHICLE, 9, 3, NOW));
		Assertions.assertTrue(seatClaims.claim(STRANGER, VEHICLE, 1, 0, NOW));
		// The rider's seat is let go first; the vehicle it was on still decides who hears that it is free
		final long seatVehicleId = seatClaims.release(STRANGER);
		Assertions.assertEquals(VEHICLE, seatVehicleId);
		Assertions.assertTrue(new RidePoseAudience(seatClaims, 0, 0, 2, seatVehicleId).includes(MATE, 300, 0, NOW));
		Assertions.assertEquals(0, seatClaims.release(STRANGER));
	}

	@Test
	public void aRiderDeniedANewSeatStillTellsFarSeatMatesTheOldOneIsFree() {
		final UUID holder = new UUID(0, 3);
		final SeatClaims seatClaims = new SeatClaims();
		Assertions.assertTrue(seatClaims.claim(MATE, VEHICLE, 9, 3, NOW));
		Assertions.assertTrue(seatClaims.claim(holder, VEHICLE, 2, 0, NOW));
		Assertions.assertTrue(seatClaims.claim(STRANGER, VEHICLE, 1, 0, NOW));
		// The rider asks for a held seat: denied, so the server lets the old seat go the same way as standing up
		Assertions.assertFalse(seatClaims.claim(STRANGER, VEHICLE, 2, 0, NOW));
		final long seatVehicleId = seatClaims.release(STRANGER);
		Assertions.assertEquals(VEHICLE, seatVehicleId);
		Assertions.assertTrue(new RidePoseAudience(seatClaims, 0, 0, 2, seatVehicleId).includes(MATE, 300, 0, NOW));
		Assertions.assertNull(seatClaims.holder(VEHICLE, 1, 0, NOW));
	}
}
