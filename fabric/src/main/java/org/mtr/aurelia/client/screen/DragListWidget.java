package org.mtr.aurelia.client.screen;

import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.route.StopOrder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.function.IntFunction;

/** A scrollable list whose rows can be dragged into a new order. Rows are labelled by their original index. */
public final class DragListWidget extends ClickableWidget {

	public static final int ROW_HEIGHT = 16;
	private static final int DRAG_THRESHOLD = 3;

	private StopOrder order = new StopOrder(0);
	private IntFunction<Text> labelForOriginalIndex = index -> Text.empty();
	private Runnable onChange = () -> {
	};
	private int colour = AureliaPalette.ACCENT;
	private int selected = -1;
	private double scroll;
	private int pressedRow = -1;
	private double pressedY;
	private boolean dragging;
	private double dragY;

	public DragListWidget(int x, int y, int width, int height) {
		super(x, y, width, height, Text.empty());
	}

	/** Whether the selected row can go {@code delta} further. */
	public boolean canMove(int delta) {
		return selected >= 0 && selected + delta >= 0 && selected + delta < order.size();
	}

	/** @param colour the line's own colour, which its stops hang on */
	public void setOrder(StopOrder order, int colour, IntFunction<Text> labelForOriginalIndex, Runnable onChange) {
		this.order = order;
		this.colour = 0xFF000000 | colour;
		this.labelForOriginalIndex = labelForOriginalIndex;
		this.onChange = onChange;
		selected = -1;
		scroll = 0;
		dragging = false;
		pressedRow = -1;
	}

	public void setSelected(int position) {
		selected = position;
		if (position >= 0) {
			final double rowTop = position * ROW_HEIGHT;
			if (rowTop < scroll) {
				scroll = rowTop;
			} else if (rowTop + ROW_HEIGHT > scroll + height) {
				scroll = rowTop + ROW_HEIGHT - height;
			}
		}
	}

	private double maxScroll() {
		return Math.max(0, order.size() * ROW_HEIGHT - height);
	}

	private int rowAt(double mouseY) {
		final int row = (int) Math.floor((mouseY - getY() + scroll) / ROW_HEIGHT);
		return row >= 0 && row < order.size() ? row : -1;
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final int left = getX();
		final int top = getY();
		context.fill(left, top, left + width, top + height, AureliaPalette.FIELD);
		AureliaChrome.frame(context, left, top, width, height, AureliaPalette.OUTLINE);
		context.enableScissor(left, top, left + width, top + height);
		for (int position = 0; position < order.size(); position++) {
			final int rowY = (int) (top + position * ROW_HEIGHT - scroll);
			if (rowY + ROW_HEIGHT < top || rowY > top + height) {
				continue;
			}
			final boolean isDragged = dragging && position == pressedRow;
			if (position == selected) {
				context.fill(left + 1, rowY, left + width - 1, rowY + ROW_HEIGHT, isDragged ? AureliaPalette.RAISED : AureliaChrome.fade(AureliaPalette.ACCENT, 0.7F));
			} else if (isMouseOver(mouseX, mouseY) && rowAt(mouseY) == position && !dragging) {
				context.fill(left + 1, rowY, left + width - 1, rowY + ROW_HEIGHT, AureliaPalette.RAISED_HOVER);
			}
			drawRow(context, client, position, rowY, isDragged ? AureliaPalette.TEXT_DISABLED : AureliaPalette.TEXT);
		}
		if (dragging) {
			final int insertion = StopOrder.insertionIndex(dragY, top - scroll, ROW_HEIGHT, order.size());
			final int lineY = (int) (top + insertion * ROW_HEIGHT - scroll);
			context.fill(left + 1, lineY - 1, left + width - 1, lineY + 1, AureliaPalette.ACCENT_LIGHT);
			final int ghostY = MathHelper.clamp((int) dragY - ROW_HEIGHT / 2, top, top + height - ROW_HEIGHT);
			context.fill(left + 1, ghostY, left + width - 1, ghostY + ROW_HEIGHT, AureliaPalette.RAISED_HOVER);
			AureliaChrome.frame(context, left + 1, ghostY, width - 2, ROW_HEIGHT, AureliaPalette.ACCENT_LIGHT);
			drawRow(context, client, pressedRow, ghostY, AureliaPalette.TEXT);
		}
		context.disableScissor();
		if (maxScroll() > 0) {
			final int barHeight = Math.max(8, height * height / (order.size() * ROW_HEIGHT));
			final int barY = top + (int) ((height - barHeight) * (scroll / maxScroll()));
			context.fill(left + width - 3, barY, left + width - 1, barY + barHeight, AureliaPalette.TEXT_DIM);
		}
	}

	private void drawRow(DrawContext context, MinecraftClient client, int position, int rowY, int color) {
		final int middle = rowY + ROW_HEIGHT / 2;
		context.fill(getX() + 9, position == 0 ? middle : rowY, getX() + 12, position == order.size() - 1 ? middle : rowY + ROW_HEIGHT, colour);
		context.fill(getX() + 7, middle - 3, getX() + 14, middle + 4, AureliaPalette.TEXT);
		context.fill(getX() + 9, middle - 1, getX() + 12, middle + 2, AureliaPalette.FIELD);
		final String label = labelForOriginalIndex.apply(order.originalIndexAt(position)).getString();
		final int room = width - 26;
		context.drawText(client.textRenderer, client.textRenderer.getWidth(label) <= room ? label : client.textRenderer.trimToWidth(label, room - 6) + "…", getX() + 20, middle - 4, color, false);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!active || !visible || button != 0 || !isMouseOver(mouseX, mouseY)) {
			return false;
		}
		final int row = rowAt(mouseY);
		selected = row;
		pressedRow = row;
		pressedY = mouseY;
		dragging = false;
		return true;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (pressedRow < 0 || button != 0) {
			return false;
		}
		if (!dragging && Math.abs(mouseY - pressedY) >= DRAG_THRESHOLD) {
			dragging = true;
		}
		if (dragging) {
			dragY = mouseY;
			// Auto-scroll when dragging past the edges.
			if (mouseY < getY()) {
				scroll = MathHelper.clamp(scroll - 4, 0, maxScroll());
			} else if (mouseY > getY() + height) {
				scroll = MathHelper.clamp(scroll + 4, 0, maxScroll());
			}
		}
		return true;
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (pressedRow < 0 || button != 0) {
			return false;
		}
		if (dragging) {
			final int newPosition = order.move(pressedRow, StopOrder.insertionIndex(mouseY, getY() - scroll, ROW_HEIGHT, order.size()));
			if (newPosition >= 0) {
				selected = newPosition;
				onChange.run();
			}
		}
		dragging = false;
		pressedRow = -1;
		return true;
	}

	/** Moves the selected row by {@code delta} positions (buttons and arrow keys). */
	public void moveSelected(int delta) {
		if (selected < 0) {
			return;
		}
		final int newPosition = order.move(selected, delta < 0 ? selected + delta : selected + delta + 1);
		if (newPosition >= 0) {
			setSelected(newPosition);
			onChange.run();
		}
	}

	/** Minecraft 1.20.4's wheel turn, with a horizontal amount this list does not use; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (!isMouseOver(mouseX, mouseY)) {
			return false;
		}
		scroll = MathHelper.clamp(scroll - amount * ROW_HEIGHT * 2, 0, maxScroll());
		return true;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
	}
}
