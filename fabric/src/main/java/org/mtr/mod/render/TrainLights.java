package org.mtr.mod.render;

import net.minecraft.client.world.ClientWorld;
import org.mtr.aurelia.render.ViewCulling;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;

/**
 * At night a train too far to draw still shows where it is, the way a real one does: a small bright square at each end,
 * white at the head and red at the tail, always facing the camera. No box and no model.
 */
public final class TrainLights {

	private static final Identifier WHITE = new Identifier(Init.MOD_ID, "textures/block/white.png");
	private static final int HEAD_COLOR = 0xFFFFF4E0;
	private static final int TAIL_COLOR = 0xFFFF2010;
	/** Height of the lights above the rail, in blocks. */
	public static final double HEIGHT = 1.25;
	/** Half the side of a light at {@link #SIZE_DISTANCE} blocks; it grows with distance so it stays a few pixels on screen. */
	private static final double HALF_SIZE = 0.5;
	private static final double SIZE_DISTANCE = 256;

	private TrainLights() {
	}

	/** The sun's angle between dusk and dawn (0 at noon, 0.5 at midnight), in a dimension with a day cycle. */
	public static boolean night() {
		final ClientWorld world = net.minecraft.client.MinecraftClient.getInstance().world;
		if (world == null || world.getDimension().hasFixedTime()) {
			return false;
		}
		final float skyAngle = world.getSkyAngle(1);
		return skyAngle > 0.23F && skyAngle < 0.77F;
	}

	/** Night lights are on and it is night now. */
	public static boolean active() {
		final Client client = Config.getClient();
		return client.getTrainLod() && client.getTrainNightLights() && client.getTrainNightLightsChunks() > 0 && night();
	}

	/** How far the client asks the server for trains so their lights can show: the night lights distance at night, else 0. */
	public static int requestChunks() {
		return active() ? Config.getClient().getTrainNightLightsChunks() : 0;
	}

	/** Queues one light at a world position; {@code head} picks white over red. Skipped when off screen. */
	public static void queue(double x, double y, double z, double distance, boolean head) {
		final double halfSize = HALF_SIZE * Math.max(1, distance / SIZE_DISTANCE);
		if (ViewCulling.active() && ViewCulling.sphereOffScreen(x, y, z, halfSize * 1.5)) {
			return;
		}
		final net.minecraft.util.math.Vec3d camera = net.minecraft.client.MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
		// A square facing the camera: right is level and across the line of sight, up is across both
		final double toX = x - camera.x;
		final double toY = y - camera.y;
		final double toZ = z - camera.z;
		final double length = Math.max(1E-6, Math.sqrt(toX * toX + toY * toY + toZ * toZ));
		final double flat = Math.max(1E-6, Math.sqrt(toX * toX + toZ * toZ));
		final double rightX = -toZ / flat * halfSize;
		final double rightZ = toX / flat * halfSize;
		// up = right x forward, scaled to halfSize
		final double upX = -toX * toY / (length * flat) * halfSize;
		final double upY = flat / length * halfSize;
		final double upZ = -toZ * toY / (length * flat) * halfSize;
		final int color = head ? HEAD_COLOR : TAIL_COLOR;
		final int light = GraphicsHolder.getDefaultLight();
		MainRenderer.scheduleRender(WHITE, false, QueuedRenderLayer.LIGHT, (graphicsHolder, offset) -> {
			IDrawing.drawTexture(graphicsHolder,
					x - rightX + upX, y + upY, z - rightZ + upZ,
					x + rightX + upX, y + upY, z + rightZ + upZ,
					x + rightX - upX, y - upY, z + rightZ - upZ,
					x - rightX - upX, y - upY, z - rightZ - upZ,
					offset, 0, 0, 1, 1, Direction.UP, color, light);
			// Both windings, so it shows whatever the face culling does
			IDrawing.drawTexture(graphicsHolder,
					x - rightX - upX, y - upY, z - rightZ - upZ,
					x + rightX - upX, y - upY, z + rightZ - upZ,
					x + rightX + upX, y + upY, z + rightZ + upZ,
					x - rightX + upX, y + upY, z - rightZ + upZ,
					offset, 0, 0, 1, 1, Direction.UP, color, light);
		});
	}
}
