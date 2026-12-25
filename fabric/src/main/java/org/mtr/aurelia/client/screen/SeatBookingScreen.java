package org.mtr.aurelia.client.screen;

import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.SeatBookingClient;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.ride.SeatBookings;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Seat booking at a ticket machine: pick a train due at this station, then a coach, then a seat. */
public final class SeatBookingScreen extends AureliaFrame {

	private enum Step {TRAIN, COACH, SEAT}

	private final BlockPos machine;
	private Step step = Step.TRAIN;
	private SeatBookingClient.Train train;
	private int coach = -1;
	@Nullable
	private SeatBookingClient.SeatChoice seat;
	private OptionList choices;
	@Nullable
	private AureliaButton book;

	public SeatBookingScreen(BlockPos machine) {
		super(Text.translatable("gui.aurelia.booking.title"), null);
		this.machine = machine;
	}

	@Override
	protected int maxWidth() {
		return 340;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected Text hint() {
		return switch (step) {
			case TRAIN -> Text.translatable("gui.aurelia.booking.pick_train");
			case COACH -> Text.translatable("gui.aurelia.booking.pick_coach", train.line(), train.destination());
			case SEAT -> Text.translatable("gui.aurelia.booking.pick_seat", SeatBookings.coachLetter(coach));
		};
	}

	@Override
	protected void build() {
		choices = addDrawableChild(new OptionList(body, accent()).whenEmpty(Text.translatable("gui.aurelia.booking.no_trains")));
		book = null;
		if (step == Step.SEAT) {
			book = foot(Text.translatable("gui.aurelia.booking.book"), true, this::book);
		}
		if (step != Step.TRAIN) {
			foot(Text.translatable("gui.back"), false, () -> go(step == Step.SEAT ? Step.COACH : Step.TRAIN));
		}
		fill();
	}

	private void go(Step next) {
		step = next;
		seat = null;
		clearAndInit();
	}

	private void fill() {
		final List<Option> options = new ArrayList<>();
		switch (step) {
			case TRAIN -> SeatBookingClient.trainsAt(machine).forEach(due -> options.add(Option.action(() -> Text.translatable("gui.aurelia.booking.train_row", due.line(), due.destination(), Math.max(0, Math.round(due.etaMillis() / 60_000D))), () -> {
				train = due;
				go(Step.COACH);
			})));
			case COACH -> {
				for (int car = 0; car < train.cars(); car++) {
					final List<SeatBookingClient.SeatChoice> seats = SeatBookingClient.seats(train.vehicleId(), car);
					if (!seats.isEmpty()) {
						final int free = (int) seats.stream().filter(each -> !each.booked()).count();
						final int picked = car;
						options.add(Option.action(() -> Text.translatable("gui.aurelia.booking.coach_row", SeatBookings.coachLetter(picked), free), () -> {
							coach = picked;
							go(Step.SEAT);
						}).colour(free > 0 ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM));
					}
				}
			}
			case SEAT -> SeatBookingClient.seats(train.vehicleId(), coach).forEach(each -> {
				final Option option = Option.action(() -> Text.translatable(each.booked() ? "gui.aurelia.booking.seat_taken_row" : "gui.aurelia.booking.seat_row", each.number()), () -> {
					seat = each;
					fill();
				}).tile().enabled(() -> !each.booked());
				options.add(seat != null && seat.number() == each.number() ? option.primary() : option);
			});
		}
		choices.set(options);
		if (book != null) {
			book.active = seat != null;
		}
	}

	private void book() {
		if (seat != null && !seat.booked()) {
			SeatBookingClient.book(train, coach, seat);
			client.setScreen(null);
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
