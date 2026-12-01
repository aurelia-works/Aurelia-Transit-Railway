package org.mtr.aurelia.client.ui;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * The one button that finishes a framed screen (Done). On a framed screen the button mixin draws it green, once; with the
 * Look switch off it is an ordinary button.
 */
public final class AureliaPrimaryButton extends ButtonWidget {

	public AureliaPrimaryButton(int x, int y, int width, int height, Text message, PressAction onPress) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION_SUPPLIER);
	}
}
