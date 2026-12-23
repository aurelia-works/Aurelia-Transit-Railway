package org.mtr.aurelia.client.screen.panel;

import net.minecraft.client.gui.DrawContext;

/**
 * The panel's pixel icons, one per group, drawn from the masks below one GUI pixel per {@code #}, so they
 * stay sharp at every GUI scale and need no texture.
 */
public final class PanelIcons {

	public static final int SIZE = 12;

	public static final String[] TRAIN = {
			"..########..",
			".##########.",
			".#........#.",
			".#........#.",
			".#........#.",
			".##########.",
			".##########.",
			".#.##..##.#.",
			".##########.",
			"..########..",
			"..#......#..",
			".#........#.",
	};
	public static final String[] SOUND = {
			"......#.....",
			".....##...#.",
			"....###....#",
			"#######..#.#",
			"#######...##",
			"#######...##",
			"#######...##",
			"#######..#.#",
			"....###....#",
			".....##...#.",
			"......#.....",
			"............",
	};
	public static final String[] LOOK = {
			"............",
			"............",
			"....####....",
			"..##....##..",
			".#...##...#.",
			"#...####...#",
			"#...####...#",
			".#...##...#.",
			"..##....##..",
			"....####....",
			"............",
			"............",
	};
	public static final String[] BUILD = {
			"............",
			".########...",
			"##########..",
			".########...",
			"....##......",
			"....##......",
			"....##......",
			"....##......",
			"....##......",
			"....##......",
			"....##......",
			"............",
	};
	public static final String[] PASSENGERS = {
			"............",
			"..##....##..",
			".####..####.",
			".####..####.",
			"..##....##..",
			"............",
			".####..####.",
			"#####..#####",
			"#####..#####",
			"#####..#####",
			"............",
			"............",
	};
	public static final String[] MAP = {
			"....####....",
			"...######...",
			"..###..###..",
			"..##....##..",
			"..###..###..",
			"...######...",
			"...######...",
			"....####....",
			".....##.....",
			".....##.....",
			"............",
			"............",
	};
	public static final String[] TOOLS = {
			"............",
			".####..####.",
			".####..####.",
			".####..####.",
			".####..####.",
			"............",
			"............",
			".####..####.",
			".####..####.",
			".####..####.",
			".####..####.",
			"............",
	};
	public static final String[] TIMETABLE = {
			"...######...",
			".##......##.",
			".#...#....#.",
			"#....#.....#",
			"#....#.....#",
			"#....####..#",
			"#..........#",
			"#..........#",
			".#........#.",
			".##......##.",
			"...######...",
			"............",
	};

	private PanelIcons() {
	}

	/** One mask, top-left at {@code x, y}; each {@code #} fills one GUI pixel, runs of them in one fill. */
	public static void draw(DrawContext context, String[] mask, int x, int y, int color) {
		for (int row = 0; row < mask.length; row++) {
			final String line = mask[row];
			int start = -1;
			for (int column = 0; column <= line.length(); column++) {
				final boolean filled = column < line.length() && line.charAt(column) == '#';
				if (filled && start < 0) {
					start = column;
				} else if (!filled && start >= 0) {
					context.fill(x + start, y + row, x + column, y + row + 1, color);
					start = -1;
				}
			}
		}
	}
}
