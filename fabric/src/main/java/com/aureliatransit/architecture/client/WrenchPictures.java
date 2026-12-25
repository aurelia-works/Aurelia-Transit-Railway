package com.aureliatransit.architecture.client;

import com.aureliatransit.architecture.bridge.span.SpanSettings;
import com.aureliatransit.architecture.bridge.span.SpanStyle;
import com.aureliatransit.architecture.earthworks.EarthTool;
import com.aureliatransit.architecture.station.StationRecipe;
import net.minecraft.client.gui.DrawContext;
import org.mtr.aurelia.client.ui.Option;

import java.util.function.DoubleUnaryOperator;

/** The wrench's small drawings of what its choices build: platforms and roofs cut across the tracks, station types from above, bridges and earthworks from the side. */
final class WrenchPictures {

	static final int WIDTH = 40;
	static final int HEIGHT = 22;
	static final int BRIDGE_WIDTH = 64;

	private static final int ROOF = 0xFFE8EBF0;
	private static final int POST = 0xFF9AA5B8;
	private static final int PLATFORM = 0xFFC3CBD8;
	private static final int TRACK = 0xFFC77F3A;
	private static final int GROUND = 0xFF4B5B47;
	private static final int EARTH = 0xFF6B5138;
	private static final int HOUSE = 0xFFD8A15A;
	private static final int WATER = 0xFF2F6FB0;

	private WrenchPictures() {
	}

	/** Seen from above: 0 through, 1 terminus, 2 hub. */
	static Option.Picture type(int type) {
		return (context, x, y) -> {
			for (int i = 0; i < 4; i++) {
				final boolean ends = type == 1 || type == 2 && i > 1;
				final int trackY = y + 2 + i * 5 + (i > 1 ? 2 : 0);
				context.fill(x, trackY, x + (ends ? 31 : WIDTH), trackY + 2, TRACK);
				if (ends) {
					context.fill(x + 31, trackY - 1, x + 33, trackY + 3, ROOF);
				}
			}
			context.fill(x + 8, y + 5, x + 30, y + 6, PLATFORM);
			context.fill(x + 8, y + 10, x + 30, y + 13, PLATFORM);
			context.fill(x + 8, y + 17, x + 30, y + 18, PLATFORM);
			if (type == 1) {
				context.fill(x + 35, y, x + 40, y + 22, HOUSE);
			} else if (type == 2) {
				context.fill(x + 35, y + 11, x + 40, y + 22, HOUSE);
			}
		};
	}

	static Option.Picture platforms(StationRecipe.Platforms platforms) {
		return (context, x, y) -> {
			final int floor = y + 20;
			context.fill(x, floor, x + WIDTH, floor + 2, GROUND);
			switch (platforms) {
				case SIDE -> {
					context.fill(x, floor - 5, x + 10, floor, PLATFORM);
					context.fill(x + 30, floor - 5, x + WIDTH, floor, PLATFORM);
					train(context, x + 11, floor);
					train(context, x + 21, floor);
				}
				case ISLAND -> {
					context.fill(x + 12, floor - 5, x + 28, floor, PLATFORM);
					train(context, x + 3, floor);
					train(context, x + 29, floor);
				}
				default -> {
					// either: half of each
					context.fill(x, floor - 5, x + 8, floor, PLATFORM);
					train(context, x + 9, floor);
					for (int i = 0; i < 20; i += 4) {
						context.fill(x + 19, y + i, x + 20, y + i + 2, POST);
					}
					context.fill(x + 21, floor - 5, x + 30, floor, PLATFORM);
					train(context, x + 31, floor);
				}
			}
		};
	}

	/** A train from the front, 8 wide. */
	private static void train(DrawContext context, int x, int floor) {
		context.fill(x, floor - 13, x + 8, floor - 2, TRACK);
		context.fill(x + 1, floor - 11, x + 7, floor - 7, 0xFF1B2433);
		context.fill(x + 1, floor - 2, x + 3, floor, POST);
		context.fill(x + 5, floor - 2, x + 7, floor, POST);
	}

	static Option.Picture roof(StationRecipe.Roof roof) {
		return (context, x, y) -> {
			final int floor = y + 20;
			context.fill(x, floor, x + WIDTH, floor + 2, GROUND);
			context.fill(x + 5, floor - 2, x + 14, floor, PLATFORM);
			context.fill(x + 26, floor - 2, x + 35, floor, PLATFORM);
			switch (roof) {
				case AUTO -> {
					// a town's front with its clock
					context.fill(x + 3, y + 8, x + 37, floor, HOUSE);
					context.fill(x + 15, y + 1, x + 25, floor, HOUSE);
					context.fill(x + 18, y + 4, x + 22, y + 8, ROOF);
					for (int i = 0; i < 3; i++) {
						context.fill(x + 6 + (i > 0 ? 6 + i * 6 : 0), y + 12, x + 10 + (i > 0 ? 6 + i * 6 : 0), floor, 0xFF1B2433);
					}
				}
				case CANOPIES -> canopies(context, x, floor, u -> 7 - 2 * (1 - u * u));
				case FLAT_CANOPIES -> canopies(context, x, floor, u -> 6);
				case BUTTERFLY -> canopies(context, x, floor, u -> 7 - 5 * Math.abs(u));
				case GABLE -> canopies(context, x, floor, u -> 2 + 5 * Math.abs(u));
				case FLAT_SHED -> shed(context, x, y, floor, u -> 3);
				case ARCHED -> shed(context, x, y, floor, u -> 14 - 13 * Math.sqrt(1 - u * u));
				case POINTED -> shed(context, x, y, floor, u -> 14 * Math.pow(Math.abs(u), 1.5));
				case ARCHES -> {
					for (int i = 0; i < 3; i++) {
						final int left = x + 1 + i * 13;
						curve(context, left, left + 12, u -> y + 9 - 7 * Math.sqrt(1 - u * u), ROOF);
						context.fill(left, y + 9, left + 1, floor, POST);
					}
					context.fill(x + 39, y + 9, x + WIDTH, floor, POST);
				}
				case RIDGE -> {
					for (int i = 0; i < 5; i++) {
						curve(context, x + i * 8, x + i * 8 + 8, u -> y + 2 + 4 * Math.abs(u), ROOF);
					}
					context.fill(x, y + 6, x + 1, floor, POST);
					context.fill(x + 39, y + 6, x + WIDTH, floor, POST);
				}
				default -> {
				}
			}
		};
	}

	/** One roof on a post over each platform. */
	private static void canopies(DrawContext context, int x, int floor, DoubleUnaryOperator drop) {
		for (final int left : new int[]{x + 1, x + 22}) {
			context.fill(left + 8, floor - 14 + (int) drop.applyAsDouble(0), left + 9, floor - 2, POST);
			curve(context, left, left + 17, u -> floor - 15 + drop.applyAsDouble(u), ROOF);
		}
	}

	/** One roof over everything. */
	private static void shed(DrawContext context, int x, int y, int floor, DoubleUnaryOperator drop) {
		final int side = y + (int) drop.applyAsDouble(1);
		context.fill(x, side, x + 1, floor, POST);
		context.fill(x + 39, side, x + WIDTH, floor, POST);
		curve(context, x, x + WIDTH, u -> y + drop.applyAsDouble(u), ROOF);
	}

	/** A line two pixels thick from {@code x0} to {@code x1}; {@code height} gives y for -1 (left) to 1 (right). */
	private static void curve(DrawContext context, int x0, int x1, DoubleUnaryOperator height, int colour) {
		int last = (int) Math.round(height.applyAsDouble(-1));
		for (int px = x0; px < x1; px++) {
			final int at = (int) Math.round(height.applyAsDouble(x1 - x0 < 2 ? 0 : (px - x0) * 2.0 / (x1 - x0 - 1) - 1));
			context.fill(px, Math.min(at, last), px + 1, Math.max(at, last) + 2, colour);
			last = at;
		}
	}

	static Option.Picture bridge(SpanStyle style) {
		return (context, x, y) -> bridge(context, x, y, BRIDGE_WIDTH, HEIGHT, new SpanSettings(style, 2, 16, false, 30, 1, true), 64);
	}

	/**
	 * A bridge from the side with these settings: {@code blocks} of it over the width, water under it. The towers, the piers and
	 * the masts stand as far apart and as high as the settings say, to the scale of the width.
	 */
	static void bridge(DrawContext context, int x, int y, int w, int h, SpanSettings span, int blocks) {
		final float scale = w / (float) blocks;
		final int deck = y + h * 6 / 11;
		final int water = y + h - 3;
		final int thick = Math.max(2, h / 16);
		context.fill(x, water, x + w, y + h, WATER);
		context.fill(x, deck, x + w / 14, y + h, GROUND);
		context.fill(x + w - w / 14, deck, x + w, y + h, GROUND);
		final int left = x + w / 14;
		final int right = x + w - w / 14;
		final int bay = Math.max(6, Math.round(span.pierSpacing() * scale));
		final int tower = Math.max(4, Math.min(deck - y, (int) Math.round((deck - y) * 0.66 * span.towerScale())));
		switch (span.style()) {
			case AUTO, GIRDER -> {
				for (int px = left + bay; px < right - bay / 3; px += bay) {
					context.fill(px - thick / 2, deck, px + thick / 2 + 1, water, POST);
				}
				context.fill(left, deck, right, deck + thick * 2, span.style() == SpanStyle.AUTO ? HOUSE : PLATFORM);
			}
			case ARCH -> {
				for (int px = left; px < right; px++) {
					final double u = ((px - left) % bay) * 2.0 / bay - 1;
					context.fill(px, deck, px + 1, Math.min(water, Math.abs(u) > 0.8 ? water : deck + 2 * thick + (int) ((water - deck - 2 * thick) * (1 - Math.sqrt(1 - u * u)) * 0.8)), HOUSE);
				}
			}
			case TRUSS -> {
				final int top = deck - Math.max(6, h / 4);
				context.fill(left, top, right, top + 1, POST);
				final int cell = deck - top;
				for (int px = left; px < right; px++) {
					final int step = (px - left) % (2 * cell);
					final int py = step < cell ? top + step : deck - (step - cell);
					context.fill(px, py, px + 1, py + 1 + thick / 3, ROOF);
				}
				for (int px = left + 3 * bay; px < right - bay; px += 3 * bay) {
					context.fill(px - thick / 2, deck, px + thick / 2 + 1, water, POST);
				}
			}
			case CABLE_STAYED -> {
				for (final int px : new int[]{x + w * 3 / 10, x + w * 7 / 10}) {
					for (int i = 1; i <= 4; i++) {
						final int reach = w / 5 * i / 4;
						line(context, px, deck - tower, px - reach, deck, ROOF);
						line(context, px, deck - tower, px + reach, deck, ROOF);
					}
					context.fill(px - thick / 2, deck - tower, px + thick / 2 + 1, water, POST);
				}
			}
			default -> {
				final int a = x + w * 3 / 10;
				final int b = x + w * 7 / 10;
				line(context, a, deck - tower, left, deck, ROOF);
				line(context, b, deck - tower, right, deck, ROOF);
				for (int px = a; px <= b; px++) {
					final double u = (px - a) * 2.0 / (b - a) - 1;
					final int at = deck - 2 - (int) Math.round((tower - 2) * u * u);
					context.fill(px, at, px + 1, at + 1, ROOF);
					if ((px - a) % 4 == 0) {
						context.fill(px, at, px + 1, deck, 0x909AA5B8);
					}
				}
				context.fill(a - thick / 2, deck - tower, a + thick / 2 + 1, water, POST);
				context.fill(b - thick / 2, deck - tower, b + thick / 2 + 1, water, POST);
			}
		}
		context.fill(x, deck, x + w, deck + thick, TRACK);
		if (span.masts()) {
			final int spacing = Math.max(4, Math.round(span.mastSpacing() * scale));
			final int mast = Math.max(5, h / 8);
			for (int px = x + spacing / 2; px < x + w; px += spacing) {
				context.fill(px, deck - mast, px + 1, deck, ROOF);
			}
			context.fill(x, deck - mast + 1, x + w, deck - mast + 2, 0xB0E8EBF0);
		}
	}

	private static void line(DrawContext context, int x0, int y0, int x1, int y1, int colour) {
		final int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		for (int i = 0; i <= steps; i++) {
			final int px = x0 + (x1 - x0) * i / steps;
			final int py = y0 + (y1 - y0) * i / steps;
			context.fill(px, py, px + 1, py + 1, colour);
		}
	}

	static Option.Picture earth(EarthTool tool) {
		return (context, x, y) -> {
			switch (tool) {
				case LEVEL -> {
					context.fill(x, y + 13, x + WIDTH, y + HEIGHT, EARTH);
					context.fill(x, y + 12, x + WIDTH, y + 14, GROUND);
					for (int px = 0; px < WIDTH; px += 5) {
						final int hill = y + 11 - (int) Math.round(6 * Math.sin(px * Math.PI / 20));
						if (hill < y + 11) {
							context.fill(x + px, hill, x + px + 3, hill + 1, POST);
						}
					}
				}
				case SLOPE -> {
					for (int px = 0; px < WIDTH; px++) {
						final int top = y + 18 - px * 14 / WIDTH;
						context.fill(x + px, top, x + px + 1, y + HEIGHT, EARTH);
						context.fill(x + px, top, x + px + 1, top + 2, GROUND);
					}
				}
				case WALL -> {
					context.fill(x, y + 6, x + 20, y + HEIGHT, EARTH);
					context.fill(x, y + 5, x + 20, y + 7, GROUND);
					context.fill(x + 20, y + 18, x + WIDTH, y + HEIGHT, EARTH);
					context.fill(x + 20, y + 17, x + WIDTH, y + 19, GROUND);
					context.fill(x + 19, y + 2, x + 23, y + HEIGHT, ROOF);
				}
				case CUT_COVER -> {
					context.fill(x, y + 3, x + WIDTH, y + HEIGHT, EARTH);
					context.fill(x, y + 2, x + WIDTH, y + 4, GROUND);
					context.fill(x + 10, y + 7, x + 30, y + 20, ROOF);
					context.fill(x + 12, y + 9, x + 28, y + 18, 0xFF0F131B);
					train(context, x + 16, y + 19);
				}
				case BORE -> {
					context.fill(x, y + 3, x + WIDTH, y + HEIGHT, EARTH);
					context.fill(x, y + 2, x + WIDTH, y + 4, GROUND);
					disc(context, x + 20, y + 13, 8, ROOF);
					disc(context, x + 20, y + 13, 6, 0xFF0F131B);
					context.fill(x + 17, y + 10, x + 23, y + 17, TRACK);
					context.fill(x + 18, y + 11, x + 22, y + 14, 0xFF1B2433);
				}
				default -> {
					context.fill(x, y + 19, x + WIDTH, y + HEIGHT, GROUND);
					for (int px = 4; px < WIDTH; px += 14) {
						context.fill(x + px, y + 7, x + px + 3, y + 19, POST);
					}
					context.fill(x, y + 5, x + WIDTH, y + 8, ROOF);
				}
			}
		};
	}

	private static void disc(DrawContext context, int x, int y, int radius, int colour) {
		for (int row = -radius; row < radius; row++) {
			final int half = (int) Math.round(Math.sqrt(radius * radius - (row + 0.5) * (row + 0.5)));
			context.fill(x - half, y + row, x + half, y + row + 1, colour);
		}
	}
}
