package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.client.FreePlacementRender;
import com.aureliatransit.architecture.live.AdScreenBlock;
import com.aureliatransit.architecture.live.AdScreenBlockEntity;
import com.aureliatransit.architecture.live.AdScreenConfig;
import com.aureliatransit.architecture.util.Shapes;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws an ad screen's current slide on its front, growing to the viewer's right and up from the block. Pictures keep
 * their shape inside the screen (black bars fill the rest). Every viewer sees the same slide: the index comes from the
 * world clock. The next slide fades in over the last half second.
 */
public class AdScreenRenderer implements BlockEntityRenderer<AdScreenBlockEntity> {

	private static final Identifier BLANK = AureliaTransitArchitecture.id("textures/block/live_screen.png");
	private static final int FADE_TICKS = 10;

	public AdScreenRenderer(BlockEntityRendererFactory.Context context) {
	}

	@Override
	public boolean rendersOutsideBoundingBox(AdScreenBlockEntity entity) {
		return true;
	}

	@Override
	public int getRenderDistance() {
		return 96;
	}

	@Override
	public void render(AdScreenBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay) {
		final BlockState state = entity.getCachedState();
		if (!(state.getBlock() instanceof AdScreenBlock block) || entity.getWorld() == null) {
			return;
		}
		final AdScreenConfig config = entity.config();
		final Direction facing = state.get(AdScreenBlock.FACING);
		final int shownLight = config.glow() ? LightmapTextureManager.MAX_LIGHT_COORDINATE : light;
		final float width = config.width();
		final float height = config.height();

		matrices.push();
		FreePlacementRender.apply(matrices, state);
		matrices.translate(0.5, 0, 0.5);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90F * Shapes.quarterTurns(facing)));
		matrices.translate(-0.5, 0, -0.5);
		// front face, turned so +x runs to the viewer's right
		matrices.translate(1, 0, block.frontZPixels() / 16F - 0.002F);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));

		quad(matrices, vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(BLANK)), 0, 0, width, height, 0, 0, 0, 255, shownLight, 0);
		final List<String> slides = config.slides();
		if (!slides.isEmpty()) {
			final long ticks = entity.getWorld().getTime();
			final int period = config.seconds() * 20;
			final int index = (int) ((ticks / period) % slides.size());
			drawPicture(matrices, vertexConsumers, AdImageCache.get(slides.get(index)), width, height, 255, shownLight, 0.001F);
			final long intoSlide = ticks % period;
			if (slides.size() > 1 && intoSlide >= period - FADE_TICKS) {
				final float fade = (intoSlide - (period - FADE_TICKS) + tickDelta) / FADE_TICKS;
				final AdImageCache.Picture next = AdImageCache.get(slides.get((index + 1) % slides.size()));
				drawPicture(matrices, vertexConsumers, next, width, height, Math.min(255, (int) (fade * 255)), shownLight, 0.002F);
			}
		}
		matrices.pop();
	}

	private static void drawPicture(MatrixStack matrices, VertexConsumerProvider consumers, AdImageCache.Picture picture, float width, float height, int alpha, int light, float lift) {
		if (picture == null || alpha <= 0) {
			return;
		}
		// fit inside the screen, keeping the picture's shape
		final float scale = Math.min(width / picture.width(), height / picture.height());
		final float w = picture.width() * scale;
		final float h = picture.height() * scale;
		final RenderLayer layer = alpha >= 255 ? RenderLayer.getEntityCutoutNoCull(picture.texture()) : RenderLayer.getEntityTranslucent(picture.texture());
		quad(matrices, consumers.getBuffer(layer), (width - w) / 2, (height - h) / 2, w, h, 255, 255, 255, alpha, light, lift);
	}

	/** A quad from (x, y) to (x + w, y + h) in blocks, y up, texture right way up, facing the viewer. */
	private static void quad(MatrixStack matrices, VertexConsumer buffer, float x, float y, float w, float h, int r, int g, int b, int a, int light, float lift) {
		final MatrixStack.Entry entry = matrices.peek();
		final Matrix4f position = entry.getPositionMatrix();
		final Matrix3f normal = entry.getNormalMatrix();
		final float z = lift;   // +z points at the viewer after the half turn
		vertex(buffer, position, normal, x, y, z, 0, 1, r, g, b, a, light);
		vertex(buffer, position, normal, x + w, y, z, 1, 1, r, g, b, a, light);
		vertex(buffer, position, normal, x + w, y + h, z, 1, 0, r, g, b, a, light);
		vertex(buffer, position, normal, x, y + h, z, 0, 0, r, g, b, a, light);
	}

	private static void vertex(VertexConsumer buffer, Matrix4f position, Matrix3f normal, float x, float y, float z, float u, float v, int r, int g, int b, int a, int light) {
		buffer.vertex(position, x, y, z).color(r, g, b, a).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(normal, 0, 0, 1).next();
	}
}
