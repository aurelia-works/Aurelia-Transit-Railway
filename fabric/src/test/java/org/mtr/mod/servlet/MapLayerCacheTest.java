package org.mtr.mod.servlet;

import org.junit.jupiter.api.Test;
import org.mtr.libraries.com.google.gson.JsonObject;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** While someone edits the railway, every viewer's question searched all lines again, on the thread that moves the trains. */
class MapLayerCacheTest {

	private final AtomicLong edits = new AtomicLong();
	private final AtomicInteger builds = new AtomicInteger();
	private final Supplier<JsonObject> builder = () -> {
		builds.incrementAndGet();
		return new JsonObject();
	};

	@Test
	void questionsAskedBetweenEditsShareOneBuild() {
		final MapLayerServlet.Cached cached = new MapLayerServlet.Cached(60_000, edits::get);
		final long start = System.currentTimeMillis();
		assertEquals(0, cached.waitMillis(start, start), "the first question is answered at once");
		cached.get(start, builder);

		edits.incrementAndGet();
		final long wait = cached.waitMillis(start + 10, start + 10);
		assertTrue(wait > 0 && wait <= MapLayerServlet.REBUILD_MILLIS, "an edit is waited for, " + wait + " ms");
		assertEquals(0, cached.waitMillis(start + 10, start + 10 + MapLayerServlet.REBUILD_MILLIS));

		// all of them asked before this build, so it answers them all, whatever was edited meanwhile
		cached.get(start - 10, builder);
		edits.incrementAndGet();
		assertEquals(0, cached.waitMillis(start - 10, start + 20), "a question older than the build is answered from it");
		cached.get(start - 10, builder);
		assertEquals(1, builds.get());
	}

	@Test
	void aBuildThatFailedIsTriedAgain() {
		final MapLayerServlet.Cached cached = new MapLayerServlet.Cached(60_000, edits::get);
		final JsonObject before = cached.get(System.currentTimeMillis(), builder);
		edits.incrementAndGet();
		assertThrows(IllegalStateException.class, () -> cached.get(System.currentTimeMillis() + 1, () -> {
			throw new IllegalStateException("failed");
		}));
		assertNotSame(before, cached.get(System.currentTimeMillis() + 1, builder), "the map from before the edit counts as current");
	}
}
