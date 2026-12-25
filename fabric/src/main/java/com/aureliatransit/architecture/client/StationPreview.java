package com.aureliatransit.architecture.client;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LayoutValidator;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.ParseResult;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.StationAudit;
import com.aureliatransit.architecture.station.StationDescriptionParser;
import com.aureliatransit.architecture.station.StationPlacement;
import com.aureliatransit.architecture.station.StationPlan;
import com.aureliatransit.architecture.station.StationPlanner;
import com.aureliatransit.architecture.station.Violation;
import com.aureliatransit.architecture.station.studio.Connections;
import com.aureliatransit.architecture.station.studio.StudioApi;
import com.aureliatransit.architecture.station.world.BlockStateResolver;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.EmptyBlockView;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A live 3D preview of a station description inside a screen, like the preview in MTR's own menus. The station is parsed and
 * planned on a worker thread with the same parser, planner and checks the server uses, then meshed once from the game's own
 * baked block models (faces hidden by a full neighbour are left out, faces shaded as in the world) into two vertex buffers,
 * opaque and translucent, which are drawn every frame under an orbit camera: drag to turn, scroll to zoom, right-drag to pan.
 * Only one mesh is built at a time; a newer description replaces a pending one. Close it with {@link #close()}.
 */
public final class StationPreview {

	/** One worker for every preview; meshing a 60 000 block station takes well under a second. */
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
		final Thread thread = new Thread(runnable, "ATA station preview");
		thread.setDaemon(true);
		return thread;
	});
	/**
	 * Two builders reused by every preview (native memory, never freed), and a permit held from the start of a mesh until the
	 * render thread has uploaded or released it, so a builder is never written while its last mesh is still being read.
	 */
	private static final BufferBuilder OPAQUE_BUILDER = new BufferBuilder(1 << 20);
	private static final BufferBuilder TRANSLUCENT_BUILDER = new BufferBuilder(1 << 16);
	private static final Semaphore BUILDERS = new Semaphore(1);
	/** Behind the station, at the top of its box. */
	static final int SKY = 0xFF22304A;
	private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;
	private static final Direction[] DIRECTIONS = Direction.values();
	/** The first view: from the street side and the near end, looking down a little, so the building's front faces you. */
	private static final float START_YAW = 125;
	private static final float START_PITCH = 25;

	private final AtomicInteger generation = new AtomicInteger();
	private VertexBuffer opaque;
	private VertexBuffer translucent;
	private boolean closed;
	private String requested;
	/** The meshed station's bounds in blocks, for the camera. */
	private float sizeX = 1;
	private float sizeY = 1;
	private float sizeZ = 1;
	private boolean failed;
	private String status = "";
	private boolean good;
	private boolean busy;
	private float yaw = START_YAW;
	private float pitch = START_PITCH;
	private float zoom = 1;
	private float panX;
	private float panY;

	/** Plans and meshes {@code description} unless it is the one already shown or being built. */
	public void show(String description) {
		if (closed || description.equals(requested)) {
			return;
		}
		requested = description;
		busy = true;
		final int ticket = generation.incrementAndGet();
		WORKER.execute(() -> build(description, ticket));
	}

	/** Frees the buffers; call when the screen closes. A mesh still being built is released when it arrives. */
	public void close() {
		closed = true;
		generation.incrementAndGet();
		if (opaque != null) {
			opaque.close();
			translucent.close();
			opaque = null;
			translucent = null;
		}
	}

	// ---- building, on the worker ------------------------------------------------------------------------------------

	private void build(String description, int ticket) {
		if (ticket != generation.get()) {
			return;
		}
		final StationPlan plan;
		final LocalFrame frame;
		final String summary;
		final boolean buildable;
		try {
			final ParseResult parse = StationDescriptionParser.parse(description);
			plan = StationPlanner.plan(parse.spec());
			// drawn the way the Studio draws and exports it, so "facing east" turns the preview too
			frame = StationPlacement.frame(parse.spec());
			final List<Violation> violations = LayoutValidator.validate(plan);
			final StationAudit.Result audit = StationAudit.audit(plan);
			buildable = violations.isEmpty() && audit.buildable();
			final String size = String.format("%d × %d × %d", audit.width(), audit.length(), audit.height());
			if (buildable) {
				summary = size + " · ready to build";
			} else if (!violations.isEmpty()) {
				summary = size + " · " + violations.size() + " design problems";
			} else {
				summary = size + " · " + audit.problems().size() + " failed checks";
			}
		} catch (RuntimeException e) {
			AureliaTransitArchitecture.LOGGER.warn("Station preview could not plan {}", description, e);
			MinecraftClient.getInstance().execute(() -> {
				if (ticket == generation.get()) {
					fail("Could not plan this station");
				}
			});
			return;
		}
		if (ticket != generation.get()) {
			return;
		}
		try {
			BUILDERS.acquire();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return;
		}
		final BufferBuilder.BuiltBuffer[] built;
		final int[] bounds = new int[6];
		try {
			built = mesh(plan, frame, bounds);
		} catch (RuntimeException e) {
			BUILDERS.release();
			AureliaTransitArchitecture.LOGGER.warn("Station preview could not draw {}", description, e);
			MinecraftClient.getInstance().execute(() -> {
				if (ticket == generation.get()) {
					fail("Could not draw this station");
				}
			});
			return;
		}
		MinecraftClient.getInstance().execute(() -> {
			try {
				if (ticket != generation.get() || closed) {
					built[0].release();
					built[1].release();
					return;
				}
				if (opaque == null) {
					opaque = new VertexBuffer(VertexBuffer.Usage.STATIC);
					translucent = new VertexBuffer(VertexBuffer.Usage.STATIC);
				}
				opaque.bind();
				opaque.upload(built[0]);
				translucent.bind();
				translucent.upload(built[1]);
				VertexBuffer.unbind();
				sizeX = bounds[3] - bounds[0] + 1;
				sizeY = bounds[4] - bounds[1] + 1;
				sizeZ = bounds[5] - bounds[2] + 1;
				status = summary;
				good = buildable;
				busy = false;
				failed = false;
			} finally {
				BUILDERS.release();
			}
		});
	}

	private void fail(String why) {
		busy = false;
		failed = true;
		good = false;
		status = why;
	}

	/** Whether a description is still being planned or meshed. */
	boolean busy() {
		return busy;
	}

	/** Whether the last description could not be planned or drawn. */
	boolean failed() {
		return failed;
	}

	/**
	 * Both meshes, the station moved so its footprint starts at the origin ({@code bounds} gets min and max x, y, z before the
	 * move). Faces whose neighbour in the plan is a full opaque cube are skipped.
	 */
	private static BufferBuilder.BuiltBuffer[] mesh(StationPlan plan, LocalFrame frame, int[] bounds) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final Long2ObjectOpenHashMap<PlannedBlock> at = new Long2ObjectOpenHashMap<>();
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int maxZ = Integer.MIN_VALUE;
		for (final PlannedBlock block : plan.blocks()) {
			final int x = frame.x(block.u(), block.v());
			final int z = frame.z(block.u(), block.v());
			at.put(StudioApi.cell(x, block.y(), z), block);
			minX = Math.min(minX, x);
			minY = Math.min(minY, block.y());
			minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, block.y());
			maxZ = Math.max(maxZ, z);
		}
		bounds[0] = minX;
		bounds[1] = minY;
		bounds[2] = minZ;
		bounds[3] = maxX;
		bounds[4] = maxY;
		bounds[5] = maxZ;
		final Map<String, Optional<Block>> blocks = new HashMap<>();
		// a neighbour's solid full side, from its own block state as the game resolves it
		final Connections.FullFace full = (other, heading, side) ->
				blocks.computeIfAbsent(other.blockId(), BlockStateResolver::block)
						.map(b -> BlockStateResolver.withState(BlockStateResolver.state(b, heading), other.state())
								.isSideSolidFullSquare(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, direction(side)))
						.orElse(false);
		final Long2ObjectOpenHashMap<BlockState> states = new Long2ObjectOpenHashMap<>();
		for (final PlannedBlock block : plan.blocks()) {
			final Optional<Block> found = blocks.computeIfAbsent(block.blockId(), BlockStateResolver::block);
			if (found.isEmpty()) {
				continue;
			}
			final int x = frame.x(block.u(), block.v());
			final int z = frame.z(block.u(), block.v());
			final Heading heading = frame.heading(block.front());
			final BlockState state = BlockStateResolver.withState(BlockStateResolver.state(found.get(), heading), Connections.state(block, at, full, frame));
			states.put(StudioApi.cell(x, block.y(), z), state);
		}
		final Map<BlockState, Boolean> fullCube = new HashMap<>();
		OPAQUE_BUILDER.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
		TRANSLUCENT_BUILDER.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
		final MatrixStack matrices = new MatrixStack();
		final Random random = Random.create(42L);
		final float[] shade = new float[4];
		final int[] light = {LIGHT, LIGHT, LIGHT, LIGHT};
		for (final PlannedBlock block : plan.blocks()) {
			final int x = frame.x(block.u(), block.v());
			final int y = block.y();
			final int z = frame.z(block.u(), block.v());
			final BlockState state = states.get(StudioApi.cell(x, y, z));
			if (state == null) {
				continue;
			}
			final BakedModel model = client.getBlockRenderManager().getModel(state);
			final BufferBuilder out = RenderLayers.getBlockLayer(state) == RenderLayer.getTranslucent() ? TRANSLUCENT_BUILDER : OPAQUE_BUILDER;
			matrices.push();
			matrices.translate(x - minX, y - minY, z - minZ);
			for (final Direction direction : DIRECTIONS) {
				final BlockState neighbour = states.get(StudioApi.cell(x + direction.getOffsetX(), y + direction.getOffsetY(), z + direction.getOffsetZ()));
				if (neighbour != null && fullCube.computeIfAbsent(neighbour, s -> s.isOpaqueFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN))) {
					continue;
				}
				random.setSeed(42L);
				quads(out, matrices, state, model.getQuads(state, direction, random), shade, light);
			}
			random.setSeed(42L);
			quads(out, matrices, state, model.getQuads(state, null, random), shade, light);
			matrices.pop();
		}
		return new BufferBuilder.BuiltBuffer[]{OPAQUE_BUILDER.end(), TRANSLUCENT_BUILDER.end()};
	}

	private static void quads(BufferBuilder out, MatrixStack matrices, BlockState state, List<BakedQuad> quads, float[] shade, int[] light) {
		for (final BakedQuad quad : quads) {
			final float brightness = quad.hasShade() ? faceShade(quad.getFace()) : 1;
			java.util.Arrays.fill(shade, brightness);
			float r = 1;
			float g = 1;
			float b = 1;
			if (quad.hasColor()) {
				final int color = tint(state, quad.getColorIndex());
				r = (color >> 16 & 255) / 255f;
				g = (color >> 8 & 255) / 255f;
				b = (color & 255) / 255f;
			}
			out.quad(matrices.peek(), quad, shade, r, g, b, light, OverlayTexture.DEFAULT_UV, true);
		}
	}

	/** The world's fixed face shading: tops full, sides by axis, bottoms half. */
	private static float faceShade(Direction face) {
		return switch (face) {
			case UP -> 1.0f;
			case DOWN -> 0.5f;
			case NORTH, SOUTH -> 0.8f;
			case EAST, WEST -> 0.6f;
		};
	}

	private static int tint(BlockState state, int index) {
		try {
			return MinecraftClient.getInstance().getBlockColors().getColor(state, null, null, index);
		} catch (RuntimeException e) {
			return -1;
		}
	}

	// ---- drawing and the camera, on the render thread ----------------------------------------------------------------

	/** Draws the preview into the box, its size and state along the bottom. */
	public void render(DrawContext context, int x0, int y0, int x1, int y1) {
		final MinecraftClient client = MinecraftClient.getInstance();
		context.fillGradient(x0, y0, x1, y1, SKY, AureliaPalette.FIELD);
		context.drawBorder(x0, y0, x1 - x0, y1 - y0, AureliaPalette.LINE);
		if (opaque != null) {
			context.draw();
			context.enableScissor(x0 + 1, y0 + 1, x1 - 1, y1 - 1);
			RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
			draw(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(context.getMatrices().peek().getPositionMatrix()), RenderSystem.getProjectionMatrix(), new Box(x0 + 4, y0 + 4, x1 - x0 - 8, y1 - y0 - 18));
			RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
			context.disableScissor();
		}
		final int room = x1 - x0 - 8;
		// the status breaks between its " · " parts under a narrow box instead of losing its end
		final java.util.List<String> lines = statusLines(client, busy ? "Planning…" : status, room);
		int lineY = y1 - 2 - lines.size() * 10;
		for (final String part : lines) {
			context.drawTextWithShadow(client.textRenderer, fit(client, part, room), x0 + 4, lineY, busy ? AureliaPalette.TEXT_DIM : good ? AureliaPalette.SUCCESS : AureliaPalette.CAUTION);
			lineY += 10;
		}
	}

	/** Draws the station so that its first view fills {@code box}, on whatever is bound; nothing without a mesh. */
	void draw(Matrix4f base, Matrix4f projection, Box box) {
		if (opaque == null) {
			return;
		}
		final MinecraftClient client = MinecraftClient.getInstance();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		// fit the box as the first view projects it, so turning does not change the zoom
		final double yawR = Math.toRadians(START_YAW);
		final double pitchR = Math.toRadians(START_PITCH);
		final double across = Math.abs(sizeX * Math.cos(yawR)) + Math.abs(sizeZ * Math.sin(yawR));
		final double deep = Math.abs(sizeX * Math.sin(yawR)) + Math.abs(sizeZ * Math.cos(yawR));
		final double high = sizeY * Math.cos(pitchR) + deep * Math.sin(pitchR);
		final float scale = (float) Math.min(box.w() / across, box.h() / high) * zoom;
		final Matrix4f view = base
				.translate(box.x() + box.w() / 2f + panX, box.y() + box.h() / 2f + panY, 0)
				.scale(scale, -scale, scale)
				.rotateX((float) Math.toRadians(pitch))
				.rotateY((float) Math.toRadians(yaw))
				.translate(-sizeX / 2f, -sizeY / 2f, -sizeZ / 2f);
		final float fogStart = RenderSystem.getShaderFogStart();
		RenderSystem.setShaderFogStart(Float.MAX_VALUE);
		RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
		client.gameRenderer.getLightmapTextureManager().enable();
		RenderSystem.disableBlend();
		opaque.bind();
		opaque.draw(view, projection, GameRenderer.getRenderTypeCutoutProgram());
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.depthMask(false);
		translucent.bind();
		translucent.draw(view, projection, GameRenderer.getRenderTypeTranslucentProgram());
		VertexBuffer.unbind();
		RenderSystem.depthMask(true);
		client.gameRenderer.getLightmapTextureManager().disable();
		RenderSystem.setShaderFogStart(fogStart);
	}

	/** The status as few lines as fit {@code room}, each break between two " · " parts. */
	private static java.util.List<String> statusLines(MinecraftClient client, String status, int room) {
		final java.util.List<String> lines = new java.util.ArrayList<>();
		String current = "";
		for (final String part : status.split(" · ")) {
			final String joined = current.isEmpty() ? part : current + " · " + part;
			if (current.isEmpty() || client.textRenderer.getWidth(joined) <= room) {
				current = joined;
			} else {
				lines.add(current);
				current = part;
			}
		}
		lines.add(current);
		return lines;
	}

	/** Cuts a line to the box width with an ellipsis, so a narrow preview never draws past its edge. */
	private static String fit(MinecraftClient client, String text, int room) {
		if (client.textRenderer.getWidth(text) <= room) {
			return text;
		}
		return client.textRenderer.trimToWidth(text, Math.max(0, room - client.textRenderer.getWidth("…"))) + "…";
	}

	/** Left-drag turns the station, right-drag moves it. */
	public void drag(int button, double deltaX, double deltaY) {
		if (button == 1) {
			panX += (float) deltaX;
			panY += (float) deltaY;
		} else {
			yaw += (float) deltaX * 0.6f;
			pitch = Math.max(-10, Math.min(90, pitch + (float) deltaY * 0.6f));
		}
	}

	public void zoom(double amount) {
		zoom = Math.max(0.3f, Math.min(12f, zoom * (float) Math.pow(1.15, amount)));
	}

	/** Back to the first view. */
	public void reset() {
		yaw = START_YAW;
		pitch = START_PITCH;
		zoom = 1;
		panX = 0;
		panY = 0;
	}

	private static Direction direction(Heading side) {
		return switch (side) {
			case NORTH -> Direction.NORTH;
			case EAST -> Direction.EAST;
			case SOUTH -> Direction.SOUTH;
			case WEST -> Direction.WEST;
		};
	}
}
