package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;

/** A three lamp signal head, one lamp lit. */
final class SignalHead {

	static final int[] LAMPS = {AureliaPalette.DANGER, AureliaPalette.CAUTION, AureliaPalette.SUCCESS};

	private SignalHead() {
	}

	/** @param lit the colour of the lamp that burns, one of {@link #LAMPS}, or 0 for none */
	static void draw(DrawContext context, int x, int y, int lamp, int lit) {
		AureliaChrome.rounded(context, x, y, lamp + 2, LAMPS.length * lamp + 2, 2, 0xFF05070A);
		AureliaChrome.roundedFrame(context, x, y, lamp + 2, LAMPS.length * lamp + 2, 2, AureliaPalette.CONTROL_BORDER);
		for (int i = 0; i < LAMPS.length; i++) {
			final boolean on = LAMPS[i] == lit;
			final int left = x + 2;
			final int top = y + 1 + i * lamp + 1;
			final int size = lamp - 2;
			if (on && lamp > 9) {
				AureliaChrome.rounded(context, left - 2, top - 2, size + 4, size + 4, size / 2 + 2, AureliaChrome.fade(lit, 0.3F));
			}
			AureliaChrome.rounded(context, left, top, size, size, size / 2, on ? lit : AureliaChrome.mix(0xFF05070A, LAMPS[i], 0.2F));
			if (on && lamp > 9) {
				AureliaChrome.rounded(context, left + size / 4, top + size / 4, size / 3, size / 3, size / 6, AureliaChrome.fade(0xFFFFFFFF, 0.7F));
			}
		}
	}
}
