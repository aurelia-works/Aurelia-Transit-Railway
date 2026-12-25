package com.aureliatransit.architecture.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.mtr.aurelia.client.ServerLeft;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Small pictures of stations, drawn from the same mesh as {@link StationPreview}. Only the pictures on the screen are asked
 * for; they are planned one after another on the preview's worker and drawn at most one a frame, then kept on one sheet until
 * the player leaves the world, so a gallery opened again has them at once.
 */
public final class StationThumbnails {

	/** Every picture is this many times as wide as it is high. */
	public static final double RATIO = 1.6;
	private static final int WIDTH = 288;
	private static final int HEIGHT = 180;
	private static final int COLUMNS = 8;
	private static final int ROWS = 8;
	/** Drawn at twice the size and scaled down, which smooths the edges. */
	private static final int SMOOTH = 2;

	/** The place on the sheet of each description, or -1 for one that cannot be drawn. */
	private static final Map<String, Integer> MADE = new HashMap<>();
	private static final Set<String> WANTED = new LinkedHashSet<>();
	private static Framebuffer sheet;
	private static Framebuffer easel;
	private static StationPreview maker;
	private static String making;
	private static int next;
	private static long started;
	private static long finished;
	private static int count;
	private static long slowest;

	private StationThumbnails() {
	}

	public static void init() {
		ServerLeft.register(StationThumbnails::clear);
	}

	/** Draws the picture of {@code description} over {@code box}, or an empty place until it is there. */
	public static void draw(DrawContext context, String description, Box box) {
		final Integer place = MADE.get(description);
		if (place == null) {
			WANTED.add(description);
		}
		if (place == null || place < 0) {
			context.fillGradient(box.x(), box.y(), box.right(), box.bottom(), StationPreview.SKY, AureliaPalette.FIELD);
			return;
		}
		context.draw();
		final float u = place % COLUMNS / (float) COLUMNS;
		final float v = (place / COLUMNS + 1) / (float) ROWS;
		final Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
		RenderSystem.setShaderTexture(0, sheet.getColorAttachment());
		RenderSystem.setShader(GameRenderer::getPositionTexProgram);
		RenderSystem.disableBlend();
		final BufferBuilder buffer = Tessellator.getInstance().getBuffer();
		buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
		buffer.vertex(matrix, box.x(), box.bottom(), 0).texture(u, v - 1F / ROWS).next();
		buffer.vertex(matrix, box.right(), box.bottom(), 0).texture(u + 1F / COLUMNS, v - 1F / ROWS).next();
		buffer.vertex(matrix, box.right(), box.y(), 0).texture(u + 1F / COLUMNS, v).next();
		buffer.vertex(matrix, box.x(), box.y(), 0).texture(u, v).next();
		BufferRenderer.drawWithGlobalProgram(buffer.end());
		RenderSystem.enableBlend();
	}

	/**
	 * Makes at most one picture of those asked for since the last frame. The screen calls it before it draws anything.
	 *
	 * @param wait whether the screen's own preview needs the worker first
	 */
	static void frame(boolean wait) {
		if (making != null) {
			if (maker.busy()) {
				return;
			}
			final long start = System.nanoTime();
			MADE.put(making, maker.failed() ? -1 : paint());
			finished = System.nanoTime();
			slowest = Math.max(slowest, finished - start);
			count++;
			making = null;
		}
		WANTED.removeIf(MADE::containsKey);
		if (!wait && !WANTED.isEmpty()) {
			if (maker == null) {
				maker = new StationPreview();
				started = System.nanoTime();
				count = 0;
				slowest = 0;
			}
			making = WANTED.iterator().next();
			maker.show(making);
		}
		WANTED.clear();
	}

	/** Frees what making pictures needs; the pictures stay. */
	static void rest() {
		if (maker != null) {
			maker.close();
			maker = null;
		}
		making = null;
		WANTED.clear();
	}

	/** For the picture bench: null while pictures are being made, else how it went. */
	public static String report() {
		return making != null || !WANTED.isEmpty() ? null : maker == null ? "no pictures made"
				: String.format("%d pictures made in %.0f ms, the longest %.2f ms of a frame", count, (finished - started) / 1E6, slowest / 1E6);
	}

	private static int paint() {
		if (sheet == null) {
			sheet = new SimpleFramebuffer(COLUMNS * WIDTH, ROWS * HEIGHT, false, MinecraftClient.IS_SYSTEM_MAC);
			sheet.setTexFilter(GL11.GL_LINEAR);
			easel = new SimpleFramebuffer(SMOOTH * WIDTH, SMOOTH * HEIGHT, true, MinecraftClient.IS_SYSTEM_MAC);
		}
		final int place = next++ % (COLUMNS * ROWS);
		MADE.values().removeIf(old -> old == place);
		easel.setClearColor((StationPreview.SKY >> 16 & 255) / 255F, (StationPreview.SKY >> 8 & 255) / 255F, (StationPreview.SKY & 255) / 255F, 1);
		easel.clear(MinecraftClient.IS_SYSTEM_MAC);
		easel.beginWrite(true);
		final int w = SMOOTH * WIDTH;
		final int h = SMOOTH * HEIGHT;
		maker.draw(new Matrix4f(), new Matrix4f().setOrtho(0, w, h, 0, -10_000, 10_000), new Box(w / 40, h / 40, w * 19 / 20, h * 19 / 20));
		final int x = place % COLUMNS * WIDTH;
		final int y = place / COLUMNS * HEIGHT;
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, easel.fbo);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sheet.fbo);
		GlStateManager._glBlitFrameBuffer(0, 0, w, h, x, y, x + WIDTH, y + HEIGHT, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
		MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
		return place;
	}

	private static void clear() {
		rest();
		MADE.clear();
		next = 0;
		if (sheet != null) {
			sheet.delete();
			easel.delete();
			sheet = null;
			easel = null;
		}
	}
}
