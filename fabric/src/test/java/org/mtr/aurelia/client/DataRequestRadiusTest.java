package org.mtr.aurelia.client;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;

import static org.junit.jupiter.api.Assertions.*;

public final class DataRequestRadiusTest {

	/** #331 read a /tp as a 4,000 blocks/s camera and asked the server for everything within 640 blocks. */
	@Test
	public void teleportAsksForNoMore() {
		final DataRequestRadius radius = new DataRequestRadius();
		radius.onRequest(new Position(0, 64, 0), 128, 1000, 1000);
		radius.onAnswer(1050);
		assertEquals(128, radius.onRequest(new Position(2000, 64, 0), 128, 1500, 1500));
	}

	/** Between two requests a 140 block /tp averages 280 blocks/s, which passed for a fast train and asked for 640 blocks too. */
	@Test
	public void shortTeleportAsksForNoMore() {
		final DataRequestRadius radius = new DataRequestRadius();
		radius.onMove(new Position(0, 64, 0), 1000);
		radius.onRequest(new Position(0, 64, 0), 128, 1000, 1000);
		radius.onAnswer(1050);
		for (long t = 1050; t <= 1500; t += 50) {
			radius.onMove(new Position(t < 1300 ? 0 : 140, 64, 0), t);
		}
		assertEquals(128, radius.onRequest(new Position(140, 64, 0), 128, 1500, 1500));
	}

	/** A 350 km/h train (97 blocks/s) still gets two seconds of travel ahead, and a stalled server's request is not repeated. */
	@Test
	public void fastTrainKeepsDataAheadWithOneRequestOut() {
		final DataRequestRadius radius = new DataRequestRadius();
		long x = 0;
		long sent = 0;
		for (long t = 1000; t <= 5000; t += 250) {
			x += 24;
			radius.onMove(new Position(x, 64, 0), t);
			sent = radius.onRequest(new Position(x, 64, 0), 128, t, t);
			radius.onAnswer(t + 50);
		}
		assertTrue(sent >= 128 + 190, "radius " + sent);
		radius.onRequest(new Position(x + 24, 64, 0), 128, 5250, 5250);
		assertFalse(radius.canSend(5500));
		assertTrue(radius.canSend(5250 + DataRequestRadius.ANSWER_TIMEOUT_MILLIS + 1));
	}
}
