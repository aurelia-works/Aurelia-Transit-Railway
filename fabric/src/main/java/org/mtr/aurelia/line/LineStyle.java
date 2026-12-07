package org.mtr.aurelia.line;

import java.util.Locale;

/**
 * How a line presents itself to passengers: its train screens' look and wording, and (later) its announcements and door
 * beeps. Chosen per line, which is every MTR route with the same name ({@link LineStyles#key}).
 */
public enum LineStyle {
	/** British: amber dot-matrix screens, "This train terminates at ...", "Change here for ...". */
	UK("uk"),
	/** Dutch and mainland European: white on dark blue, "Towards ...", "Connections ...". */
	EU("eu"),
	/** North American: white on black, "To ...", "Transfer to ...". */
	US("us");

	public final String id;

	LineStyle(String id) {
		this.id = id;
	}

	/** The style with this id (any case), or null. */
	public static LineStyle byId(String id) {
		if (id == null) {
			return null;
		}
		final String lower = id.toLowerCase(Locale.ROOT);
		for (final LineStyle style : values()) {
			if (style.id.equals(lower)) {
				return style;
			}
		}
		return "nl".equals(lower) ? EU : null;
	}
}
