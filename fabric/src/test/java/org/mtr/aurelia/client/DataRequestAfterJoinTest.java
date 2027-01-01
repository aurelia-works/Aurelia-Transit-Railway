package org.mtr.aurelia.client;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;

import static org.junit.jupiter.api.Assertions.*;

public final class DataRequestAfterJoinTest {

	/**
	 * While joining, the client stood at Minecraft's placeholder (8, 65, 8) when it asked, and the server put it at its station
	 * afterwards. It stood still, no chunk loaded any more, and it saw a trackbed without rails or trains.
	 */
	@Test
	public void asksAgainOnceTheServerHasPutThePlayerInPlace() {
		final DataRequestRadius radius = new DataRequestRadius();
		assertFalse(radius.isFarFromLastRequest(new Position(8, 65, 8)), "nothing was asked yet: the first chunk starts that");
		radius.onRequest(new Position(8, 65, 8), 96, 1000, 1000);
		radius.onAnswer(1050);
		assertTrue(radius.isFarFromLastRequest(new Position(177, -58, 7)));
		radius.onRequest(new Position(177, -58, 7), 96, 1600, 1600);
		assertFalse(radius.isFarFromLastRequest(new Position(177, -58, 7)), "asked there now, so once is enough");
	}

	/** Walking about a station asks for nothing extra: new chunks already take care of that. */
	@Test
	public void aFewStepsAskForNothing() {
		final DataRequestRadius radius = new DataRequestRadius();
		radius.onRequest(new Position(100, 64, 100), 96, 1000, 1000);
		assertFalse(radius.isFarFromLastRequest(new Position(120, 66, 90)));
	}
}
