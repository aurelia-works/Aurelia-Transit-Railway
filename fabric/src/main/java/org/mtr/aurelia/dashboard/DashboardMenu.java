package org.mtr.aurelia.dashboard;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A button in the dashboard's top bar that opens a short list under it: the kind of transport, and everything that is not
 * about the map. Its rows are buttons of their own, so the keyboard and the narrator reach them.
 */
final class DashboardMenu {

	private static final int ROW = 18;
	private static final int PAD = 8;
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
		return MinecraftClient.getInstance().textRenderer.getWidth(head.getMessage()) + 2 * PAD + ARROW + 3;
	}

	void place(int x, int screenWidth) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		head.setX(x);
		head.setY(0);
		head.setWidth(width());
		final int width = Math.max(width(), rows.stream().mapToInt(row -> font.getWidth(row.getMessage())).max().orElse(0) + 2 * PAD + 6);
		int y = Dashboard41.BAR;
		for (final Row row : rows) {
			row.setX(Math.min(x, screenWidth - width));
			row.setY(y);
			row.setWidth(width);
			y += ROW;
		}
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
			if (open || isHovered() && active) {
				context.fill(getX(), getY(), getX() + width, getY() + height - 1, AureliaPalette.RAISED_HOVER);
			}
			final int colour = AureliaChrome.labelColor(active);
			context.drawText(MinecraftClient.getInstance().textRenderer, getMessage(), getX() + PAD, getY() + 6, colour, false);
			final int x = getX() + width - PAD - ARROW;
			for (int i = 0; i < 4; i++) {
				final int y = getY() + (open ? 11 - i : 8 + i);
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
			final boolean last = rows.get(rows.size() - 1) == this;
			context.getMatrices().push();
			context.getMatrices().translate(0, 0, 100);
			context.fill(getX() - 1, getY(), getX() + width + 1, getY() + height + (last ? 1 : 0), AureliaPalette.OUTLINE);
			context.fill(getX(), getY(), getX() + width, getY() + height, isHovered() || isFocused() && AureliaUi.keyboardNavigation() ? AureliaPalette.RAISED_HOVER : AureliaPalette.SURFACE);
			if (chosen.getAsBoolean()) {
				context.fill(getX(), getY(), getX() + 2, getY() + height, AureliaPalette.LINE_BUILD);
			}
			context.drawText(MinecraftClient.getInstance().textRenderer, getMessage(), getX() + PAD, getY() + 5, AureliaPalette.TEXT, false);
			context.getMatrices().pop();
		}
	}
}
