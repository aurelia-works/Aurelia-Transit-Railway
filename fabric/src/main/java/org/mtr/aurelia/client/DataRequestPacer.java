package org.mtr.aurelia.client;

import org.mtr.core.data.ClientData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

/**
 * Client-tick state, independent of rendering FPS and chunk arrival timing. A request replaces the server's
 * entire subscription for this player, so it stays centred on the camera and must also shrink after a stop.
 */
public final class DataRequestPacer {

	public static final DataRequestPacer INSTANCE = new DataRequestPacer(Integer.getInteger("atr.walkingCoverageBlocks", 200));

	private static final int SAMPLE_MILLIS = 250;
	private static final int MAX_EXTRA = 32 * 16; // #331's ceiling above the requested view
	private final int walkingBlocks;
	private Position previousTick;
	private long previousMillis;
	private Position sample;
	private long sampleMillis;
	private int lookAhead;
	private int slowSamples;
	private boolean previousFast;
	private Position requestedAt;
	private long requestMillis;
	private long requestedRadius;
	private long requestedView;
	private boolean recenter;
	private boolean dense;
	private boolean shrinking;

	public DataRequestPacer(int walkingBlocks) {
		this.walkingBlocks = Math.max(0, Math.min(walkingBlocks, 256));
	}

	public void reset() {
		previousTick = null;
		requestedAt = null;
		sample = null;
		shrinking = false;
		dense = false;
	}

	/** Return the radius to send now, or zero. The caller clears the chunk deadline only after a send. */
	public long tick(long now, Position camera, long viewBlocks, boolean riding, long chunkDeadline, int cachedRails) {
		final long elapsed = now - previousMillis;
		if (previousTick == null || elapsed < 0 || elapsed > 5000) {
			requestedAt = null;
			requestMillis = now + (riding ? 250 : 500);
			resetSpeed(now, camera);
		} else {
			// Test the individual step, not the whole distance between requests: portals and teleports are not trains.
			final double maxStep = 16 + elapsed * 0.4;
			if (distanceSquared(previousTick, camera) > maxStep * maxStep) {
				resetSpeed(now, camera);
			} else if (now - sampleMillis >= SAMPLE_MILLIS) {
				final double speed = Math.sqrt(distanceSquared(sample, camera)) * 1000 / (now - sampleMillis);
				final boolean movingFast = speed >= 10;
				if (movingFast) {
					// A newly positioned camera can move several blocks in one tick before settling. Riders
					// get immediate lead; other cameras need two fast samples, not a single correction.
					if (riding || previousFast) {
						lookAhead = Math.min(MAX_EXTRA, (int) Math.round(speed * 2.25 / 16) * 16);
					}
					slowSamples = 0;
				} else if (++slowSamples >= 2) {
					lookAhead = 0;
				}
				previousFast = movingFast;
				sampleMillis = now;
				sample = camera;
			}
		}
		previousMillis = now;
		previousTick = camera;

		// Dense networks make both each reply and every subsequent server tick more expensive. In that case
		// overlap the walking reserve with the speed reserve rather than stacking them. Do not flap at a boundary.
		if (cachedRails >= 1200) {
			dense = true;
		} else if (cachedRails <= 600) {
			dense = false;
		}
		final long floor = Math.max(viewBlocks, walkingBlocks);
		final long radius = dense ? Math.max(floor, viewBlocks + lookAhead) : Math.min(viewBlocks + MAX_EXTRA, floor + lookAhead);
		final long age = now - requestMillis;
		if (requestedAt == null) {
			if (age < 0) {
				return 0;
			}
		} else {
			final boolean fast = lookAhead > 0 || requestedRadius > floor;
			if (age < (recenter ? 250 : fast ? 600 : 1200)) {
				return 0;
			}
			final long reserve = requestedRadius - viewBlocks;
			// Keep half the reserve for latency. At 500 km/h an 80-block ceiling re-centred every
			// 0.6 s and sent more bytes on sparse networks than #331, despite sending fewer requests.
			final long stride = Math.min(128, Math.max(16, reserve / 2));
			final double travelSquared = distanceSquared(requestedAt, camera);
			final boolean moved = travelSquared >= stride * stride;
			final boolean resize = requestedView != viewBlocks || Math.abs(radius - requestedRadius) >= 32 || lookAhead == 0 && requestedRadius > floor;
			// Don't turn a chunk burst into a burst of whole-network scans. Still service a queued event at rest.
			final int maxWait = fast || travelSquared == 0 ? 2000 : 8000;
			final boolean due = chunkDeadline > 0 && now >= chunkDeadline - (riding ? 250 : 0) && (reserve < 32 || age >= maxWait);
			if (!recenter && !moved && !resize && !due) {
				return 0;
			}
		}
		recenter = false;
		shrinking = requestedAt != null && radius < requestedRadius;
		requestedAt = camera;
		requestMillis = now;
		requestedRadius = radius;
		requestedView = viewBlocks;
		return radius;
	}

	/**
	 * The bundled Core skips DataResponse.write() when a smaller subscription only returns IDs to keep.
	 * Trim only when the server and our latest radius agree on the exact non-empty subset. A missing,
	 * stale or partial reply must never evict an in-range rail. No wire-format or Core changes are required.
	 */
	public void trimAfterShrink(JsonReader reply, ClientData client) {
		if (!shrinking || requestedAt == null) {
			return;
		}
		final ObjectOpenHashSet<String> kept = new ObjectOpenHashSet<>();
		reply.iterateStringArray("railsToKeep", kept::clear, kept::add);
		if (kept.isEmpty() || kept.size() >= client.rails.size()) {
			return;
		}
		int inRange = 0;
		for (final Rail rail : client.rails) {
			if (rail.closeTo(requestedAt, requestedRadius)) {
				if (!kept.contains(rail.getHexId())) {
					return;
				}
				inRange++;
			}
		}
		if (inRange == kept.size()) {
			shrinking = false;
			client.rails.removeIf(rail -> !kept.contains(rail.getHexId()));
			client.sync();
		}
	}

	private void resetSpeed(long now, Position camera) {
		sample = camera;
		sampleMillis = now;
		lookAhead = 0;
		slowSamples = 0;
		previousFast = false;
		recenter = true;
	}

	private static double distanceSquared(Position a, Position b) {
		final double x = a.getX() - b.getX();
		final double y = a.getY() - b.getY();
		final double z = a.getZ() - b.getZ();
		return x * x + y * y + z * z;
	}
}
