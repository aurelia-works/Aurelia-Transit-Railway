package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.mtr.aurelia.depot.TrackGapSync;

import javax.annotation.Nullable;

/** The server's last answer to "where does the track stop?", for the Depot health screen. */
public final class TrackGapClient {

	public enum State {IDLE, ASKED, ANSWERED}

	private static State state = State.IDLE;
	private static long askedDepotId;
	@Nullable
	private static TrackGapSync.Answer answer;

	private TrackGapClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TrackGapSync.ANSWER, (client, handler, buf, response) -> {
			final long depotId = buf.readLong();
			final TrackGapSync.Answer read = TrackGapSync.read(buf, depotId);
			client.execute(() -> {
				if (state == State.ASKED && depotId == askedDepotId) {
					answer = read;
					state = State.ANSWERED;
				}
			});
		});
		ServerLeft.register(TrackGapClient::forget);
	}

	/** False on a server without this feature. */
	public static boolean available() {
		return ClientPlayNetworking.canSend(TrackGapSync.ASK);
	}

	public static void ask(long depotId) {
		if (available()) {
			answer = null;
			state = State.ASKED;
			askedDepotId = depotId;
			ClientPlayNetworking.send(TrackGapSync.ASK, TrackGapSync.request(depotId));
		}
	}

	public static void forget() {
		answer = null;
		state = State.IDLE;
	}

	public static State state() {
		return state;
	}

	/** Null while waiting, and when the server could not tell. */
	@Nullable
	public static TrackGapSync.Answer answer() {
		return answer;
	}
}
