package org.mtr.aurelia.render;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.Frustum;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.mtr.mod.config.Config;
import org.mtr.mod.render.MainRenderer;

import javax.annotation.Nullable;

/**
 * Off-screen culling for trains and rails ("Skip off-screen trains and tracks" on the Rendering tab). Minecraft's own view
 * frustum is taken once a frame, when the world render is set up, and is only valid until that frame ends, so a test never
 * uses a stale camera. Nothing is culled in a shadow pass: shadows of things off screen can still fall on screen. Render
 * thread only.
 */
public final class ViewCulling {

	/** Cars and rail pieces this close to the camera are never culled: boarding and the player's own surroundings rely on them. */
	public static final double NEAR_BLOCKS = 16;
	/** Room around a rail for its model, overhead wires included. */
	private static final double RAIL_SIDE_MARGIN = 2;
	private static final double RAIL_BELOW_MARGIN = 4;
	private static final double RAIL_ABOVE_MARGIN = 8;

	@Nullable
	private static Frustum frustum;
	/** The view's six sides in world coordinates, as inward normals of length 1 and an offset: x, y, z, w six times. */
	private static final double[] SIDES = new double[24];
	/** Where the last clearance was worked out, and that clearance: how far inside (positive) or outside the view the point is. */
	private static double knownX;
	private static double knownY;
	private static double knownZ;
	private static double knownClearance;

	private ViewCulling() {
	}

	/** Called once from the client initialiser. */
	public static void register() {
		WorldRenderEvents.AFTER_SETUP.register(context -> {
			frustum = context.frustum();
			setSides(new Matrix4f(context.projectionMatrix()).mul(context.matrixStack().peek().getPositionMatrix()), context.camera().getPos());
		});
		WorldRenderEvents.END.register(context -> {
			frustum = null;
			MainRenderer.WORKER_THREAD.frameEnded();
		});
	}

	/** Whether off-screen culling applies right now: the switch is on, a frustum was taken this frame, and this is not a shadow pass. */
	public static boolean active() {
		return frustum != null && Config.getClient().getCullOffScreen() && !MainRenderer.renderingShadows();
	}

	/** True only when culling is active and the box (world coordinates) is fully outside the view. */
	public static boolean boxOffScreen(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		final Frustum currentFrustum = frustum;
		if (currentFrustum == null || !active()) {
			return false;
		}
		return !currentFrustum.isVisible(new Box(minX, minY, minZ, maxX, maxY, maxZ));
	}

	/** True only when culling is active and a sphere of {@code radius} around the point is fully outside the view (tested as its box). */
	public static boolean sphereOffScreen(double x, double y, double z, double radius) {
		return boxOffScreen(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius);
	}

	/** A rail's bounding box with room for its model. */
	public static boolean railOffScreen(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		return boxOffScreen(minX - RAIL_SIDE_MARGIN, minY - RAIL_BELOW_MARGIN, minZ - RAIL_SIDE_MARGIN, maxX + RAIL_SIDE_MARGIN, maxY + RAIL_ABOVE_MARGIN, maxZ + RAIL_SIDE_MARGIN);
	}

	/**
	 * One rail piece (its four corners and two heights) with room for its model. Thousands are asked about every frame, one
	 * after another along a rail, so most are answered by how far inside or outside the view a piece just before them was;
	 * only pieces near the edge of the view need the box test.
	 */
	public static boolean railPieceOffScreen(double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
		if (active()) {
			// no point of the piece's box, margins included, is further than this from its first corner
			final double reach = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(x3 - x1), Math.abs(x4 - x1)))
					+ Math.max(Math.abs(z2 - z1), Math.max(Math.abs(z3 - z1), Math.abs(z4 - z1)))
					+ Math.abs(y2 - y1) + 2 * RAIL_SIDE_MARGIN + RAIL_ABOVE_MARGIN;
			if (!known(x1, y1, z1, reach)) {
				knownX = x1;
				knownY = y1;
				knownZ = z1;
				knownClearance = clearance(SIDES, x1, y1, z1);
			}
			if (known(x1, y1, z1, reach)) {
				return knownClearance < 0;
			}
		}
		return railOffScreen(
				Math.min(Math.min(x1, x2), Math.min(x3, x4)), Math.min(y1, y2), Math.min(Math.min(z1, z2), Math.min(z3, z4)),
				Math.max(Math.max(x1, x2), Math.max(x3, x4)), Math.max(y1, y2), Math.max(Math.max(z1, z2), Math.max(z3, z4))
		);
	}

	/** Whether everything within {@code reach} of the point is on the same side of the view's edge as the last known point. */
	private static boolean known(double x, double y, double z, double reach) {
		final double room = Math.abs(knownClearance) - reach;
		final double dx = x - knownX;
		final double dy = y - knownY;
		final double dz = z - knownZ;
		return room > 0 && dx * dx + dy * dy + dz * dz < room * room;
	}

	/** How far a point is inside the view, or, when negative, at least how far outside it. */
	static double clearance(double[] sides, double x, double y, double z) {
		double least = Double.MAX_VALUE;
		for (int i = 0; i < sides.length; i += 4) {
			least = Math.min(least, sides[i] * x + sides[i + 1] * y + sides[i + 2] * z + sides[i + 3]);
		}
		return least;
	}

	private static void setSides(Matrix4f viewProjection, Vec3d camera) {
		final Vector4f side = new Vector4f();
		for (int i = 0; i < 6; i++) {
			viewProjection.frustumPlane(i, side);
			final double length = Math.sqrt(side.x * side.x + side.y * side.y + side.z * side.z);
			SIDES[i * 4] = side.x / length;
			SIDES[i * 4 + 1] = side.y / length;
			SIDES[i * 4 + 2] = side.z / length;
			SIDES[i * 4 + 3] = side.w / length - (side.x * camera.x + side.y * camera.y + side.z * camera.z) / length;
		}
		knownClearance = 0;
	}
}
