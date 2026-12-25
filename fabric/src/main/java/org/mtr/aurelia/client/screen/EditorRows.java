package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.Box;
import java.util.ArrayList;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.Route;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/** The rows the editors share: a text field, and a colour as a square to drag in with its code beside it. */
final class EditorRows {

	private static final int PICKER_HEIGHT = 28;

	private EditorRows() {
	}

	/** A field that keeps its text while the rows around it are rebuilt; {@code changed} only hears what the player types. */
	static TextFieldWidget field(String value, int maxLength, Predicate<String> allowed, Consumer<String> changed) {
		final TextFieldWidget field = new TextFieldWidget(AureliaFont.ui(), 0, 0, 100, 16, Text.empty());
		field.setMaxLength(maxLength);
		field.setText(value);
		field.setSelectionStart(0);
		field.setSelectionEnd(0);
		field.setTextPredicate(allowed);
		field.setChangedListener(changed);
		return field;
	}

	static TextFieldWidget field(String value, int maxLength, Consumer<String> changed) {
		return field(value, maxLength, text -> true, changed);
	}

	static Option row(String key, TextFieldWidget field) {
		return Option.widget(() -> Text.translatable(key), field);
	}

	/** A line by name, and on the next row where it runs, so lines that share a name stay apart. */
	static Option line(Route route) {
		final PickList.Row<Route> row = NetworkRows.route(route);
		final Text text = Text.empty()
				.append(Text.literal("■ ").styled(style -> style.withColor(route.getColor() & 0xFFFFFF)))
				.append(row.title().copy().styled(style -> style.withColor(AureliaPalette.TEXT & 0xFFFFFF)))
				.append(Text.literal("\n   ").append(row.detail().copy()));
		return Option.info(() -> text).colour(AureliaPalette.TEXT_DIM);
	}

	/** A station's, line's or depot's colour: a swatch with its code; a press opens the colours to choose from. */
	static final class Colour {

		private int colour;
		private boolean open;
		private final ColourPickerWidget picker;
		private final TextFieldWidget code;
		private boolean showing;

		Colour(int start, IntConsumer changed) {
			// MTR gives a thing without a colour one of its own
			colour = (start & 0xFFFFFF) == 0 ? new Random().nextInt(0xFFFFFF) + 1 : start & 0xFFFFFF;
			code = field(hex(colour), 6, text -> text.matches("[0-9a-fA-F]*"), text -> {
				if (text.length() == 6 && !showing) {
					colour = Integer.parseInt(text, 16);
					show();
					changed.accept(colour);
				}
			});
			picker = new ColourPickerWidget(0, 0, 100, PICKER_HEIGHT, colour, value -> {
				colour = value;
				showCode();
				changed.accept(value);
			}, value -> {
			});
		}

		int value() {
			return colour;
		}

		private static String hex(int value) {
			return String.format(Locale.ROOT, "%06X", value);
		}

		private void show() {
			picker.setColour(colour);
		}

		private void showCode() {
			showing = true;
			code.setText(hex(colour));
			showing = false;
		}

		/** @param refill puts the screen's rows in its list again, after the colours have opened or closed */
		List<Option> rows(Runnable refill) {
			final List<Option> rows = new ArrayList<>();
			final Swatch swatch = new Swatch(refill);
			rows.add(Option.widget(() -> Text.translatable("gui.aurelia.edit.colour"), swatch).help(swatch::help));
			if (open) {
				rows.add(Option.widget(Text::empty, picker).wide().help("gui.aurelia.edit.colour.help"));
				rows.add(row("gui.aurelia.edit.colour.code", code).help("gui.aurelia.edit.colour.help"));
			}
			return rows;
		}

		private final class Swatch extends PictureWidget {

			private final Runnable refill;

			private Swatch(Runnable refill) {
				super(16, Text.translatable("gui.aurelia.edit.colour"));
				this.refill = refill;
			}

			@Override
			protected void paint(DrawContext context, int mouseX, int mouseY) {
				final Box all = new Box(getX(), getY(), width, height);
				final boolean hot = place(all, mouseX, mouseY, Text.translatable(open ? "gui.aurelia.edit.colour.close" : "gui.aurelia.edit.colour.open"), () -> {
					open = !open;
					refill.run();
				});
				AureliaChrome.button(context, all.x(), all.y(), all.w(), all.h(), hot, active, false);
				context.fill(all.x() + 3, all.y() + 3, all.x() + 23, all.bottom() - 4, 0xFF000000 | colour);
				context.drawText(font(), hex(colour), all.x() + 28, all.y() + 4, AureliaPalette.TEXT, false);
				for (int i = 0; i < 4; i++) {
					final int y = open ? all.y() + 6 + i : all.y() + 9 - i;
					context.fill(all.right() - 9 - i, y, all.right() - 8 + i, y + 1, AureliaPalette.TEXT_DIM);
				}
			}
		}
	}
}
