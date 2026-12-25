package com.aureliatransit.architecture.client.interactive;

import org.mtr.aurelia.client.ui.AureliaFont;
import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.text.AccentPalette;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.SignArrow;
import com.aureliatransit.architecture.text.TextAlignment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Rows, names and the panel preview shared by the information editor and the sign editor.
 */
public final class EditorWidgets {

	public static final String KEY = "screen." + AureliaTransitArchitecture.MOD_ID + ".";

	private EditorWidgets() {
	}

	/** A row that steps through {@code values} on each press. */
	public static <T> Option choice(List<T> values, Supplier<T> value, Function<T, Text> label, Consumer<T> change) {
		return Option.choice(() -> label.apply(value.get()), () -> change.accept(values.get((Math.max(0, values.indexOf(value.get())) + 1) % values.size())));
	}

	/** The colours of the sign palette as swatches; the one pointed at says its name. */
	public static Option accentChoice(Text label, Supplier<AccentPalette> value, Consumer<AccentPalette> change) {
		final List<AccentPalette> values = List.of(AccentPalette.values());
		return swatches(label, values.stream().map(each -> each == AccentPalette.NONE ? 0 : 0xFF000000 | each.rgb()).toList(), () -> values.indexOf(value.get()),
				index -> change.accept(values.get(index)), index -> accentName(values.get(index)));
	}

	/** Colours side by side; 0 is none, drawn as a crossed-out square. */
	public static Option swatches(Text label, List<Integer> colours, IntSupplier selected, IntConsumer change, IntFunction<Text> name) {
		final int[] pointed = {-1};
		return Option.segments(label, colours.stream().map(each -> Text.empty()).map(Text.class::cast).toList(), selected, change)
				.pictures(14, 10, colours.stream().map(argb -> (Option.Picture) (context, x, y) -> {
					context.fill(x, y, x + 14, y + 10, argb == 0 ? AureliaPalette.FIELD : argb);
					if (argb == 0) {
						for (int i = 0; i < 14; i++) {
							context.fill(x + i, y + 9 - i * 9 / 13, x + i + 1, y + 10 - i * 9 / 13, AureliaPalette.DANGER);
						}
					}
				}).toList()).whilePointed(index -> pointed[0] = index).help(() -> name.apply(pointed[0] < 0 || pointed[0] >= colours.size() ? selected.getAsInt() : pointed[0]));
	}

	/** Every arrow a sign can have, side by side. */
	public static Option arrows(Supplier<SignArrow> value, Consumer<SignArrow> change) {
		final List<SignArrow> values = List.of(SignArrow.values());
		final TextRenderer textRenderer = AureliaFont.ui();
		return Option.segments(Text.translatable(KEY + "arrow.row"), values.stream().map(each -> Text.empty()).map(Text.class::cast).toList(), () -> values.indexOf(value.get()), index -> change.accept(values.get(index)))
				.pictures(14, 10, values.stream().map(arrow -> (Option.Picture) (context, x, y) -> {
					if (arrow == SignArrow.NONE) {
						context.fill(x + 4, y + 4, x + 10, y + 5, AureliaPalette.TEXT_DIM);
					} else {
						context.drawText(textRenderer, arrow.glyph(), x + 7 - textRenderer.getWidth(arrow.glyph()) / 2, y + 1, AureliaPalette.TEXT, false);
					}
				}).toList());
	}

	/** Where a sign of this shape goes in a window: as large as leaves the controls {@code least} wide beside it or {@code low} high under it, whichever makes it bigger. */
	public static Stage stage(Box body, float panelW, float panelH, int least, int low) {
		final Box beside = body.left(Math.max(0, Math.min(body.w() * 3 / 5, body.w() - least - 8)));
		final Box over = body.top(Math.max(24, Math.min(body.h() * 11 / 20, body.h() - low - 6)));
		final float besideScale = scale(beside, panelW, panelH);
		final float overScale = scale(over, panelW, panelH);
		if (besideScale > overScale * 1.15F) {
			// no wider than the sign itself, so the controls get the rest
			final int w = Math.min(beside.w(), Math.round(panelW * besideScale) + 4);
			return new Stage(body.left(w), body.afterLeft(w + 8));
		}
		final int h = Math.min(over.h(), Math.round(panelH * overScale) + 4);
		return new Stage(body.top(h), body.afterTop(h + 6));
	}

	/** GUI pixels to a pixel of the panel, for the largest that fits {@code place}. */
	public static float scale(Box place, float panelW, float panelH) {
		return Math.min((place.w() - 4) / panelW, (place.h() - 4) / panelH);
	}

	/** The sign and its controls. */
	public record Stage(Box sign, Box controls) {
	}

	/** {@link #drawPreview(DrawContext, TextRenderer, PanelLayout.Panel, int, int, float, float, float, int)} as large as fits the middle of {@code place}. */
	public static void drawPreview(DrawContext context, TextRenderer textRenderer, PanelLayout.Panel panel, Box place, float panelW, float panelH, int background) {
		final float scale = scale(place, panelW, panelH);
		drawPreview(context, textRenderer, panel, place.x() + (place.w() - Math.round(panelW * scale)) / 2, place.y() + (place.h() - Math.round(panelH * scale)) / 2, panelW, panelH, scale, background);
	}

	public static Text alignmentLabel(TextAlignment alignment) {
		return Text.translatable(KEY + "align", Text.translatable(KEY + "align." + alignment.name().toLowerCase(Locale.ROOT)));
	}

	public static Text accentName(AccentPalette accent) {
		return Text.translatable(KEY + "accent." + accent.name().toLowerCase(Locale.ROOT));
	}

	/**
	 * Draws a panel layout scaled into a GUI rectangle: {@code scale} GUI pixels per model pixel.
	 */
	public static void drawPreview(DrawContext context, TextRenderer textRenderer, PanelLayout.Panel panel, int left, int top, float panelW, float panelH,
	                               float scale, int background) {
		final int width = Math.round(panelW * scale);
		final int height = Math.round(panelH * scale);
		context.fill(left - 1, top - 1, left + width + 1, top + height + 1, 0xFF000000);
		context.fill(left, top, left + width, top + height, background);
		for (final PanelLayout.Rect rect : panel.rects()) {
			final int x1 = left + Math.round((panelW / 2 + rect.cx() - rect.w() / 2) * scale);
			final int x2 = left + Math.round((panelW / 2 + rect.cx() + rect.w() / 2) * scale);
			final int y1 = top + Math.round((panelH / 2 - rect.cy() - rect.h() / 2) * scale);
			final int y2 = top + Math.round((panelH / 2 - rect.cy() + rect.h() / 2) * scale);
			context.fill(x1, y1, x2, y2, rect.argb());
		}
		for (final PanelLayout.Label label : panel.labels()) {
			context.getMatrices().push();
			context.getMatrices().translate(left + (panelW / 2 + label.cx()) * scale, top + (panelH / 2 - label.cy()) * scale, 0);
			final float s = label.scale() * scale;
			context.getMatrices().scale(s, s, 1);
			context.drawText(textRenderer, label.text(), Math.round(-label.widthUnits() / 2F), -4, label.argb(), false);
			context.getMatrices().pop();
		}
	}
}
