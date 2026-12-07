package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.aurelia.client.SeatBookingClient;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.ride.SeatBookings;

import java.util.ArrayList;
import java.util.List;

/**
 * Seat booking at a ticket machine: pick a train due at this station, then a coach, then a seat. Kept plain on purpose;
 * the layout may be restyled.
 */
public final class SeatBookingScreen extends Screen {

	private static final int MARGIN = 8;
	private static final int TOP = 32;

	private enum Step {TRAIN, COACH, SEAT}

	private final BlockPos machine;
	private Step step = Step.TRAIN;
	private SimpleListWidget<Object> list;
	private ButtonWidget nextButton;
	private ButtonWidget backButton;
	private Object selected;
	private SeatBookingClient.Train train;
	private int coach = -1;

	public SeatBookingScreen(BlockPos machine) {
		super(Text.translatable("gui.aurelia.booking.title"));
		this.machine = machine;
	}

	@Override
	protected void init() {
		final int listWidth = Math.min(320, width - MARGIN * 2);
		final int x = (width - listWidth) / 2;
		list = addDrawableChild(new SimpleListWidget<>(client, x, TOP, listWidth, height - 64 - TOP, value -> {
			selected = value;
			updateButtons();
		}));
		final int half = (listWidth - 4) / 2;
		backButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"), button -> back()).dimensions(x, height - 52, half, 20).build());
		nextButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.booking.next"), button -> next()).dimensions(x + half + 4, height - 52, half, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close()).dimensions(width / 2 - 75, height - 26, 150, 20).build());
		refresh();
	}

	private void refresh() {
		final List<SimpleListWidget.Item<Object>> items = new ArrayList<>();
		switch (step) {
			case TRAIN -> SeatBookingClient.trainsAt(machine).forEach(due -> items.add(new SimpleListWidget.Item<>(
					Text.translatable("gui.aurelia.booking.train_row", due.line(), due.destination(), Math.max(0, Math.round(due.etaMillis() / 60_000D))),
					AureliaPalette.TEXT, due)));
			case COACH -> {
				for (int car = 0; car < train.cars(); car++) {
					final List<SeatBookingClient.SeatChoice> seats = SeatBookingClient.seats(train.vehicleId(), car);
					final int free = (int) seats.stream().filter(seat -> !seat.booked()).count();
					if (!seats.isEmpty()) {
						items.add(new SimpleListWidget.Item<>(Text.translatable("gui.aurelia.booking.coach_row", SeatBookings.coachLetter(car), free),
								free > 0 ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, car));
					}
				}
			}
			case SEAT -> SeatBookingClient.seats(train.vehicleId(), coach).forEach(seat -> items.add(new SimpleListWidget.Item<>(
					Text.translatable(seat.booked() ? "gui.aurelia.booking.seat_taken_row" : "gui.aurelia.booking.seat_row", seat.number()),
					seat.booked() ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT, seat)));
		}
		selected = null;
		list.setItems(items, null);
		updateButtons();
	}

	private void updateButtons() {
		backButton.active = step != Step.TRAIN;
		nextButton.setMessage(Text.translatable(step == Step.SEAT ? "gui.aurelia.booking.book" : "gui.aurelia.booking.next"));
		nextButton.active = selected != null && !(selected instanceof SeatBookingClient.SeatChoice seat && seat.booked());
	}

	private void next() {
		if (selected instanceof SeatBookingClient.Train picked) {
			train = picked;
			step = Step.COACH;
		} else if (selected instanceof Integer picked) {
			coach = picked;
			step = Step.SEAT;
		} else if (selected instanceof SeatBookingClient.SeatChoice seat && !seat.booked()) {
			SeatBookingClient.book(train, coach, seat);
			client.setScreen(null);
			return;
		} else {
			return;
		}
		refresh();
	}

	private void back() {
		step = step == Step.SEAT ? Step.COACH : Step.TRAIN;
		refresh();
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		final Text heading = switch (step) {
			case TRAIN -> title;
			case COACH -> Text.translatable("gui.aurelia.booking.pick_coach", train.line(), train.destination());
			case SEAT -> Text.translatable("gui.aurelia.booking.pick_seat", SeatBookings.coachLetter(coach));
		};
		context.drawCenteredTextWithShadow(textRenderer, heading, width / 2, 12, AureliaPalette.TEXT);
		if (step == Step.TRAIN && list.children().isEmpty()) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.booking.no_trains"), width / 2, height / 2, AureliaPalette.TEXT_DIM);
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
