package org.mtr.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL;
import org.mtr.mapping.render.batch.BatchManager;
import org.mtr.mapping.render.batch.MaterialProperties;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.shader.ShaderManager;
import org.mtr.mapping.render.tool.GlStateTracker;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mod.Init;
import org.mtr.mod.mixin.OptimizedModelAccessor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One optimized renderer, render thread only. MTR sorts by material, then draws in insertion order.
 * Replace only adjacent repetitions of the very same uploaded part in that order. No sorting past a
 * different mesh, door or non-vehicle draw, and no batching across LOD filtering or frame boundaries.
 */
public final class VehicleInstances {

	// Keep opt-in until the in-game before/after review. This does not change the saved client config.
	private static final boolean ENABLED = Boolean.getBoolean("atr.vehicleInstancing");
	// Two and four instances cost more CPU than MTR's ordinary calls in the paired software-GL check.
	// Keep small scenes out of both the per-material map and the driver setup.
	static final int MIN_INSTANCES = 8;
	private final List<List<VertexArray>> models = new ArrayList<>();
	private final List<VertexAttributeState> poses = new ArrayList<>();
	private BatchManager pending;
	private final Map<MaterialProperties, Batch> tails = new HashMap<>();
	private final VehicleInstanceStream stream = new VehicleInstanceStream();
	private boolean failed;
	private boolean checkedShadows;
	private boolean shadowPass;

	/** Buffer a bounded run of vehicle submissions only. A non-vehicle draw is an ordering barrier. */
	public boolean queue(BatchManager manager, ShaderManager shaders, List<VertexArray> visible, VertexAttributeState state) {
		if (!ENABLED || failed) {
			return false;
		}
		if (!TrainLod.queueingVehicle()) {
			flush();
			return false;
		}
		// MTR skips drawAll while shaders are unavailable; do not leave these poses in its queue for the next frame.
		if (!visible.isEmpty() && shaders.isReady()) {
			pending = manager;
			models.add(visible);
			poses.add(state);
			if (models.size() == VehicleInstanceStream.LIMIT) {
				flush();
			}
		}
		return true;
	}

	/** Reuse MTR's original material bins and ordering, even when the renderer mixes trains and rails. */
	public void flush() {
		if (pending == null) {
			return;
		}
		try {
			final boolean group = models.size() >= MIN_INSTANCES && available();
			for (int i = 0; i < models.size(); i++) {
				if (group) {
					queueParts(pending, models.get(i), poses.get(i));
				} else {
					pending.queue(models.get(i), poses.get(i));
				}
			}
		} finally {
			models.clear();
			poses.clear();
			tails.clear();
			pending = null;
		}
	}

	private void queueParts(BatchManager manager, List<VertexArray> visible, VertexAttributeState state) {
		for (final VertexArray part : visible) {
			final MaterialProperties material = part.materialProperties;
			if (material.translucent || !material.writeDepthBuf || material.cutoutHack ||
					part.mapping != OptimizedModelAccessor.getDefaultMapping() || !((Object) part instanceof Target)) {
				tails.remove(material);
				manager.queue(part, state);
				continue;
			}
			final Batch previous = tails.get(material);
			if (previous != null && previous.part == part && previous.states.size() < VehicleInstanceStream.LIMIT) {
				previous.states.add(state);
				continue;
			}

			// The copy constructor aliases MTR's VAO; it does not allocate GPU storage. Only the original
			// owns the mesh. Never tag or close the original, which can also be used by other queues.
			final VertexArray alias = new VertexArray(part, material);
			final Batch batch = new Batch(part, state);
			((Target) (Object) alias).atr$setVehicleBatch(batch);
			tails.put(material, batch);
			manager.queue(alias, state);
		}
	}

	public void endPass() {
		checkedShadows = false;
		stream.close();
	}

	private boolean available() {
		if (!RenderSystem.isOnRenderThread() || !GlStateTracker.supportVertexAttributeDivisor() ||
				!Utilities.canUseCustomShader() || !GL.getCapabilities().OpenGL33) {
			return false;
		}
		// The legacy shadow test walks the stack. At most once per pass, never once per part.
		if (!checkedShadows) {
			shadowPass = MainRenderer.renderingShadows();
			checkedShadows = true;
		}
		return !shadowPass;
	}

	public interface Target {
		void atr$setVehicleBatch(Batch batch);
	}

	/** The alias reaches VertexArray.draw with the normal shader, texture, mesh and first state bound. */
	public final class Batch {
		private final VertexArray part;
		private final List<VertexAttributeState> states = new ArrayList<>(4);

		private Batch(VertexArray part, VertexAttributeState first) {
			this.part = part;
			states.add(first);
		}

		public boolean draw() {
			if (states.size() == 1) {
				return false;
			}
			boolean drawn = false;
			if (states.size() >= MIN_INSTANCES && !failed && available()) {
				try {
					drawn = stream.draw(part, states);
				} catch (RuntimeException | LinkageError exception) {
					failed = true;
					Init.LOGGER.warn("Vehicle instancing disabled; using ordinary draws", exception);
				}
			}
			if (drawn) {
				// Enabled arrays can leave their current generic values undefined. The next draw
				// must see the same globals as it would after MTR's final ordinary submission.
				states.get(states.size() - 1).apply();
				part.materialProperties.vertexAttributeState.apply();
				MtrFrameStats.INSTANCE.draw();
				return true;
			}

			// Small run or unsupported/failed setup. MTR has already bound and applied the first state.
			// Replay the remainder in RenderCall order on the untagged mesh. Its hook counts each draw.
			part.draw();
			for (int i = 1; i < states.size(); i++) {
				final VertexAttributeState state = states.get(i);
				part.bind();
				state.apply();
				part.materialProperties.vertexAttributeState.apply();
				part.draw();
			}
			return true;
		}
	}
}
