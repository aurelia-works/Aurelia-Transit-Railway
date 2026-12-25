package org.mtr.aurelia.client.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * An on/off button drawn as a slide switch. A button counts as one when its text is "On"/"Off" on its own, or a
 * "Label: %s" line whose value is "On"/"Off" (vanilla's {@code ScreenTexts.onOrOff} or MTR's own On/Off words). Its
 * label stays on the left and the switch sits at the right edge; a button that is only the value gets the switch
 * alone. The button keeps its size, click and narration; only the drawing changes.
 */
public final class AureliaSwitch {

	public static final int WIDTH = 18;
	public static final int HEIGHT = 10;
	/** How long the knob takes to slide across, in milliseconds. */
	public static final long SLIDE_MILLIS = 120;

	private static final Set<String> ON = Set.of("options.on", "options.mtr.on");
	private static final Set<String> OFF = Set.of("options.off", "options.mtr.off");

	private AureliaSwitch() {
	}

	/** An on/off button's label (empty when it is only the value) and its state. */
	public record Toggle(Text label, boolean on) {
	}

	/** The button text read as a toggle, or null when it is any other button. */
	@Nullable
	public static Toggle read(@Nullable Text message) {
		if (message == null || !message.getSiblings().isEmpty() || !(message.getContent() instanceof TranslatableTextContent content)) {
			return null;
		}
		final Boolean bare = state(content.getKey());
		if (bare != null) {
			return new Toggle(Text.empty(), bare);
		}
		final Object[] args = content.getArgs();
		if (args.length == 0 || !(args[args.length - 1] instanceof Text last) || !last.getSiblings().isEmpty() || !(last.getContent() instanceof TranslatableTextContent value)) {
			return null;
		}
		final Boolean on = state(value.getKey());
		if (on == null) {
			return null;
		}
		final Object[] rest = args.clone();
		rest[rest.length - 1] = "";
		return new Toggle(Text.literal(trimLabel(Text.translatable(content.getKey(), rest).getString())).setStyle(message.getStyle()), on);
	}

	/** "Announcer: " to "Announcer"; also drops an emptied "()" or a dash left at the end. */
	static String trimLabel(String text) {
		String out = text.replace("()", "").strip();
		while (!out.isEmpty() && ":-–=".indexOf(out.charAt(out.length() - 1)) >= 0) {
			out = out.substring(0, out.length() - 1).strip();
		}
		return out;
	}

	@Nullable
	private static Boolean state(String key) {
		return ON.contains(key) ? Boolean.TRUE : OFF.contains(key) ? Boolean.FALSE : null;
	}

	/**
	 * The label on the left and a switch at the right edge of a button already drawn by {@link AureliaChrome#button}.
	 * {@code knob} runs from 0 (off) to 1 (on), so the caller can slide it.
	 */
	public static void draw(DrawContext context, TextRenderer textRenderer, Toggle toggle, float knob, int x, int y, int w, int h, boolean active) {
		final boolean labelled = !toggle.label().getString().isEmpty() && w >= WIDTH + 24;
		final int switchX = labelled ? x + w - WIDTH - 5 : x + (w - WIDTH) / 2;
		final int switchY = y + (h - HEIGHT) / 2;
		if (labelled) {
			final int room = switchX - x - 10;
			final Text label = toggle.label();
			final int color = AureliaChrome.labelColor(active);
			if (textRenderer.getWidth(label) <= room) {
				context.drawTextWithShadow(textRenderer, label, x + 6, y + (h - 8) / 2, color);
			} else {
				context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(label.getString(), room - textRenderer.getWidth("…")) + "…", x + 6, y + (h - 8) / 2, color);
			}
		}
		track(context, switchX, switchY, knob, active);
	}

	/** The switch itself: a round track that fills with the accent, and a round knob that slides across. */
	public static void track(DrawContext context, int x, int y, float knob, boolean active) {
		final float t = Math.max(0, Math.min(1, knob));
		final int fill = AureliaChrome.mix(AureliaPalette.CONTROL_BORDER, AureliaPalette.ACCENT, t);
		final int scale = AureliaChrome.pixels();
		final int size = (HEIGHT - 2) * scale;
		final int at = scale + Math.round((WIDTH * scale - 2 * scale - size) * t);
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(1F / scale, 1F / scale, 1);
		context.draw(() -> {
			AureliaChrome.pixelSmooth(context, 0, 0, WIDTH * scale, HEIGHT * scale, HEIGHT * scale / 2, active ? fill : AureliaChrome.fade(fill, 0.45F));
			AureliaChrome.pixelSmooth(context, at, scale, size, size, size / 2, active ? AureliaChrome.mix(AureliaPalette.TEXT, AureliaPalette.ON_ACCENT, t) : AureliaPalette.TEXT_DISABLED);
		});
		context.getMatrices().pop();
	}
}
