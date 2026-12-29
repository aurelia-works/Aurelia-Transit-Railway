package org.mtr.aurelia.depot;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One "Start my trains" request at a time, from its planning to its answer: two planned side by side take the same siding, or
 * lay one over the other, and both are "Line N". Server thread only.
 */
public final class LineStartTurns {

	/** Server ticks a request may take, half a minute; MTR answers within a few. */
	public static final int MAX_TICKS = 600;

	public interface Request {
		/** Starts the work, which ends with {@link LineStartTurns#done}. */
		void begin();

		/** No end came in time. */
		void giveUp();
	}

	private final Map<UUID, Request> waiting = new LinkedHashMap<>();
	@Nullable
	private Request current;
	private int ticks;

	/** Begins the request now, or after those before it. A player's newer request replaces the one still waiting. */
	public void ask(UUID player, Request request) {
		waiting.put(player, request);
		next();
	}

	/** Whether this request still has the turn: one that was given up must not change the world any more. */
	public boolean holds(Request request) {
		return current == request;
	}

	public void done(Request request) {
		if (current == request) {
			current = null;
			next();
		}
	}

	public void tick() {
		if (current != null && ++ticks >= MAX_TICKS) {
			final Request late = current;
			late.giveUp();
			done(late);
		}
	}

	public void clear() {
		waiting.clear();
		current = null;
	}

	private void next() {
		if (current == null && !waiting.isEmpty()) {
			final Iterator<Request> first = waiting.values().iterator();
			current = first.next();
			first.remove();
			ticks = 0;
			current.begin();
		}
	}
}
