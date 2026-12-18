package org.mtr.aurelia.render.rail;

import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.render.ViewCulling;
import org.mtr.aurelia.road.fabric.client.compat.IrisCompat;
import org.mtr.core.data.Rail;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.render.batch.MaterialProperties;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.data.IGui;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;
import org.mtr.mod.render.RailLod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The far rail pass ({@code RenderRails.renderFarRails}: flat quads past Minecraft's render distance) drawn from vertex
 * buffers instead of piece by piece every frame. The far view is split into 128 by 128 block areas; each area's buffer holds
 * the quads of every far rail starting in it, so the whole far view takes a few hundred draw calls at most.
 * <p>
 * An area is drawn from its buffer only when the per-frame path would draw every piece in it, with the same light:
 * <ul>
 *   <li>the whole area is inside the far band (past Minecraft's distance less the overlap, up to the rail view distance),</li>
 *   <li>the whole area is in front of the camera, by the per-frame path's own test,</li>
 *   <li>the whole area is past every chunk the client can have loaded, so every piece takes the camera's light.</li>
 * </ul>
 * Areas where no piece is drawn are skipped; the rest stay on the per-frame path, which leaves out the areas listed in
 * {@link Frame}. An area is rebuilt when the rails in it, their spacing or the camera's light change, and is drawn per
 * frame until it is. Left per frame: rails while a rail-related item is held (they are coloured), shader packs, and
 * {@link RailDrawSettings}' per-frame switch. Render thread only.
 */
public final class FarRailDrawCache {

	public static final int SIZE = 128;
	/** Distances are compared a little wide, so rounding never puts one piece on the wrong side of a boundary. */
	private static final double MARGIN = 1E-3;
	/** Chunks the client can keep past its render distance (Minecraft keeps render distance + 3) plus the camera's own chunk. */
	private static final int LOADED_CHUNK_MARGIN = 4;
	/** Vertices built in one frame at most (the first build of a frame always goes ahead); areas over it wait, drawn per frame. */
	private static final int BUILD_VERTEX_BUDGET = 60_000;
	private static final long AREA_EVICT_MILLIS = 5000;
	private static final long RAIL_EVICT_MILLIS = 20_000;
	private static final long EVICT_CHECK_MILLIS = 1000;

	private static final int EMPTY = 0;
	private static final int CACHED = 1;
	private static final int PER_FRAME = 2;

	private static final Map<String, RailPieces> RAILS = new HashMap<>();
	private static final Long2ObjectOpenHashMap<Area> AREAS = new Long2ObjectOpenHashMap<>();
	private static final Map<Identifier, MaterialProperties> MATERIALS = new HashMap<>();
	private static final List<RailMeshBuilder.Uploaded> TO_CLOSE = new ArrayList<>();
	@Nullable
	private static Object world;
	private static boolean failed;
	private static long serial;
	private static long passMillis;
	private static long lastEvictMillis;

	// This frame's view
	private static double cameraX;
	private static double cameraZ;
	private static double forwardX;
	private static double forwardZ;
	private static double nearDistance;
	private static double farDistance;
	private static double unloadedDistance;
	private static int cameraLight;
	@Nullable
	private static Frame frame;
	private static final List<Area> cachedAreas = new ArrayList<>();

	private FarRailDrawCache() {
	}

	/**
	 * The look of one far rail: the same width, texture, vertical offset and texture coordinates the per-frame path uses.
	 * {@code yOffset} already includes the far pass's own small offset.
	 */
	public record Strip(Identifier texture, float halfWidth, double yOffset, float u1, float v1, float u2, float v2, boolean scrollV) {
	}

	/**
	 * Start of the far pass, before any rail is offered. Returns false when every far rail is drawn per frame this frame.
	 *
	 * @param nearDistance pieces this far or nearer are left to the normal pass
	 * @param farDistance  pieces farther than this are not drawn
	 */
	public static boolean begin(ClientWorld clientWorld, Vector3d cameraPosition, double newForwardX, double newForwardZ, int minecraftChunks, double newNearDistance, double newFarDistance, int newCameraLight) {
		frame = null;
		if (failed || RailDrawSettings.perFrame() || !OptimizedRenderer.hasOptimizedRendering() || IrisCompat.shaderPackInUse()) {
			freeAllIfUsed();
			return false;
		}
		try {
			if (world != clientWorld.data) {
				clear();
				world = clientWorld.data;
			}
			passMillis = System.currentTimeMillis();
			if (passMillis - lastEvictMillis >= EVICT_CHECK_MILLIS) {
				lastEvictMillis = passMillis;
				evict();
			}
			// The last frame has drawn: what it replaced can go now
			closePending();
			cameraX = cameraPosition.getXMapped();
			cameraZ = cameraPosition.getZMapped();
			forwardX = newForwardX;
			forwardZ = newForwardZ;
			nearDistance = Math.max(0, newNearDistance);
			farDistance = newFarDistance;
			// Chunks load in a square around the player; the camera can be a few blocks from the player in third person
			unloadedDistance = (minecraftChunks + LOADED_CHUNK_MARGIN) * 16 * Math.sqrt(2) + 16;
			cameraLight = newCameraLight;
			cachedAreas.clear();
			frame = new Frame();
			return true;
		} catch (RuntimeException e) {
			fail(e);
			return false;
		}
	}

	/** A far rail the per-frame path would draw this frame, with its look and piece spacing. */
	public static void offer(Rail rail, double interval, Strip strip) {
		final Frame currentFrame = frame;
		if (currentFrame == null) {
			return;
		}
		try {
			final String hexId = rail.getHexId();
			RailPieces railPieces = RAILS.get(hexId);
			if (railPieces == null || railPieces.interval != interval || !railPieces.strip.equals(strip) || railPieces.rail != rail && RailDrawCache.signature(rail.railMath) != railPieces.signature) {
				railPieces = new RailPieces(rail, interval, strip);
				RAILS.put(hexId, railPieces);
			} else {
				// Client data replaces rail objects on every sync; the shape is the same
				railPieces.rail = rail;
			}
			railPieces.lastUsed = passMillis;
			currentFrame.rails.put(hexId, railPieces);
			for (int i = 0; i < railPieces.areaKeys.size(); i++) {
				final Area area = area(railPieces.areaKeys.getLong(i));
				if (area.status == CACHED) {
					area.contributions.add(railPieces);
				}
			}
		} catch (RuntimeException e) {
			fail(e);
		}
	}

	/**
	 * After every far rail is offered: builds the areas that are missing or out of date (within a vertex budget), queues the
	 * areas drawn from buffers, and returns what the per-frame path must leave out. Null when it draws everything.
	 */
	@Nullable
	public static Frame finish() {
		final Frame currentFrame = frame;
		frame = null;
		if (currentFrame == null) {
			return null;
		}
		try {
			final List<Draw> draws = new ArrayList<>();
			int buildBudget = BUILD_VERTEX_BUDGET;
			for (final Area area : cachedAreas) {
				final long contentHash = area.contentHash();
				if (!area.hasBuilt || area.builtHash != contentHash || area.builtLight != cameraLight) {
					final int cost = area.cost();
					if (cost > buildBudget && buildBudget < BUILD_VERTEX_BUDGET) {
						// No room this frame: the per-frame path draws it
						continue;
					}
					buildBudget -= cost;
					area.build(contentHash);
				}
				area.lastDrawn = passMillis;
				currentFrame.skippedAreas.add(area.key);
				// Kept and left out of the per-frame path, but not drawn while it is wholly outside the view
				if (area.built != null && area.built.model != null && !area.offScreen()) {
					draws.add(new Draw(area.originX, area.originY, area.originZ, area.built.model));
				}
			}
			if (!draws.isEmpty()) {
				MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> draw(graphicsHolder, offset, draws));
			}
			return currentFrame;
		} catch (RuntimeException e) {
			fail(e);
			return null;
		}
	}

	/** Frees every buffer while no world is loaded (see {@link RailDrawCache#register}) or while the cache is off. */
	static void freeAllIfUsed() {
		if (!AREAS.isEmpty() || !RAILS.isEmpty() || !TO_CLOSE.isEmpty()) {
			freeAll();
		}
	}

	private static void freeAll() {
		frame = null;
		try {
			clear();
		} finally {
			closePending();
		}
	}

	public static long areaKey(double x, double z) {
		return RailCells.pack(Math.floorDiv((long) Math.floor(x), SIZE), Math.floorDiv((long) Math.floor(z), SIZE));
	}

	/** The area's status this frame, worked out the first time it is asked for. */
	private static Area area(long key) {
		Area area = AREAS.get(key);
		if (area == null) {
			area = new Area(key);
			AREAS.put(key, area);
		}
		if (area.statusFrame != frame) {
			area.statusMillis = passMillis;
			area.statusFrame = frame;
			area.contributions.clear();
			area.status = status(area);
			if (area.status == EMPTY && frame != null) {
				frame.skippedAreas.add(key);
			} else if (area.status == CACHED) {
				cachedAreas.add(area);
			}
		}
		return area;
	}

	private static int status(Area area) {
		final double minX = area.originX;
		final double minZ = area.originZ;
		final double nearest = RailLod.boxDistance(cameraX, cameraZ, minX, minZ, minX + SIZE, minZ + SIZE);
		final double farthest = RailLod.farthestBoxDistance(cameraX, cameraZ, minX, minZ, minX + SIZE, minZ + SIZE);
		// The per-frame path draws a piece when its start is farther than nearDistance, at most farDistance away and in front
		if (nearest - MARGIN > farDistance || farthest + MARGIN <= nearDistance) {
			return EMPTY;
		}
		// The front test is linear in the position, so the corners bound every piece in the area
		double minFront = Double.POSITIVE_INFINITY;
		double maxFront = Double.NEGATIVE_INFINITY;
		for (int corner = 0; corner < 4; corner++) {
			final double front = (minX + ((corner & 1) == 0 ? 0 : SIZE) - cameraX) * forwardX + (minZ + ((corner & 2) == 0 ? 0 : SIZE) - cameraZ) * forwardZ;
			minFront = Math.min(minFront, front);
			maxFront = Math.max(maxFront, front);
		}
		if (maxFront + MARGIN <= 0) {
			return EMPTY;
		}
		final boolean wholeAreaDrawn = nearest - MARGIN > nearDistance && farthest + MARGIN <= farDistance && minFront - MARGIN > 0;
		return wholeAreaDrawn && nearest - MARGIN > unloadedDistance ? CACHED : PER_FRAME;
	}

	private static MaterialProperties material(Identifier texture) {
		// The same render state as RenderLayer.getEntityCutout, which the per-frame quads use (MoreRenderLayers.getExterior)
		return MATERIALS.computeIfAbsent(texture, newTexture -> new MaterialProperties(OptimizedModel.ShaderType.CUTOUT, newTexture, null));
	}

	private static void draw(GraphicsHolder graphicsHolder, Vector3d offset, List<Draw> draws) {
		for (final Draw draw : draws) {
			graphicsHolder.push();
			graphicsHolder.translate(draw.x() - offset.getXMapped(), draw.y() - offset.getYMapped(), draw.z() - offset.getZMapped());
			// The light passed here is ignored: each vertex carries its own
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(draw.model(), graphicsHolder, GraphicsHolder.getDefaultLight());
			graphicsHolder.pop();
		}
	}

	private static void evict() {
		final Iterator<Area> areas = AREAS.values().iterator();
		while (areas.hasNext()) {
			final Area area = areas.next();
			if (passMillis - area.lastDrawn > AREA_EVICT_MILLIS) {
				area.free();
				if (passMillis - area.statusMillis > AREA_EVICT_MILLIS) {
					areas.remove();
				}
			}
		}
		RAILS.values().removeIf(railPieces -> passMillis - railPieces.lastUsed > RAIL_EVICT_MILLIS);
	}

	private static void clear() {
		for (final Area area : AREAS.values()) {
			area.free();
		}
		AREAS.clear();
		RAILS.clear();
		cachedAreas.clear();
		world = null;
	}

	private static void closePending() {
		try {
			RailMeshBuilder.closeAll(TO_CLOSE);
		} finally {
			TO_CLOSE.clear();
		}
	}

	private static void fail(RuntimeException e) {
		failed = true;
		frame = null;
		AureliaClient.LOGGER.error("[ATR] Drawing far rails from vertex buffers failed; far rails are drawn every frame for the rest of this session", e);
	}

	private static long mix(long value) {
		// SplitMix64's finaliser: spreads each serial over all bits, so the sum of a few of them rarely repeats
		long z = value + 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** What the per-frame path leaves out this frame. Read when the queued per-frame drawing runs, later in the frame. */
	public static final class Frame {

		private final LongOpenHashSet skippedAreas = new LongOpenHashSet();
		private final Map<String, RailPieces> rails = new HashMap<>();

		private Frame() {
		}

		/** Whether the piece starting at this point is drawn here, or not drawn at all. */
		public boolean skips(double x1, double z1) {
			return skippedAreas.contains(areaKey(x1, z1));
		}

		/** Whether the per-frame path has nothing left to draw for this rail. */
		public boolean skipsAll(Rail rail) {
			final RailPieces railPieces = rails.get(rail.getHexId());
			if (railPieces == null) {
				return false;
			}
			for (int i = 0; i < railPieces.areaKeys.size(); i++) {
				if (!skippedAreas.contains(railPieces.areaKeys.getLong(i))) {
					return false;
				}
			}
			return true;
		}
	}

	private record Draw(double x, double y, double z, OptimizedModel model) {
	}

	/** One far rail's pieces at one spacing, as {@code RailMath.render} gives them to the per-frame path. */
	private static final class RailPieces {

		private final long id = serial++;
		private Rail rail;
		private final long signature;
		private final double interval;
		private final Strip strip;
		/** x1, z1, x2, z2, x3, z3, x4, z4, y1, y2 of each piece. */
		private final double[] pieces;
		private final long[] pieceAreas;
		private final LongArrayList areaKeys = new LongArrayList();
		private long lastUsed;

		private RailPieces(Rail rail, double interval, Strip strip) {
			this.rail = rail;
			signature = RailDrawCache.signature(rail.railMath);
			this.interval = interval;
			this.strip = strip;
			final DoubleArrayList collected = new DoubleArrayList();
			// The same call as RenderRails.renderFarRailPieces makes, so the pieces are the same
			rail.railMath.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
				collected.add(x1);
				collected.add(z1);
				collected.add(x2);
				collected.add(z2);
				collected.add(x3);
				collected.add(z3);
				collected.add(x4);
				collected.add(z4);
				collected.add(y1);
				collected.add(y2);
			}, interval, -strip.halfWidth(), strip.halfWidth());
			pieces = collected.toDoubleArray();
			pieceAreas = new long[pieces.length / 10];
			final LongOpenHashSet seen = new LongOpenHashSet();
			for (int i = 0; i < pieceAreas.length; i++) {
				pieceAreas[i] = areaKey(pieces[i * 10], pieces[i * 10 + 1]);
				if (seen.add(pieceAreas[i])) {
					areaKeys.add(pieceAreas[i]);
				}
			}
		}

		private int piecesIn(long areaKey) {
			int count = 0;
			for (final long pieceArea : pieceAreas) {
				if (pieceArea == areaKey) {
					count++;
				}
			}
			return count;
		}

		/** The two quads {@code RenderRails.renderFarRailPieces} draws for each piece in the area, relative to its origin. */
		private void addQuads(RailMeshBuilder builder, Area area, int light) {
			final MaterialProperties materialProperties = material(strip.texture());
			for (int i = 0; i < pieceAreas.length; i++) {
				if (pieceAreas[i] != area.key) {
					continue;
				}
				final int index = i * 10;
				final double x1 = pieces[index];
				final double z1 = pieces[index + 1];
				final float textureOffset = strip.scrollV() ? Math.floorMod((int) (x1 + z1), 4) * 0.25F : 0;
				final float vStart = strip.v1() + textureOffset;
				final float vEnd = strip.v2() + textureOffset;
				final double yStart = pieces[index + 8] + strip.yOffset();
				final double yEnd = pieces[index + 9] + strip.yOffset();
				final float ax = (float) (x1 - area.originX), az = (float) (z1 - area.originZ);
				final float bx = (float) (pieces[index + 2] - area.originX), bz = (float) (pieces[index + 3] - area.originZ);
				final float cx = (float) (pieces[index + 4] - area.originX), cz = (float) (pieces[index + 5] - area.originZ);
				final float dx = (float) (pieces[index + 6] - area.originX), dz = (float) (pieces[index + 7] - area.originZ);
				final float yA = (float) (yStart - area.originY);
				final float yB = (float) (yStart + IGui.SMALL_OFFSET - area.originY);
				final float yC = (float) (yEnd - area.originY);
				final float yD = (float) (yEnd + IGui.SMALL_OFFSET - area.originY);
				builder.addQuad(materialProperties, new float[]{ax, yA, az, bx, yB, bz, cx, yC, cz, dx, yD, dz}, strip.u1(), vStart, strip.u2(), vEnd, light);
				builder.addQuad(materialProperties, new float[]{bx, yB, bz, ax, yA, az, dx, yD, dz, cx, yC, cz}, strip.u1(), vStart, strip.u2(), vEnd, light);
			}
		}

		/** Grows {@code box} ({@code minX, minY, minZ, maxX, maxY, maxZ}) to hold every piece in the area. */
		private void extendBox(long areaKey, double[] box) {
			for (int i = 0; i < pieceAreas.length; i++) {
				if (pieceAreas[i] != areaKey) {
					continue;
				}
				final int index = i * 10;
				for (int corner = 0; corner < 4; corner++) {
					box[0] = Math.min(box[0], pieces[index + corner * 2]);
					box[2] = Math.min(box[2], pieces[index + corner * 2 + 1]);
					box[3] = Math.max(box[3], pieces[index + corner * 2]);
					box[5] = Math.max(box[5], pieces[index + corner * 2 + 1]);
				}
				final double yLow = Math.min(pieces[index + 8], pieces[index + 9]) + strip.yOffset();
				final double yHigh = Math.max(pieces[index + 8], pieces[index + 9]) + strip.yOffset() + IGui.SMALL_OFFSET;
				box[1] = Math.min(box[1], yLow);
				box[4] = Math.max(box[4], yHigh);
			}
		}

		private double lowestY(long areaKey) {
			double lowest = Double.POSITIVE_INFINITY;
			for (int i = 0; i < pieceAreas.length; i++) {
				if (pieceAreas[i] == areaKey) {
					lowest = Math.min(lowest, pieces[i * 10 + 8]);
				}
			}
			return lowest;
		}
	}

	/** One 128 by 128 block area of the far view. */
	private static final class Area {

		private final long key;
		private final double originX;
		private final double originZ;
		private double originY;
		/** The far rails with pieces starting here this frame, when the area is drawn from its buffer. */
		private final List<RailPieces> contributions = new ArrayList<>();
		private int status;
		private long statusMillis;
		@Nullable
		private Frame statusFrame;
		@Nullable
		private RailMeshBuilder.Uploaded built;
		private boolean hasBuilt;
		private long builtHash;
		private int builtLight;
		/** The built quads' box in world coordinates: {@code minX, minY, minZ, maxX, maxY, maxZ}. */
		private final double[] builtBox = new double[6];
		private long lastDrawn;

		private Area(long key) {
			this.key = key;
			originX = (double) RailCells.cellX(key) * SIZE;
			originZ = (double) RailCells.cellZ(key) * SIZE;
		}

		/** Changes when a rail starts or stops contributing, or a contributing rail changes shape, look or spacing. */
		private long contentHash() {
			long sum = contributions.size();
			long xor = 0;
			for (final RailPieces railPieces : contributions) {
				final long mixed = mix(railPieces.id);
				sum += mixed;
				xor ^= mixed;
			}
			return sum * 31 + xor;
		}

		private int cost() {
			int pieceCount = 0;
			for (final RailPieces railPieces : contributions) {
				pieceCount += railPieces.piecesIn(key);
			}
			return pieceCount * 8;
		}

		private void build(long contentHash) {
			double lowest = Double.POSITIVE_INFINITY;
			for (final RailPieces railPieces : contributions) {
				lowest = Math.min(lowest, railPieces.lowestY(key));
			}
			originY = Double.isFinite(lowest) ? Math.floor(lowest) : 0;
			final RailMeshBuilder builder = new RailMeshBuilder();
			builtBox[0] = builtBox[1] = builtBox[2] = Double.POSITIVE_INFINITY;
			builtBox[3] = builtBox[4] = builtBox[5] = Double.NEGATIVE_INFINITY;
			for (final RailPieces railPieces : contributions) {
				railPieces.addQuads(builder, this, cameraLight);
				railPieces.extendBox(key, builtBox);
			}
			final RailMeshBuilder.Uploaded uploaded = builder.upload();
			free();
			built = uploaded;
			hasBuilt = true;
			builtHash = contentHash;
			builtLight = cameraLight;
		}

		private boolean offScreen() {
			return ViewCulling.railOffScreen(builtBox[0], builtBox[1], builtBox[2], builtBox[3], builtBox[4], builtBox[5]);
		}

		/** Hands the buffers to {@link #TO_CLOSE} (closed after the frame that may still draw them). */
		private void free() {
			if (built != null) {
				TO_CLOSE.add(built);
				built = null;
			}
			hasBuilt = false;
		}
	}
}
