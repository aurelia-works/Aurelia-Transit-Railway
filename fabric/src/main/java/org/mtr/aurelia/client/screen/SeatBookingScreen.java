package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.SeatBookingClient;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.TileGrid;
import org.mtr.aurelia.ride.SeatBookings;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Seat booking at a ticket machine: pick a train due at this station, then a seat in the coach drawn from above. The train
 * stands over it with how full every coach is; a coach is one press away.
 */
public final class SeatBookingScreen extends AureliaFrame {

	private enum Step {TRAIN, SEAT}

	private static final int COACH_HEIGHT = 24;
	private static final int LEGEND = 12;

	private final BlockPos machine;
	private Step step = Step.TRAIN;
	private SeatBookingClient.Train train;
	private int coach = -1;
	@Nullable
	private SeatBookingClient.SeatChoice seat;
	@Nullable
	private AureliaButton book;
	@Nullable
	private SeatMap map;
	private List<SeatBookingClient.SeatChoice> seats = List.of();
	private Box legend = new Box(0, 0, 0, 0);

	public SeatBookingScreen(BlockPos machine) {
		super(Text.translatable("gui.aurelia.booking.title"), null);
		this.machine = machine;
	}

	@Override
	protected int maxWidth() {
		return 460;
	}

	@Override
	protected int maxHeight() {
		return 260;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected Text board() {
		return step == Step.TRAIN ? title : Text.literal(train.destination());
	}

	@Override
	protected Text hint() {
		if (step == Step.TRAIN) {
			return Text.translatable("gui.aurelia.booking.pick_train");
		}
		final SeatBookingClient.SeatChoice shown = map != null && map.pointed() != null ? map.pointed() : seat;
		if (shown == null) {
			return Text.translatable(seats.isEmpty() ? "gui.aurelia.booking.no_seats" : "gui.aurelia.booking.pick_seat", SeatBookings.coachLetter(coach));
		}
		if (shown.booked()) {
			return Text.translatable(shown.mine() ? "gui.aurelia.booking.yours" : "gui.aurelia.booking.taken");
		}
		return Text.translatable(map.window(shown) ? "gui.aurelia.booking.seat_window" : "gui.aurelia.booking.seat_aisle", SeatBookings.coachLetter(coach), shown.number()).append(", ").append(Text.translatable("gui.aurelia.booking." + (map.opposite(shown) ? "opposite" : Math.abs(shown.facingX()) > Math.abs(shown.facingZ()) ? "sideways" : shown.facingZ() < 0 ? "forwards" : "backwards")));
	}

	@Override
	protected void build() {
		book = null;
		map = null;
		if (step == Step.TRAIN) {
			addDrawableChild(new OptionList(body, accent()).whenEmpty(Text.translatable("gui.aurelia.booking.no_trains")).set(trains()));
			return;
		}
		book = foot(Text.translatable("gui.aurelia.booking.book_seat", "00"), true, this::book);
		foot(Text.translatable("gui.aurelia.booking.trains"), false, () -> {
			step = Step.TRAIN;
			seat = null;
			clearAndInit();
		});
		buildCoaches();
		seats = SeatBookingClient.seats(train.vehicleId(), coach);
		final Box below = body.afterTop(COACH_HEIGHT + 10);
		legend = new Box(below.x(), below.bottom() - LEGEND, below.w(), LEGEND);
		if (!seats.isEmpty()) {
			map = addDrawableChild(new SeatMap(below.top(below.h() - LEGEND - 4), seats, this::pick));
		}
		pick(seat);
	}

	private List<Option> trains() {
		final List<Option> options = new ArrayList<>();
		for (final SeatBookingClient.Train due : SeatBookingClient.trainsAt(machine)) {
			final String minutes = Long.toString(Math.max(0, Math.round(due.etaMillis() / 60_000D)));
			options.add(Option.action(() -> Text.literal(due.destination()), () -> {
				train = due;
				coach = firstFree();
				step = Step.SEAT;
				clearAndInit();
			}).detail(() -> Text.literal(due.line())).picture(34, 24, (context, x, y) -> {
				// the minutes, as large as on a platform board
				context.getMatrices().push();
				context.getMatrices().translate(x + 17 - textRenderer.getWidth(minutes), y, 0);
				context.getMatrices().scale(2, 2, 1);
				context.drawText(textRenderer, minutes, 0, 0, AureliaPalette.CAUTION, false);
				context.getMatrices().pop();
				final Text unit = Text.translatable("gui.aurelia.booking.minutes");
				context.drawText(textRenderer, unit, x + 17 - textRenderer.getWidth(unit) / 2, y + 17, AureliaPalette.TEXT_DIM, false);
			}));
		}
		return options;
	}

	/** The first coach with a free seat, else the first with seats. */
	private int firstFree() {
		int first = 0;
		for (int car = train.cars() - 1; car >= 0; car--) {
			if (free(car) > 0) {
				first = car;
			}
		}
		return first;
	}

	private int free(int car) {
		return (int) SeatBookingClient.seats(train.vehicleId(), car).stream().filter(each -> !each.booked()).count();
	}

	/** The train along the top, its front at the left: a coach fills up as its seats are taken. */
	private void buildCoaches() {
		final List<TileGrid.Tile> tiles = new ArrayList<>();
		final int w = Math.max(38, Math.min(90, (body.w() - 10) / train.cars() - 2));
		for (int car = 0; car < train.cars(); car++) {
			final int number = car;
			final int all = SeatBookingClient.seats(train.vehicleId(), car).size();
			final int free = free(car);
			final String letter = SeatBookings.coachLetter(car);
			tiles.add(new TileGrid.Tile(Text.translatable(all == 0 ? "gui.aurelia.booking.no_seats" : "gui.aurelia.booking.coach_row", letter, free), w, (context, box) -> {
				final int fill = all == 0 ? 0 : (box.w() - 6) * (all - free) / all;
				context.fill(box.x() + 3, box.bottom() - 6, box.right() - 3, box.bottom() - 3, free == 0 ? SeatMap.TAKEN : SeatMap.FREE);
				context.fill(box.x() + 3, box.bottom() - 6, box.x() + 3 + fill, box.bottom() - 3, SeatMap.TAKEN);
				context.drawText(textRenderer, letter, box.x() + 5, box.y() + 6, AureliaPalette.TEXT, false);
				final String count = Integer.toString(free);
				context.drawText(textRenderer, count, box.right() - 5 - textRenderer.getWidth(count), box.y() + 6, free == 0 ? AureliaPalette.TEXT_DISABLED : AureliaPalette.ACCENT_LIGHT, false);
			}, () -> number == coach, () -> {
				coach = number;
				seat = null;
				clearAndInit();
			}));
		}
		addDrawableChild(new TileGrid(body.top(COACH_HEIGHT + 4), accent(), COACH_HEIGHT).set(tiles));
	}

	private void pick(@Nullable SeatBookingClient.SeatChoice choice) {
		seat = choice;
		if (map != null) {
			map.picked(choice == null ? -1 : choice.number());
		}
		book.active = choice != null;
		book.setMessage(choice == null ? Text.translatable("gui.aurelia.booking.book") : Text.translatable("gui.aurelia.booking.book_seat", choice.number()));
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		if (step != Step.SEAT || seats.isEmpty()) {
			return;
		}
		int x = legend.x();
		final String[] keys = {"free", "taken", "mine"};
		final int[] colours = {SeatMap.FREE, SeatMap.TAKEN, SeatMap.YOURS};
		for (int i = 0; i < keys.length; i++) {
			final Text text = Text.translatable("gui.aurelia.booking.legend." + keys[i]);
			context.fill(x, legend.y() + 2, x + 7, legend.y() + 9, colours[i]);
			AureliaChrome.frame(context, x, legend.y() + 2, 7, 7, AureliaPalette.CONTROL_BORDER);
			context.drawText(textRenderer, text, x + 11, legend.y() + 2, AureliaPalette.TEXT_DIM, false);
			x += 21 + textRenderer.getWidth(text);
		}
		final Text front = Text.translatable("gui.aurelia.booking.front");
		if (x + textRenderer.getWidth(front) < legend.right()) {
			context.drawText(textRenderer, front, legend.right() - textRenderer.getWidth(front), legend.y() + 2, AureliaPalette.TEXT_DIM, false);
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
