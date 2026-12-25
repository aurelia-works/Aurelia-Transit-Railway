package org.mtr.aurelia.dashboard;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A button that opens a short list beside it: the kind of transport, what to add, and everything that is not about the map.
 * Its rows are buttons of their own, so the keyboard and the narrator reach them.
 */
final class DashboardMenu {

	private static final int ROW = 18;
	private static final int PAD = 8;
	/** Between the button and its list. */
	private static final int GAP = 4;
	private static final int ARROW = 7;

	private final Head head;
	private final List<Row> rows = new ArrayList<>();
	private boolean open;

	DashboardMenu(Text name) {
		head = new Head(name);
	}

	/** @param chosen whether this row is the one in use now, for a list to choose from */
	DashboardMenu row(Text name, BooleanSupplier chosen, Runnable press) {
		final Row row = new Row(name, chosen, press);
		row.visible = false;
		rows.add(row);
		return this;
	}

	List<ClickableWidget> widgets() {
		final List<ClickableWidget> all = new ArrayList<>(rows);
		all.add(0, head);
		return all;
	}

	int width() {
		return AureliaFont.strong().getWidth(head.getMessage()) + 2 * PAD + ARROW + 3;
	}

	/** At the top of the map, its list under it and inside the window. */
	void place(int x, int y, int screenWidth) {
		wide(x, y, width(), false);
		final int width = rowWidth();
		rows.forEach(row -> row.setX(Math.min(x, screenWidth - Dashboard41.MARGIN - width)));
	}

	/** As wide as its place, its list over it or under it. */
	void wide(int x, int y, int width, boolean up) {
		head.setX(x);
		head.setY(y);
		head.setWidth(width);
		int rowY = up ? y - GAP - rows.size() * ROW : y + Dashboard41.BAR + GAP;
		for (final Row row : rows) {
			row.setX(x);
			row.setY(rowY);
			row.setWidth(Math.max(width, rowWidth()));
			rowY += ROW;
		}
	}

	private int rowWidth() {
		return Math.max(width(), rows.stream().mapToInt(row -> AureliaFont.ui().getWidth(row.getMessage())).max().orElse(0) + 2 * PAD + 6);
	}

	boolean isEmpty() {
		return rows.isEmpty();
	}

	void show(boolean visible, boolean active) {
		head.visible = visible;
		head.active = active;
		if (!visible || !active) {
			open(false);
		}
	}

	boolean isOpen() {
		return open;
	}

	void open(boolean open) {
		this.open = open;
		rows.forEach(row -> row.visible = open);
	}

	/** Every click while the list is open is its own: on a row it does that, anywhere else it closes the list. */
	boolean click(double mouseX, double mouseY, int button) {
		if (head.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (!open) {
			return false;
		}
		for (final Row row : rows) {
			if (row.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
		}
		open(false);
		return true;
	}

	private final class Head extends ButtonWidget {

		private Head(Text name) {
			super(0, 0, 0, Dashboard41.BAR, name, button -> open(!open), DEFAULT_NARRATION_SUPPLIER);
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, open || isHovered() && active ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
			final int colour = AureliaChrome.labelColor(active);
			context.drawText(AureliaFont.strong(), getMessage(), getX() + PAD, getY() + 5, colour, false);
			final int x = getX() + width - PAD - ARROW;
			for (int i = 0; i < 4; i++) {
				final int y = getY() + (open ? 10 - i : 7 + i);
				context.fill(x + i, y, x + ARROW - i, y + 1, active ? AureliaPalette.TEXT_DIM : colour);
			}
			if (isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.focusRing(context, getX(), getY(), width, height);
			}
		}
	}

	private final class Row extends ButtonWidget {

		private final BooleanSupplier chosen;

		private Row(Text name, BooleanSupplier chosen, Runnable press) {
			super(0, 0, 0, ROW, name, button -> {
				open(false);
				press.run();
			}, DEFAULT_NARRATION_SUPPLIER);
			this.chosen = chosen;
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final boolean first = rows.get(0) == this;
			context.getMatrices().push();
			context.getMatrices().translate(0, 0, 100);
			if (first) {
				// one face for the whole list, under its first row
				AureliaChrome.panel(context, getX() - 2, getY() - 2, width + 4, rows.size() * ROW + 4, AureliaPalette.RAISED);
			}
			if (isHovered() || isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, AureliaPalette.RAISED_HOVER);
			}
			context.drawText(AureliaFont.ui(), getMessage(), getX() + PAD, getY() + 5, chosen.getAsBoolean() ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT, false);
			context.getMatrices().pop();
		}
	}
}
