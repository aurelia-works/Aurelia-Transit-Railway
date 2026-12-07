package org.mtr.aurelia.render;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.Frustum;
import net.minecraft.util.math.Box;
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

	private ViewCulling() {
	}

	/** Called once from the client initialiser. */
	public static void register() {
		WorldRenderEvents.AFTER_SETUP.register(context -> frustum = context.frustum());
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

	/** One rail piece (its four corners and two heights) with room for its model. */
	public static boolean railPieceOffScreen(double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
		return railOffScreen(
				Math.min(Math.min(x1, x2), Math.min(x3, x4)), Math.min(y1, y2), Math.min(Math.min(z1, z2), Math.min(z3, z4)),
				Math.max(Math.max(x1, x2), Math.max(x3, x4)), Math.max(y1, y2), Math.max(Math.max(z1, z2), Math.max(z3, z4))
		);
	}
}
