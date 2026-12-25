package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyCodes;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.SeatBookingClient.SeatChoice;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.Box;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * One coach from above, lying along the screen with its front at the left: every seat where it is in the train, with its back
 * drawn on the side it is on. A narrow window cuts a long coach in two halves, one under the other, so a seat stays big enough
 * to press.
 */
final class SeatMap extends ClickableWidget {

	static final int FREE = 0xFF3F7FE0;
	static final int TAKEN = 0xFF343C4A;
	static final int YOURS = 0xFFF2A81D;
	static final int PICKED = AureliaPalette.ACCENT;
	private static final int FLOOR = 0xFF1B212C;
	private static final int SHELL = 0xFFC3CBD8;
	/** The smallest a block gets before the coach is cut in two. */
	private static final double SMALL = 11;
	private static final double LARGE = 26;
	private static final double SEAT = 0.52;
	private static final int WALL = 3;

	private final List<SeatChoice> seats;
	private final Consumer<SeatChoice> pick;
	private final double front;
	private final double half;
	private final double length;
	private final int halves;
	private final double scale;
	@Nullable
	private SeatChoice pointed;
	private int picked = -1;

	SeatMap(Box box, List<SeatChoice> seats, Consumer<SeatChoice> pick) {
		super(box.x(), box.y(), box.w(), box.h(), Text.empty());
		this.seats = seats;
		this.pick = pick;
		double least = 0;
		double most = 0;
		double side = 1;
		for (final SeatChoice seat : seats) {
			least = Math.min(least, seat.z());
			most = Math.max(most, seat.z());
			side = Math.max(side, Math.abs(seat.x()));
		}
		front = least - 1.2;
		length = most + 1.2 - front;
		half = side + 0.4;
		final double whole = Math.min((box.w() - 2 * WALL) / length, (box.h() - 2 * WALL) / (2 * half));
		final double cut = Math.min((box.w() - 2 * WALL) / (length / 2), (box.h() - 4 * WALL - 4) / (4 * half));
		halves = whole < SMALL && cut > whole ? 2 : 1;
		scale = Math.min(LARGE, halves == 2 ? cut : whole);
	}

	private Box half(int index) {
		final int w = (int) Math.round(length / halves * scale) + 2 * WALL;
		final int h = (int) Math.round(2 * half * scale) + 2 * WALL;
		return new Box(getX() + (width - w) / 2, getY() + (height - halves * h - (halves - 1) * 4) / 2 + index * (h + 4), w, h);
	}

	private Box place(SeatChoice seat) {
		final int index = halves == 2 && seat.z() - front > length / 2 ? 1 : 0;
		final Box part = half(index);
		final int size = Math.max(5, (int) Math.round(SEAT * scale));
		final double along = (seat.z() - front - index * length / 2) * scale;
		return new Box((int) Math.round(part.x() + WALL + along - size / 2.0), (int) Math.round(part.y() + WALL + (half - seat.x()) * scale - size / 2.0), size, size);
	}

	/** Marks the seat to book; -1 for none. */
	void picked(int number) {
		picked = number;
	}

	/** The seat under the pointer. */
	@Nullable
	SeatChoice pointed() {
		return pointed;
	}

	/** Whether a seat is against the side of the coach, with no other seat between it and the window. */
	boolean window(SeatChoice seat) {
		return seats.stream().noneMatch(other -> Math.abs(other.z() - seat.z()) < 0.4 && other.x() * seat.x() > 0 && Math.abs(other.x()) > Math.abs(seat.x()) + 0.2);
	}

	/** Whether another seat looks back at this one from across a table's width. */
	boolean opposite(SeatChoice seat) {
		return seats.stream().anyMatch(other -> other.facingZ() * seat.facingZ() < 0 && Math.abs(other.x() - seat.x()) < 0.3 && (other.z() - seat.z()) * seat.facingZ() > 0 && Math.abs(other.z() - seat.z()) < 2.4);
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		for (int i = 0; i < halves; i++) {
			final Box part = half(i);
			AureliaChrome.rounded(context, part.x(), part.y(), part.w(), part.h(), 2, SHELL);
			context.fill(part.x() + 2, part.y() + 2, part.right() - 2, part.bottom() - 2, FLOOR);
			if (halves == 2) {
				// the cut end is open: the coach goes on in the other half
				final int cut = i == 0 ? part.right() - 2 : part.x();
				context.fill(cut, part.y() + 2, cut + 2, part.bottom() - 2, FLOOR);
			}
		}
		final TextRenderer textRenderer = AureliaFont.ui();
		pointed = null;
		for (final SeatChoice seat : seats) {
			final Box at = place(seat);
			final boolean over = isHovered() && at.contains(mouseX, mouseY);
			if (over) {
				pointed = seat;
			}
			final boolean chosen = seat.number() == picked;
			final int colour = seat.mine() ? YOURS : seat.booked() ? TAKEN : chosen ? PICKED : FREE;
			context.fill(at.x(), at.y(), at.right(), at.bottom(), over && !seat.booked() ? AureliaChrome.mix(colour, 0xFFFFFFFF, 0.3F) : colour);
			// the back of the seat, on the side the sitter leans on
			final int back = AureliaChrome.mix(colour, 0xFF000000, 0.45F);
			final int thick = Math.max(1, at.w() / 6);
			if (Math.abs(seat.facingZ()) >= Math.abs(seat.facingX())) {
				final int x = seat.facingZ() > 0 ? at.x() : at.right() - thick;
				context.fill(x, at.y(), x + thick, at.bottom(), back);
			} else {
				final int y = seat.facingX() > 0 ? at.bottom() - thick : at.y();
				context.fill(at.x(), y, at.right(), y + thick, back);
			}
			final String number = Integer.toString(seat.number());
			if (at.w() >= 13 || at.w() >= 8 && number.length() == 1) {
				context.drawText(textRenderer, number, at.x() + (at.w() - textRenderer.getWidth(number) + 1) / 2, at.y() + (at.h() - 7) / 2, seat.booked() && !seat.mine() ? AureliaPalette.TEXT_DISABLED : 0xFFFFFFFF, false);
			} else if (seat.booked() && !seat.mine()) {
				context.fill(at.x() + at.w() / 2 - 1, at.y() + at.h() / 2 - 1, at.x() + at.w() / 2 + 1, at.y() + at.h() / 2 + 1, AureliaPalette.TEXT_DISABLED);
			}
			if (chosen || over) {
				AureliaChrome.frame(context, at.x() - 1, at.y() - 1, at.w() + 2, at.h() + 2, 0xFFFFFFFF);
			}
		}
		if (isFocused() && AureliaUi.keyboardNavigation()) {
			AureliaChrome.focusRing(context, getX(), getY(), width, height);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != 0 || !isMouseOver(mouseX, mouseY)) {
			return false;
		}
		for (final SeatChoice seat : seats) {
			if (place(seat).contains(mouseX, mouseY)) {
				if (!seat.booked()) {
					playDownSound(MinecraftClient.getInstance().getSoundManager());
					pick.accept(seat);
				}
				break;
			}
		}
		return true;
	}

	/** The arrow keys go through the free seats by number. */
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		final int way = keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_UP ? -1 : KeyCodes.isToggle(keyCode) && picked < 0 ? 1 : 0;
		if (way == 0) {
			return false;
		}
		SeatChoice best = null;
		for (final SeatChoice seat : seats) {
			if (!seat.booked() && (picked < 0 || (seat.number() - picked) * way > 0) && (best == null || (best.number() - seat.number()) * way > 0)) {
				best = seat;
			}
		}
		if (best != null) {
			pick.accept(best);
		}
		return true;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		appendDefaultNarrations(builder);
	}
}
