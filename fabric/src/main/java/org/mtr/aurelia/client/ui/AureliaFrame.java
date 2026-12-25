package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatScreen;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The window every Aurelia screen sits in, drawn like the signs of a railway: the page's name on an enamel station board,
 * the way around as a line map with its stops, and one place at the bottom (or at the side of a wide window) that explains
 * whatever the pointer is on. A screen only says what goes in {@link #body}.
 */
public abstract class AureliaFrame extends CompatScreen {

	private static final int PAD = 8;
	private static final int HEADER = 26;
	private static final int MAX_WIDTH = 640;
	private static final int MAX_HEIGHT = 400;
	private static final int LINE_ROW = 17;
	private static final int STOP_ROW = 13;
	/** A body this wide has the explanations beside the options instead of under them. */
	private static final int SIDE_HELP_FROM = 430;
	/** A body narrower than this gives the explanations the whole width of the window. */
	private static final int NARROW = 260;
	private static final int BOARD = 0xFFF1EEE2;
	private static final int BOARD_TEXT = 0xFF12161E;
	private static final long MARKER_MILLIS = 160;

	/** A place on the line map. */
	public record Stop(Text name, boolean here, Runnable open) {
	}

	/** One line of the map; only the open one shows its stops. */
	public record Line(Text name, int colour, boolean open, Runnable press, List<Stop> stops) {
	}

	@Nullable
	protected final Screen parent;
	protected Box window = new Box(0, 0, 0, 0);
	/** Where the screen puts its controls. */
	protected Box body = new Box(0, 0, 0, 0);
	private Box help = new Box(0, 0, 0, 0);
	private boolean sideHelp;
	private int navigation;
	private int footer;
	private int footerRight;
	@Nullable
	private TextFieldWidget search;
	private int markerY = -1;
	private int markerFrom;
	private long markerMoved;

	protected AureliaFrame(Text title, @Nullable Screen parent) {
		super(title);
		this.parent = parent;
	}

	/** Adds the controls to {@link #body}. Runs again when the window changes size. */
	protected abstract void build();

	/** The way around, or nothing on a screen that is a stop of its own. */
	protected List<Line> lines() {
		return List.of();
	}

	/** The widest the window gets; a screen with little to say asks for less. */
	protected int maxWidth() {
		return MAX_WIDTH;
	}

	protected int maxHeight() {
		return MAX_HEIGHT;
	}

	/** A text field in the look every screen has, to keep as a member and hand to {@link Option#widget} or place in {@link #body}. */
	protected static TextFieldWidget field(Text hint, int maxLength) {
		final TextFieldWidget field = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, 0, 0, 100, 16, hint);
		field.setPlaceholder(hint.copy().styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
		field.setMaxLength(maxLength);
		return field;
	}

	/** Puts {@code text} in a field and shows its start, where Minecraft shows the end of a long one. */
	protected static void put(TextFieldWidget field, String text) {
		field.setText(text);
		field.setSelectionStart(0);
		field.setSelectionEnd(0);
	}

	/** Puts the keyboard in the search field, for a screen that is mostly a search. */
	protected final void focusSearch() {
		setInitialFocus(search);
	}

	/** The name on the board. */
	protected Text board() {
		return title;
	}

	protected int accent() {
		return AureliaPalette.ACCENT;
	}

	/** What the empty search field says; null for no search. */
	@Nullable
	protected Text searchHint() {
		return null;
	}

	/** The player typed in the search field. */
	protected void searched(String text) {
	}

	/** Whether a wide window has the explanations beside the body; a screen that fills its body with a list and details says no. */
	protected boolean helpBeside() {
		return false;
	}

	/** Said in the help place while the pointer is on nothing. */
	protected Text hint() {
		return Text.empty();
	}

	/** A narrow window at the left edge with the world in sight, for settings the player watches take shape. */
	protected boolean docked() {
		return false;
	}

	protected int hintColour() {
		return AureliaPalette.TEXT_DIM;
	}

	/** Drawn over the window, under the controls. */
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	/** Something small at the bottom of the line map, such as the time. */
	protected Text corner() {
		return Text.empty();
	}

	/** What the button that leaves says. */
	protected Text closeText() {
		return parent == null ? ScreenTexts.DONE : ScreenTexts.BACK;
	}

	@Override
	protected final void init() {
		final int w = docked() ? Math.min(width - 8, Math.max(190, Math.min(230, width / 2))) : Math.min(maxWidth(), width - 8);
		final int h = Math.min(docked() ? MAX_HEIGHT : maxHeight(), height - 8);
		window = new Box(docked() ? 4 : (width - w) / 2, (height - h) / 2, w, h);
		final List<Line> lines = lines();
		navigation = lines.isEmpty() ? 0 : navigationWidth(lines, w);
		final int room = w - navigation - 2 * PAD;
		sideHelp = helpBeside() && room >= SIDE_HELP_FROM;
		footer = sideHelp ? 26 : 30;
		final Box inside = new Box(window.x() + navigation + PAD, window.y() + HEADER + 5, room, h - HEADER - footer - 9);
		body = sideHelp ? inside.left(room - room / 3) : inside;
		footerRight = window.right() - PAD;
		foot(closeText(), false, this::close);
		addSearch(inside);
		build();
		final int helpLeft = room < NARROW ? window.x() + PAD : inside.x();
		help = sideHelp ? inside.afterLeft(room - room / 3 + PAD) : new Box(helpLeft, window.bottom() - footer + 4, footerRight - helpLeft - 4, footer - 6);
		addLines(lines);
	}

	/** As wide as the longest name on the map needs, within reason. */
	private int navigationWidth(List<Line> lines, int w) {
		int widest = 0;
		for (final Line line : lines) {
			widest = Math.max(widest, textRenderer.getWidth(line.name()));
			for (final Stop stop : line.stops()) {
				widest = Math.max(widest, textRenderer.getWidth(stop.name()));
			}
		}
		return Math.max(w / 6, Math.min(w * 3 / 10, widest + PAD + 18));
	}

	private void addSearch(Box inside) {
		final Text hint = searchHint();
		if (hint == null) {
			return;
		}
		// a long name on the board gives way: the field stays wide enough to type in
		final int w = Math.max(70, Math.min(130, inside.right() - inside.x() - textRenderer.getWidth(board()) - 24));
		if (search == null) {
			search = new TextFieldWidget(textRenderer, 0, 0, w, 14, hint);
			search.setPlaceholder(Text.literal(textRenderer.trimToWidth(hint.getString(), w - 10)).styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
			search.setMaxLength(40);
			search.setChangedListener(this::searched);
		}
		search.setX(inside.right() - w);
		search.setY(window.y() + 6);
		search.setWidth(w);
		addDrawableChild(search);
	}

	/** What is in the search field. */
	protected final String searchText() {
		return search == null ? "" : search.getText();
	}

	protected final void clearSearch() {
		if (search != null) {
			search.setText("");
		}
	}

	private void addLines(List<Line> lines) {
		int y = window.y() + HEADER + 5;
		for (final Line line : lines) {
			addDrawableChild(new Way(new Box(window.x() + 1, y, navigation - 1, LINE_ROW), line, null, false));
			y += LINE_ROW;
			if (line.open()) {
				for (int i = 0; i < line.stops().size(); i++) {
					final Stop stop = line.stops().get(i);
					addDrawableChild(new Way(new Box(window.x() + 1, y, navigation - 1, STOP_ROW), line, stop, i == line.stops().size() - 1));
					if (stop.here() && markerY != y) {
						markerFrom = markerY < 0 ? y : markerY;
						markerY = y;
						markerMoved = AureliaMotion.now();
					}
					y += STOP_ROW;
				}
				y += 3;
			}
		}
	}

	/** Adds a button to the bottom row, left of those already there. */
	protected final AureliaButton foot(Text text, boolean primary, Runnable press) {
		final int w = Math.max(52, textRenderer.getWidth(text) + 16);
		footerRight -= w;
		final AureliaButton button = addDrawableChild(new AureliaButton(new Box(footerRight, window.bottom() - footer + (footer - 18) / 2 + 1, w, 18), text, primary, press));
		footerRight -= 4;
		return button;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		if (!docked()) {
			ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		}
		AureliaChrome.shadow(context, window.x(), window.y(), window.w(), window.h(), 1);
		context.fill(window.x(), window.y(), window.right(), window.bottom(), AureliaPalette.SURFACE);
		context.fill(window.x(), window.y(), window.right(), window.y() + HEADER, AureliaPalette.CHROME);
		context.fill(window.x(), window.bottom() - footer, window.right(), window.bottom(), AureliaPalette.CHROME);
		if (navigation > 0) {
			context.fill(window.x(), window.y() + HEADER, window.x() + navigation, window.bottom() - footer, AureliaPalette.CHROME);
			context.fill(window.x() + navigation, window.y() + HEADER, window.x() + navigation + 1, window.bottom() - footer, AureliaPalette.LINE);
			context.drawText(textRenderer, OptionList.fitted(textRenderer, title.getString(), navigation - PAD - 2), window.x() + PAD, window.y() + 9, AureliaPalette.TEXT_DIM, false);
			if (help.x() > window.x() + PAD) {
				context.drawText(textRenderer, corner(), window.x() + PAD, window.bottom() - footer + (footer - 8) / 2, AureliaPalette.TEXT_DIM, false);
			}
		}
		// the line this screen is on runs along the whole window
		context.fill(window.x(), window.y() + HEADER, window.right(), window.y() + HEADER + 2, accent());
		context.fill(window.x(), window.bottom() - footer, window.right(), window.bottom() - footer + 1, AureliaPalette.LINE);
		AureliaChrome.frame(context, window.x(), window.y(), window.w(), window.h(), AureliaPalette.OUTLINE);
		drawBoard(context);
		drawBody(context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		drawHelp(context);
	}

	private void drawBoard(DrawContext context) {
		final int x = window.x() + navigation + PAD;
		final int y = window.y() + 5;
		final String name = OptionList.fitted(textRenderer, board().getString(), (search == null ? window.right() - PAD : search.getX() - 6) - x - 14);
		final int w = textRenderer.getWidth(name) + 14;
		context.fill(x, y, x + w, y + 16, BOARD);
		context.fill(x, y + 13, x + w, y + 16, accent());
		context.drawText(textRenderer, name, x + 7, y + 3, BOARD_TEXT, false);
	}

	private void drawHelp(DrawContext context) {
		Text text = null;
		Text name = null;
		for (final Element child : children()) {
			if (child instanceof OptionList list && list.help() != null) {
				text = list.help();
				name = list.helpTitle();
			} else if (child instanceof TileGrid grid && grid.help() != null) {
				text = grid.help();
			}
		}
		int colour = AureliaPalette.TEXT_DIM;
		if (text == null) {
			text = hint();
			colour = hintColour();
		}
		int y = help.y();
		if (sideHelp) {
			context.fill(help.x() - PAD / 2, help.y(), help.x() - PAD / 2 + 1, help.bottom(), AureliaPalette.LINE);
			if (name != null) {
				for (final OrderedText line : textRenderer.wrapLines(name, help.w() - 4)) {
					context.drawText(textRenderer, line, help.x() + 4, y, AureliaPalette.TEXT, false);
					y += 10;
				}
				y += 4;
			}
		}
		final int left = sideHelp ? help.x() + 4 : help.x();
		final List<OrderedText> lines = textRenderer.wrapLines(text, Math.max(20, help.right() - left));
		final int fit = Math.max(1, (help.bottom() - y) / 10);
		if (!sideHelp && lines.size() < fit) {
			y += (fit - lines.size()) * 5;
		}
		for (int i = 0; i < Math.min(fit, lines.size()); i++) {
			context.drawText(textRenderer, i == fit - 1 && lines.size() > fit ? AureliaChrome.ellipsis(textRenderer, lines.get(i), help.right() - left) : lines.get(i), left, y, colour, false);
			y += 10;
		}
	}

	@Override
	public void setFocused(@Nullable Element focused) {
		final Element before = getFocused();
		super.setFocused(focused);
		if (before != focused && before instanceof OptionList list) {
			list.setFocused(null);
		}
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		for (final Element child : List.copyOf(children())) {
			if (child instanceof OptionList list) {
				list.release(mouseX, mouseY, button);
			} else if (child instanceof PickList<?> list) {
				list.release();
			}
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	/** Every one of these screens reads or changes a running world, which a paused single player server would not answer. */
	@Override
	public boolean shouldPause() {
		return false;
	}

	/** A line or a stop on the map. */
	private final class Way extends ButtonWidget {

		private final Line line;
		@Nullable
		private final Stop stop;
		private final boolean last;

		private Way(Box box, Line line, @Nullable Stop stop, boolean last) {
			super(box.x(), box.y(), box.w(), box.h(), stop == null ? line.name() : stop.name(), button -> (stop == null ? line.press() : stop.open()).run(), DEFAULT_NARRATION_SUPPLIER);
			this.line = line;
			this.stop = stop;
			this.last = last;
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final int x = getX();
			final int y = getY();
			final int rail = x + PAD + 2;
			final int middle = y + height / 2;
			final boolean here = stop != null && stop.here();
			if (here || isHovered()) {
				context.fill(x, y, x + width, y + height, here ? AureliaChrome.mix(AureliaPalette.CHROME, line.colour(), 0.3F) : AureliaPalette.RAISED);
			}
			if (stop == null) {
				context.fill(rail - 2, middle - 4, rail + 5, middle + 3, line.colour());
				if (line.open() && !line.stops().isEmpty()) {
					context.fill(rail, middle, rail + 3, y + height, line.colour());
					context.fill(rail - 1, middle - 3, rail + 4, middle + 2, AureliaPalette.CHROME);
				}
			} else {
				context.fill(rail, y, rail + 3, last ? middle : y + height, line.colour());
				context.fill(rail - 1, middle - 3, rail + 4, middle + 2, line.colour());
				context.fill(rail, middle - 2, rail + 3, middle + 1, AureliaPalette.CHROME);
			}
			if (here) {
				final float t = AureliaMotion.easeOut(AureliaMotion.progress(markerMoved, MARKER_MILLIS));
				final int markerMiddle = Math.round(markerFrom + (markerY - markerFrom) * t) + STOP_ROW / 2;
				context.fill(rail - 2, markerMiddle - 4, rail + 5, markerMiddle + 3, AureliaPalette.TEXT);
				context.fill(rail, markerMiddle - 2, rail + 3, markerMiddle + 1, line.colour());
			}
			final int left = rail + 11;
			context.drawText(textRenderer, OptionList.fitted(textRenderer, getMessage().getString(), x + width - left - 3), left, middle - 4, here || isHovered() || stop == null && line.open() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			if (isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.focusRing(context, x, y, width, height);
			}
		}
	}
}
