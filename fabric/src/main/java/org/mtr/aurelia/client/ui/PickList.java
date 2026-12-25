package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyCodes;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The list on the left of every Aurelia screen that works on one of many things: stations, lines, depots, trains, faults.
 * Two lines a row, so things with the same name can be told apart; a colour, a state, headings, a search.
 */
public final class PickList<T> extends ClickableWidget {

	private static final int TALL = 24;
	private static final int SHORT = 15;
	private static final int HEADING = 19;
	private static final int PAD = 6;

	/** How a thing is doing, or whether the things under it show. */
	public enum State {
		NONE(0), OK(AureliaPalette.SUCCESS), WARNING(AureliaPalette.CAUTION), FAULT(AureliaPalette.DANGER), OPEN(AureliaPalette.TEXT_DIM), CLOSED(AureliaPalette.TEXT_DIM);

		public final int colour;

		State(int colour) {
			this.colour = colour;
		}
	}

	/**
	 * @param value  null for a heading
	 * @param detail what tells it apart from others of the same name; may be null
	 * @param colour its own colour (a line's, a station's) as a strip on the left, or 0
	 */
	public record Row<T>(@Nullable T value, Text title, @Nullable Text detail, int colour, State state) {

		public static <T> Row<T> of(T value, Text title, @Nullable Text detail) {
			return new Row<>(value, title, detail, 0, State.NONE);
		}

		/** The same row standing for something else, for a list of several kinds of thing. */
		public <U> Row<U> as(@Nullable U other) {
			return new Row<>(other, title, detail, colour, state);
		}

		public static <T> Row<T> heading(Text title) {
			return heading(title, null);
		}

		/** @param detail something short at the right end, such as how many there are */
		public static <T> Row<T> heading(Text title, @Nullable Text detail) {
			return new Row<>(null, title, detail, 0, State.NONE);
		}
	}

	private final TextRenderer textRenderer = AureliaFont.ui();
	private final ScrollArea scroll = new ScrollArea();
	private final int accent;
	private final Consumer<T> onPick;
	private final List<Row<T>> all = new ArrayList<>();
	private final List<Row<T>> shown = new ArrayList<>();
	private String search = "";
	/** What the list lies on, for the fade at its ends. */
	private int face = AureliaPalette.SURFACE;
	private int rail;
	@Nullable
	private Set<String> folded;
	private Text empty = Text.empty();
	@Nullable
	private T picked;
	private boolean revealPicked;
	@Nullable
	private BiConsumer<T, Boolean> onPress;

	public PickList(Box box, int accent, Consumer<T> onPick) {
		super(box.x(), box.y(), box.w(), box.h(), Text.empty());
		this.accent = accent;
		this.onPick = onPick;
	}

	/** Shown while there is nothing in the list at all. */
	public PickList<T> whenEmpty(Text empty) {
		this.empty = empty;
		return this;
	}

	/**
	 * Told when the player presses a row (a click, or Enter), after it is picked; the arrow keys only pick. For lists where
	 * a press does something. The second value is whether the row was already the picked one.
	 */
	public PickList<T> onPress(BiConsumer<T, Boolean> onPress) {
		this.onPress = onPress;
		return this;
	}

	/** Lets the player close a group by pressing its heading. {@code folded} holds the names of the closed ones and is the caller's to keep. */
	public PickList<T> foldable(Set<String> folded) {
		this.folded = folded;
		return this;
	}

	/** Draws the rows without a second line as the stops of one line in this colour, from top to bottom; 0 for an ordinary list. */
	public void rail(int colour) {
		rail = colour;
	}

	/** Replaces the rows. {@code picked} stays picked when it is still there; the listener is not called. */
	public void set(List<Row<T>> rows, @Nullable T picked) {
		all.clear();
		all.addAll(rows);
		revealPicked = !Objects.equals(this.picked, picked) || shown.isEmpty();
		this.picked = picked;
		filter();
	}

	public void search(String search) {
		this.search = search;
		scroll.toTop();
		filter();
	}

	@Nullable
	public T picked() {
		return picked;
	}

	/** How many things show, without headings. */
	public int count() {
		return (int) shown.stream().filter(row -> row.value() != null).count();
	}

	public boolean isEmpty() {
		return shown.isEmpty();
	}

	/** How tall all the rows are together. */
	public int contentHeight() {
		return shown.stream().mapToInt(PickList::rowHeight).sum();
	}

	public void place(Box box) {
		setX(box.x());
		setY(box.y());
		setWidth(box.w());
		height = box.h();
		filter();
	}

	private void filter() {
		shown.clear();
		final String[] words = search.toLowerCase(Locale.ROOT).strip().split("\\s+");
		Row<T> heading = null;
		boolean closed = false;
		for (final Row<T> row : all) {
			if (row.value() == null) {
				heading = row;
				closed = isFolded(row);
				if (closed) {
					shown.add(row);
				}
				continue;
			}
			if (closed) {
				continue;
			}
			final String text = (row.title().getString() + " " + (row.detail() == null ? "" : row.detail().getString())).toLowerCase(Locale.ROOT);
			boolean fits = true;
			for (final String word : words) {
				fits &= text.contains(word);
			}
			if (fits) {
				if (heading != null) {
					shown.add(heading);
					heading = null;
				}
				shown.add(row);
			}
		}
		int y = 0;
		for (final Row<T> row : shown) {
			final int h = rowHeight(row);
			if (revealPicked && row.value() != null && row.value().equals(picked)) {
				scroll.size(box(), Integer.MAX_VALUE / 2);
				scroll.reveal(y, y + h);
				revealPicked = false;
			}
			y += h;
		}
		scroll.size(box(), y);
	}

	/** A search looks into closed groups too. */
	private boolean isFolded(Row<T> heading) {
		return folded != null && search.isBlank() && folded.contains(heading.title().getString());
	}

	private Box box() {
		return new Box(getX() + 1, getY() + 1, width - 2, height - 2);
	}

	private static int rowHeight(Row<?> row) {
		return row.value() == null ? HEADING : row.detail() == null ? SHORT : TALL;
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final Box box = box();
		if (isFocused() && AureliaUi.keyboardNavigation()) {
			AureliaChrome.focusRing(context, getX(), getY(), width, height);
		}
		final int offset = scroll.offset();
		final int right = box.right() - (scroll.scrolls() ? ScrollArea.BAR + 2 : 0);
		context.enableScissor(box.x(), box.y(), box.right(), box.bottom());
		int y = box.y() - offset;
		for (int i = 0; i < shown.size(); i++) {
			final Row<T> row = shown.get(i);
			final int h = rowHeight(row);
			if (y + h > box.y() && y < box.bottom()) {
				draw(context, row, i, box.x(), y, right, h, box.contains(mouseX, mouseY) && mouseX < right && mouseY >= y && mouseY < y + h);
			}
			y += h;
		}
		scroll.draw(context, face);
		context.disableScissor();
		if (shown.isEmpty()) {
			AureliaChrome.wrapped(context, textRenderer, all.isEmpty() ? empty : Text.translatable("gui.aurelia.kit.no_match", search.strip()), getX() + width / 2, getY() + Math.min(20, height / 3), width - 16, true, AureliaPalette.TEXT_DIM);
		}
	}

	private void draw(DrawContext context, Row<T> row, int index, int x, int y, int right, int h, boolean hovered) {
		if (row.value() == null) {
			final int right2 = right - PAD;
			if (folded != null) {
				// a small arrow: down for an open group, to the right for a closed one
				final boolean closed = isFolded(row);
				final int colour = hovered ? AureliaPalette.TEXT : AureliaPalette.TEXT_DISABLED;
				if (closed) {
					AureliaChrome.arrowRight(context, right2 - 4, y + 10.5, true, colour);
				} else {
					AureliaChrome.arrowDown(context, right2 - 4, y + 10.5, true, colour);
				}
			}
			int room = right2 - x - PAD - (folded == null ? 0 : 10);
			if (row.detail() != null) {
				final int w = textRenderer.getWidth(row.detail());
				context.drawText(textRenderer, row.detail(), x + PAD + room - w, y + 7, AureliaPalette.TEXT_DISABLED, false);
				room -= w + 4;
			}
			context.drawText(AureliaFont.strong(), OptionList.fitted(AureliaFont.strong(), row.title().getString(), room), x + PAD, y + 7, hovered && folded != null ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			return;
		}
		final boolean on = row.value().equals(picked);
		if (on || hovered) {
			AureliaChrome.smooth(context, x, y, right - x, h, AureliaPalette.RADIUS_SMALL, on ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
		}
		int left = x + PAD;
		if (rail != 0 && row.detail() == null) {
			final boolean first = index == 0;
			final boolean last = index == shown.size() - 1 || shown.get(index + 1).value() == null;
			final int middle = y + h / 2;
			context.fill(left + 1, first ? middle : y, left + 4, last ? middle : y + h, rail);
			AureliaChrome.smooth(context, left - 1, middle - 3, 7, 7, 3, rail);
			AureliaChrome.smooth(context, left, middle - 2, 5, 5, 2, AureliaPalette.TEXT);
			left += 12;
		} else if (row.colour() != 0) {
			AureliaChrome.smooth(context, left, y + 4, 3, h - 8, 1, AureliaPalette.visible(row.colour()));
			left += 8;
		}
		int room = right - left - PAD;
		if (row.state() != State.NONE) {
			mark(context, row.state(), right - PAD - 7, y + (h - 7) / 2);
			room -= 12;
		}
		context.drawText(textRenderer, OptionList.fitted(textRenderer, row.title().getString(), room), left, y + (row.detail() == null ? (h - 8) / 2 : 3), AureliaPalette.TEXT, false);
		if (row.detail() != null) {
			context.drawText(textRenderer, OptionList.fitted(textRenderer, row.detail().getString(), room), left, y + 13, AureliaPalette.TEXT_DIM, false);
		}
	}

	/** The states differ in shape as well as colour: a small dot, an exclamation mark, one in a disc. */
	private static void mark(DrawContext context, State state, int x, int y) {
		if (state == State.OPEN) {
			AureliaChrome.arrowDown(context, x + 3, y + 3.5, true, state.colour);
			return;
		}
		if (state == State.CLOSED) {
			AureliaChrome.arrowRight(context, x + 3, y + 3.5, true, state.colour);
			return;
		}
		if (state == State.OK) {
			AureliaChrome.smooth(context, x + 1, y + 1, 5, 5, 2, state.colour);
			return;
		}
		if (state == State.FAULT) {
			AureliaChrome.smooth(context, x - 1, y - 1, 9, 9, 4, state.colour);
		}
		final int colour = state == State.FAULT ? AureliaPalette.ON_ACCENT : state.colour;
		final int more = state == State.FAULT ? 0 : 1;
		context.fill(x + 3, y + 1 - more, x + 4 + more, y + 4, colour);
		context.fill(x + 3, y + 5, x + 4 + more, y + 6 + more, colour);
	}

	/** Picks the first row that matches the search, as if the player had. */
	public void pickFirst() {
		shown.stream().filter(row -> row.value() != null).findFirst().ifPresent(this::pick);
	}

	private void pick(Row<T> row) {
		picked = row.value();
		onPick.accept(picked);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!active || !visible || button != 0 || !box().contains(mouseX, mouseY)) {
			return false;
		}
		if (scroll.press(mouseX, mouseY)) {
			return true;
		}
		int y = getY() + 1 - scroll.offset();
		for (final Row<T> row : shown) {
			final int h = rowHeight(row);
			if (mouseY >= y && mouseY < y + h) {
				if (row.value() != null) {
					playDownSound(MinecraftClient.getInstance().getSoundManager());
					press(row);
				} else if (folded != null && search.isBlank()) {
					playDownSound(MinecraftClient.getInstance().getSoundManager());
					final String name = row.title().getString();
					if (!folded.remove(name)) {
						folded.add(name);
					}
					filter();
				}
				break;
			}
			y += h;
		}
		return true;
	}

	private void press(Row<T> row) {
		final boolean again = row.value().equals(picked);
		pick(row);
		if (onPress != null) {
			onPress.accept(picked, again);
		}
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		return scroll.drag(mouseY);
	}

	/** The mouse button was let go somewhere. */
	public void release() {
		scroll.release();
	}

	/** Minecraft 1.20.4's wheel turn; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		scroll.by(-amount * TALL * 1.5);
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		final int way = keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_UP ? -1 : 0;
		if (way == 0) {
			if (onPress != null && KeyCodes.isToggle(keyCode)) {
				shown.stream().filter(row -> row.value() != null && row.value().equals(picked)).findFirst().ifPresent(this::press);
				return true;
			}
			return false;
		}
		int at = -1;
		for (int i = 0; i < shown.size(); i++) {
			if (shown.get(i).value() != null && shown.get(i).value().equals(picked)) {
				at = i;
			}
		}
		for (int i = at < 0 && way < 0 ? shown.size() - 1 : at + way; i >= 0 && i < shown.size(); i += way) {
			if (shown.get(i).value() != null) {
				pick(shown.get(i));
				int y = 0;
				for (int above = 0; above < Math.min(i, shown.size()); above++) {
					y += rowHeight(shown.get(above));
				}
				if (i < shown.size()) {
					scroll.reveal(y, y + rowHeight(shown.get(i)));
				}
				return true;
			}
		}
		return true;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		for (final Row<T> row : shown) {
			if (row.value() != null && row.value().equals(picked)) {
				builder.put(NarrationPart.TITLE, row.title());
			}
		}
	}
}
