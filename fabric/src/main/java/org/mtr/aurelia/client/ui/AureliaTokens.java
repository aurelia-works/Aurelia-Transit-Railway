package org.mtr.aurelia.client.ui;

/**
 * The one place the framed screens' look and layout come from: Station Studio's theme (docs/STUDIO_DESIGN.md, "Tokens
 * &amp; typography"), spacing, type sizes and the frame's slots. {@link AureliaFrameScreen} and the buttons on a framed
 * screen read only these names, so a new look is a change to this file alone. Every size is in GUI pixels.
 * <p>
 * Colours are packed ARGB. Contrast, WCAG: {@link #INK} 17:1 on {@link #PANEL}, {@link #INK_MUTED} 8:1,
 * {@link #INK_FAINT} 5:1 ({@link #INK_FAINT} 4.7:1 on {@link #PANEL_2}), {@link #ACCENT_TEXT} 7.3:1 on {@link #PANEL_2},
 * white on {@link #ACCENT} 4.85:1, {@link #GO_INK} on {@link #GO} 4.6:1 and on {@link #GO_HOVER} 5.7:1. {@link #ACCENT}
 * is a fill only (3.6:1 as a line on {@link #PANEL_2}), so focus rings and markers use {@link #ACCENT_TEXT}.
 * <p>
 * Screens without the frame, and every screen with its Look switch off, still draw from {@link AureliaPalette}.
 */
public final class AureliaTokens {

	// Theme: surfaces, darkest first. Every one is opaque, so nothing shows through behind scrolling text.

	/** The ground behind a framed screen's content. */
	public static final int GROUND = 0xFF07090D;
	/** The header bar, the footer strip and the left rail. */
	public static final int CHROME = 0xFF0A0D13;
	/** A panel on the ground: the description column, a disabled button. */
	public static final int PANEL = 0xFF0F131B;
	/** A raised control: a button's face. */
	public static final int PANEL_2 = 0xFF151A24;
	/** A raised control under the pointer. */
	public static final int PANEL_3 = 0xFF1C2330;

	// Theme: lines. White at low alpha, drawn only over the opaque surfaces above.

	/** A hairline between the frame's parts and around a control. */
	public static final int HAIRLINE = 0x16FFFFFF;
	/** A hovered control's edge (Studio's {@code --line-strong}). */
	public static final int HAIRLINE_STRONG = 0x2BFFFFFF;
	/** A button's edge at rest: opaque, about 3.3:1 on {@link #GROUND}, so a button reads as one without hovering it. */
	public static final int CONTROL_EDGE = 0xFF5A6478;
	/** A hovered button's edge, lighter (about 5:1 on {@link #GROUND}), so hover shows on the edge and not only the face. */
	public static final int CONTROL_EDGE_HOVER = 0xFF8A93A6;
	/** How thick a hairline is. */
	public static final int HAIRLINE_WIDTH = 1;

	// Theme: text

	public static final int INK = 0xFFF4F5F7;
	/** Secondary text: hints, units, captions. */
	public static final int INK_MUTED = 0xFFA3AAB8;
	/** A control that cannot be used now, counters, axis ticks. */
	public static final int INK_FAINT = 0xFF7D8596;

	// Theme: accent (selection) and the primary action

	/** The selection blue: a fill under white text only. */
	public static final int ACCENT = 0xFF2B66F6;
	/** The selection blue as text or a line on a dark surface. */
	public static final int ACCENT_TEXT = 0xFF7AA7FF;
	/** The keyboard focus ring. */
	public static final int FOCUS = ACCENT_TEXT;
	/** The focus ring on the green primary button, where {@link #FOCUS} would be only 1.9:1. */
	public static final int FOCUS_ON_GO = INK;
	/** How thick the focus ring is. */
	public static final int FOCUS_WIDTH = 2;
	/** The primary action's face (Done, Save): Minecraft's menu green. */
	public static final int GO = 0xFF3C8527;
	/** The primary action under the pointer. */
	public static final int GO_HOVER = 0xFF347522;
	/** The primary action's bottom edge. */
	public static final int GO_EDGE = 0xFF1D4D13;
	/** The primary action's label. */
	public static final int GO_INK = 0xFFFFFFFF;

	// Theme: corners. Blocky, like the game's menus: Studio's 6, 4 and 3 CSS pixels halved for a GUI pixel, which is two
	// or more screen pixels. At these sizes a corner loses one pixel, or none for the small one.

	/** A panel: the rail and the description column. */
	public static final int CORNER_PANEL = 3;
	/** A button or a field. */
	public static final int CORNER_CONTROL = 2;
	/** A chip or a badge. */
	public static final int CORNER_SMALL = 1;

	// Theme: bevel. An enabled button sits on a darker bottom edge under a faint top highlight; a disabled one is flat.

	/** The darker bottom edge's height. */
	public static final int BEVEL_EDGE = 2;
	/** The bottom edge's shade, laid over the button's face. */
	public static final int BEVEL_EDGE_COLOR = 0x66000000;
	/** The top highlight's height. */
	public static final int BEVEL_HIGHLIGHT = 1;
	/** The top highlight, laid over the button's face. */
	public static final int BEVEL_HIGHLIGHT_COLOR = 0x12FFFFFF;

	// Spacing, smallest first

	public static final int SPACE_XXS = 2;
	public static final int SPACE_XS = 4;
	public static final int SPACE_S = 6;
	public static final int SPACE_M = 8;
	public static final int SPACE_L = 12;
	public static final int SPACE_XL = 16;

	/** The gap between a screen's edge (or a frame column) and its content. */
	public static final int GUTTER = SPACE_M;

	// Type. The game's own font at its one size, so these are the heights a line of it takes.

	/** The visible height of a capital, for centring a line in a bar or a button. */
	public static final int TYPE_GLYPH = 8;
	/** One line of body text, as wrapped paragraphs step down. */
	public static final int TYPE_LINE = 10;
	/** One row of a list or a label row. */
	public static final int TYPE_ROW = 12;

	// Controls

	/** A button's height, the game's own. */
	public static final int CONTROL_HEIGHT = 20;
	/** A text field's height. */
	public static final int FIELD_HEIGHT = 16;
	/** The Done button's width, the game's own. */
	public static final int DONE_WIDTH = 150;

	// Frame: header, content, footer, and the slots later slices fill

	/** The header bar that holds the title, and on the right the search slot. */
	public static final int HEADER_HEIGHT = 28;
	/** The search slot's width, at the header's right end. */
	public static final int SEARCH_WIDTH = 140;
	/** Where a framed screen's content starts: under the header bar with a small gap. */
	public static final int CONTENT_TOP = HEADER_HEIGHT + SPACE_XS;
	/** The footer strip that holds Done, with the button centred in it. */
	public static final int FOOTER_HEIGHT = CONTROL_HEIGHT + SPACE_S * 2;
	/** The optional left rail (tabs with icons), between the header and the footer. */
	public static final int RAIL_WIDTH = 96;
	/** The optional right column that describes the hovered or focused setting. */
	public static final int DESCRIPTION_WIDTH = 160;
	/** The title's top when the screen's Look switch is off: where ATR's screens have always drawn it. */
	public static final int PLAIN_TITLE_Y = 12;

	private AureliaTokens() {
	}
}
