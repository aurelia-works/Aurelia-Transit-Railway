package org.mtr.aurelia.client.map;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The maps asked for the lines' shapes every 30 s only, so another player's edit stayed unseen that long. */
class LiveNetworkAskTest {

	@Test
	void anEditBringsTheNextQuestionForward() throws ReflectiveOperationException {
		assertFalse(due(12_000, 10_000, false, false), "nothing changed: not before 30 s");
		assertTrue(due(40_000, 10_000, false, false), "nothing changed: after 30 s");
		assertTrue(due(12_000, 10_000, false, true), "changed: after 2 s");
		assertFalse(due(10_500, 10_000, false, true), "edits in a row do not ask each time");
		assertFalse(due(12_000, 10_000, true, true), "never while an answer is awaited");
	}

	private static boolean due(long now, long askedAt, boolean waiting, boolean changed) throws ReflectiveOperationException {
		final Method method = LiveNetwork.class.getDeclaredMethod("due", long.class, long.class, boolean.class, boolean.class, int.class);
		method.setAccessible(true);
		return (boolean) method.invoke(null, now, askedAt, waiting, changed, 30_000);
	}
}
