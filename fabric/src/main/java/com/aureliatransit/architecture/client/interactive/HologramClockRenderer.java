package com.aureliatransit.architecture.client.interactive;

import com.aureliatransit.architecture.block.entity.HologramClockBlockEntity;
import com.aureliatransit.architecture.interactive.ClockTime;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.World;

/**
 * Draws the hologram clock: the time in glowing digits with a soft outline, always turned to face the viewer,
 * with thin light bars above and below and an optional caption.
 */
public class HologramClockRenderer implements BlockEntityRenderer<HologramClockBlockEntity> {

	private static final float GLYPH_HEIGHT = 7;

	private final TextRenderer textRenderer;
	private final BlockEntityRenderDispatcher dispatcher;

	public HologramClockRenderer(BlockEntityRendererFactory.Context context) {
		this.textRenderer = context.getTextRenderer();
		this.dispatcher = context.getRenderDispatcher();
	}

	@Override
	public void render(HologramClockBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay) {
		final World world = entity.getWorld();
		if (world == null) {
			return;
		}
		final String time = ClockTime.format(ClockTime.minuteOfDay(world.getTimeOfDay(), 0));
		final float size = entity.getSize();
		final int rgb = entity.getColor();
		final int fill = 0xFF000000 | mix(rgb, 0xFFFFFF, 0.2F);
		final int glow = 0xFF000000 | rgb;
		final float scale = size / GLYPH_HEIGHT;
		final float width = textRenderer.getWidth("88:88");

		matrices.push();
		matrices.translate(0.5, 0.2 + entity.getLift() + size / 2, 0.5);
		// billboard: turn about the vertical axis toward the camera
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180F - dispatcher.camera.getYaw()));
		{
			matrices.push();
			matrices.translate(0, 0, 0.02);
			matrices.scale(scale, -scale, scale);
			draw(matrices, vertexConsumers, time, -textRenderer.getWidth(time) / 2F, -GLYPH_HEIGHT / 2F, fill, glow);
			final float bar = width * 0.62F;
			// PanelDrawer.fill works in model pixels (1/16 block); scale so its units match the font units here.
			matrices.push();
			matrices.scale(16, 16, 16);
			PanelDrawer.fill(matrices, vertexConsumers, 0, -GLYPH_HEIGHT * 0.95F, bar, 0.35F, glow, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE);
			PanelDrawer.fill(matrices, vertexConsumers, 0, GLYPH_HEIGHT * 0.95F, bar, 0.35F, glow, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE);
			matrices.pop();
			if (!entity.getCaption().isEmpty()) {
				matrices.push();
				matrices.translate(0, GLYPH_HEIGHT * 1.35F, 0);
				matrices.scale(0.28F, 0.28F, 0.28F);
				draw(matrices, vertexConsumers, entity.getCaption(), -textRenderer.getWidth(entity.getCaption()) / 2F, 0, fill, glow);
				matrices.pop();
			}
			matrices.pop();
		}
		matrices.pop();
	}

	private void draw(MatrixStack matrices, VertexConsumerProvider vertexConsumers, String text, float x, float y, int fill, int glow) {
		textRenderer.drawWithOutline(Text.literal(text).asOrderedText(), x, y, fill, glow, matrices.peek().getPositionMatrix(), vertexConsumers,
				LightmapTextureManager.MAX_LIGHT_COORDINATE);
	}

	private static int mix(int a, int b, float t) {
		int out = 0;
		for (int shift = 0; shift <= 16; shift += 8) {
			final int ca = a >> shift & 0xFF;
			final int cb = b >> shift & 0xFF;
			out |= Math.round(ca + (cb - ca) * t) << shift;
		}
		return out;
	}

	@Override
	public boolean rendersOutsideBoundingBox(HologramClockBlockEntity entity) {
		return true;
	}

	@Override
	public int getRenderDistance() {
		return 160;
	}
}
