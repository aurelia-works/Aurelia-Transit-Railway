package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;

import java.util.List;
import java.util.Locale;

/**
 * A group's settings window over the home tiles: a picture of that part of ATR in game across the top with the group's
 * name on it, the group's sections as chips under it, then the section's own controls. Only lays out and draws.
 */
public final class PanelWindow {

	/** Inner margin left and right of the controls. */
	public static final int PAD = 10;
	private static final int MAX_WIDTH = 440;
	private static final int MARGIN = 6;
	private static final int RADIUS = 3;
	private static final int CHIP_HEIGHT = 14;
	private static final int CHIP_GAP = 4;
	/** Room over the first row of controls for a tab's status line, which tabs draw 12 pixels above it. */
	private static final int STATUS = 14;
	/** The pictures are 480 by 150; the window shows a band across their middle. */
	private static final int PICTURE_WIDTH = 480;
	private static final int PICTURE_HEIGHT = 150;

	private PanelWindow() {
	}

	/** The window's box, how tall its picture is, where the chips sit and where the controls start. */
	public record Frame(int x, int y, int w, int h, int picture, int chipsY, int contentTop) {
	}

	/** Centred with a small margin; the picture shrinks to a strip on short screens so the controls keep their rows. */
	public static Frame frame(int width, int height, boolean chips, int offset) {
		final int w = Math.min(MAX_WIDTH, width - 2 * MARGIN);
		final int h = height - 2 * MARGIN;
		final int x = offset + (width - w) / 2;
		final int y = MARGIN;
		final int picture = height >= 360 ? 72 : height >= 290 ? 48 : 26;
		final int chipsY = y + picture + 5;
		final int contentTop = (chips ? chipsY + CHIP_HEIGHT : y + picture) + STATUS;
		return new Frame(x, y, w, h, picture, chipsY, contentTop);
	}

	/** The chips side by side from the left; their padding tightens when the names would not fit. */
	public static PanelHome.Rect[] chips(TextRenderer textRenderer, Frame frame, List<Text> names) {
		final int room = frame.w() - 2 * PAD;
		int textWidth = 0;
		for (final Text name : names) {
			textWidth += textRenderer.getWidth(name);
		}
		final int gaps = (names.size() - 1) * CHIP_GAP;
		final int pad = Math.max(2, Math.min(8, (room - textWidth - gaps) / (2 * names.size())));
		final PanelHome.Rect[] rects = new PanelHome.Rect[names.size()];
		int x = frame.x() + PAD;
		for (int i = 0; i < names.size(); i++) {
			final int natural = textRenderer.getWidth(names.get(i)) + 2 * pad;
			final int w = textWidth + gaps + 2 * pad * names.size() <= room ? natural : (room - gaps) / names.size();
			rects[i] = new PanelHome.Rect(x, frame.chipsY(), w, CHIP_HEIGHT);
			x += w + CHIP_GAP;
		}
		return rects;
	}

	/** The window's body and its picture with the group's name over a dark fade at the picture's foot. */
	public static void draw(DrawContext context, TextRenderer textRenderer, Frame f, String group, Text title) {
		AureliaChrome.shadow(context, f.x(), f.y(), f.w(), f.h(), RADIUS);
		AureliaChrome.rounded(context, f.x(), f.y(), f.w(), f.h(), RADIUS, AureliaPalette.SURFACE);
		final int pw = f.w() - 2;
		final int ph = f.picture();
		// the band of the picture that fills the strip at the strip's shape, from the picture's middle
		final int regionHeight = Math.min(PICTURE_HEIGHT, Math.round(PICTURE_WIDTH * ph / (float) pw));
		final int v = (PICTURE_HEIGHT - regionHeight) / 2;
		context.drawTexture(picture(group), f.x() + 1, f.y() + 1, pw, ph, 0, v, PICTURE_WIDTH, regionHeight, PICTURE_WIDTH, PICTURE_HEIGHT);
		context.fillGradient(f.x() + 1, f.y() + 1 + ph / 3, f.x() + 1 + pw, f.y() + 1 + ph, 0x00000000, 0xC8000000);
		context.drawTextWithShadow(textRenderer, title, f.x() + PAD, f.y() + ph - 10, AureliaPalette.TEXT);
		context.fill(f.x() + 1, f.y() + 1 + ph, f.x() + 1 + pw, f.y() + 2 + ph, AureliaPalette.LINE);
		AureliaChrome.roundedFrame(context, f.x(), f.y(), f.w(), f.h(), RADIUS, AureliaPalette.OUTLINE);
	}

	/** One section chip: accented when it is the open section, lighter under the mouse or keyboard. */
	public static void drawChip(DrawContext context, TextRenderer textRenderer, Text name, PanelHome.Rect r, boolean open, boolean hovered) {
		final int fill = open ? AureliaPalette.ACCENT : hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED;
		AureliaChrome.rounded(context, r.x(), r.y(), r.w(), r.h(), r.h() / 2, fill);
		if (!open) {
			AureliaChrome.roundedFrame(context, r.x(), r.y(), r.w(), r.h(), r.h() / 2, hovered ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.OUTLINE);
		}
		context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(name.getString(), r.w() - 4), r.centerX(), r.y() + (r.h() - 8) / 2, open || hovered ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM);
	}

	/** {@code assets/aurelia/textures/gui/panel/<group>.png}: an in-game shot of that part of ATR. */
	private static Identifier picture(String group) {
		return new Identifier("aurelia", "textures/gui/panel/" + group.toLowerCase(Locale.ROOT) + ".png");
	}
}
