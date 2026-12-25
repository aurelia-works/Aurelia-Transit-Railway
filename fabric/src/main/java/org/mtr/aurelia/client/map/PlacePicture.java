package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.map.MapCamera;

/**
 * The place a tool is about, over its facts: the map around it, and under that one large value with a few words beside it.
 * Drawn through {@link MapView}, so it looks like every other map.
 */
public final class PlacePicture {

	private static final int STRIP = 24;
	private static final int LEAST_MAP = 50;

	private final Box map;
	private final Box strip;
	private MapCamera camera = new MapCamera(0, 0, 1);

	public PlacePicture(Box box) {
		map = box.top(box.h() - STRIP);
		strip = box.afterTop(box.h() - STRIP);
	}

	/** How much of the details the picture and its value take. */
	public static int room(Box detail) {
		return Math.max(LEAST_MAP, Math.min(detail.h() / 2, detail.w() * 2 / 3)) + STRIP + 4;
	}

	/** The map with a world point in the middle and at least {@code blocks} blocks in view each way. */
	public void draw(DrawContext context, double x, double z, double blocks) {
		draw(context, x, z, blocks, true);
	}

	/** The same, without the names of the stations when {@link #area} writes them. */
	public void draw(DrawContext context, double x, double z, double blocks, boolean names) {
		camera = new MapCamera(x, z, Math.min(3, Math.min(map.w(), map.h()) / Math.max(8, blocks)));
		MapView.draw(context, map.x(), map.y(), map.w(), map.h(), 0, camera, 0, names, -1, -1);
	}

	/** The map around the player, for a tool that has nothing to show yet. */
	public void drawHere(DrawContext context) {
		final var player = MinecraftClient.getInstance().player;
		if (player != null) {
			draw(context, player.getX(), player.getZ(), 120);
		}
	}

	/** A bend through three world points, over the rails of the map. */
	public void line(DrawContext context, double x1, double z1, double middleX, double middleZ, double x2, double z2, int colour) {
		final double bendX = 2 * middleX - (x1 + x2) / 2;
		final double bendZ = 2 * middleZ - (z1 + z2) / 2;
		final int steps = (int) Math.min(400, Math.max(1, Math.hypot(x2 - x1, z2 - z1) * camera.scale()));
		context.enableScissor(map.x() + 1, map.y() + 1, map.right() - 1, map.bottom() - 1);
		for (int i = 0; i <= steps; i++) {
			final double t = (double) i / steps;
			final int x = x((1 - t) * (1 - t) * x1 + 2 * t * (1 - t) * bendX + t * t * x2);
			final int y = y((1 - t) * (1 - t) * z1 + 2 * t * (1 - t) * bendZ + t * t * z2);
			context.fill(x - 1, y - 1, x + 2, y + 2, colour);
		}
		context.disableScissor();
	}

	/** An area of the world: filled lightly, with an edge, and its name in the corner of the picture. */
	public void area(DrawContext context, double minX, double minZ, double maxX, double maxZ, int colour, String name, int nameLine) {
		context.enableScissor(map.x() + 1, map.y() + 1, map.right() - 1, map.bottom() - 1);
		// far edges are pulled in to just outside the picture
		final int left = Math.max(map.x() - 2, x(minX));
		final int top = Math.max(map.y() - 2, y(minZ));
		final int right = Math.min(map.right() + 2, x(maxX));
		final int bottom = Math.min(map.bottom() + 2, y(maxZ));
		if (right > left && bottom > top) {
			context.fill(left, top, right, bottom, colour & 0xFFFFFF | 0x48000000);
			AureliaChrome.frame(context, left, top, right - left, bottom - top, 0xFF000000 | colour);
			if (!name.isEmpty()) {
				final TextRenderer text = AureliaFont.ui();
				final String shown = OptionList.fitted(text, name, map.w() - 24);
				final int plate = text.getWidth(shown) + 15;
				// one under the other in the corner, clear of the sign in the middle; the strip of colour says which area it is
				final int x = map.x() + 4;
				final int y = map.y() + 4 + nameLine * 16;
				AureliaChrome.rounded(context, x, y, plate, 14, 3, AureliaPalette.SURFACE);
				AureliaChrome.rounded(context, x + 4, y + 3, 3, 8, 1, 0xFF000000 | colour);
				context.drawText(text, shown, x + 11, y + 3, AureliaPalette.TEXT, false);
			}
		}
		context.disableScissor();
	}

	/** The edge of everything within {@code blocks} blocks of a world point. */
	public void circle(DrawContext context, double worldX, double worldZ, double blocks, int colour) {
		context.enableScissor(map.x(), map.y(), map.right(), map.bottom());
		final int steps = (int) Math.max(24, 4 * blocks * camera.scale());
		for (int i = 0; i < steps; i++) {
			final double angle = 2 * Math.PI * i / steps;
			final int x = x(worldX + Math.cos(angle) * blocks);
			final int y = y(worldZ + Math.sin(angle) * blocks);
			context.fill(x, y, x + 2, y + 2, colour);
		}
		context.disableScissor();
	}

	/** A sign standing at a world point, with a few letters on it. */
	public void sign(DrawContext context, double worldX, double worldZ, String letters, int colour) {
		final TextRenderer text = AureliaFont.ui();
		final int half = text.getWidth(letters) / 2 + 4;
		final int x = Math.max(map.x() + half + 2, Math.min(map.right() - half - 2, x(worldX)));
		final int y = Math.max(map.y() + 22, Math.min(map.bottom() - 2, y(worldZ)));
		context.fill(x, y - 7, x + 1, y, 0xFFFFFFFF);
		AureliaChrome.rounded(context, x - half - 1, y - 20, 2 * half + 2, 14, 3, 0xFFFFFFFF);
		AureliaChrome.rounded(context, x - half, y - 19, 2 * half, 12, 2, colour);
		final boolean light = (colour >> 16 & 0xFF) * 0.3 + (colour >> 8 & 0xFF) * 0.59 + (colour & 0xFF) * 0.11 > 140;
		context.drawText(text, letters, x - text.getWidth(letters) / 2, y - 17, light ? AureliaPalette.ON_ACCENT : 0xFFFFFFFF, false);
	}

	/** The one number that matters, large, with up to two short lines beside it. */
	public void value(DrawContext context, Text large, int colour, Text first, Text second) {
		final TextRenderer text = AureliaFont.ui();
		final int y = strip.y() + 6;
		context.getMatrices().push();
		context.getMatrices().translate(strip.x(), y, 0);
		context.getMatrices().scale(2, 2, 1);
		context.drawText(text, large, 0, 0, colour, false);
		context.getMatrices().pop();
		final int x = strip.x() + 2 * text.getWidth(large) + 6;
		final boolean two = !second.getString().isEmpty();
		context.drawText(text, OptionList.fitted(text, first.getString(), strip.right() - x), x, two ? y - 1 : y + 4, AureliaPalette.TEXT, false);
		if (two) {
			context.drawText(text, OptionList.fitted(text, second.getString(), strip.right() - x), x, y + 9, AureliaPalette.TEXT_DIM, false);
		}
	}

	private int x(double worldX) {
		return (int) Math.round(Math.max(-1e6, Math.min(1e6, camera.screenX(worldX, map.x(), map.w()))));
	}

	private int y(double worldZ) {
		return (int) Math.round(Math.max(-1e6, Math.min(1e6, camera.screenY(worldZ, map.y(), map.h()))));
	}
}
