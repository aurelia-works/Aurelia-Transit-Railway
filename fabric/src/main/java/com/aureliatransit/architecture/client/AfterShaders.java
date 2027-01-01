package com.aureliatransit.architecture.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Frustum;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;
import org.mtr.aurelia.road.fabric.client.compat.IrisCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Where see-through things that are not part of the world are drawn: after the world's translucent blocks. A shader pack works on
 * that picture afterwards, each in its own way: in one an unlit preview came out black by day and glaring at night, in another
 * it did not show at all. So with a pack they are drawn when its picture is done, against the world's depth, and look the same
 * with every pack as without one.
 */
public final class AfterShaders {

	/** What a drawing needs to know; {@code base} turns places relative to the camera into view space. */
	public record View(Frustum frustum, Vec3d camera, Matrix4f base, Matrix4f projection) {
	}

	private static final List<Consumer<View>> DRAWINGS = new ArrayList<>();
	private static final List<Consumer<View>> LABELS = new ArrayList<>();
	@Nullable
	private static View waiting;

	static {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> draw(context, DRAWINGS));
		WorldRenderEvents.LAST.register(context -> draw(context, LABELS));
	}

	private AfterShaders() {
	}

	/** For things the world's blocks hide and clouds pass in front of. */
	public static void register(Consumer<View> drawing) {
		DRAWINGS.add(drawing);
	}

	/** For text over everything else in the world. */
	public static void registerLabel(Consumer<View> label) {
		LABELS.add(label);
	}

	private static void draw(WorldRenderContext context, List<Consumer<View>> things) {
		if (context.camera() == null || context.frustum() == null || IrisCompat.renderingShadowPass()) {
			return;
		}
		final View view = new View(context.frustum(), context.camera().getPos(), new Matrix4f(context.matrixStack().peek().getPositionMatrix()), new Matrix4f(context.projectionMatrix()));
		if (IrisCompat.shaderPackInUse()) {
			waiting = view;
		} else {
			things.forEach(thing -> thing.accept(view));
		}
	}

	/** The world is drawn and the shader pack is done with it; the hand and the HUD come next. */
	public static void worldDrawn() {
		final View view = waiting;
		if (view != null) {
			waiting = null;
			MinecraftClient.getInstance().getFramebuffer().beginWrite(false);
			DRAWINGS.forEach(drawing -> drawing.accept(view));
			LABELS.forEach(label -> label.accept(view));
		}
	}
}
