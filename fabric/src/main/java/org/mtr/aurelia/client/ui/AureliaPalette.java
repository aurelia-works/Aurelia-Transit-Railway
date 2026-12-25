package org.mtr.aurelia.client.ui;

/**
 * The one colour set every ATR screen draws from, as packed ARGB, aligned with Station Studio's signalling-room slate,
 * ATA blue selection, and Minecraft-green primary action ({@code docs/STUDIO_DESIGN.md}).
 * <p>
 * Content colours (a route's own colour, a signal aspect, the Codex book, a terminal face) are not UI and stay where
 * they are.
 */
public final class AureliaPalette {

	// Surfaces, darkest first

	/** An inset track or text field, one step under the face. */
	public static final int FIELD = 0xFF07090D;
	/** Top and bottom window bars. */
	public static final int CHROME = 0xFF0A0D13;
	/** The screen and panel face. */
	public static final int SURFACE = 0xFF0F131B;
	/** A row, card or button on the face. */
	public static final int RAISED = 0xFF151A24;
	/** A raised thing under the pointer. */
	public static final int RAISED_HOVER = 0xFF1C2330;
	/** The dark bottom bevel edge under enabled buttons. */
	public static final int BEVEL = 0xFF090C12;
	/** What sits behind a screen while the world is loaded: dark enough that text reads, keeping the world in view. */
	public static final int SCRIM = 0xCC07090D;

	// Lines

	/** A hairline between rows or sections. */
	public static final int LINE = 0xFF273142;
	/** The outline of a card or a button, which also has its own face. */
	public static final int OUTLINE = 0xFF38465E;
	/** The outline of a field, box or track, which has nothing else to show where it is. */
	public static final int CONTROL_BORDER = 0xFF596C87;

	// Text

	public static final int TEXT = 0xFFF4F5F7;
	/** Secondary text: hints, units, captions. */
	public static final int TEXT_DIM = 0xFFA3AAB8;
	/** A control that cannot be used now. Plainly dimmer than {@link #TEXT_DIM}, still legible. */
	public static final int TEXT_DISABLED = 0xFF7D8596;

	// Lines of the map: where in ATR a screen belongs

	public static final int LINE_HOME = 0xFF2B66F6;
	/** Stations, track, lines, timetables and the tools that change them. */
	public static final int LINE_BUILD = 0xFFF2A81D;
	/** What runs and lives in the world. */
	public static final int LINE_WORLD = 0xFF14A38B;
	public static final int LINE_SETTINGS = 0xFFB25AD9;

	// Accent, primary Go action, and status

	/** Selected tabs and active controls with white labels (ATA signalling blue). */
	public static final int ACCENT = 0xFF2B66F6;
	/** Hover state for selected blue controls. */
	public static final int ACCENT_HOVER = 0xFF3B74FF;
	/** Dark bottom bevel under a blue selected control. */
	public static final int ACCENT_EDGE = 0xFF163A94;
	/** High-contrast blue details, active values and focus markers on dark surfaces. */
	public static final int ACCENT_LIGHT = 0xFF7AA7FF;
	/** The keyboard focus ring. */
	public static final int FOCUS = ACCENT_LIGHT;

	/** Reserved for the single primary green action per screen (Minecraft menu green). */
	public static final int GO = 0xFF3C8527;
	public static final int GO_HOVER = 0xFF489B31;
	public static final int GO_BORDER = 0xFF54A83B;
	public static final int GO_EDGE = 0xFF1D4D13;

	public static final int SUCCESS = 0xFF22C55E;
	public static final int CAUTION = 0xFFF59E0B;
	public static final int DANGER = 0xFFEF4444;

	// Shape

	/** Corner radius of a button, field or chip, in GUI pixels (blocky Minecraft finish). */
	public static final int RADIUS_SMALL = 1;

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
