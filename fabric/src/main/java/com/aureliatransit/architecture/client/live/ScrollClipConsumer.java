package com.aureliatransit.architecture.client.live;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import org.joml.Matrix4f;

/**
 * Hands the font renderer a buffer that cuts each glyph quad of a scrolling line to the line's window
 * ({@link ScrollClip#pieces}) and fades it near the window's edges, then passes the cut quads on to the real buffer. The
 * text is drawn with x 0 at {@link #originX} and scaled by {@link #scale}, so a glyph's x in virtual board units is
 * {@code originX + x * scale}. Render thread only; one instance per renderer, set up again for every line.
 */
final class ScrollClipConsumer implements VertexConsumerProvider, VertexConsumer {

	private VertexConsumerProvider provider;
	private VertexConsumer target;
	private float originX;
	private float scale;
	private float x0;
	private float x1;
	private float fade;

	/** The quad being collected: four vertices as the font renderer writes them. */
	private final Matrix4f[] matrix = new Matrix4f[4];
	private final float[] x = new float[4];
	private final float[] y = new float[4];
	private final float[] z = new float[4];
	private final int[] r = new int[4];
	private final int[] g = new int[4];
	private final int[] b = new int[4];
	private final int[] a = new int[4];
	private final float[] u = new float[4];
	private final float[] v = new float[4];
	private final int[] overlayU = new int[4];
	private final int[] overlayV = new int[4];
	private final int[] lightU = new int[4];
	private final int[] lightV = new int[4];
	private final float[] nx = new float[4];
	private final float[] ny = new float[4];
	private final float[] nz = new float[4];
	private boolean hasColor;
	private boolean hasTexture;
	private boolean hasOverlay;
	private boolean hasLight;
	private boolean hasNormal;
	private int count;
	private final float[] pieces = new float[ScrollClip.STRIDE * ScrollClip.MAX_PIECES];

	ScrollClipConsumer set(VertexConsumerProvider provider, float originX, float scale, float x0, float x1, float fade) {
		this.provider = provider;
		this.originX = originX;
		this.scale = scale;
		this.x0 = x0;
		this.x1 = x1;
		this.fade = fade;
		count = 0;
		hasColor = false;
		hasTexture = false;
		hasOverlay = false;
		hasLight = false;
		hasNormal = false;
		return this;
	}

	/** Drops the references to this frame's buffers once the line is drawn. */
	void clear() {
		provider = null;
		target = null;
		count = 0;
		java.util.Arrays.fill(matrix, null);
	}

	@Override
	public VertexConsumer getBuffer(RenderLayer layer) {
		target = provider.getBuffer(layer);
		count = 0;
		return this;
	}

	@Override
	public VertexConsumer vertex(Matrix4f matrix, float x, float y, float z) {
		this.matrix[count] = matrix;
		this.x[count] = x;
		this.y[count] = y;
		this.z[count] = z;
		return this;
	}

	@Override
	public VertexConsumer vertex(double x, double y, double z) {
		// written without a matrix: already in world space, so it cannot be cut; passed on unchanged at next()
		matrix[count] = null;
		this.x[count] = (float) x;
		this.y[count] = (float) y;
		this.z[count] = (float) z;
		return this;
	}

	@Override
	public VertexConsumer color(int red, int green, int blue, int alpha) {
		r[count] = red;
		g[count] = green;
		b[count] = blue;
		a[count] = alpha;
		hasColor = true;
		return this;
	}

	@Override
	public VertexConsumer texture(float u, float v) {
		this.u[count] = u;
		this.v[count] = v;
		hasTexture = true;
		return this;
	}

	@Override
	public VertexConsumer overlay(int u, int v) {
		overlayU[count] = u;
		overlayV[count] = v;
		hasOverlay = true;
		return this;
	}

	@Override
	public VertexConsumer light(int u, int v) {
		lightU[count] = u;
		lightV[count] = v;
		hasLight = true;
		return this;
	}

	@Override
	public VertexConsumer normal(float x, float y, float z) {
		nx[count] = x;
		ny[count] = y;
		nz[count] = z;
		hasNormal = true;
		return this;
	}

	@Override
	public void next() {
		count++;
		if (count < 4) {
			return;
		}
		count = 0;
		if (matrix[0] == null || matrix[1] == null || matrix[2] == null || matrix[3] == null) {
			for (int i = 0; i < 4; i++) {
				emit(i, x[i], u[i], 1);
			}
			return;
		}
		// the quad's extent in board units; the font renderer writes its corners top-left, bottom-left, bottom-right,
		// top-right, but any order works: each corner is cut against the range on its own side
		float min = Float.MAX_VALUE;
		float max = -Float.MAX_VALUE;
		for (int i = 0; i < 4; i++) {
			final float bx = originX + x[i] * scale;
			min = Math.min(min, bx);
			max = Math.max(max, bx);
		}
		final int n = ScrollClip.pieces(min, max, x0, x1, fade, pieces);
		for (int p = 0; p < n; p++) {
			final float from = pieces[p * ScrollClip.STRIDE];
			final float to = pieces[p * ScrollClip.STRIDE + 1];
			final float alphaFrom = pieces[p * ScrollClip.STRIDE + 2];
			final float alphaTo = pieces[p * ScrollClip.STRIDE + 3];
			for (int i = 0; i < 4; i++) {
				final float bx = originX + x[i] * scale;
				// a corner on the quad's left side moves to the piece's left end, one on the right to its right end
				final boolean left = bx - min <= max - bx;
				final float nbx = left ? from : to;
				// texture u moves with x along the corner's own horizontal edge (corners 0-3 and 1-2)
				final int other = 3 - i;
				final float obx = originX + x[other] * scale;
				final float newU = obx == bx ? u[i] : u[i] + (u[other] - u[i]) * (nbx - bx) / (obx - bx);
				emit(i, (nbx - originX) / scale, newU, left ? alphaFrom : alphaTo);
			}
		}
	}

	private void emit(int i, float localX, float newU, float alpha) {
		VertexConsumer out = matrix[i] == null ? target.vertex(localX, y[i], z[i]) : target.vertex(matrix[i], localX, y[i], z[i]);
		if (hasColor) {
			out = out.color(r[i], g[i], b[i], Math.round(a[i] * alpha));
		}
		if (hasTexture) {
			out = out.texture(newU, v[i]);
		}
		if (hasOverlay) {
			out = out.overlay(overlayU[i], overlayV[i]);
		}
		if (hasLight) {
			out = out.light(lightU[i], lightV[i]);
		}
		if (hasNormal) {
			out = out.normal(nx[i], ny[i], nz[i]);
		}
		out.next();
	}

	@Override
	public void fixedColor(int red, int green, int blue, int alpha) {
		target.fixedColor(red, green, blue, alpha);
	}

	@Override
	public void unfixColor() {
		target.unfixColor();
	}
}
