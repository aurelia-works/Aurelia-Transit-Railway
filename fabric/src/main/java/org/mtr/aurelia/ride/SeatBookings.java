package org.mtr.aurelia.ride;

import org.mtr.aurelia.announce.StationName;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Seat bookings, on the server: which lines take bookings (off unless switched on, per line) and who booked which seat of
 * which train. A booking only keeps the seat for its holder: others may sit there until the holder boards that train, then
 * they are asked to move ({@link #reservedAgainst}). It ends when the holder gets off that train, or if they never board.
 *
 * <p>Pure: no Minecraft. The lines are saved with the world; the bookings themselves live only while the server runs, like
 * the trains they name.
 */
public final class SeatBookings {

	/** A booking nobody boards with lapses after this long. */
	public static final long UNUSED_MILLIS = 30 * 60_000L;
	/** Fallback if a connected client never reports getting off. */
	public static final long ABOARD_MILLIS = 3 * 60 * 60_000L;
	/** At most this many bookings each. */
	public static final int PER_PLAYER = 4;
	public static final int MAX_CARS = 64;

	public enum Result {BOOKED, OFF, TAKEN, LIMIT, INVALID}

	private final Set<String> lines = new HashSet<>();
	private final List<Booking> bookings = new ArrayList<>();

	/** Whether a line, by its key (the English name in lower case), takes seat bookings. */
	public boolean on(String line) {
		return lines.contains(line);
	}

	/**
	 * @return whether anything changed
	 */
	public boolean set(String line, boolean on) {
		if (line.isEmpty()) {
			return false;
		}
		return on ? lines.add(line) : lines.remove(line);
	}

	public Set<String> lines() {
		return Collections.unmodifiableSet(lines);
	}

	public List<Booking> bookings() {
		return Collections.unmodifiableList(bookings);
	}

	public Result book(UUID holder, long vehicleId, int car, int seat, String line, long now) {
		if (vehicleId == 0 || car < 0 || car >= MAX_CARS || seat < 0 || seat >= SeatSpots.MAX_SPOTS) {
			return Result.INVALID;
		}
		if (!on(line)) {
			return Result.OFF;
		}
		int mine = 0;
		for (final Booking booking : bookings) {
			if (booking.vehicleId == vehicleId && booking.car == car && booking.seat == seat) {
				return Result.TAKEN;
			}
			if (booking.holder.equals(holder)) {
				mine++;
			}
		}
		if (mine >= PER_PLAYER) {
			return Result.LIMIT;
		}
		bookings.add(new Booking(holder, vehicleId, car, seat, now, false));
		return Result.BOOKED;
	}

	/**
	 * Whether {@code player} must not sit in that seat: someone else booked it and is on the train.
	 */
	public boolean reservedAgainst(UUID player, long vehicleId, int car, int seat) {
		for (final Booking booking : bookings) {
			if (booking.aboard && booking.vehicleId == vehicleId && booking.car == car && booking.seat == seat) {
				return !booking.holder.equals(player);
			}
		}
		return false;
	}

	/**
	 * The holder got on {@code vehicleId}: their bookings on it now keep the seat.
	 *
	 * @return those bookings, for asking whoever sits there to move
	 */
	public List<Booking> boarded(UUID holder, long vehicleId, long now) {
		final List<Booking> kept = new ArrayList<>();
		for (int i = 0; i < bookings.size(); i++) {
			final Booking booking = bookings.get(i);
			if (booking.holder.equals(holder) && booking.vehicleId == vehicleId) {
				final Booking aboard = new Booking(holder, vehicleId, booking.car, booking.seat, now, true);
				bookings.set(i, aboard);
				kept.add(aboard);
			}
		}
		return kept;
	}

	/**
	 * The holder got off {@code vehicleId}: their bookings on it are used up.
	 *
	 * @return whether any ended
	 */
	public boolean left(UUID holder, long vehicleId) {
		return bookings.removeIf(booking -> booking.holder.equals(holder) && booking.vehicleId == vehicleId && booking.aboard);
	}

	/** A disconnected rider cannot send the normal departure packet. Keep tickets for later trains. */
	boolean disconnected(UUID holder) {
		return bookings.removeIf(booking -> booking.aboard && booking.holder.equals(holder));
	}

	/**
	 * Drops bookings that lapsed.
	 *
	 * @return whether any did
	 */
	public boolean expire(long now) {
		boolean changed = false;
		final Iterator<Booking> iterator = bookings.iterator();
		while (iterator.hasNext()) {
			final Booking booking = iterator.next();
			if (now - booking.sinceMillis > (booking.aboard ? ABOARD_MILLIS : UNUSED_MILLIS)) {
				iterator.remove();
				changed = true;
			}
		}
		return changed;
	}

	/**
	 * The key of the line a route with this MTR name belongs to: its English name in lower case, so both directions of a line
	 * share one switch. Empty for a route without a name.
	 */
	public static String lineKey(String routeName) {
		final String name = StationName.routeName(routeName).trim();
		return name.isEmpty() ? "" : StationName.of(name).english().trim().toLowerCase(Locale.ROOT);
	}

	/** UK style: coach A at the front, then B, C; after Z, AA, AB. */
	public static String coachLetter(int car) {
		final StringBuilder letters = new StringBuilder();
		int left = car;
		do {
			letters.insert(0, (char) ('A' + left % 26));
			left = left / 26 - 1;
		} while (left >= 0);
		return letters.toString();
	}

	/**
	 * @param sinceMillis when it was made, or when the holder boarded
	 */
	public record Booking(UUID holder, long vehicleId, int car, int seat, long sinceMillis, boolean aboard) {
	}
}
