package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextHandler;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import org.joml.Matrix4f;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;

import java.util.List;

/**
 * The lettering of ATR's screens: Inter, made for reading at small sizes, in place of Minecraft's pixel letters. It is an
 * ordinary {@link TextRenderer}, so every control that takes one can have it; the drawing itself stays Minecraft's, which is
 * only told to use another font. Each GUI scale has its own font file entry, so its letters are drawn for that size, and every letter starts on a whole screen pixel: between two it would blur.
 * Letters Inter does not have (Chinese, Japanese, symbols), and all of them at GUI scale 1, stay Minecraft's.
 */
public final class AureliaFont extends TextRenderer {

	/** First and last letter of every range Inter has here ({@code assets/aurelia/font}). */
	private static final String RANGES = "\u0020\u007E\u00A1\u00AC\u00AE\u0148\u014A\u01C3\u01C5\u024F\u0374\u0376\u037A\u037F\u0384\u038A\u038C\u038C\u038E\u03A1\u03A3\u03D7\u03DC\u03DD\u03F0\u03F6\u03F9\u03FA\u03FC\u0479\u0480\u049D\u04A0\u04FF\u052F\u052F\u1E00\u1E9B\u1E9D\u1EFF\u2010\u2027\u2030\u2044\u20AC\u20AC\u2122\u2122\u2190\u2193\u2212\u2212\u2248\u2248\u2264\u2265\u25CF\u25CF";
	private static final int LAST_SCALE = 8;

	private static AureliaFont ui;
	private static AureliaFont strong;
	private static AureliaFont title;

	private final Identifier[] fonts = new Identifier[LAST_SCALE + 1];
	private final TextHandler handler = new TextHandler(this::width);
	private final Int2FloatOpenHashMap widths = new Int2FloatOpenHashMap();
	private int widthsScale;
	/** The last style that was given this font, so a run of letters makes one new style and not one each. */
	private Style from = Style.EMPTY;
	private Style to = Style.EMPTY;
	private int toScale;

	private AureliaFont(String name) {
		super(id -> null, false);
		for (int i = 2; i <= LAST_SCALE; i++) {
			fonts[i] = new Identifier("aurelia", name + "_" + i);
		}
		widths.defaultReturnValue(Float.NaN);
	}

	/** For reading: names, values, help. */
	public static AureliaFont ui() {
		return ui == null ? ui = new AureliaFont("ui") : ui;
	}

	/** The same size, heavier: what heads a group, and what a button does. */
	public static AureliaFont strong() {
		return strong == null ? strong = new AureliaFont("strong") : strong;
	}

	/** Half as large again: the one thing a window or a card is about. Its letters are 14 pixels high with their tails. */
	public static AureliaFont title() {
		return title == null ? title = new AureliaFont("title") : title;
	}

	private static TextRenderer vanilla() {
		return MinecraftClient.getInstance().textRenderer;
	}

	private static boolean has(int letter) {
		if (letter < 0x7F) {
			return letter >= 0x20;
		}
		if (letter > 0xFFFF) {
			return false;
		}
		int low = 0;
		int high = RANGES.length() / 2 - 1;
		while (low <= high) {
			final int middle = low + high >>> 1;
			if (letter < RANGES.charAt(middle * 2)) {
				high = middle - 1;
			} else if (letter > RANGES.charAt(middle * 2 + 1)) {
				low = middle + 1;
			} else {
				return true;
			}
		}
		return false;
	}

	private Style styled(Style style, int letter) {
		return styled(style, letter, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
	}

	private Style styled(Style style, int letter, int pixels) {
		final int scale = Math.min(LAST_SCALE, pixels);
		if (scale < 2 || !has(letter) || !Style.DEFAULT_FONT_ID.equals(style.getFont())) {
			return style;
		}
		if (style != from || scale != toScale) {
			from = style;
			to = style.withFont(fonts[scale]);
			toScale = scale;
		}
		return to;
	}

	private float width(int letter, Style style) {
		final int scale = (int) MinecraftClient.getInstance().getWindow().getScaleFactor();
		if (scale != widthsScale) {
			widthsScale = scale;
			widths.clear();
		}
		final Style styled = styled(style, letter);
		if (styled == style || style.isBold()) {
			return vanilla().getTextHandler().getWidth(OrderedText.styled(letter, styled));
		}
		float width = widths.get(letter);
		if (Float.isNaN(width)) {
			width = Math.round(vanilla().getTextHandler().getWidth(OrderedText.styled(letter, styled)) * scale) / (float) scale;
			widths.put(letter, width);
		}
		return width;
	}

	@Override
	public String mirror(String text) {
		return vanilla().mirror(text);
	}

	@Override
	public boolean isRightToLeft() {
		return vanilla().isRightToLeft();
	}

	@Override
	public int draw(String text, float x, float y, int color, boolean shadow, Matrix4f matrix, VertexConsumerProvider vertexConsumers, TextLayerType layerType, int backgroundColor, int light) {
		return draw(text, x, y, color, shadow, matrix, vertexConsumers, layerType, backgroundColor, light, isRightToLeft());
	}

	@Override
	public int draw(String text, float x, float y, int color, boolean shadow, Matrix4f matrix, VertexConsumerProvider vertexConsumers, TextLayerType layerType, int backgroundColor, int light, boolean rightToLeft) {
		return draw(Text.literal(text).asOrderedText(), x, y, color, shadow, matrix, vertexConsumers, layerType, backgroundColor, light);
	}

	@Override
	public int draw(Text text, float x, float y, int color, boolean shadow, Matrix4f matrix, VertexConsumerProvider vertexConsumers, TextLayerType layerType, int backgroundColor, int light) {
		return draw(text.asOrderedText(), x, y, color, shadow, matrix, vertexConsumers, layerType, backgroundColor, light);
	}

	/** Never with a shadow: it belongs to pixel letters and only blurs these. */
	@Override
	public int draw(OrderedText text, float x, float y, int color, boolean shadow, Matrix4f matrix, VertexConsumerProvider vertexConsumers, TextLayerType layerType, int backgroundColor, int light) {
		final TextRenderer vanilla = vanilla();
		final float[] at = {x};
		final int gui = (int) MinecraftClient.getInstance().getWindow().getScaleFactor();
		// enlarged lettering takes the letters made for that size
		final int pixels = gui < 2 ? gui : Math.max(2, (int) Math.ceil(gui * Math.hypot(matrix.m00(), matrix.m01()) - 0.1));
		text.accept((index, style, letter) -> {
			final Style styled = styled(style, letter, pixels);
			if (letter != ' ' || style.isUnderlined() || style.isStrikethrough()) {
				vanilla.draw(OrderedText.styled(letter, styled), at[0], y, color, false, matrix, vertexConsumers, layerType, backgroundColor, light);
			}
			at[0] += width(letter, style);
			return true;
		});
		return (int) at[0];
	}

	@Override
	public void drawWithOutline(OrderedText text, float x, float y, int color, int outlineColor, Matrix4f matrix, VertexConsumerProvider vertexConsumers, int light) {
		vanilla().drawWithOutline(visitor -> text.accept((index, style, letter) -> visitor.accept(index, styled(style, letter), letter)), x, y, color, outlineColor, matrix, vertexConsumers, light);
	}

	@Override
	public int getWidth(String text) {
		return (int) Math.ceil(handler.getWidth(text));
	}

	@Override
	public int getWidth(StringVisitable text) {
		return (int) Math.ceil(handler.getWidth(text));
	}

	@Override
	public int getWidth(OrderedText text) {
		return (int) Math.ceil(handler.getWidth(text));
	}

	@Override
	public String trimToWidth(String text, int maxWidth, boolean backwards) {
		return backwards ? handler.trimToWidthBackwards(text, maxWidth, Style.EMPTY) : handler.trimToWidth(text, maxWidth, Style.EMPTY);
	}

	@Override
	public String trimToWidth(String text, int maxWidth) {
		return handler.trimToWidth(text, maxWidth, Style.EMPTY);
	}

	@Override
	public StringVisitable trimToWidth(StringVisitable text, int width) {
		return handler.trimToWidth(text, width, Style.EMPTY);
	}

	@Override
	public int getWrappedLinesHeight(String text, int maxWidth) {
		return fontHeight * handler.wrapLines(text, maxWidth, Style.EMPTY).size();
	}

	@Override
	public int getWrappedLinesHeight(StringVisitable text, int maxWidth) {
		return fontHeight * handler.wrapLines(text, maxWidth, Style.EMPTY).size();
	}

	@Override
	public List<OrderedText> wrapLines(StringVisitable text, int width) {
		return Language.getInstance().reorder(handler.wrapLines(text, width, Style.EMPTY));
	}

	@Override
	public TextHandler getTextHandler() {
		return handler;
	}
}
