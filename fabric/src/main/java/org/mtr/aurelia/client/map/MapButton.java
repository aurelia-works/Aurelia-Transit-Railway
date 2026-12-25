package org.mtr.aurelia.client.map;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;

import java.util.function.BooleanSupplier;

/** A small square button on the map with a drawn sign. */
public final class MapButton extends ButtonWidget {

	public static final int SIZE = 18;
	private static final int SIGN = 10;

	/** The signs, as lines through points in a square of {@link #SIGN}. */
	public static final double[][] IN = {{5, 1, 5, 9}, {1, 5, 9, 5}};
	public static final double[][] OUT = {{1, 5, 9, 5}};
	/** Four corners: all of it. */
	public static final double[][] WHOLE = {{1, 3.5, 1, 1, 3.5, 1}, {6.5, 1, 9, 1, 9, 3.5}, {9, 6.5, 9, 9, 6.5, 9}, {3.5, 9, 1, 9, 1, 6.5}};
	/** The pointer the map draws for the player. */
	public static final double[][] ME = {{5, 1, 9, 9, 5, 7, 1, 9, 5, 1}};
	/** Layers: the map of the level the player stands on. */
	public static final double[][] LEVEL = {{5, 1, 9.5, 3.5, 5, 6, 0.5, 3.5, 5, 1}, {0.5, 6.25, 5, 8.75, 9.5, 6.25}};

	private final double[][] sign;
	private final BooleanSupplier on;

	public MapButton(double[][] sign, Text name, BooleanSupplier on, Runnable press) {
		super(0, 0, SIZE, SIZE, name, button -> press.run(), DEFAULT_NARRATION_SUPPLIER);
		this.sign = sign;
		this.on = on;
		setTooltip(Tooltip.of(name));
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final boolean focused = isFocused() && AureliaUi.keyboardNavigation();
		final boolean lit = on.getAsBoolean();
		AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, lit ? AureliaPalette.ACCENT : isHovered() && active ? AureliaPalette.RAISED_HOVER : AureliaPalette.SURFACE);
		if (focused) {
			AureliaChrome.focusRing(context, getX(), getY(), width, height);
		}
		final double left = getX() + (width - SIGN) / 2.0;
		final double top = getY() + (height - SIGN) / 2.0;
		final int colour = lit ? AureliaPalette.ON_ACCENT : AureliaChrome.labelColor(active);
		for (final double[] line : sign) {
			final double[] at = new double[line.length];
			for (int i = 0; i < line.length; i++) {
				at[i] = line[i] + (i % 2 == 0 ? left : top);
			}
			AureliaChrome.line(context, colour, at);
		}
	}
}
