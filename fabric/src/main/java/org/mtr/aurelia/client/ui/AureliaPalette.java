package org.mtr.aurelia.client.ui;

/**
 * The one colour set every ATR screen draws from, as packed ARGB: a neutral charcoal that steps lighter the closer a thing
 * is to the hand, and one gold for the thing to do and for what is chosen. Every other colour on a screen belongs to the
 * railway: a line's, a station's, a signal's. Nothing has an outline or a bevel; a step in tone shows where it is.
 */
public final class AureliaPalette {

	// Surfaces, darkest first

	/** A text field, a slider's track, a switch that is off. */
	public static final int FIELD = 0xFF101113;
	/** The shell of a window, round what it is about. */
	public static final int CHROME = 0xFF161719;
	/** The face of a window or a floating panel. */
	public static final int SURFACE = 0xFF1D1E21;
	/** A button or a tile on the face. */
	public static final int RAISED = 0xFF292B2F;
	/** That under the pointer, or a picked row. */
	public static final int RAISED_HOVER = 0xFF35373C;
	/** What sits behind a screen while the world is loaded: dark enough that text reads, keeping the world in view. */
	public static final int SCRIM = 0xB40C0D0E;

	// Lines: for where two areas of one tone meet, never round a control

	public static final int LINE = 0xFF2C2E32;
	/** Round a picture or a drawn thing that needs an edge. */
	public static final int OUTLINE = 0xFF3A3C42;
	/** The edge of a drawn control under the pointer. */
	public static final int CONTROL_BORDER = 0xFF56595F;

	// Text

	public static final int TEXT = 0xFFF3F2EE;
	/** Secondary text: hints, units, captions. */
	public static final int TEXT_DIM = 0xFFA6A7AB;
	/** A control that cannot be used now. Plainly dimmer than {@link #TEXT_DIM}, still legible. */
	public static final int TEXT_DISABLED = 0xFF74767B;

	// The one accent

	/** The main thing to do, what is on, what is chosen. */
	public static final int ACCENT = 0xFFEDB83D;
	public static final int ACCENT_HOVER = 0xFFF7C957;
	/** Text and signs on the accent. */
	public static final int ON_ACCENT = 0xFF1B1609;
	/** The accent as text or a thin mark on a dark face. */
	public static final int ACCENT_LIGHT = 0xFFF2C65C;
	/** The keyboard focus ring. */
	public static final int FOCUS = 0xFFF3F2EE;

	/** Screens used to have a colour for each part of ATR. They share the accent now. */
	public static final int LINE_HOME = ACCENT;
	public static final int LINE_BUILD = ACCENT;
	public static final int LINE_WORLD = ACCENT;
	public static final int LINE_SETTINGS = ACCENT;

	// How a thing is doing

	public static final int SUCCESS = 0xFF5CC98A;
	public static final int CAUTION = 0xFFF0A13A;
	public static final int DANGER = 0xFFF0685F;

	// The map: printed on paper, so the lines carry the colour

	public static final int PAPER = 0xFFF1EFE8;
	/** The squares of the empty sheet. */
	public static final int PAPER_GRID = 0xFFE6E3DA;
	/** Names and dots on the paper. */
	/** Behind a model of a train or a station, from top to bottom: light, so dark ones stand out too. */
	public static final int STAGE = 0xFFB9BABB;
	public static final int STAGE_FLOOR = 0xFFDFDEDA;
	public static final int INK = 0xFF24262A;
	public static final int INK_DIM = 0xFF77797D;

	// Shape

	/** Corner radius of a button, field or chip, in GUI pixels. */
	public static final int RADIUS_SMALL = 3;
	/** Corner radius of a window or a floating panel. */
	public static final int RADIUS = 6;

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

	/** A line's or station's own colour, lifted when it is so dark that it would vanish on a dark face or against its own outline. */
	public static int visible(int colour) {
		final int red = colour >> 16 & 0xFF;
		final int green = colour >> 8 & 0xFF;
		final int blue = colour & 0xFF;
		final int light = (red * 3 + green * 6 + blue) / 10;
		return light >= 80 ? 0xFF000000 | colour : AureliaChrome.mix(0xFF000000 | colour, TEXT, (80 - light) / 140F + 0.05F);
	}

	private AureliaPalette() {
	}
}
