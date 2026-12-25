package org.mtr.aurelia.client.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * One row of an {@link OptionList}: what it is called, what it does and how it explains itself. A page is a list of these,
 * so a page has no coordinates, no scrolling and no label upkeep of its own.
 * <p>
 * Texts of the form "Label: value" (most of ATR's settings) are split: the label goes left, the value onto the control.
 */
public final class Option {

	enum Kind {HEADING, TOGGLE, SLIDER, CHOICE, SEGMENTS, ACTION, READOUT, INFO, WIDGET}

	final Kind kind;
	final Supplier<Text> text;
	@Nullable
	BooleanSupplier on;
	@Nullable
	Runnable press;
	@Nullable
	DoubleSupplier value;
	@Nullable
	DoubleConsumer change;
	@Nullable
	DoubleFunction<Text> valueText;
	double min;
	double max;
	double step;
	List<Text> segments = List.of();
	@Nullable
	IntSupplier selected;
	@Nullable
	IntConsumer pick;
	@Nullable
	ClickableWidget widget;
	/** The widget goes under its label over the whole width instead of on the control's side. */
	boolean wide;
	@Nullable
	Supplier<Text> help;
	@Nullable
	Supplier<Text> detail;
	@Nullable
	Runnable released;
	BooleanSupplier enabled = () -> true;
	IntSupplier colour = () -> AureliaPalette.TEXT;
	boolean advanced;
	boolean primary;
	/** Stands beside other tiles where there is room. */
	boolean tile;
	/** A picture left of an action's name, or null. */
	@Nullable
	Picture picture;
	int pictureWidth;
	int pictureHeight;
	/** One picture for each of the segments, drawn over its name; empty for names alone. */
	List<Picture> segmentPictures = List.of();
	/** Told while the pointer is on the row: which segment, or 0. */
	@Nullable
	IntConsumer pointed;
	/** An action that is one of several, and the one in use now: lit. */
	@Nullable
	BooleanSupplier chosen;

	/** Draws a picture with its top left corner at ({@code x}, {@code y}). */
	public interface Picture {
		void draw(DrawContext context, int x, int y);
	}

	private Option(Kind kind, Supplier<Text> text) {
		this.kind = kind;
		this.text = text;
	}

	public static Option heading(String key) {
		return heading(() -> Text.translatable(key));
	}

	/** A heading that says something live, such as a count. */
	public static Option heading(Supplier<Text> text) {
		return new Option(Kind.HEADING, text);
	}

	/** A switch. {@code key} may end in "%s", where ATR's texts have On or Off. */
	public static Option toggle(String key, BooleanSupplier on, Runnable flip) {
		return toggle(Text.literal(AureliaSwitch.trimLabel(Text.translatable(key, "").getString())), on, flip);
	}

	/** A switch named after something in the world, such as a line or a platform. */
	public static Option toggle(Text label, BooleanSupplier on, Runnable flip) {
		final Option option = new Option(Kind.TOGGLE, () -> label);
		option.on = on;
		option.press = flip;
		return option;
	}

	/** A number; {@code text} is the whole line for a value, such as "Width: 5". */
	public static Option slider(double min, double max, double step, DoubleSupplier value, DoubleConsumer change, DoubleFunction<Text> text) {
		final Option option = new Option(Kind.SLIDER, () -> text.apply(value.getAsDouble()));
		option.min = min;
		option.max = max;
		option.step = step;
		option.value = value;
		option.change = change;
		option.valueText = text;
		return option;
	}

	/** One of a few values; a press goes on to the next. {@code text} is the whole line, such as "Units: km/h". */
	public static Option choice(Supplier<Text> text, Runnable next) {
		final Option option = new Option(Kind.CHOICE, text);
		option.press = next;
		return option;
	}

	/** All values side by side, for two to five short ones. */
	public static Option segments(String key, List<Text> segments, IntSupplier selected, IntConsumer pick) {
		return segments(Text.translatable(key), segments, selected, pick);
	}

	public static Option segments(Text label, List<Text> segments, IntSupplier selected, IntConsumer pick) {
		final Option option = new Option(Kind.SEGMENTS, () -> label);
		option.segments = segments;
		option.selected = selected;
		option.pick = pick;
		return option;
	}

	/** Something that happens or opens. {@link #detail} says what, under the name. */
	public static Option action(Supplier<Text> text, Runnable press) {
		final Option option = new Option(Kind.ACTION, text);
		option.press = press;
		return option;
	}

	public static Option action(String key, Runnable press) {
		return action(() -> Text.translatable(key), press);
	}

	/** A value to read, on the control's side. */
	public static Option readout(String key, Supplier<Text> value) {
		final Option option = new Option(Kind.READOUT, () -> Text.translatable(key));
		option.detail = value;
		return option;
	}

	/** Text to read, wrapped over as many lines as it needs. */
	public static Option info(Supplier<Text> text) {
		return new Option(Kind.INFO, text);
	}

	/** A control of its own, such as a text field, on the control's side of the row. */
	public static Option widget(Supplier<Text> label, ClickableWidget widget) {
		final Option option = new Option(Kind.WIDGET, label);
		option.widget = widget;
		return option;
	}

	/** Puts a {@link #widget} under its label, over the whole width. */
	public Option wide() {
		wide = true;
		return this;
	}

	/** Shown in the frame's help line while the row is under the pointer or has the keyboard. */
	public Option help(String key) {
		return help(() -> Text.translatable(key));
	}

	public Option help(Supplier<Text> help) {
		this.help = help;
		return this;
	}

	/** One line under an action's or a switch's name. */
	public Option detail(Supplier<Text> detail) {
		this.detail = detail;
		return this;
	}

	public Option detail(String key) {
		return detail(() -> Text.translatable(key));
	}

	/** Grey and not usable while false. */
	public Option enabled(BooleanSupplier enabled) {
		this.enabled = enabled;
		return this;
	}

	public Option colour(IntSupplier colour) {
		this.colour = colour;
		return this;
	}

	public Option colour(int colour) {
		return colour(() -> colour);
	}

	/** Runs once when a slider is let go. */
	public Option released(Runnable released) {
		this.released = released;
		return this;
	}

	/** Goes under the list's "Advanced" fold. */
	public Option advanced() {
		advanced = true;
		return this;
	}

	/** The one thing to do on this page: green. */
	public Option primary() {
		primary = true;
		return this;
	}

	/** An action that may stand beside the tiles next to it. */
	public Option tile() {
		tile = true;
		return this;
	}

	/** An action with a picture that may stand beside the tiles next to it. */
	public Option tile(ItemConvertible icon) {
		final ItemStack stack = new ItemStack(icon);
		tile = true;
		return picture(16, 16, (context, x, y) -> context.drawItem(stack, x, y));
	}

	/** A picture of the given size left of an action's name. */
	public Option picture(int width, int height, Picture picture) {
		this.picture = picture;
		pictureWidth = width;
		pictureHeight = height;
		return this;
	}

	/** Shows each of the {@link #segments} as a picture of the given size with its name under it (none for an empty name), over as many rows as they need. */
	public Option pictures(int width, int height, List<Picture> pictures) {
		segmentPictures = pictures;
		pictureWidth = width;
		pictureHeight = height;
		return this;
	}

	/** Runs every frame the pointer is on the row, with the segment it is on (0 where there are none), so a screen can show what a press would give. */
	public Option whilePointed(IntConsumer pointed) {
		this.pointed = pointed;
		return this;
	}

	/** Lights an action that is the one in use of several. */
	public Option chosen(BooleanSupplier chosen) {
		this.chosen = chosen;
		return this;
	}

	/** What the row is called, without its value. */
	public String name() {
		return label(text.get().getString());
	}

	public boolean isHeading() {
		return kind == Kind.HEADING;
	}

	/** The part of "Label: value" before the colon, or the whole text. */
	static String label(String line) {
		final int colon = colon(line);
		return colon < 0 ? line : line.substring(0, colon);
	}

	/** The part of "Label: value" after the colon, or nothing. */
	static String value(String line) {
		final int colon = colon(line);
		return colon < 0 ? "" : line.substring(colon + 1).strip();
	}

	private static int colon(String line) {
		final int wide = line.indexOf('\uFF1A');
		return wide >= 0 ? wide : line.indexOf(": ");
	}
}
