package org.mtr.aurelia.render.rail;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.joml.Matrix4f;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.render.FarView;
import org.mtr.aurelia.road.fabric.client.compat.IrisCompat;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Camera;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.LightType;
import org.mtr.mapping.holder.LightmapTextureManager;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.MinecraftClientHelper;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.render.batch.MaterialProperties;
import org.mtr.mapping.render.model.RawMesh;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.IGui;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;
import org.mtr.mod.render.RailLod;
import org.mtr.mod.resource.OptimizedModelWrapper;
import org.mtr.mod.resource.RailResource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Rails drawn from vertex buffers instead of piece by piece every frame. Each rail style's pieces are grouped into
 * {@link RailCells}; a cell is built once into one buffer per material (the rail models moved into place, or the flat
 * strips rail LOD draws) and that buffer is drawn every frame with one call per material. A cell is rebuilt only when
 * the rail changes shape, the style's model changes or reloads, or the light at one of its pieces changes.
 * <ul>
 *   <li>A cell is drawn from its buffer only when every piece in it gets the same detail level and the whole cell is
 *       inside the render distance; other cells stay on the per-frame path in {@code RenderRails}, which skips the cells
 *       drawn here ({@link RailCellSkip}).</li>
 *   <li>The flat 2D rails (the default style) are kept the same way ({@link #drawFlat}), at every distance the same.</li>
 *   <li>So is the coloured line over each rail while the player holds a rail item, in the rail's colour and fully lit.</li>
 *   <li>Left per frame: flashing rails, rails being built, signals and arrows, cable car lines, the far pass,
 *       Blockbench rail models, models still loading, sparse far tall models, and the flat rails and strips while a shader
 *       pack is on (they would move from Minecraft's entity drawing to MTR's).</li>
 *   <li>Light is read again for a few pieces of each style every frame; a changed light rebuilds that cell.</li>
 * </ul>
 * Render thread only. {@link RailDrawSettings} turns it off.
 */
public final class RailDrawCache {

	private static final int MODEL = 0;
	private static final int STRIP = 1;
	private static final int FAR_STRIP = 2;
	/** The flat 2D rail, the only variant of a {@link FlatLook} layer. */
	private static final int FLAT = 3;
	private static final int VARIANTS = 4;

	/** A style not drawn for this long has its buffers freed. */
	private static final long EVICT_MILLIS = 20_000;
	private static final long EVICT_CHECK_MILLIS = 1000;
	/** Vertices built in one pass at most (the first build of a pass always goes ahead); cells over it wait, drawn per frame. */
	private static final int BUILD_VERTEX_BUDGET = 60_000;
	/** A cell's buffer not drawn for this long (out of range, behind the camera, another detail level) is freed. */
	private static final long CELL_EVICT_MILLIS = 5000;
	/**
	 * Pieces of each style, past {@link #ALWAYS_DRAWN_DISTANCE}, whose light is read again each frame. Nearer pieces drawn from
	 * buffers are read every frame.
	 */
	private static final int LIGHT_SAMPLES_PER_LAYER = 24;
	/** The per-frame path draws every piece nearer than this, and farther ones only in front of the camera. */
	private static final double ALWAYS_DRAWN_DISTANCE = 32;
	/** As {@code RenderRails.LIGHT_REFERENCE_OFFSET}. */
	private static final double LIGHT_REFERENCE_OFFSET = 0.1;
	/** As {@code RenderRails.renderRailLodStrip}. */
	private static final double STRIP_Y_OFFSET = 0.065625;
	private static final Identifier RAIL_TEXTURE = new Identifier("textures/block/rail.png");

	private static final Map<String, Entry> ENTRIES = new HashMap<>();
	private static final List<RailMeshBuilder.Uploaded> TO_CLOSE = new ArrayList<>();
	private static final Map<FlatPaint, MaterialProperties> FLAT_MATERIALS = new HashMap<>();
	@Nullable
	private static Object world;
	private static List<Draw> draws = new ArrayList<>();
	private static boolean enabled;
	private static boolean failed;
	private static boolean drewModel;
	private static long passMillis;
	private static long lastEvictMillis;
	private static int buildBudget;
	private static boolean mainPass;
	private static boolean cacheFlat;
	private static Vector3d cameraPosition = new Vector3d(0, 0, 0);
	private static float cameraYaw;
	private static float cameraPitch;
	private static double renderDistance;
	private static int simpleChunks;
	private static int farChunks;
	private static boolean cheapShadowPass;

	private RailDrawCache() {
	}

	/** Frees every buffer while no world is loaded (the title screen, after leaving a world): RenderRails is not called then. */
	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.world == null) {
				if (!ENTRIES.isEmpty() || !TO_CLOSE.isEmpty()) {
					freeAll();
				}
				FarRailDrawCache.freeAllIfUsed();
			}
		});
	}

	/** Render thread (client ticks run on it), between frames: nothing queued for drawing still uses the buffers. */
	private static void freeAll() {
		enabled = false;
		draws = new ArrayList<>();
		try {
			clear();
		} finally {
			closePending();
		}
	}

	/** Start of {@code RenderRails.render}, in every pass (a shader pack's shadow pass too). */
	public static void beginPass(ClientWorld clientWorld) {
		enabled = false;
		drewModel = false;
		try {
			beginPassUnchecked(clientWorld);
		} catch (RuntimeException e) {
			failed = true;
			enabled = false;
			AureliaClient.LOGGER.error("[ATR] Drawing rails from vertex buffers failed; rails are drawn every frame for the rest of this session", e);
		}
	}

	private static void beginPassUnchecked(ClientWorld clientWorld) {
		if (failed || RailDrawSettings.perFrame() || !OptimizedRenderer.hasOptimizedRendering()) {
			clear();
			closePending();
			return;
		}
		if (world != clientWorld.data) {
			clear();
			world = clientWorld.data;
		}
		passMillis = System.currentTimeMillis();
		final boolean shadowPass = MainRenderer.renderingShadows();
		mainPass = !shadowPass;
		if (mainPass && passMillis - lastEvictMillis >= EVICT_CHECK_MILLIS) {
			lastEvictMillis = passMillis;
			evict();
		}
		// The last pass has drawn: what it replaced can go now
		closePending();

		final Client client = Config.getClient();
		cheapShadowPass = client.getCheapShadows() && shadowPass;
		simpleChunks = client.getRailLod() ? client.getRailSimpleChunks() : 0;
		farChunks = client.getRailLod() ? client.getRailFarChunks() : 0;
		final int minecraftRenderDistance = MinecraftClientHelper.getRenderDistance() * 16;
		final int railViewBlocks = FarView.railViewBlocks();
		renderDistance = railViewBlocks > 0 ? Math.min(minecraftRenderDistance, railViewBlocks) : minecraftRenderDistance;
		final Camera camera = MinecraftClient.getInstance().getGameRendererMapped().getCamera();
		cameraPosition = camera.getPos();
		cameraYaw = camera.getYaw();
		cameraPitch = camera.getPitch();
		cacheFlat = !shadowPass && !IrisCompat.shaderPackInUse();
		buildBudget = BUILD_VERTEX_BUDGET;

		final List<Draw> passDraws = new ArrayList<>();
		draws = passDraws;
		MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> draw(graphicsHolder, offset, passDraws));
		enabled = true;
	}

	/**
	 * Draws the cells of one rail style that can be drawn from buffers. Returns the cells the per-frame path must skip,
	 * {@link RailCellSkip#ALL} when it has nothing left to draw, or null when this style is left to it entirely.
	 */
	@Nullable
	public static RailCellSkip drawModel(ClientWorld clientWorld, Rail rail, String style, boolean flip) {
		drewModel = false;
		if (!enabled) {
			return null;
		}
		final int drawCount = draws.size();
		try {
			return drawModelUnchecked(clientWorld, rail, style, flip);
		} catch (RuntimeException e) {
			fail(e, drawCount);
			return null;
		}
	}

	private static void fail(RuntimeException e, int drawCount) {
		failed = true;
		enabled = false;
		drewModel = false;
		while (draws.size() > drawCount) {
			draws.remove(draws.size() - 1);
		}
		AureliaClient.LOGGER.error("[ATR] Building rails into vertex buffers failed; rails are drawn every frame for the rest of this session", e);
	}

	/**
	 * Draws the cells of one flat 2D rail that can be drawn from buffers, with the look the per-frame path gives it. Returns
	 * what {@link #drawModel} does.
	 *
	 * @param color      ARGB
	 * @param fullBright lit as {@code GraphicsHolder.getDefaultLight()} instead of by the world
	 */
	@Nullable
	public static RailCellSkip drawFlat(ClientWorld clientWorld, Rail rail, Identifier texture, double yOffset, float halfWidth, double interval, int color, boolean fullBright) {
		if (!enabled || !cacheFlat) {
			return null;
		}
		final int drawCount = draws.size();
		try {
			final Entry entry = entry(rail);
			Layer layer = entry.flat;
			if (layer == null || layer.interval != interval || !layer.flat.is(texture, yOffset, halfWidth, color, fullBright)) {
				if (layer != null) {
					layer.close();
				}
				layer = new Layer(clientWorld, rail, null, null, false, interval, false, new FlatLook(texture, yOffset, halfWidth, color, fullBright));
				entry.flat = layer;
			}
			layer.lastUsed = passMillis;
			final RailCellSkip railCellSkip = layer.select(clientWorld);
			if (!fullBright) {
				layer.refreshLight(clientWorld);
			}
			return railCellSkip;
		} catch (RuntimeException e) {
			fail(e, drawCount);
			return null;
		}
	}

	/** Whether the last {@link #drawModel} drew a rail model (not only flat strips), as the per-frame path notes it. */
	public static boolean drewModel() {
		return drewModel;
	}

	@Nullable
	private static RailCellSkip drawModelUnchecked(ClientWorld clientWorld, Rail rail, String style, boolean flip) {
		final RailResource railResource = CustomResourceLoader.getRailById(RailResource.getIdWithoutDirection(style));
		if (railResource == null) {
			return null;
		}
		final OptimizedModelWrapper optimizedModel = railResource.getOptimizedModel();
		if (optimizedModel == null || optimizedModel.getRailObjModels() == null) {
			return null;
		}
		final float height = optimizedModel.getHeight();
		final double interval = railResource.getRepeatInterval();
		if (Float.isNaN(height) || !(interval > 0)) {
			return null;
		}

		final Entry entry = entry(rail);
		Layer layer = entry.layers.get(style);
		if (layer == null || layer.railResource != railResource || layer.optimizedModel != optimizedModel || layer.interval != interval) {
			if (layer != null) {
				layer.close();
			}
			layer = new Layer(clientWorld, rail, railResource, optimizedModel, flip, interval, RailLod.isTall(height), null);
			entry.layers.put(style, layer);
		}
		layer.lastUsed = passMillis;
		final RailCellSkip railCellSkip = layer.select(clientWorld);
		if (mainPass) {
			layer.refreshLight(clientWorld);
		}
		return railCellSkip;
	}

	private static Entry entry(Rail rail) {
		final String hexId = rail.getHexId();
		Entry entry = ENTRIES.get(hexId);
		if (entry == null) {
			entry = new Entry(rail, signature(rail.railMath));
			ENTRIES.put(hexId, entry);
		} else if (entry.rail != rail) {
			// Client data replaces rail objects on every sync, so compare the shape, not the object
			final long signature = signature(rail.railMath);
			if (signature != entry.signature) {
				entry.closeLayers();
				entry.signature = signature;
			}
			entry.rail = rail;
		}
		entry.lastUsed = passMillis;
		return entry;
	}

	/** The rail's shape: a different value means its pieces moved. */
	static long signature(RailMath railMath) {
		final double length = railMath.getLength();
		long hash = mix(17, length);
		for (int i = 0; i <= 4; i++) {
			final Vector position = railMath.getPosition(length * i / 4, false);
			hash = mix(mix(mix(hash, position.x), position.y), position.z);
		}
		hash = mix(hash, railMath.getVerticalRadius());
		hash = mix(hash, railMath.getShape().ordinal());
		hash = mix(mix(mix(hash, railMath.minX), railMath.minY), railMath.minZ);
		return mix(mix(mix(hash, railMath.maxX), railMath.maxY), railMath.maxZ);
	}

	private static long mix(long hash, double value) {
		return hash * 1_000_003L + Double.doubleToLongBits(value);
	}

	private static void draw(GraphicsHolder graphicsHolder, Vector3d offset, List<Draw> passDraws) {
		for (final Draw draw : passDraws) {
			graphicsHolder.push();
			graphicsHolder.translate(draw.x() - offset.getXMapped(), draw.y() - offset.getYMapped(), draw.z() - offset.getZMapped());
			// The light passed here is ignored: each vertex carries its own
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(draw.model(), graphicsHolder, GraphicsHolder.getDefaultLight());
			graphicsHolder.pop();
		}
	}

	private static void evict() {
		final Iterator<Entry> iterator = ENTRIES.values().iterator();
		while (iterator.hasNext()) {
			final Entry entry = iterator.next();
			final Iterator<Layer> layers = entry.layers.values().iterator();
			while (layers.hasNext()) {
				final Layer layer = layers.next();
				if (passMillis - layer.lastUsed > EVICT_MILLIS) {
					layer.close();
					layers.remove();
				} else {
					layer.evictCells();
				}
			}
			if (entry.flat != null) {
				if (passMillis - entry.flat.lastUsed > EVICT_MILLIS) {
					entry.flat.close();
					entry.flat = null;
				} else {
					entry.flat.evictCells();
				}
			}
			if (entry.layers.isEmpty() && entry.flat == null && passMillis - entry.lastUsed > EVICT_MILLIS) {
				iterator.remove();
			}
		}
	}

	private static void clear() {
		for (final Entry entry : ENTRIES.values()) {
			entry.closeLayers();
		}
		ENTRIES.clear();
		world = null;
	}

	private static void closePending() {
		try {
			RailMeshBuilder.closeAll(TO_CLOSE);
		} finally {
			TO_CLOSE.clear();
		}
	}

	private static MaterialProperties flatMaterial(Identifier texture, int color) {
		// The same render state as RenderLayer.getEntityCutout, which the per-frame quads use (MoreRenderLayers.getExterior)
		// A material's colour is RGBA
		return FLAT_MATERIALS.computeIfAbsent(new FlatPaint(texture, color), paint -> new MaterialProperties(OptimizedModel.ShaderType.CUTOUT, paint.texture, paint.color == IGui.ARGB_WHITE ? null : Integer.rotateLeft(paint.color, 8)));
	}

	private static int light(ClientWorld clientWorld, BlockPos blockPos) {
		return LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPos), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPos));
	}

	private record Draw(double x, double y, double z, OptimizedModel model) {
	}

	private record FlatPaint(Identifier texture, int color) {
	}

	/** How {@code RenderRails.renderRailStandard} draws a flat 2D rail. */
	private record FlatLook(Identifier texture, double yOffset, float halfWidth, int color, boolean fullBright) {

		private boolean is(Identifier otherTexture, double otherYOffset, float otherHalfWidth, int otherColor, boolean otherFullBright) {
			return yOffset == otherYOffset && halfWidth == otherHalfWidth && color == otherColor && fullBright == otherFullBright && (texture == otherTexture || texture.data.equals(otherTexture.data));
		}
	}

	/** One rail, by hex id. */
	private static final class Entry {

		private Rail rail;
		private long signature;
		private long lastUsed;
		/** By style as drawn (with its direction suffix). */
		private final Map<String, Layer> layers = new HashMap<>();
		@Nullable
		private Layer flat;

		private Entry(Rail rail, long signature) {
			this.rail = rail;
			this.signature = signature;
		}

		private void closeLayers() {
			for (final Layer layer : layers.values()) {
				layer.close();
			}
			layers.clear();
			if (flat != null) {
				flat.close();
				flat = null;
			}
		}
	}

	/** One style of one rail: its pieces, as {@code RailMath.render} gives them to the per-frame path, grouped by cell. */
	private static final class Layer {

		/** Null in a flat rail's layer, as is the next. */
		@Nullable
		private final RailResource railResource;
		@Nullable
		private final OptimizedModelWrapper optimizedModel;
		@Nullable
		private final FlatLook flat;
		private final boolean flip;
		private final double interval;
		private final boolean tall;
		private final double modelYOffset;
		private final List<RawMesh> sourceMeshes;
		private final int modelVertexCount;
		/** x1, z1, x3, z3, y1, y2 of each piece. */
		private final double[] pieces;
		/** x2, z2, x4, z4 of each piece of a flat rail; empty in a model's layer. */
		private final double[] otherSides;
		private final long[] lightPositions;
		private final int[] lights;
		/** Drawn in the far tier (every few pieces of a low model, {@link RailLod#drawsFarPiece}). */
		private final boolean[] farDrawn;
		private final Cell[] pieceCells;
		private final ObjectArrayList<Cell> cells = new ObjectArrayList<>();
		private final RailCellSkip skip = new RailCellSkip();
		/** Cells drawn from buffers in the last {@link #select}, nearer and farther than {@link #ALWAYS_DRAWN_DISTANCE}. */
		private final ObjectArrayList<Cell> drawnNear = new ObjectArrayList<>();
		private final ObjectArrayList<Cell> drawnFar = new ObjectArrayList<>();
		private final IntArrayList farPieces = new IntArrayList();
		private int lightCursor;
		private long lastUsed;

		private Layer(ClientWorld clientWorld, Rail rail, RailResource railResource, OptimizedModelWrapper optimizedModel, boolean flip, double interval, boolean tall, @Nullable FlatLook flat) {
			this.railResource = railResource;
			this.optimizedModel = optimizedModel;
			this.flip = flip;
			this.interval = interval;
			this.tall = tall;
			this.flat = flat;
			modelYOffset = railResource == null ? 0 : railResource.getModelYOffset();
			sourceMeshes = optimizedModel == null ? List.of() : RailMeshBuilder.sourceMeshes(optimizedModel);
			modelVertexCount = RailMeshBuilder.vertexCount(sourceMeshes);

			final DoubleArrayList collected = new DoubleArrayList();
			final DoubleArrayList collectedOtherSides = new DoubleArrayList();
			final float halfWidth = flat == null ? 0 : flat.halfWidth();
			// The same call as RenderRails.renderWithinRenderDistance makes, so the pieces are the same
			rail.railMath.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
				collected.add(x1);
				collected.add(z1);
				collected.add(x3);
				collected.add(z3);
				collected.add(y1);
				collected.add(y2);
				if (flat != null) {
					collectedOtherSides.add(x2);
					collectedOtherSides.add(z2);
					collectedOtherSides.add(x4);
					collectedOtherSides.add(z4);
				}
			}, interval, -halfWidth, halfWidth);
			pieces = collected.toDoubleArray();
			otherSides = collectedOtherSides.toDoubleArray();
			final int count = pieces.length / 6;
			lightPositions = new long[count];
			lights = new int[count];
			farDrawn = new boolean[count];
			pieceCells = new Cell[count];

			final Vector start = rail.railMath.getPosition(0, false);
			final int farStep = RailLod.farStep(interval, false);
			final Long2ObjectOpenHashMap<Cell> cellsByKey = new Long2ObjectOpenHashMap<>();
			for (int i = 0; i < count; i++) {
				final double x1 = pieces[i * 6];
				final double z1 = pieces[i * 6 + 1];
				final double y1 = pieces[i * 6 + 4];
				final BlockPos blockPos = Init.newBlockPos(x1, y1 + LIGHT_REFERENCE_OFFSET, z1);
				lightPositions[i] = blockPos.asLong();
				lights[i] = light(clientWorld, blockPos);
				farDrawn[i] = farStep <= 1 || RailLod.drawsFarPiece(RailLod.pieceIndex(Math.hypot(x1 - start.x, z1 - start.z), interval), farStep);
				final long key = RailCells.key(x1, z1);
				Cell cell = cellsByKey.get(key);
				if (cell == null) {
					cell = new Cell(key);
					cellsByKey.put(key, cell);
					cells.add(cell);
				}
				cell.pieces.add(i);
				cell.minY = Math.min(cell.minY, y1);
				cell.maxY = Math.max(cell.maxY, y1);
				pieceCells[i] = cell;
			}
			for (final Cell cell : cells) {
				cell.originY = Math.floor(cell.minY);
			}
		}

		/** Queues the cells drawn from buffers this pass and lists them for the per-frame path to skip. */
		private RailCellSkip select(ClientWorld clientWorld) {
			skip.clear();
			drawnNear.clear();
			drawnFar.clear();
			boolean all = true;
			final double cameraX = cameraPosition.getXMapped();
			final double cameraZ = cameraPosition.getZMapped();
			for (final Cell cell : cells) {
				final double nearest = RailCells.nearest(cell.key, cameraX, cameraZ);
				final double farthest = RailCells.farthest(cell.key, cameraX, cameraZ);
				final int range = RailCells.range(nearest, farthest, renderDistance);
				if (range == RailCells.OUTSIDE) {
					continue;
				}
				final int variant = range == RailCells.INSIDE ? variant(nearest, farthest) : -1;
				if (variant < 0) {
					all = false;
					continue;
				}
				if (nearest >= ALWAYS_DRAWN_DISTANCE && !cell.inFront()) {
					// Every piece is past the always-drawn distance and behind the camera: the per-frame path draws none either
					skip.add(cell.key);
					continue;
				}
				if (!cell.ensure(this, variant, clientWorld)) {
					all = false;
					continue;
				}
				cell.lastDrawn[variant] = passMillis;
				(nearest < ALWAYS_DRAWN_DISTANCE ? drawnNear : drawnFar).add(cell);
				final RailMeshBuilder.Uploaded uploaded = cell.built[variant];
				if (uploaded != null && uploaded.model != null) {
					draws.add(new Draw(cell.originX, cell.originY, cell.originZ, uploaded.model));
					if (variant == MODEL) {
						drewModel = true;
					}
				}
				skip.add(cell.key);
			}
			return all ? RailCellSkip.ALL : skip;
		}

		/** What {@code RenderRails.renderRailLodPiece} draws for every piece of a cell at this tier; -1 when it is left per frame. */
		private int variant(double nearest, double farthest) {
			if (flat != null) {
				return FLAT;
			}
			final RailLod.Tier tier = RailCells.uniformTier(nearest, farthest, simpleChunks, farChunks, cheapShadowPass);
			if (tier == null) {
				return -1;
			}
			switch (tier) {
				case FULL:
					return MODEL;
				case SIMPLE:
					return tall ? MODEL : cacheFlat ? STRIP : -1;
				default:
					if (tall) {
						// A tall model stretched over several pieces is left per frame
						return RailLod.farStep(interval, true) == 1 ? MODEL : -1;
					}
					return cacheFlat ? FAR_STRIP : -1;
			}
		}

		private int cost(Cell cell, int variant) {
			return cell.pieces.size() * (variant == MODEL ? modelVertexCount : 8);
		}

		@Nullable
		private RailMeshBuilder.Uploaded build(Cell cell, int variant) {
			final RailMeshBuilder builder = new RailMeshBuilder();
			final Matrix4f matrix = new Matrix4f();
			final int farStep = RailLod.farStep(interval, false);
			for (int n = 0; n < cell.pieces.size(); n++) {
				final int i = cell.pieces.getInt(n);
				final double x1 = pieces[i * 6];
				final double z1 = pieces[i * 6 + 1];
				final double x3 = pieces[i * 6 + 2];
				final double z3 = pieces[i * 6 + 3];
				final double y1 = pieces[i * 6 + 4];
				final double y2 = pieces[i * 6 + 5];
				switch (variant) {
					case MODEL:
						modelMatrix(matrix, cell, x1, z1, x3, z3, y1, y2);
						builder.addModel(sourceMeshes, matrix, lights[i]);
						break;
					case FLAT:
						flat(builder, cell, i, x1, z1, x3, z3, y1, y2, flat.fullBright() ? GraphicsHolder.getDefaultLight() : lights[i]);
						break;
					case STRIP:
						strip(builder, cell, x1, z1, x3, z3, y1, y2, lights[i]);
						break;
					default:
						if (farDrawn[i]) {
							// This piece stands for the next farStep pieces: extended along its own direction
							strip(builder, cell, x1, z1, x1 + (x3 - x1) * farStep, z1 + (z3 - z1) * farStep, y1, y1 + (y2 - y1) * farStep, lights[i]);
						}
						break;
				}
			}
			return builder.upload();
		}

		/** The piece's transform in {@code RenderRails.renderRailStandard}, relative to the cell's origin. */
		private void modelMatrix(Matrix4f matrix, Cell cell, double x1, double z1, double x3, double z3, double y1, double y2) {
			final double differenceX = x3 - x1;
			final double differenceZ = z3 - z1;
			final double yaw = Math.atan2(differenceZ, differenceX);
			final double pitch = Math.atan2(y2 - y1, Math.sqrt(differenceX * differenceX + differenceZ * differenceZ));
			final float roll = (float) ((x1 * z1) % 10) / 100;
			matrix.translation((float) ((x1 + x3) / 2 - cell.originX), (float) ((y1 + y2) / 2 + modelYOffset - cell.originY), (float) ((z1 + z3) / 2 - cell.originZ))
					.rotateY((float) (Math.PI / 2 - yaw + (flip ? Math.PI : 0)))
					.rotateX((float) (Math.PI - pitch * (flip ? -1 : 1)))
					.rotateZ(roll * ((float) Math.PI / 180F));
		}

		/** The two quads {@code RenderRails.renderRailStandard} draws for each piece of a flat rail, relative to the cell's origin. */
		private void flat(RailMeshBuilder builder, Cell cell, int piece, double x1, double z1, double x3, double z3, double y1, double y2, int light) {
			final float ax = (float) (x1 - cell.originX), az = (float) (z1 - cell.originZ);
			final float bx = (float) (otherSides[piece * 4] - cell.originX), bz = (float) (otherSides[piece * 4 + 1] - cell.originZ);
			final float cx = (float) (x3 - cell.originX), cz = (float) (z3 - cell.originZ);
			final float dx = (float) (otherSides[piece * 4 + 2] - cell.originX), dz = (float) (otherSides[piece * 4 + 3] - cell.originZ);
			final float yStart = (float) (y1 + flat.yOffset() - cell.originY);
			final float yStartUp = (float) (y1 + flat.yOffset() + IGui.SMALL_OFFSET - cell.originY);
			final float yEnd = (float) (y2 + flat.yOffset() - cell.originY);
			final float yEndUp = (float) (y2 + flat.yOffset() + IGui.SMALL_OFFSET - cell.originY);
			final float textureOffset = (((int) (x1 + z1)) % 4) * 0.25F;
			final float v1 = 0.1875F + textureOffset;
			final float v2 = 0.3125F + textureOffset;
			final MaterialProperties material = flatMaterial(flat.texture(), flat.color());
			builder.addQuad(material, new float[]{ax, yStart, az, bx, yStartUp, bz, cx, yEnd, cz, dx, yEndUp, dz}, 0, v1, 1, v2, light);
			builder.addQuad(material, new float[]{bx, yStartUp, bz, ax, yStart, az, dx, yEndUp, dz, cx, yEnd, cz}, 0, v1, 1, v2, light);
		}

		/** The two quads of {@code RenderRails.renderRailLodStrip}, relative to the cell's origin. */
		private static void strip(RailMeshBuilder builder, Cell cell, double x1, double z1, double x3, double z3, double y1, double y2, int light) {
			final double differenceX = x3 - x1;
			final double differenceZ = z3 - z1;
			final double length = Math.hypot(differenceX, differenceZ);
			if (length < 1E-6) {
				return;
			}
			final double offsetX = -differenceZ / length;
			final double offsetZ = differenceX / length;
			final float ax = (float) (x1 - offsetX - cell.originX), az = (float) (z1 - offsetZ - cell.originZ);
			final float bx = (float) (x1 + offsetX - cell.originX), bz = (float) (z1 + offsetZ - cell.originZ);
			final float cx = (float) (x3 + offsetX - cell.originX), cz = (float) (z3 + offsetZ - cell.originZ);
			final float dx = (float) (x3 - offsetX - cell.originX), dz = (float) (z3 - offsetZ - cell.originZ);
			final float yStart = (float) (y1 + STRIP_Y_OFFSET - cell.originY);
			final float yStartUp = (float) (y1 + STRIP_Y_OFFSET + IGui.SMALL_OFFSET - cell.originY);
			final float yEnd = (float) (y2 + STRIP_Y_OFFSET - cell.originY);
			final float yEndUp = (float) (y2 + STRIP_Y_OFFSET + IGui.SMALL_OFFSET - cell.originY);
			final float textureOffset = (((int) (x1 + z1)) % 4) * 0.25F;
			final float v1 = 0.1875F + textureOffset;
			final float v2 = 0.3125F + textureOffset;
			final MaterialProperties material = flatMaterial(RAIL_TEXTURE, IGui.ARGB_WHITE);
			builder.addQuad(material, new float[]{ax, yStart, az, bx, yStartUp, bz, cx, yEnd, cz, dx, yEndUp, dz}, 0, v1, 1, v2, light);
			builder.addQuad(material, new float[]{bx, yStartUp, bz, ax, yStart, az, dx, yEndUp, dz, cx, yEnd, cz}, 0, v1, 1, v2, light);
		}

		/**
		 * Reads the light again at the pieces drawn from buffers this pass: all of those near the camera, and a few of the
		 * farther ones in turn. A cell with a changed light is rebuilt when next drawn.
		 */
		private void refreshLight(ClientWorld clientWorld) {
			for (final Cell cell : drawnNear) {
				readLight(clientWorld, cell);
			}
			farPieces.clear();
			for (final Cell cell : drawnFar) {
				for (int n = 0; n < cell.pieces.size(); n++) {
					farPieces.add(cell.pieces.getInt(n));
				}
			}
			final int count = Math.min(LIGHT_SAMPLES_PER_LAYER, farPieces.size());
			for (int n = 0; n < count; n++) {
				if (lightCursor >= farPieces.size()) {
					lightCursor = 0;
				}
				readLight(clientWorld, farPieces.getInt(lightCursor++));
			}
		}

		private void readLight(ClientWorld clientWorld, Cell cell) {
			for (int n = 0; n < cell.pieces.size(); n++) {
				readLight(clientWorld, cell.pieces.getInt(n));
			}
		}

		private void readLight(ClientWorld clientWorld, int piece) {
			final int light = light(clientWorld, BlockPos.fromLong(lightPositions[piece]));
			if (light != lights[piece]) {
				lights[piece] = light;
				pieceCells[piece].lightVersion++;
			}
		}

		/** Frees the variants of each cell not drawn for {@link #CELL_EVICT_MILLIS}, so a long rail keeps buffers only near the player. */
		private void evictCells() {
			for (final Cell cell : cells) {
				for (int variant = 0; variant < VARIANTS; variant++) {
					if (cell.hasBuilt[variant] && passMillis - cell.lastDrawn[variant] > CELL_EVICT_MILLIS) {
						cell.free(variant);
					}
				}
			}
		}

		/** Frees the buffers after the pass that may still draw them. */
		private void close() {
			for (final Cell cell : cells) {
				for (int variant = 0; variant < VARIANTS; variant++) {
					cell.free(variant);
				}
			}
		}
	}

	private static final class Cell {

		private final long key;
		private final double originX;
		private final double originZ;
		private double originY;
		private double minY = Double.POSITIVE_INFINITY;
		private double maxY = Double.NEGATIVE_INFINITY;
		private final IntArrayList pieces = new IntArrayList();
		private final RailMeshBuilder.Uploaded[] built = new RailMeshBuilder.Uploaded[VARIANTS];
		private final boolean[] hasBuilt = new boolean[VARIANTS];
		private final int[] builtLightVersion = new int[VARIANTS];
		/** When each variant was last drawn ({@link #passMillis}). */
		private final long[] lastDrawn = new long[VARIANTS];
		private int lightVersion;

		private Cell(long key) {
			this.key = key;
			originX = RailCells.minX(key);
			originZ = RailCells.minZ(key);
		}

		/**
		 * Whether any piece of the cell could be in front of the camera, by the test {@code RenderRails.renderWithinRenderDistance}
		 * uses. That test is linear in the position, so if no corner of the cell's box passes, no piece does.
		 */
		private boolean inFront() {
			for (int corner = 0; corner < 8; corner++) {
				final double x = originX + ((corner & 1) == 0 ? 0 : RailCells.SIZE);
				final double y = (corner & 2) == 0 ? minY : maxY;
				final double z = originZ + ((corner & 4) == 0 ? 0 : RailCells.SIZE);
				final Vector3d rotatedVector = new Vector3d(x, y, z).subtract(cameraPosition).rotateY((float) Math.toRadians(cameraYaw)).rotateX((float) Math.toRadians(cameraPitch));
				if (rotatedVector.getZMapped() > 0) {
					return true;
				}
			}
			return false;
		}

		/** Builds the variant if it is missing or its light is out of date and the pass has room; false when there is nothing to draw from yet. */
		private boolean ensure(Layer layer, int variant, ClientWorld clientWorld) {
			if (hasBuilt[variant] && builtLightVersion[variant] == lightVersion) {
				return true;
			}
			final int cost = layer.cost(this, variant);
			if (cost > buildBudget && buildBudget < BUILD_VERTEX_BUDGET) {
				// No room this pass: an out-of-date buffer is still drawn, a missing one waits
				return hasBuilt[variant];
			}
			buildBudget -= cost;
			if (!hasBuilt[variant]) {
				// A new or freed cell: its light may not have been read since it was last drawn
				layer.readLight(clientWorld, this);
			}
			final RailMeshBuilder.Uploaded uploaded = layer.build(this, variant);
			free(variant);
			built[variant] = uploaded;
			hasBuilt[variant] = true;
			builtLightVersion[variant] = lightVersion;
			return true;
		}

		/** Hands the variant's buffers to {@link #TO_CLOSE} once (closed after the pass that may still draw them). */
		private void free(int variant) {
			if (built[variant] != null) {
				TO_CLOSE.add(built[variant]);
				built[variant] = null;
			}
			hasBuilt[variant] = false;
		}
	}
}
