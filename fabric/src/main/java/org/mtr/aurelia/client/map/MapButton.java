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
	private static final int SIGN = 9;

	/** Nine rows of nine: {@code #} is drawn. */
	public static final String[] IN = {"....#....", "....#....", "....#....", "....#....", "#########", "....#....", "....#....", "....#....", "....#...."};
	public static final String[] OUT = {".........", ".........", ".........", ".........", "#########", ".........", ".........", ".........", "........."};
	/** Four corners round a dot: everything in view. */
	public static final String[] WHOLE = {"###...###", "#.......#", "#.......#", "....#....", "...###...", "....#....", "#.......#", "#.......#", "###...###"};
	/** The arrow that stands for the player on the map. */
	public static final String[] ME = {"....#....", "....#....", "...###...", "...###...", "..#####..", "..#####..", ".###.###.", ".##...##.", "........."};
	/** Layers: the map of the level the player stands on. */
	public static final String[] LEVEL = {"....#....", "..#####..", "#########", "..#####..", "#...#...#", "##.....##", "..##.##..", "....#....", "........."};

	private final String[] sign;
	private final BooleanSupplier on;

	public MapButton(String[] sign, Text name, BooleanSupplier on, Runnable press) {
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
		final int left = getX() + (width - SIGN) / 2;
		final int top = getY() + (height - SIGN) / 2;
		final int colour = lit ? AureliaPalette.ON_ACCENT : AureliaChrome.labelColor(active);
		for (int row = 0; row < SIGN; row++) {
			for (int column = 0; column < SIGN; column++) {
				if (sign[row].charAt(column) == '#') {
					context.fill(left + column, top + row, left + column + 1, top + row + 1, colour);
				}
			}
		}
	}
}
