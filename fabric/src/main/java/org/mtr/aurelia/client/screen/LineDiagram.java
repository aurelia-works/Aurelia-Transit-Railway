package org.mtr.aurelia.client.screen;

import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.route.StopOrder;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * A line as it is drawn on a map: its stops on a stroke of its own colour, first and last one marked, each with its
 * platform and the other lines that stop there. A stop can be dragged to another place. Stops are known by their original
 * index.
 */
public final class LineDiagram extends ClickableWidget {

	/** A long line packs its stops this close; a short one spreads out. */
	private static final int ROW_HEIGHT = 20;
	private static final int MOST_ROW_HEIGHT = 34;
	private static final int STROKE_X = 9;

	/** What a stop shows: its station, the platform's number, where trains say they go when that is set, and the colours of the other lines there. */
	public record Stop(Text station, String platform, String destination, List<Integer> others) {
	}

	private static final int DRAG_THRESHOLD = 3;

	private StopOrder order = new StopOrder(0);
	private final List<Stop> stops = new ArrayList<>();
	private boolean loop;
	private Runnable onChange = () -> {
	};
	private int colour = AureliaPalette.ACCENT;
	private int selected = -1;
	private double scroll;
	private int pressedRow = -1;
	private double pressedY;
	private boolean dragging;
	private double dragY;

	public LineDiagram(int x, int y, int width, int height) {
		super(x, y, width, height, Text.empty());
	}

	/** A stop of {@code route} as the diagram shows it. */
	public static Stop stop(Route route, int index) {
		final RoutePlatformData data = route.getRoutePlatforms().get(index);
		final Platform platform = data.platform;
		final String destination = data.getCustomDestination() == null ? "" : MtrBridge.displayName(data.getCustomDestination());
		if (platform == null) {
			return new Stop(Text.translatable("gui.aurelia.stops.missing_platform"), "", destination, List.of());
		}
		final String station = platform.area == null ? "" : MtrBridge.displayName(platform.area.getName());
		final Set<Integer> others = new LinkedHashSet<>();
		(platform.area == null ? List.of(platform) : platform.area.savedRails).forEach(each -> each.routes.forEach(other -> {
			if (other.getId() != route.getId() && other.getColor() != route.getColor()) {
				others.add(other.getColor());
			}
		}));
		return new Stop(station.isEmpty() ? Text.translatable("gui.aurelia.stops.no_station") : Text.literal(station), platform.getName(), destination, List.copyOf(others));
	}

	/** Whether the selected row can go {@code delta} further. */
	public boolean canMove(int delta) {
		return selected >= 0 && selected + delta >= 0 && selected + delta < order.size();
	}

	/** Shows the line in another colour. */
	public void setColour(int colour) {
		this.colour = TrainStrip.visible(0xFF000000 | colour);
	}

	/**
	 * @param colour the line's own colour, which its stops hang on
	 * @param loop   whether the line ends where it starts
	 */
	public void setOrder(StopOrder order, int colour, boolean loop, IntFunction<Stop> stopAt, Runnable onChange) {
		this.order = order;
		this.colour = TrainStrip.visible(0xFF000000 | colour);
		this.loop = loop;
		stops.clear();
		for (int i = 0; i < order.size(); i++) {
			stops.add(stopAt.apply(i));
		}
		this.onChange = onChange;
		selected = -1;
		scroll = 0;
		dragging = false;
		pressedRow = -1;
	}

	public void setSelected(int position) {
		selected = position;
		if (position >= 0) {
			final double rowTop = position * rowHeight();
			if (rowTop < scroll) {
				scroll = rowTop;
			} else if (rowTop + rowHeight() > scroll + height) {
				scroll = rowTop + rowHeight() - height;
			}
		}
	}

	private int rowHeight() {
		return order.size() == 0 ? ROW_HEIGHT : MathHelper.clamp(height / order.size(), ROW_HEIGHT, MOST_ROW_HEIGHT);
	}

	private double maxScroll() {
		return Math.max(0, order.size() * rowHeight() - height);
	}

	private int rowAt(double mouseY) {
		final int row = (int) Math.floor((mouseY - getY() + scroll) / rowHeight());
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
		context.fill(left, top, left + width, top + Math.min(height, Math.max(40, order.size() * rowHeight())), AureliaPalette.FIELD);
		context.enableScissor(left, top, left + width, top + height);
		for (int position = 0; position < order.size(); position++) {
			final int rowY = (int) (top + position * rowHeight() - scroll);
			if (rowY + rowHeight() < top || rowY > top + height) {
				continue;
			}
			final boolean isDragged = dragging && position == pressedRow;
			if (position == selected) {
				context.fill(left + 1, rowY, left + width - 1, rowY + rowHeight(), isDragged ? AureliaPalette.RAISED : AureliaChrome.mix(AureliaPalette.RAISED, colour, 0.35F));
			} else if (isMouseOver(mouseX, mouseY) && rowAt(mouseY) == position && !dragging) {
				context.fill(left + 1, rowY, left + width - 1, rowY + rowHeight(), AureliaPalette.RAISED_HOVER);
			}
			drawRow(context, client, position, rowY, isDragged ? AureliaPalette.TEXT_DISABLED : AureliaPalette.TEXT, active && !dragging && (position == selected || rowAt(mouseY) == position && isMouseOver(mouseX, mouseY)));
		}
		if (order.size() == 0) {
			AureliaChrome.wrapped(context, AureliaFont.ui(), Text.translatable("gui.aurelia.edit.route.no_stops"), left + width / 2, top + 12, width - 16, true, AureliaPalette.CAUTION);
		}
		if (dragging) {
			final int insertion = StopOrder.insertionIndex(dragY, top - scroll, rowHeight(), order.size());
			final int lineY = (int) (top + insertion * rowHeight() - scroll);
			context.fill(left + 1, lineY - 1, left + width - 1, lineY + 1, AureliaPalette.ACCENT_LIGHT);
			final int ghostY = MathHelper.clamp((int) dragY - rowHeight() / 2, top, top + height - rowHeight());
			context.fill(left + 1, ghostY, left + width - 1, ghostY + rowHeight(), AureliaPalette.RAISED_HOVER);
			AureliaChrome.frame(context, left + 1, ghostY, width - 2, rowHeight(), AureliaPalette.ACCENT_LIGHT);
			drawRow(context, client, pressedRow, ghostY, AureliaPalette.TEXT, true);
		}
		context.disableScissor();
		if (maxScroll() > 0) {
			final int barHeight = Math.max(8, height * height / (order.size() * rowHeight()));
			final int barY = top + (int) ((height - barHeight) * (scroll / maxScroll()));
			context.fill(left + width - 3, barY, left + width - 1, barY + barHeight, AureliaPalette.TEXT_DIM);
		}
	}

	private void drawRow(DrawContext context, MinecraftClient client, int position, int rowY, int color, boolean hot) {
		final Stop stop = stops.get(order.originalIndexAt(position));
		final TextRenderer font = AureliaFont.ui();
		final int middle = rowY + rowHeight() / 2;
		final int stroke = getX() + STROKE_X;
		final boolean end = position == 0 || position == order.size() - 1;
		context.fill(stroke, position == 0 && !loop ? middle : rowY, stroke + 5, position == order.size() - 1 && !loop ? middle : rowY + rowHeight(), colour);
		// a terminus is a wide bar across the line, a stop on the way a round one
		final int reach = end ? 4 : 3;
		AureliaChrome.rounded(context, stroke + 2 - reach, middle - reach, reach * 2 + 1, reach * 2 + 1, end ? 1 : 3, 0xFF000000);
		AureliaChrome.rounded(context, stroke + 3 - reach, middle - reach + 1, reach * 2 - 1, reach * 2 - 1, end ? 1 : 2, AureliaPalette.TEXT);

		int right = getX() + width - (maxScroll() > 0 ? 7 : 4);
		if (hot) {
			// three small bars: this can be dragged
			for (int i = -1; i <= 1; i++) {
				context.fill(right - 8, middle + i * 3, right - 1, middle + i * 3 + 1, AureliaPalette.TEXT_DIM);
			}
		}
		right -= 12;
		if (!stop.platform().isBlank()) {
			final String platform = OptionList.fitted(font, stop.platform(), 30);
			final int w = Math.max(11, font.getWidth(platform) + 6);
			context.fill(right - w, middle - 6, right, middle + 6, AureliaPalette.TEXT);
			context.drawText(font, platform, right - w + (w - font.getWidth(platform) + 1) / 2, middle - 4, AureliaPalette.CHROME, false);
			right -= w + 4;
		}
		final int left = stroke + 14;
		for (int i = Math.min(4, stop.others().size()) - 1; i >= 0 && right - left > 60; i--) {
			context.fill(right - 5, middle - 3, right, middle + 3, 0xFF000000 | stop.others().get(i));
			right -= 7;
		}
		final String name = OptionList.fitted(font, stop.station().getString(), right - left - 2);
		if (stop.destination().isEmpty()) {
			context.drawText(font, name, left, middle - 4, color, false);
		} else {
			context.drawText(font, name, left, middle - 9, color, false);
			context.drawText(font, OptionList.fitted(font, "› " + stop.destination(), right - left - 2), left, middle + 1, AureliaPalette.TEXT_DIM, false);
		}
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
			final int newPosition = order.move(pressedRow, StopOrder.insertionIndex(mouseY, getY() - scroll, rowHeight(), order.size()));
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
		scroll = MathHelper.clamp(scroll - amount * rowHeight() * 2, 0, maxScroll());
		return true;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
	}
}
