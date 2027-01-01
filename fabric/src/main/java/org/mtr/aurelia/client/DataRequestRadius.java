package org.mtr.aurelia.client;

import org.mtr.core.data.Position;

/**
 * How far around the camera the client asks the server for rails, stations and vehicles. The server only sends data inside the
 * request radius, so a fast camera has to ask for more than it can see or it reaches the edge before the next answer arrives.
 * <ul>
 * <li>The radius grows by the distance the camera covers in two seconds (as in #331) plus the server's last answer time (at most
 * two more seconds): with one request out at a time, the data has to last until the answer is back.</li>
 * <li>Speed is smoothed over the last requests, so one jittery gap does not double the radius.</li>
 * <li>A jump faster than any train is a teleport, a respawn or a portal: it adds nothing, so a {@code /tp} does not ask the
 * server for everything within 512 blocks. It is looked for every tick ({@link #onMove}): averaged over the time between two
 * requests, a short {@code /tp} looks like a fast train.</li>
 * <li>Only one request is out at a time, so a busy server is asked as often as it can answer; a lost answer is given up on after
 * {@link #ANSWER_TIMEOUT_MILLIS}.</li>
 * </ul>
 * Pure logic with the clock passed in, so it can be checked without a game.
 */
public final class DataRequestRadius {

	/** Data kept ahead of the camera: seconds of travel at the smoothed speed. */
	static final double LEAD_SECONDS = 2;
	/** At most this much more lead when the server answers slowly. */
	static final long MAX_ANSWER_LEAD_MILLIS = 2000;
	/** About 1,080 km/h: faster than any train, so a jump at this speed is a teleport. */
	static final double TELEPORT_BLOCKS_PER_SECOND = 300;
	/** The extra radius never passes 32 chunks. */
	static final long MAX_EXTRA_RADIUS = 32 * 16;
	/** Gaps longer than this (a pause, a new world) measure no speed. */
	static final long MAX_SPEED_GAP_MILLIS = 5000;
	/** An answer that has not come back after this long is treated as lost, and the next request may go. */
	static final long ANSWER_TIMEOUT_MILLIS = 3000;
	/** This far from where the last request was made, its answer no longer covers the camera's surroundings. */
	private static final double MAX_BLOCKS_FROM_REQUEST = 32;
	/** Ticks can come close together when the game catches up, so a step is measured over at least this long. */
	private static final long MIN_STEP_MILLIS = 50;
	/** A step this long (a world still loading, a hang) says nothing about speed. */
	private static final long MAX_STEP_MILLIS = 1000;
	/** Weight of the newest speed sample. */
	private static final double SMOOTHING = 0.5;

	private Position lastStepPosition;
	private long lastStepMillis;
	private boolean jumped;
	private Position lastPosition;
	private long lastRequestMillis;
	private double blocksPerSecond;
	private long requestSentMillis = -1;
	private long answerMillis;

	public static final DataRequestRadius INSTANCE = new DataRequestRadius();

	/** False while the last request is still waiting for its answer. */
	public synchronized boolean canSend(long nowMillis) {
		return requestSentMillis < 0 || nowMillis - requestSentMillis > ANSWER_TIMEOUT_MILLIS;
	}

	/**
	 * True when the camera has gone well away from where it last asked. New chunks start a request too, but while joining they can
	 * all arrive before the server has put the player in place, and a player who then stands still would see no rails or trains.
	 */
	public synchronized boolean isFarFromLastRequest(Position cameraPosition) {
		return lastPosition != null && distance(lastPosition, cameraPosition) > MAX_BLOCKS_FROM_REQUEST;
	}

	/** Call every client tick with the camera's position, so a teleport or a portal between two requests is seen as one. */
	public synchronized void onMove(Position cameraPosition, long gameMillis) {
		if (lastStepPosition != null) {
			final long elapsedMillis = gameMillis - lastStepMillis;
			jumped |= elapsedMillis < 0 || elapsedMillis > MAX_STEP_MILLIS
					|| distance(lastStepPosition, cameraPosition) * 1000 / Math.max(elapsedMillis, MIN_STEP_MILLIS) > TELEPORT_BLOCKS_PER_SECOND;
		}
		lastStepPosition = cameraPosition;
		lastStepMillis = gameMillis;
	}

	/**
	 * Call when a request is sent. {@code gameMillis} measures speed (it stops while the game is paused); {@code nowMillis}
	 * is wall-clock time, for the server's answer time. Returns the radius to ask for.
	 */
	public synchronized long onRequest(Position cameraPosition, long baseRadius, long gameMillis, long nowMillis) {
		final Position previousPosition = lastPosition;
		final long elapsedMillis = gameMillis - lastRequestMillis;
		lastPosition = cameraPosition;
		lastRequestMillis = gameMillis;
		requestSentMillis = nowMillis;
		final boolean jumpedSinceLast = jumped;
		jumped = false;

		if (jumpedSinceLast || previousPosition == null || elapsedMillis <= 0 || elapsedMillis > MAX_SPEED_GAP_MILLIS) {
			blocksPerSecond = 0;
		} else {
			final double sample = distance(previousPosition, cameraPosition) * 1000 / elapsedMillis;
			blocksPerSecond = sample > TELEPORT_BLOCKS_PER_SECOND ? 0 : blocksPerSecond == 0 ? sample : blocksPerSecond + (sample - blocksPerSecond) * SMOOTHING;
		}

		final double leadSeconds = LEAD_SECONDS + Math.min(answerMillis, MAX_ANSWER_LEAD_MILLIS) / 1000D;
		return baseRadius + Math.min(Math.round(blocksPerSecond * leadSeconds), MAX_EXTRA_RADIUS);
	}

	/** Call when the server's answer arrives. */
	public synchronized void onAnswer(long nowMillis) {
		if (requestSentMillis >= 0) {
			answerMillis = Math.max(0, nowMillis - requestSentMillis);
			requestSentMillis = -1;
		}
	}

	private static double distance(Position position1, Position position2) {
		return Math.sqrt(Math.pow(position2.getX() - position1.getX(), 2) + Math.pow(position2.getY() - position1.getY(), 2) + Math.pow(position2.getZ() - position1.getZ(), 2));
	}
}
