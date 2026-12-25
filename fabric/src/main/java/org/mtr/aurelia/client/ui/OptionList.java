package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.AbstractParentElement;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyCodes;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every settings page, inspector and form in ATR: {@link Option}s one under another, with the names on the left and the
 * controls on the right. It places, scrolls, searches, folds away advanced rows, reads out and takes the keyboard.
 */
public final class OptionList extends AbstractParentElement implements Drawable, Selectable {

	private static final int ROW = 20;
	private static final int HEADING = 18;
	private static final int LINE = 10;
	private static final int PAD = 6;
	/** Below this width a control goes under its name. */
	private static final int NARROW = 170;
	/** Tiles stand side by side from this width each. */
	private static final int TILE = 150;
	/** The same for tiles of one short line. */
	private static final int SHORT_TILE = 80;
	/** A change the server has to confirm shows at once, and for this long without an answer. */
	private static final long ANSWER_MILLIS = 1500;

	private final TextRenderer textRenderer = MinecraftClient.getInstance().textRenderer;
	private final ScrollArea scroll = new ScrollArea();
	private final int accent;
	private final List<Option> options = new ArrayList<>();
	private final List<Row> rows = new ArrayList<>();
	private final List<ClickableWidget> widgets = new ArrayList<>();
	private Box box;
	private String search = "";
	private boolean advancedOpen;
	private Text empty = Text.empty();
	private int face = AureliaPalette.SURFACE;
	@Nullable
	private Row pointed;

	/** @param accent the colour of the line this page is on */
	public OptionList(Box box, int accent) {
		this.box = box;
		this.accent = accent;
	}

	/** Shows {@code options}; the scroll stays where it was, so a page can be set again when what it shows changes. */
	public OptionList set(List<Option> options) {
		this.options.clear();
		this.options.addAll(options);
		rebuild();
		return this;
	}

	/** Shown when there are no rows. */
	public OptionList whenEmpty(Text empty) {
		this.empty = empty;
		return this;
	}

	/** The colour under the list, when it is not the window's own (a printed sheet). */
	public OptionList face(int face) {
		this.face = face;
		return this;
	}

	/** Only rows with every word of {@code search} in their name or explanation; advanced rows included. */
	public void search(String search) {
		if (!this.search.equals(search)) {
			this.search = search;
			scroll.toTop();
			rebuild();
		}
	}

	public void toTop() {
		scroll.toTop();
	}

	/** Scrolls to the green row, with the heading over it and the line under it, for a page whose next step may be far down. */
	public OptionList revealPrimary() {
		rows.stream().filter(row -> row.option.primary).findFirst().ifPresent(row -> scroll.reveal(row.y - ROW, row.y + row.h + ROW));
		return this;
	}

	private void rebuild() {
		final Element focused = getFocused();
		final Row keep = rows.stream().filter(row -> row.widget == focused).findFirst().orElse(null);
		rows.clear();
		widgets.clear();
		final List<Option> plain = new ArrayList<>();
		final List<Option> advanced = new ArrayList<>();
		Option heading = null;
		for (final Option option : options) {
			if (option.kind == Option.Kind.HEADING && !search.isBlank()) {
				heading = option;
				continue;
			}
			if (!matches(option)) {
				continue;
			}
			if (heading != null) {
				plain.add(heading);
				heading = null;
			}
			(option.advanced && search.isBlank() ? advanced : plain).add(option);
		}
		plain.forEach(this::add);
		if (!advanced.isEmpty()) {
			add(Option.action(() -> Text.translatable(advancedOpen ? "gui.aurelia.kit.advanced.close" : "gui.aurelia.kit.advanced", advanced.size()), () -> {
				advancedOpen = !advancedOpen;
				rebuild();
				// what just opened is what the player wants to see
				rows.stream().filter(row -> row.option == advanced.get(0)).findFirst().ifPresent(row -> scroll.reveal(row.y - ROW - 2, row.y - ROW - 2 + box.h()));
			}).colour(AureliaPalette.TEXT_DIM));
			if (advancedOpen) {
				advanced.forEach(this::add);
			}
		}
		layout();
		// a field is the same widget again; a row is found by its name, as a page's options are new objects each time
		super.setFocused(keep == null ? null : rows.stream().filter(row -> row.widget == keep.widget || row.option.kind == keep.option.kind && row.option.name().equals(keep.option.name())).map(row -> (Element) row.widget).findFirst().orElse(null));
	}

	private boolean matches(Option option) {
		if (search.isBlank()) {
			return true;
		}
		if (option.kind == Option.Kind.INFO) {
			return false;
		}
		final String text = (option.text.get().getString() + " " + (option.help == null ? "" : option.help.get().getString()) + " " + (option.detail == null ? "" : option.detail.get().getString())).toLowerCase(Locale.ROOT);
		for (final String word : search.toLowerCase(Locale.ROOT).strip().split("\\s+")) {
			if (!text.contains(word)) {
				return false;
			}
		}
		return true;
	}

	private void add(Option option) {
		final Row row = new Row(option, option.kind == Option.Kind.WIDGET ? option.widget : new RowWidget(option));
		rows.add(row);
		if (option.kind != Option.Kind.HEADING && option.kind != Option.Kind.INFO && option.kind != Option.Kind.READOUT) {
			widgets.add(row.widget);
		}
	}

	public void place(Box box) {
		this.box = box;
		layout();
	}

	private int width() {
		return box.w() - ScrollArea.BAR - 4;
	}

	private void layout() {
		int y = 0;
		for (int i = 0; i < rows.size(); ) {
			int run = 1;
			if (rows.get(i).option.tile) {
				while (i + run < rows.size() && rows.get(i + run).option.tile) {
					run++;
				}
			}
			// as many tiles side by side as leave every name whole
			int tile = leastWidth(rows.get(i).option);
			for (int j = 0; j < run; j++) {
				tile = Math.max(tile, textWidth(rows.get(i + j).option));
			}
			final int columns = Math.max(1, Math.min(Math.min(3, run), width() / tile));
			int tallest = 0;
			for (int j = 0; j < run; j++) {
				final Row row = rows.get(i + j);
				final int column = j % columns;
				row.x = column * (width() + 2) / columns;
				row.w = (column + 1) * (width() + 2) / columns - 2 - row.x;
				row.y = y;
				row.text = row.option.text.get().getString();
				row.h = height(row);
				tallest = Math.max(tallest, row.h);
				if (column == columns - 1 || j == run - 1) {
					for (int k = j - column; k <= j; k++) {
						rows.get(i + k).h = tallest;
					}
					y += tallest + (row.option.kind == Option.Kind.HEADING ? 0 : 2);
					tallest = 0;
				}
			}
			i += run;
		}
		scroll.size(box, y);
	}

	private static int leastWidth(Option option) {
		return option.detail != null ? TILE : option.picture == null ? SHORT_TILE : SHORT_TILE + option.pictureWidth + 30;
	}

	/** What a tile needs to show its texts whole. */
	private int textWidth(Option option) {
		final int text = Math.max(textRenderer.getWidth(option.text.get()), option.detail == null ? 0 : textRenderer.getWidth(option.detail.get()));
		return text + 3 * PAD + (option.picture == null ? 0 : option.pictureWidth + PAD);
	}

	private int height(Row row) {
		final Option option = row.option;
		return switch (option.kind) {
			case HEADING -> HEADING;
			case INFO -> Math.max(1, textRenderer.wrapLines(option.text.get(), width() - 2 * PAD).size()) * LINE + 4;
			case ACTION -> Math.max(option.detail == null ? ROW : ROW + 8, option.picture == null ? 0 : option.pictureHeight + 6);
			case TOGGLE -> option.detail == null ? ROW : ROW + 8;
			case WIDGET -> option.wide || stacked(row) ? option.widget.getHeight() + underLabel(row) + 2 : Math.max(ROW, option.widget.getHeight() + 2);
			case SEGMENTS -> !option.segmentPictures.isEmpty() ? underLabel(row) + cellRows(option) * cellHeight(option) + 2 : stacked(row) ? ROW + 12 : ROW;
			default -> stacked(row) ? ROW + 12 : ROW;
		};
	}

	/** Where a widget under its label starts; one without a label starts at the top. */
	private static int underLabel(Row row) {
		return row.text.isEmpty() ? 1 : 13;
	}

	/** Whether a row's name and control are too wide to sit side by side. */
	private boolean stacked(Row row) {
		return switch (row.option.kind) {
			case SEGMENTS -> !row.option.segmentPictures.isEmpty() || textRenderer.getWidth(row.text) + 3 * PAD + segmentsWidth(row.option) > width();
			case SLIDER, CHOICE, WIDGET -> width() < NARROW || textRenderer.getWidth(Option.label(row.text)) + 3 * PAD > width() - controlWidth();
			case READOUT -> textRenderer.getWidth(row.text) + textRenderer.getWidth(row.option.detail.get()) + 3 * PAD > width();
			default -> false;
		};
	}

	private int controlWidth() {
		return Math.max(70, Math.min(150, width() * 2 / 5));
	}

	private int segmentsWidth(Option option) {
		return option.segments.size() * (widestSegment(option) + 10);
	}

	private int widestSegment(Option option) {
		int widest = 0;
		for (final Text segment : option.segments) {
			widest = Math.max(widest, textRenderer.getWidth(segment));
		}
		return widest;
	}

	/** How many segments with pictures stand side by side: as many as leave every name whole. */
	private int cellColumns(Option option) {
		return Math.max(1, Math.min(option.segments.size(), width() / (Math.max(widestSegment(option), option.pictureWidth) + 3)));
	}

	private int cellRows(Option option) {
		return (option.segments.size() + cellColumns(option) - 1) / cellColumns(option);
	}

	/** Pictures that need no name (colours, arrows) stand closer together. */
	private static int cellHeight(Option option) {
		return option.pictureHeight + (option.segments.stream().allMatch(segment -> segment.getString().isEmpty()) ? 7 : 17);
	}

	/** What the row under the pointer, or else the one with the keyboard, says about itself. */
	@Nullable
	public Text help() {
		final Row row = spoken();
		return row == null || row.option.help == null ? null : row.option.help.get();
	}

	/** The name of the row {@link #help} is about. */
	@Nullable
	public Text helpTitle() {
		final Row row = spoken();
		return row == null ? null : Text.literal(row.option.kind == Option.Kind.ACTION ? row.text : Option.label(row.text));
	}

	@Nullable
	private Row spoken() {
		return pointed != null || !AureliaUi.keyboardNavigation() ? pointed : rows.stream().filter(each -> each.widget == getFocused()).findFirst().orElse(null);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		for (final Row row : rows) {
			if (row.option.kind == Option.Kind.INFO && !row.text.equals(row.option.text.get().getString())) {
				layout();
				break;
			}
		}
		final int offset = scroll.offset();
		final boolean inside = box.contains(mouseX, mouseY) && mouseX < box.x() + width();
		pointed = null;
		context.enableScissor(box.x(), box.y(), box.right(), box.bottom());
		for (final Row row : rows) {
			final int y = box.y() + row.y - offset;
			row.place(box.x() + row.x, y);
			if (y + row.h <= box.y() || y >= box.bottom()) {
				continue;
			}
			final boolean hovered = inside && mouseX >= box.x() + row.x && mouseX < box.x() + row.x + row.w && mouseY >= y && mouseY < y + row.h;
			if (hovered) {
				pointed = row;
			}
			if (hovered && row.option.pointed != null && row.option.enabled.getAsBoolean()) {
				final int segment = row.widget instanceof RowWidget widget ? widget.segmentAt(mouseX, mouseY) : 0;
				if (segment >= 0) {
					row.option.pointed.accept(segment);
				}
			}
			row.draw(context, y, inside ? mouseX : -1, inside ? mouseY : -1, delta);
		}
		scroll.draw(context, face);
		context.disableScissor();
		if (rows.isEmpty()) {
			AureliaChrome.wrapped(context, textRenderer, search.isBlank() ? empty : Text.translatable("gui.aurelia.kit.no_match", search.strip()), box.x() + box.w() / 2, box.y() + Math.min(24, box.h() / 3), box.w() - 16, true, AureliaPalette.TEXT_DIM);
		}
	}

	@Override
	public List<? extends Element> children() {
		return widgets;
	}

	@Override
	public void setFocused(@Nullable Element focused) {
		super.setFocused(focused);
		if (AureliaUi.keyboardNavigation()) {
			rows.stream().filter(row -> row.widget == focused).findFirst().ifPresent(row -> scroll.reveal(row.y, row.y + row.h));
		}
	}

	@Override
	public boolean isMouseOver(double mouseX, double mouseY) {
		return box.contains(mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!box.contains(mouseX, mouseY)) {
			return false;
		}
		if (button == 0 && scroll.press(mouseX, mouseY)) {
			setDragging(true);
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		return scroll.drag(mouseY) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	/** The frame calls this for every release, also one outside the list. */
	void release(double mouseX, double mouseY, int button) {
		scroll.release();
		if (isDragging() && getFocused() instanceof RowWidget row) {
			if (row.option.kind == Option.Kind.SLIDER && row.option.released != null) {
				row.option.released.run();
			}
		} else if (isDragging() && getFocused() != null) {
			getFocused().mouseReleased(mouseX, mouseY, button);
		}
		setDragging(false);
	}

	/** Nothing: {@link #release} has done it, wherever the pointer was. */
	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		return true;
	}

	/** Minecraft 1.20.4's wheel turn; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		scroll.by(-amount * ROW * 1.5);
		return true;
	}

	@Override
	public SelectionType getType() {
		return getFocused() != null ? SelectionType.FOCUSED : pointed != null ? SelectionType.HOVERED : SelectionType.NONE;
	}

	@Override
	public void appendNarrations(NarrationMessageBuilder builder) {
		if (getFocused() instanceof ClickableWidget widget) {
			widget.appendNarrations(builder);
		} else if (pointed != null) {
			pointed.widget.appendNarrations(builder);
		}
	}

	private final class Row {

		private final Option option;
		private final ClickableWidget widget;
		private int x;
		private int y;
		private int w;
		private int h;
		private String text = "";

		private Row(Option option, ClickableWidget widget) {
			this.option = option;
			this.widget = widget;
		}

		private void place(int x, int top) {
			if (widget instanceof RowWidget row) {
				row.place(new Box(x, top, w, h), option.kind != Option.Kind.HEADING && option.kind != Option.Kind.INFO && stacked(this));
				return;
			}
			final boolean under = option.wide || stacked(this);
			// one without a label is a tile of its own and lines up with the rows round it
			final int inset = text.isEmpty() ? 0 : PAD;
			widget.setX(under ? x + inset : x + width() - controlWidth() - 1);
			widget.setY(under ? top + underLabel(this) : top + (h - widget.getHeight()) / 2);
			final int control = under ? width() - 2 * inset : controlWidth();
			if (widget.getWidth() != control) {
				widget.setWidth(control);
				if (widget instanceof TextFieldWidget field) {
					// A field picks which part of a long text it shows for the width it had, so it picks again: the start, or the caret
					final int caret = field.getCursor();
					field.setSelectionStart(0);
					field.setSelectionEnd(0);
					if (field.isFocused()) {
						field.setSelectionStart(caret);
						// It scrolls by a count of letters, not their width, so one go can stop short of the caret
						for (int i = 0; i < 4; i++) {
							field.setSelectionEnd(caret);
						}
					}
				}
			}
			widget.active = option.enabled.getAsBoolean();
		}

		private void draw(DrawContext context, int top, int mouseX, int mouseY, float delta) {
			if (!(widget instanceof RowWidget)) {
				final boolean under = option.wide || stacked(this);
				context.drawText(textRenderer, fitted(textRenderer, option.text.get().getString(), under ? width() - 2 * PAD : width() - controlWidth() - 2 * PAD), box.x() + PAD, under ? top + 2 : top + (h - 8) / 2, AureliaChrome.labelColor(widget.active), false);
			}
			widget.render(context, mouseX, mouseY, delta);
		}
	}

	/** A row that is its own control, so all of it can be pressed. */
	private final class RowWidget extends ClickableWidget {

		private final Option option;
		private boolean stacked;
		private long flipped;
		private boolean wasOn;
		/** What the player just set, until the option says the same or {@link #ANSWER_MILLIS} pass. */
		private double set;
		private long setUntil;

		private RowWidget(Option option) {
			super(0, 0, 0, 0, Text.empty());
			this.option = option;
			wasOn = option.on != null && option.on.getAsBoolean();
			setMessage(text());
		}

		private void place(Box at, boolean stacked) {
			setX(at.x());
			setY(at.y());
			setWidth(at.w());
			height = at.h();
			this.stacked = stacked;
			active = option.enabled.getAsBoolean();
		}

		private double value() {
			final double value = option.value.getAsDouble();
			return AureliaMotion.now() < setUntil && Math.abs(set - value) > 1E-9 ? set : value;
		}

		private boolean on() {
			final boolean on = option.on.getAsBoolean();
			return AureliaMotion.now() < setUntil && set > 0 != on ? set > 0 : on;
		}

		private Text text() {
			return option.kind == Option.Kind.SLIDER ? option.valueText.apply(value()) : option.text.get();
		}

		private Box control() {
			if (!option.segmentPictures.isEmpty()) {
				final int top = option.text.get().getString().isEmpty() ? 1 : 13;
				return new Box(getX(), getY() + top, width, height - top - 2);
			}
			final int w = option.kind == Option.Kind.SEGMENTS ? Math.min(width - 2 * PAD, stacked ? width : segmentsWidth(option)) : stacked ? width - 2 * PAD : controlWidth();
			return stacked ? new Box(getX() + PAD, getY() + 13, w, height - 15) : new Box(getX() + width - w - 1, getY() + 2, w, height - 4);
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final int x = getX();
			final int y = getY();
			final boolean hot = active && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
			final Text text = text();
			final String line = text.getString();
			setMessage(text);
			if (option.kind == Option.Kind.HEADING) {
				context.fill(x + PAD, y + 8, x + PAD + 6, y + 14, accent);
				context.drawText(textRenderer, text, x + PAD + 11, y + 7, AureliaPalette.TEXT, false);
				final int after = x + PAD + 16 + textRenderer.getWidth(text);
				context.fill(after, y + 10, x + width, y + 11, AureliaPalette.LINE);
				return;
			}
			if (option.kind == Option.Kind.INFO) {
				int lineY = y + 2;
				for (final OrderedText part : textRenderer.wrapLines(text, width - 2 * PAD)) {
					context.drawText(textRenderer, part, x + PAD, lineY, option.colour.getAsInt(), false);
					lineY += LINE;
				}
				return;
			}
			if (option.kind == Option.Kind.ACTION) {
				action(context, text, hot);
				return;
			}
			if (hot && option.kind != Option.Kind.READOUT && option.segmentPictures.isEmpty()) {
				context.fill(x, y, x + width, y + height, AureliaPalette.RAISED);
			}
			final Box control = control();
			final int room = option.kind == Option.Kind.TOGGLE ? width - AureliaSwitch.WIDTH - 3 * PAD : stacked ? width - 2 * PAD : width - control.w() - 2 * PAD;
			final boolean twoLines = option.kind == Option.Kind.TOGGLE && option.detail != null;
			context.drawText(textRenderer, fitted(textRenderer, option.kind == Option.Kind.TOGGLE || option.kind == Option.Kind.SEGMENTS || option.kind == Option.Kind.READOUT ? line : Option.label(line), room), x + PAD, stacked ? y + 3 : twoLines ? y + 5 : y + (height - 8) / 2, AureliaChrome.labelColor(active), false);
			if (twoLines) {
				context.drawText(textRenderer, fitted(textRenderer, option.detail.get().getString(), room), x + PAD, y + 16, active ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT_DISABLED, false);
			}
			switch (option.kind) {
				case TOGGLE -> {
					final boolean on = on();
					if (on != wasOn) {
						wasOn = on;
						flipped = AureliaMotion.now();
					}
					final float t = AureliaMotion.easeOut(AureliaMotion.progress(flipped, AureliaSwitch.SLIDE_MILLIS));
					AureliaSwitch.track(context, x + width - AureliaSwitch.WIDTH - PAD, y + (height - AureliaSwitch.HEIGHT) / 2, on ? t : 1 - t, active);
				}
				case SLIDER -> slider(context, control, Option.value(line), hot);
				case CHOICE -> choice(context, control, Option.value(line), hot);
				case SEGMENTS -> {
					if (option.segmentPictures.isEmpty()) {
						segments(context, control, mouseX, mouseY);
					} else {
						cells(context, mouseX, mouseY);
					}
				}
				case READOUT -> {
					// too long to sit beside its name, it goes under it
					final String value = fitted(textRenderer, option.detail.get().getString(), width - 2 * PAD);
					context.drawText(textRenderer, value, stacked ? x + PAD : x + width - PAD - textRenderer.getWidth(value), stacked ? y + 15 : y + (height - 8) / 2, AureliaPalette.TEXT_DIM, false);
				}
				default -> {
				}
			}
			if (isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.focusRing(context, x, y, width, height);
			}
		}

		private void action(DrawContext context, Text text, boolean hot) {
			final int x = getX();
			final int y = getY();
			final boolean focused = isFocused() && AureliaUi.keyboardNavigation();
			if (option.primary) {
				AureliaChrome.primaryButton(context, x, y, width, height, hot, active, focused);
			} else {
				AureliaChrome.button(context, x, y, width, height, hot, active, focused);
			}
			if (option.chosen != null && option.chosen.getAsBoolean()) {
				context.fill(x + 1, y + 1, x + width - 1, y + height - 2, AureliaChrome.mix(AureliaPalette.RAISED, accent, 0.45F));
				context.fill(x + 1, y + height - 3, x + width - 1, y + height - 1, accent);
			}
			final int left = option.picture == null ? x + PAD : x + PAD + option.pictureWidth + 4;
			if (option.picture != null) {
				option.picture.draw(context, x + PAD - 1, y + (height - option.pictureHeight) / 2);
			}
			final int room = x + width - PAD - 10 - left;
			final int colour = !active ? AureliaPalette.TEXT_DISABLED : option.colour.getAsInt();
			context.drawText(textRenderer, fitted(textRenderer, text.getString(), room), left, option.detail == null ? y + (height - 8) / 2 : y + 5, colour, false);
			if (option.detail != null) {
				context.drawText(textRenderer, fitted(textRenderer, option.detail.get().getString(), room), left, y + 16, !active ? AureliaPalette.TEXT_DISABLED : option.primary ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			}
			final int nudge = hot ? 1 : 0;
			for (int i = 0; i < 4; i++) {
				final int arrowX = x + width - PAD - 6 + i + nudge;
				final int middle = y + height / 2 - 1;
				context.fill(arrowX, middle - 3 + i, arrowX + 1, middle - 2 + i, colour);
				context.fill(arrowX, middle + 3 - i, arrowX + 1, middle + 4 - i, colour);
			}
		}

		private void slider(DrawContext context, Box at, String value, boolean hot) {
			final double t = option.max <= option.min ? 0 : Math.max(0, Math.min(1, (value() - option.min) / (option.max - option.min)));
			AureliaChrome.button(context, at.x(), at.y(), at.w(), at.h(), false, active, false);
			final int knob = at.x() + 2 + (int) Math.round(t * (at.w() - 7));
			if (active) {
				context.fill(at.x() + 1, at.y() + 1, knob, at.bottom() - 2, AureliaChrome.mix(AureliaPalette.RAISED, accent, 0.45F));
			}
			final String shown = fitted(textRenderer, value, at.w() - 8);
			final int colour = !active ? AureliaPalette.TEXT_DISABLED : hot ? AureliaPalette.TEXT : accent;
			if (Math.abs(knob + 1 - at.x() - at.w() / 2) > textRenderer.getWidth(shown) / 2 + 3) {
				context.fill(knob, at.y() + 1, knob + 3, at.bottom() - 1, colour);
			} else {
				// behind the number only its ends show, so the number stays readable
				context.fill(knob, at.y() + 1, knob + 3, at.y() + 3, colour);
				context.fill(knob, at.bottom() - 4, knob + 3, at.bottom() - 1, colour);
			}
			context.drawCenteredTextWithShadow(textRenderer, shown, at.x() + at.w() / 2, at.y() + (at.h() - 8) / 2, AureliaChrome.labelColor(active));
		}

		private void choice(DrawContext context, Box at, String value, boolean hot) {
			AureliaChrome.button(context, at.x(), at.y(), at.w(), at.h(), hot, active, false);
			context.drawCenteredTextWithShadow(textRenderer, fitted(textRenderer, value, at.w() - 20), at.x() + at.w() / 2, at.y() + (at.h() - 8) / 2, active && option.colour.getAsInt() != AureliaPalette.TEXT ? option.colour.getAsInt() : AureliaChrome.labelColor(active));
			// two small marks say that there are more values than this one
			final int middle = at.y() + at.h() / 2;
			final int colour = AureliaChrome.labelColor(active);
			context.fill(at.right() - 9, middle - 3, at.right() - 5, middle - 2, colour);
			context.fill(at.right() - 9, middle, at.right() - 5, middle + 1, colour);
		}

		private void segments(DrawContext context, Box at, int mouseX, int mouseY) {
			final int count = option.segments.size();
			final int chosen = option.selected.getAsInt();
			for (int i = 0; i < count; i++) {
				final int left = at.x() + at.w() * i / count;
				final int right = at.x() + at.w() * (i + 1) / count;
				final boolean hot = active && mouseX >= left && mouseX < right && mouseY >= at.y() && mouseY < at.bottom();
				AureliaChrome.button(context, left, at.y(), right - left - 1, at.h(), hot, active, false);
				if (i == chosen) {
					context.fill(left + 1, at.y() + 1, right - 2, at.bottom() - 2, AureliaChrome.mix(AureliaPalette.RAISED, accent, 0.45F));
					context.fill(left + 1, at.bottom() - 3, right - 2, at.bottom() - 1, accent);
				}
				context.drawCenteredTextWithShadow(textRenderer, fitted(textRenderer, option.segments.get(i).getString(), right - left - 4), (left + right - 1) / 2, at.y() + (at.h() - 8) / 2, i == chosen || !active ? AureliaChrome.labelColor(active) : AureliaPalette.TEXT_DIM);
			}
		}

		private Box cell(int index) {
			final Box at = control();
			final int columns = cellColumns(option);
			final int left = at.x() + at.w() * (index % columns) / columns;
			return new Box(left, at.y() + index / columns * cellHeight(option), at.x() + at.w() * (index % columns + 1) / columns - 1 - left, cellHeight(option) - 1);
		}

		/** The segment at a place, 0 on a row without segments, -1 between them. */
		private int segmentAt(double mouseX, double mouseY) {
			if (option.kind != Option.Kind.SEGMENTS) {
				return 0;
			}
			if (option.segmentPictures.isEmpty()) {
				final Box at = control();
				return at.contains(mouseX, mouseY) ? (int) ((mouseX - at.x()) * option.segments.size() / at.w()) : -1;
			}
			for (int i = 0; i < option.segments.size(); i++) {
				if (cell(i).contains(mouseX, mouseY)) {
					return i;
				}
			}
			return -1;
		}

		private void cells(DrawContext context, int mouseX, int mouseY) {
			final int chosen = option.selected.getAsInt();
			for (int i = 0; i < option.segments.size(); i++) {
				final Box cell = cell(i);
				AureliaChrome.button(context, cell.x(), cell.y(), cell.w(), cell.h(), active && cell.contains(mouseX, mouseY), active, false);
				if (i == chosen) {
					context.fill(cell.x() + 1, cell.y() + 1, cell.right() - 1, cell.bottom() - 2, AureliaChrome.mix(AureliaPalette.RAISED, accent, 0.45F));
					context.fill(cell.x() + 1, cell.bottom() - 3, cell.right() - 1, cell.bottom() - 1, accent);
				}
				option.segmentPictures.get(i).draw(context, cell.x() + (cell.w() - option.pictureWidth) / 2, cell.y() + 3);
				final String name = fitted(textRenderer, option.segments.get(i).getString(), cell.w());
				context.drawText(textRenderer, name, cell.x() + (cell.w() - textRenderer.getWidth(name) + 1) / 2, cell.bottom() - 12, i == chosen || !active ? AureliaChrome.labelColor(active) : AureliaPalette.TEXT_DIM, false);
			}
		}

		private void slideTo(double mouseX) {
			final Box at = control();
			setValue(option.min + Math.max(0, Math.min(1, (mouseX - at.x() - 3) / Math.max(1, at.w() - 7))) * (option.max - option.min));
		}

		private void setValue(double raw) {
			final double snapped = Math.max(option.min, Math.min(option.max, option.min + Math.round((raw - option.min) / option.step) * option.step));
			if (Math.abs(snapped - value()) > 1E-9) {
				set = snapped;
				setUntil = AureliaMotion.now() + ANSWER_MILLIS;
				option.change.accept(snapped);
			}
		}

		@Override
		public void onClick(double mouseX, double mouseY) {
			if (option.kind == Option.Kind.SLIDER) {
				if (control().contains(mouseX, mouseY)) {
					slideTo(mouseX);
				}
			} else if (option.kind == Option.Kind.SEGMENTS) {
				final int segment = segmentAt(mouseX, mouseY);
				if (segment >= 0) {
					option.pick.accept(segment);
				}
			} else if (option.press != null) {
				press();
			}
		}

		private void press() {
			if (option.kind == Option.Kind.TOGGLE) {
				set = on() ? 0 : 1;
				setUntil = AureliaMotion.now() + ANSWER_MILLIS;
			}
			option.press.run();
		}

		@Override
		protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
			if (option.kind == Option.Kind.SLIDER) {
				slideTo(mouseX);
			}
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (!active) {
				return false;
			}
			final int way = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
			if (way != 0 && option.kind == Option.Kind.SLIDER) {
				setValue(value() + way * option.step);
				if (option.released != null) {
					option.released.run();
				}
				return true;
			}
			if (way != 0 && option.kind == Option.Kind.SEGMENTS) {
				option.pick.accept(Math.floorMod(option.selected.getAsInt() + way, option.segments.size()));
				return true;
			}
			if (KeyCodes.isToggle(keyCode) && option.press != null) {
				playDownSound(MinecraftClient.getInstance().getSoundManager());
				press();
				return true;
			}
			return false;
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
			appendDefaultNarrations(builder);
		}
	}

	/** {@code text}, cut with an ellipsis where it is wider than {@code room}. */
	public static String fitted(TextRenderer textRenderer, String text, int room) {
		return textRenderer.getWidth(text) <= room ? text : textRenderer.trimToWidth(text, Math.max(0, room - textRenderer.getWidth("…"))).stripTrailing() + "…";
	}
}
