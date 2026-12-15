package org.mtr.mod.render;

import com.logisticscraft.occlusionculling.DataProvider;
import com.logisticscraft.occlusionculling.OcclusionCullingInstance;
import org.mtr.aurelia.render.FramePacer;
import org.mtr.aurelia.render.WorkerQueues;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockView;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.mapper.MinecraftClientHelper;
import org.mtr.mod.CustomThread;
import org.mtr.mod.Init;
import org.mtr.mod.config.Config;

import java.util.function.Consumer;

/**
 * A background thread to perform intensive rendering tasks (e.g. Occlusion culling, generate dynamic textures etc.)
 */
public final class WorkerThread extends CustomThread {

	private static final int MAX_OCCLUSION_CHUNK_DISTANCE = 32;
	private static final int MAX_QUEUE_SIZE = 2;
	private int renderDistance;
	private OcclusionCullingInstance occlusionCullingInstance;
	private final ObjectArrayList<Consumer<OcclusionCullingInstance>> occlusionQueueVehicle = new ObjectArrayList<>();
	private final ObjectArrayList<Consumer<OcclusionCullingInstance>> occlusionQueueLift = new ObjectArrayList<>();
	private final ObjectArrayList<Consumer<OcclusionCullingInstance>> occlusionQueueMisc = new ObjectArrayList<>();
	private final ObjectArrayList<Consumer<OcclusionCullingInstance>> occlusionQueueRail = new ObjectArrayList<>();
	private final ObjectArrayList<Runnable> dynamicTextureQueue = new ObjectArrayList<>();
	/** Woken when a frame ends, so the occlusion results a frame asked for are ready for the next one. */
	private final Object frameSignal = new Object();
	private boolean frameEnded;
	/** Longest wait for a frame's end, so dynamic textures still get made while no world is drawn. */
	private static final int FRAME_WAIT_MILLIS = 50;
	/** MTR made one dynamic texture per tick, so a station with 40 signs took about half a second to fill in. */
	private static final int DYNAMIC_TEXTURES_PER_TICK = 4;
	/** No further texture is started once a tick has spent this long on them, so occlusion results are not held up. */
	private static final long DYNAMIC_TEXTURE_BUDGET_NANOS = 8_000_000;

	@Override
	protected void runTick() {
		try {
			pause(); // Give the CPU a little break
		} catch (InterruptedException e) {
		}

		if (!WorkerQueues.isEmpty(occlusionQueueVehicle) || !WorkerQueues.isEmpty(occlusionQueueLift) || !WorkerQueues.isEmpty(occlusionQueueMisc) || !WorkerQueues.isEmpty(occlusionQueueRail)) {
			updateInstance();
			occlusionCullingInstance.resetCache();
			run(occlusionQueueVehicle, task -> task.accept(occlusionCullingInstance));
			run(occlusionQueueLift, task -> task.accept(occlusionCullingInstance));
			run(occlusionQueueRail, task -> task.accept(occlusionCullingInstance));
			run(occlusionQueueMisc, task -> task.accept(occlusionCullingInstance));
		}

		runDynamicTextures();
	}

	@Override
	protected boolean isRunning() {
		return MinecraftClient.getInstance().isRunning();
	}

	public void scheduleVehicles(Consumer<OcclusionCullingInstance> consumer) {
		WorkerQueues.offer(occlusionQueueVehicle, consumer, MAX_QUEUE_SIZE);
	}

	public void scheduleLifts(Consumer<OcclusionCullingInstance> consumer) {
		WorkerQueues.offer(occlusionQueueLift, consumer, MAX_QUEUE_SIZE);
	}

	@Deprecated
	public void scheduleRails(Consumer<OcclusionCullingInstance> consumer) {
		WorkerQueues.offer(occlusionQueueMisc, consumer, MAX_QUEUE_SIZE);
	}

	public void scheduleMTRRails(Consumer<OcclusionCullingInstance> consumer) {
		WorkerQueues.offer(occlusionQueueRail, consumer, MAX_QUEUE_SIZE);
	}

	public void scheduleDynamicTextures(Runnable runnable) {
		WorkerQueues.offer(dynamicTextureQueue, runnable, Integer.MAX_VALUE);
	}

	/** Called when a frame ends (render thread). */
	public void frameEnded() {
		synchronized (frameSignal) {
			frameEnded = true;
			frameSignal.notifyAll();
		}
	}

	/**
	 * MTR sleeps 10 ms between ticks; with "Skip trains hidden behind blocks" on, the thread waits for the end of the next frame
	 * instead. Dynamic textures waiting keep the 10 ms pace, so a low frame rate does not slow them down.
	 */
	private void pause() throws InterruptedException {
		if (!Config.getClient().getCullHiddenTrains() || !WorkerQueues.isEmpty(dynamicTextureQueue)) {
			Thread.sleep(10);
			return;
		}
		synchronized (frameSignal) {
			if (!frameEnded) {
				frameSignal.wait(FRAME_WAIT_MILLIS);
			}
			frameEnded = false;
		}
	}

	private void updateInstance() {
		final int newRenderDistance = MinecraftClientHelper.getRenderDistance();
		if (renderDistance != newRenderDistance) {
			renderDistance = newRenderDistance;
			occlusionCullingInstance = new OcclusionCullingInstance(Math.min(renderDistance, MAX_OCCLUSION_CHUNK_DISTANCE) * 16, new CullingDataProvider());
		}
	}

	private static <T> void run(ObjectArrayList<T> queue, Consumer<T> consumer) {
		final T task = WorkerQueues.poll(queue);
		if (task != null) {
			try {
				consumer.accept(task);
			} catch (Exception e) {
				Init.LOGGER.error("", e);
			}
		}
	}

	/** Keep the original upper bounds, sharing time with occlusion work on slower frames. */
	void runDynamicTextures() {
		final int limit = Math.min(DYNAMIC_TEXTURES_PER_TICK, FramePacer.INSTANCE.workerLimit());
		final long budget = Math.min(DYNAMIC_TEXTURE_BUDGET_NANOS, FramePacer.INSTANCE.workerNanos());
		final long startNanos = System.nanoTime();
		for (int i = 0; i < limit && (i == 0 || System.nanoTime() - startNanos < budget); i++) {
			final Runnable task = WorkerQueues.poll(dynamicTextureQueue);
			if (task == null) {
				return;
			}
			try {
				task.run();
			} catch (Exception e) {
				Init.LOGGER.error("", e);
			}
		}
	}

	private static final class CullingDataProvider implements DataProvider {

		private final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		private ClientWorld clientWorld = null;

		@Override
		public boolean prepareChunk(int chunkX, int chunkZ) {
			clientWorld = minecraftClient.getWorldMapped();
			return clientWorld != null;
		}

		@Override
		public boolean isOpaqueFullCube(int x, int y, int z) {
			final BlockPos blockPos = new BlockPos(x, y, z);
			return clientWorld != null && clientWorld.getBlockState(blockPos).isOpaqueFullCube(new BlockView(clientWorld.data), blockPos);
		}

		@Override
		public void cleanup() {
			clientWorld = null;
		}
	}
}
