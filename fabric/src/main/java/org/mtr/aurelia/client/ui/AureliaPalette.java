package org.mtr.aurelia.client.ui;

/**
 * The one colour set every ATR screen draws from, as packed ARGB. Screens name a role here instead of writing a hex
 * value, so a change lands everywhere at once.
 * <p>
 * Use the dark accent under white labels and the light accent for focus, markers and text on dark surfaces.
 * <p>
 * Content colours (a route's own colour, a signal aspect, the Codex book, a terminal face) are not UI and stay where
 * they are.
 */
public final class AureliaPalette {

	// Surfaces, darkest first

	/** An inset track or text field, one step under the face. */
	public static final int FIELD = 0xFF0B1119;
	/** The screen and panel face. */
	public static final int SURFACE = 0xFF10161E;
	/** A row, card or button on the face. */
	public static final int RAISED = 0xFF19222D;
	/** A raised thing under the pointer. */
	public static final int RAISED_HOVER = 0xFF22313C;
	/** What sits behind a screen while the world is loaded: dark enough that text on it reads, light enough to keep the place in view. */
	public static final int SCRIM = 0xEC0A1018;

	// Lines

	/** A hairline between rows or sections. Decorative, so it can be quiet. */
	public static final int LINE = 0xFF303B46;
	/** The outline of a card or a button, which also has its own face. */
	public static final int OUTLINE = 0xFF3D4B58;
	/** The outline of a field, box or track, which has nothing else to show where it is: visible against the face. */
	public static final int CONTROL_BORDER = 0xFF788999;

	// Text

	public static final int TEXT = 0xFFFFFFFF;
	/** Secondary text: hints, units, captions. */
	public static final int TEXT_DIM = 0xFFAFBDC7;
	/** A control that cannot be used now. Plainly dimmer than {@link #TEXT_DIM}, still legible. */
	public static final int TEXT_DISABLED = 0xFF85939F;

	// Accent and status

	/** Selected controls with white labels. */
	public static final int ACCENT = 0xFF20544C;
	/** Mint details on dark surfaces. */
	public static final int ACCENT_LIGHT = 0xFF8DE7C7;
	/** The keyboard focus ring. */
	public static final int FOCUS = ACCENT_LIGHT;
	public static final int SUCCESS = 0xFF4CC38A;
	public static final int CAUTION = 0xFFF2B84B;
	public static final int DANGER = 0xFFFF6B5E;

	// Shape

	/** Corner radius of a button, field or chip, in GUI pixels. */
	public static final int RADIUS_SMALL = 2;

	// Older names, kept so existing screens keep compiling. They point at the roles above.

	/** {@link #SURFACE}. */
	public static final int BG = SURFACE;
	/** {@link #RAISED}. */
	public static final int BUTTON = RAISED;
	/** {@link #OUTLINE}. */
	public static final int BORDER = OUTLINE;
	/** {@link #TEXT}. */
	public static final int FG = TEXT;
	/** {@link #TEXT_DIM}. */
	public static final int FG_LIGHT = TEXT_DIM;
	/** {@link #DANGER}. */
	public static final int WARN = DANGER;

	private AureliaPalette() {
	}
}
