package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;

import javax.annotation.Nullable;
import java.util.function.IntUnaryOperator;

/**
 * A day as 24 bars, one an hour, with the night darker than the day. Drag across it to draw how many trains leave;
 * with Shift a drag sets the whole day. A small one only shows the day and is pressed as a whole.
 */
final class DayChart extends PictureWidget {

	private static final int AXIS = 11;
	private static final int NIGHT = 0xFF070A12;
	private static final int DAY = 0xFF131A28;

	/** What a drag changes. */
	interface Change {
		void set(int hour, int value);
	}

	private final IntUnaryOperator values;
	/** What the top of the chart stands for, and the most a drag can set. */
	private final int most;
	private final int limit;
	@Nullable
	private final Change change;
	@Nullable
	private final Runnable released;
	@Nullable
	private final Runnable open;
	private int picked = -1;
	private int hovered = -1;
	private double lastX;
	private double lastY;

	private DayChart(int height, IntUnaryOperator values, int most, int limit, @Nullable Change change, @Nullable Runnable released, @Nullable Runnable open) {
		super(height, Text.translatable("gui.aurelia.depot_window.tab.timetable"));
		this.values = values;
		this.most = Math.max(1, most);
		this.limit = limit;
		this.change = change;
		this.released = released;
		this.open = open;
	}

	/** One to draw in. */
	static DayChart drawn(IntUnaryOperator values, int most, int limit, Change change, Runnable released) {
		return new DayChart(60, values, most, limit, change, released, null);
	}

	/** One to look at; a press on it does {@code open}, when there is something to open. */
	static DayChart shown(int height, IntUnaryOperator values, int most, @Nullable Runnable open) {
		return new DayChart(height, values, most, most, null, null, open);
	}

	/** The hour the pointer is on, or else the one last drawn, or -1. */
	int hour() {
		return hovered >= 0 ? hovered : picked;
	}

	/** The hour last drawn, which typing changes. */
	int picked() {
		return picked;
	}

	void pick(int hour) {
		picked = Math.max(0, Math.min(23, hour));
	}

	private Box plot() {
		return new Box(getX() + 1, getY() + 1, width - 2, height - 2 - (height > 40 ? AXIS : 0));
	}

	private int hourAt(double mouseX) {
		return Math.max(0, Math.min(23, (int) Math.floor((mouseX - plot().x()) * 24 / plot().w())));
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		final Box plot = plot();
		final boolean inside = active && plot.contains(mouseX, mouseY);
		final boolean pressed = open != null && place(new Box(getX(), getY(), width, height), mouseX, mouseY, Text.translatable("gui.aurelia.depot_window.set_times.help"), open);
		hovered = inside && open == null ? hourAt(mouseX) : -1;
		context.fill(getX(), getY(), getX() + width, getY() + height, AureliaPalette.FIELD);
		for (int hour = 0; hour < 24; hour++) {
			final int left = plot.x() + plot.w() * hour / 24;
			final int right = plot.x() + plot.w() * (hour + 1) / 24;
			final boolean lit = change != null && (hour == hovered || hour == picked);
			context.fill(left, plot.y(), right, plot.bottom(), lit ? AureliaPalette.RAISED_HOVER : hour < 6 || hour >= 19 ? NIGHT : DAY);
			final int value = values.applyAsInt(hour);
			if (value > 0) {
				final int top = plot.bottom() - Math.max(2, (int) Math.round(Math.min(1, value / (double) most) * (plot.h() - 3)));
				final int colour = lit || pressed ? AureliaChrome.mix(AureliaPalette.LINE_BUILD, 0xFFFFFFFF, 0.35F) : AureliaPalette.LINE_BUILD;
				context.fill(left + 1, top, right, plot.bottom(), lit ? colour : AureliaChrome.mix(AureliaPalette.FIELD, colour, 0.72F));
				context.fill(left + 1, top, right, top + 2, colour);
			}
		}
		if (height > 40) {
			// a line for every whole train an hour, and the clock underneath
			for (int value = 4; change != null && value < most; value += 4) {
				final int y = plot.bottom() - (int) Math.round(value / (double) most * (plot.h() - 3));
				context.fill(plot.x(), y, plot.right(), y + 1, 0x18FFFFFF);
			}
			for (int hour = 0; hour <= 24; hour += width < 180 ? 6 : 3) {
				final String label = String.valueOf(hour);
				final int x = plot.x() + plot.w() * hour / 24;
				context.fill(Math.min(plot.right() - 1, x), plot.bottom(), Math.min(plot.right() - 1, x) + 1, plot.bottom() + 2, AureliaPalette.CONTROL_BORDER);
				context.drawText(font(), label, Math.max(plot.x(), Math.min(plot.right() - font().getWidth(label), x - font().getWidth(label) / 2)), plot.bottom() + 3, AureliaPalette.TEXT_DIM, false);
			}
			if (change != null) {
				now(context, plot);
			}
		}
		AureliaChrome.frame(context, getX(), getY(), width, height - (height > 40 ? AXIS : 0), pressed || inside && change != null ? AureliaPalette.CONTROL_BORDER : AureliaPalette.LINE);
	}

	/** Where the world's clock is now. */
	private static void now(DrawContext context, Box plot) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.world != null) {
			final long ticks = Math.floorMod(client.world.getTimeOfDay() + 6000, 24000L);
			final int x = plot.x() + (int) (plot.w() * ticks / 24000);
			context.fill(x, plot.y(), x + 1, plot.bottom(), 0xB0FFFFFF);
			context.fill(x - 1, plot.y(), x + 2, plot.y() + 2, 0xFFFFFFFF);
		}
	}

	private int valueAt(double mouseY) {
		final Box plot = plot();
		return Math.max(0, Math.min(limit, (int) Math.round((plot.bottom() - mouseY) / (plot.h() - 3) * most)));
	}

	/** Every hour between the last place and this one, so a fast drag leaves no gaps. */
	private void draw(double mouseX, double mouseY) {
		if (Screen.hasShiftDown()) {
			for (int hour = 0; hour < 24; hour++) {
				change.set(hour, valueAt(mouseY));
			}
		} else {
			final int from = hourAt(lastX);
			final int to = hourAt(mouseX);
			final int steps = Math.abs(to - from);
			for (int i = 0; i <= steps; i++) {
				final double t = steps == 0 ? 1 : i / (double) steps;
				if (i > 0 || steps == 0) {
					change.set(from + (int) Math.signum(to - from) * i, valueAt(lastY + (mouseY - lastY) * t));
				}
			}
		}
		picked = hourAt(mouseX);
		lastX = mouseX;
		lastY = mouseY;
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		if (change == null) {
			super.onClick(mouseX, mouseY);
		} else {
			lastX = mouseX;
			lastY = mouseY;
			draw(mouseX, mouseY);
		}
	}

	@Override
	protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
		if (change != null) {
			draw(mouseX, mouseY);
		}
	}

	@Override
	public void onRelease(double mouseX, double mouseY) {
		if (released != null) {
			released.run();
		}
	}

	/** Left and right choose an hour, up and down change it. */
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (change == null || !active) {
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		final int along = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
		final int up = keyCode == GLFW.GLFW_KEY_UP ? 1 : keyCode == GLFW.GLFW_KEY_DOWN ? -1 : 0;
		if (along == 0 && up == 0) {
			return false;
		}
		if (along != 0 || picked < 0) {
			pick(picked < 0 ? 8 : picked + along);
		} else {
			change.set(picked, Math.max(0, Math.min(limit, values.applyAsInt(picked) + up)));
			released.run();
		}
		return true;
	}

	/** Minecraft 1.20.4's wheel turn; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	/** The wheel changes the hour under the pointer by one step. */
	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (change == null || !active || !plot().contains(mouseX, mouseY) || amount == 0) {
			return false;
		}
		picked = hourAt(mouseX);
		change.set(picked, Math.max(0, Math.min(limit, values.applyAsInt(picked) + (amount > 0 ? 1 : -1))));
		released.run();
		return true;
	}
}
