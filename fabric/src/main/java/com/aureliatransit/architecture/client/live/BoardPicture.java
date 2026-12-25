package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.DisplayConfig;
import com.aureliatransit.architecture.live.PidsBlock;
import com.aureliatransit.architecture.live.PidsBlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import org.mtr.aurelia.client.ui.Box;

/** A live display flat on a screen, with the trains it would show now under settings that are still being chosen. */
final class BoardPicture {

	private static final int FRAME = 0xFF20242C;
	private static final long REBUILD_MILLIS = 1000;

	private final PidsBlockEntity display;
	private final PidsBlock block;
	private final int blocksWide;
	private final float blocksHigh;
	private final BoardModel model = new BoardModel();
	private final BoardBuilder.Metrics metrics;
	private final WidthCache widths = new WidthCache(BoardModel.Font.values().length);
	private final int[] span = new int[2];
	private DisplayConfig built;
	private long nextRebuild;

	BoardPicture(PidsBlockEntity display, TextRenderer textRenderer) {
		this.display = display;
		final BlockState state = display.getCachedState();
		block = (PidsBlock) state.getBlock();
		blocksWide = block.width(MinecraftClient.getInstance().world, display.getPos(), state);
		blocksHigh = block.height(MinecraftClient.getInstance().world, display.getPos(), state) - block.topInsetPixels() / 16F;
		metrics = BoardBuilder.Metrics.of(textRenderer);
	}

	/** The height the board has when it is {@code width} wide. */
	int height(int width) {
		return Math.round(width * blocksHigh / blocksWide);
	}

	/** Draws the board in the middle of {@code place}, as large as it fits. */
	void draw(DrawContext context, TextRenderer textRenderer, Box place, DisplayConfig config) {
		final long now = System.currentTimeMillis();
		if (!config.equals(built) || now >= nextRebuild) {
			built = config;
			nextRebuild = now + REBUILD_MILLIS;
			PidsRenderer.layout(model, metrics, widths, display, block, config, now);
		}
		final float block = Math.min((float) place.w() / blocksWide, place.h() / blocksHigh);
		final float w = blocksWide * block;
		final float left = place.x() + (place.w() - w) / 2;
		final int edge = Math.max(1, Math.round(BoardBuilder.FRAME * block));
		final int right = Math.round(left + w);
		final int bottom = Math.round(place.y() + blocksHigh * block);
		context.fill(Math.round(left), place.y(), right, bottom, FRAME);
		final float unit = model.scale * block;
		final float originX = left + BoardBuilder.FRAME * block;
		final float originY = place.y() + BoardBuilder.FRAME * block;
		context.enableScissor(Math.round(left) + edge, place.y() + edge, right - edge, bottom - edge);
		final MatrixStack matrices = context.getMatrices();
		matrices.push();
		matrices.translate(originX, originY, 0);
		matrices.scale(unit, unit, 1);
		// the order of the board's depth layers
		for (int layer = BoardModel.LAYER_BACKGROUND; layer < BoardModel.LAYERS; layer++) {
			rects(context, layer);
		}
		texts(context, textRenderer, BoardModel.TEXT_NORMAL);
		for (int i = 0; i < model.scrollCount; i++) {
			final float start = model.scrollStart(i, now);
			model.scrollSpan(i, start, span);
			if (span[1] > span[0]) {
				context.enableScissor(Math.round(originX + model.sx0[i] * unit), place.y(), Math.round(originX + model.sx1[i] * unit), bottom);
				text(context, textRenderer, model.sf[i].ordered(model.ss[i].substring(span[0], span[1])), start + model.sa[i][span[0]] * model.sk[i], model.sy[i], model.sk[i], model.sk[i], model.sc[i]);
				context.disableScissor();
			}
		}
		rects(context, BoardModel.LAYER_MASK);
		texts(context, textRenderer, BoardModel.TEXT_TOP);
		matrices.pop();
		context.disableScissor();
	}

	private void rects(DrawContext context, int layer) {
		for (int i = 0; i < model.rectCount; i++) {
			if (model.rl[i] == layer) {
				context.getMatrices().push();
				context.getMatrices().translate(model.rx[i], model.ry[i], 0);
				context.getMatrices().scale(model.rw[i], model.rh[i], 1);
				context.fill(0, 0, 1, 1, model.rc[i]);
				context.getMatrices().pop();
			}
		}
	}

	private void texts(DrawContext context, TextRenderer textRenderer, int layer) {
		for (int i = 0; i < model.textCount; i++) {
			if (model.tl[i] == layer) {
				text(context, textRenderer, model.ts[i], model.tx[i], model.ty[i], model.tk[i] * model.tsx[i], model.tk[i], model.tc[i]);
			}
		}
	}

	private static void text(DrawContext context, TextRenderer textRenderer, net.minecraft.text.OrderedText text, float x, float y, float scaleX, float scaleY, int colour) {
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(scaleX, scaleY, 1);
		context.drawText(textRenderer, text, 0, 0, colour, false);
		context.getMatrices().pop();
	}
}
