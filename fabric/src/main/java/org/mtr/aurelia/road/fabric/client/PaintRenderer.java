/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.client;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.mtr.aurelia.road.fabric.StratosMod;
import org.mtr.aurelia.road.fabric.block.LayeredBlock;
import org.mtr.aurelia.road.fabric.block.StratosBlocks;
import org.mtr.aurelia.road.fabric.paint.PaintLines;
import org.mtr.aurelia.road.fabric.paint.PaintPacket;
import org.mtr.aurelia.road.road.line.PaintWear;
import org.mtr.aurelia.road.road.line.LineKind;
import org.mtr.aurelia.road.road.line.LineTop;
import org.mtr.aurelia.road.road.line.RoadGlyph;

/**
 * Draws road paint ({@link PaintLines}) as MTR draws its rails: from data, over the world's blocks, with no block states.
 * <ul>
 *   <li>The server sends the paint of the player's dimension ({@code PaintSync}); it is kept by chunk section.</li>
 *   <li>Each section's paint is one vertex buffer, built from core's {@link LineTop} paint pieces on top of the asphalt
 *       below, with the world's light. A section is rebuilt when its paint changes, and every few seconds while it is
 *       near, so a broken or raised block and a new torch show; a few sections a frame at most.</li>
 *   <li>Paint shows only on Stratos asphalt: where the block is something else now, nothing is drawn.</li>
 *   <li>Road markings ({@link RoadGlyph}) are drawn here too: a zebra's stripe as a line's paint along its chord, a box
 *       junction's hatching and red bus lane surfacing as a texture laid by the world's grid, and a word or arrow as its
 *       picture, one block's share of it per cell, turned to the way traffic reads it.</li>
 * </ul>
 */
public final class PaintRenderer {
    /** How far above the asphalt the paint lies: enough not to flicker, too little to see. */
    private static final float LIFT = 1 / 512F;
    /** Sections rebuilt a frame at most. */
    private static final int BUILDS_PER_FRAME = 4;
    /** A near section is rebuilt when its mesh is older than this (ticks). */
    private static final long REFRESH_TICKS = 60;
    /** Within this many blocks of the camera, a section counts as near. */
    private static final double NEAR = 48;

    private static final Long2ObjectOpenHashMap<Section> SECTIONS = new Long2ObjectOpenHashMap<>();
    private static final Map<LineKind, List<LineTop.Piece>[]> PIECES = new EnumMap<>(LineKind.class);
    /** A zebra stripe's paint pieces by chord, worked out once. */
    @SuppressWarnings("unchecked")
    private static final List<LineTop.Piece>[] ZEBRA = new List[org.mtr.aurelia.road.road.line.LineChords.COUNT];
    /** A box junction's yellow edge line, in blocks: as wide as a lane line's paint. */
    private static final float BOX_EDGE = 0.15F;
    /** One builder for every section, render thread only: a builder's memory is native and never given back. */
    private static final BufferBuilder BUILDER = new BufferBuilder(1 << 16);

    /** How worn the paint is drawn, 0 (as painted) to 1 ({@link PaintWear}); the hub's Settings choose it. */
    private static float wear = 0.4F;

    /** The paint's wear (0..1). */
    public static float wear() {
        return wear;
    }

    /** Draws the paint {@code value} worn (0..1), rebuilding what is drawn already. */
    public static void setWear(float value) {
        float clamped = StrictMath.max(0, StrictMath.min(1, value));
        if (clamped != wear) {
            wear = clamped;
            SECTIONS.values().forEach(section -> section.dirty = true);
        }
    }

    private PaintRenderer() {
    }

    /** Called once, from the client initialiser. */
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PaintPacket.TYPE, (packet, player, sender) -> receive(packet));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PaintRenderer::clear));
        WorldRenderEvents.BEFORE_ENTITIES.register(PaintRenderer::render);
    }

    private static void receive(PaintPacket packet) {
        if (packet.reset()) {
            clear();
        }
        for (int i = 0; i < packet.positions().length; i++) {
            long position = packet.positions()[i];
            int value = packet.values()[i];
            long key = ChunkSectionPos.fromBlockPos(position);
            Section section = SECTIONS.get(key);
            if (value == 0 || !PaintLines.valid(value)) {
                if (section != null) {
                    section.cells.remove(position);
                    section.dirty = true;
                }
                continue;
            }
            if (section == null) {
                section = new Section(key);
                SECTIONS.put(key, section);
            }
            section.cells.put(position, value);
            section.dirty = true;
        }
    }

    private static void clear() {
        SECTIONS.values().forEach(Section::close);
        SECTIONS.clear();
    }

    private static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = context.world();
        Frustum frustum = context.frustum();
        if (SECTIONS.isEmpty() || world == null || frustum == null || context.camera() == null) {
            return;
        }
        Vec3d camera = context.camera().getPos();
        double reach = client.options.getClampedViewDistance() * 16.0 + 16;
        long now = world.getTime();
        int builds = BUILDS_PER_FRAME;
        var iterator = SECTIONS.long2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Section section = iterator.next().getValue();
            if (section.cells.isEmpty()) {
                section.close();
                iterator.remove();
                continue;
            }
            double distance = section.distance(camera);
            if (builds > 0 && distance <= reach
                    && (section.dirty || distance <= NEAR && now - section.builtAt > REFRESH_TICKS) && frustum.isVisible(section.bounds)) {
                section.build(world, now);
                builds--;
            }
        }
        Matrix4f base = context.matrixStack().peek().getPositionMatrix();
        Matrix4f projection = context.projectionMatrix();
        RenderLayer layer = RenderLayer.getCutout();
        layer.startDrawing();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        try {
            ShaderProgram shader = RenderSystem.getShader();
            if (shader == null) {
                return;
            }
            if (shader.chunkOffset != null) {
                shader.chunkOffset.set(0F, 0F, 0F);
            }
            for (Section section : SECTIONS.values()) {
                if (section.buffer == null || section.distance(camera) > reach || !frustum.isVisible(section.bounds)) {
                    continue;
                }
                section.buffer.bind();
                section.buffer.draw(new Matrix4f(base).translate((float) (section.minX - camera.x), (float) (section.minY - camera.y),
                        (float) (section.minZ - camera.z)), projection, shader);
            }
            VertexBuffer.unbind();
        } finally {
            RenderSystem.polygonOffset(0, 0);
            RenderSystem.disablePolygonOffset();
            layer.endDrawing();
        }
    }

    /** The paint pieces of {@code kind} along {@code chord}, worked out once. */
    @SuppressWarnings("unchecked")
    private static List<LineTop.Piece> pieces(LineKind kind, int chord) {
        List<LineTop.Piece>[] byChord = PIECES.computeIfAbsent(kind, k -> new List[org.mtr.aurelia.road.road.line.LineChords.COUNT]);
        List<LineTop.Piece> pieces = byChord[chord];
        if (pieces == null) {
            pieces = LineTop.pieces(kind, chord).stream().filter(LineTop.Piece::paint).toList();
            byChord[chord] = pieces;
        }
        return pieces;
    }

    /** A zebra stripe's paint pieces along {@code chord}. */
    private static List<LineTop.Piece> zebra(int chord) {
        List<LineTop.Piece> pieces = ZEBRA[chord];
        if (pieces == null) {
            pieces = LineTop.pieces(List.of(new LineKind.Stripe(0, RoadGlyph.STRIPE_WIDTH)), chord).stream().filter(LineTop.Piece::paint).toList();
            ZEBRA[chord] = pieces;
        }
        return pieces;
    }

    private static Sprite sprite(LineKind kind) {
        return sprite("paint_" + kind.paint());
    }

    private static Sprite sprite(String name) {
        return MinecraftClient.getInstance().getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).apply(new Identifier(StratosMod.MOD_ID, "block/" + name));
    }

    /**
     * Where a word's picture is at block corner ({@code bx}, {@code bz}) of cell {@code cell}, read by traffic heading
     * {@code facing} ({@link RoadGlyph#FACINGS}): {u, v} across the whole picture, 0 to 1, its top the far end.
     */
    static float[] wordUv(RoadGlyph glyph, int cell, int facing, float bx, float bz) {
        float tu;
        float tv;
        switch (facing) {
            case 0 -> { // south: the reader's right is west
                tu = 1 - bx;
                tv = 1 - bz;
            }
            case 1 -> { // west: the reader's right is north
                tu = 1 - bz;
                tv = bx;
            }
            case 2 -> { // north: the reader's right is east
                tu = bx;
                tv = bz;
            }
            default -> { // east: the reader's right is south
                tu = bz;
                tv = 1 - bx;
            }
        }
        int column = cell % glyph.across();
        int row = cell / glyph.across();
        return new float[]{(column + tu) / glyph.across(), (glyph.along() - 1 - row + tv) / glyph.along()};
    }

    /** One chunk section's paint and its mesh. */
    private static final class Section {
        private final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        private final int minX;
        private final int minY;
        private final int minZ;
        private final Box bounds;
        private VertexBuffer buffer;
        private boolean dirty = true;
        private long builtAt;

        private Section(long key) {
            this.minX = ChunkSectionPos.unpackX(key) << 4;
            this.minY = ChunkSectionPos.unpackY(key) << 4;
            this.minZ = ChunkSectionPos.unpackZ(key) << 4;
            this.bounds = new Box(this.minX, this.minY, this.minZ, this.minX + 16, this.minY + 17, this.minZ + 16);
        }

        private double distance(Vec3d camera) {
            double dx = this.minX + 8 - camera.x;
            double dy = this.minY + 8 - camera.y;
            double dz = this.minZ + 8 - camera.z;
            return StrictMath.sqrt(dx * dx + dy * dy + dz * dz);
        }

        private void build(ClientWorld world, long now) {
            this.dirty = false;
            this.builtAt = now;
            BufferBuilder builder = BUILDER;
            float wear = PaintRenderer.wear;
            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (Long2IntMap.Entry entry : this.cells.long2IntEntrySet()) {
                pos.set(entry.getLongKey());
                if (!world.isChunkLoaded(pos)) {
                    this.builtAt = 0; // try again soon
                    continue;
                }
                BlockState state = world.getBlockState(pos);
                if (!state.isOf(StratosBlocks.ASPHALT)) {
                    continue;
                }
                int value = entry.getIntValue();
                int layers = state.get(LayeredBlock.LAYERS);
                int light = WorldRenderer.getLightmapCoordinates(world, layers == 8 ? pos.up() : pos);
                float ox = pos.getX() - this.minX;
                float oz = pos.getZ() - this.minZ;
                float y = pos.getY() - this.minY + layers / 8F + LIFT;
                if (RoadGlyph.isGlyph(value)) {
                    RoadGlyph.of(value, layers).ifPresent(paint -> glyph(builder, paint, pos, ox, y, oz, light, wear));
                    continue;
                }
                LineKind kind = PaintLines.kind(value);
                fan(builder, pieces(kind, PaintLines.chord(value)), sprite(kind), pos, ox, y, oz, light, wear);
            }
            if (!builder.isBuilding()) { // nothing drawn
                close();
                return;
            }
            BufferBuilder.BuiltBuffer built = builder.end();
            if (this.buffer == null) {
                this.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            this.buffer.bind();
            this.buffer.upload(built);
            VertexBuffer.unbind();
        }

        /** A road marking's paint on one block. */
        private static void glyph(BufferBuilder builder, RoadGlyph.Paint paint, BlockPos pos, float ox, float y, float oz, int light, float wear) {
            RoadGlyph glyph = paint.glyph();
            switch (glyph.shape()) {
                case STRIPE -> fan(builder, zebra(paint.part()), sprite("paint_white"), pos, ox, y, oz, light, wear);
                case TILE -> {
                    // Laid by the world's grid: this block's share of an across-by-along repeat of the texture.
                    Sprite sprite = sprite(glyph.id());
                    float u0 = (float) StrictMath.floorMod(pos.getX(), glyph.across()) / glyph.across();
                    float v0 = (float) StrictMath.floorMod(pos.getZ(), glyph.along()) / glyph.along();
                    float du = 1F / glyph.across();
                    float dv = 1F / glyph.along();
                    quad(builder, sprite, pos, ox, y, oz, light, wear, 0, 0, 1, 1, (bx, bz) -> new float[]{u0 + bx * du, v0 + bz * dv});
                    int edges = paint.part();
                    if (edges != 0) {
                        Sprite yellow = sprite("paint_yellow");
                        float lifted = y + LIFT;
                        float w = BOX_EDGE;
                        if ((edges & 1) != 0) {
                            quad(builder, yellow, pos, ox, lifted, oz, light, wear, 0, 0, 1, w, (bx, bz) -> new float[]{bx, bz});
                        }
                        if ((edges & 2) != 0) {
                            quad(builder, yellow, pos, ox, lifted, oz, light, wear, 1 - w, 0, 1, 1, (bx, bz) -> new float[]{bx, bz});
                        }
                        if ((edges & 4) != 0) {
                            quad(builder, yellow, pos, ox, lifted, oz, light, wear, 0, 1 - w, 1, 1, (bx, bz) -> new float[]{bx, bz});
                        }
                        if ((edges & 8) != 0) {
                            quad(builder, yellow, pos, ox, lifted, oz, light, wear, 0, 0, w, 1, (bx, bz) -> new float[]{bx, bz});
                        }
                    }
                }
                case WORD -> {
                    float top = y;
                    if (paint.red()) {
                        Sprite red = sprite(RoadGlyph.BUS_LANE_RED.id());
                        quad(builder, red, pos, ox, y, oz, light, wear, 0, 0, 1, 1, (bx, bz) -> new float[]{bx, bz});
                        top = y + LIFT;
                    }
                    Sprite sprite = sprite(glyph.id());
                    int cell = paint.part();
                    int facing = paint.facing();
                    quad(builder, sprite, pos, ox, top, oz, light, wear, 0, 0, 1, 1, (bx, bz) -> wordUv(glyph, cell, facing, bx, bz));
                }
            }
        }

        /** One flat quad over block square [x0, x1] by [z0, z1], its texture at {@code uv} of each corner (0..1 of the sprite). */
        private static void quad(BufferBuilder builder, Sprite sprite, BlockPos pos, float ox, float y, float oz, int light, float wear, float x0, float z0,
                float x1, float z1, Uv uv) {
            float[][] corners = {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}};
            for (float[] corner : corners) {
                float[] at = uv.at(corner[0], corner[1]);
                float shade = PaintWear.brightness(pos.getX() + corner[0], pos.getZ() + corner[1], wear);
                start(builder);
                builder.vertex(ox + corner[0], y, oz + corner[1], shade, shade, shade, 1, org.mtr.atr.compat.ClientCompat.spriteU(sprite, at[0]), org.mtr.atr.compat.ClientCompat.spriteV(sprite, at[1]),
                        OverlayTexture.DEFAULT_UV, light, 0, 1, 0);
            }
        }

        /** Begins the section's mesh at its first vertex. */
        private static void start(BufferBuilder builder) {
            if (!builder.isBuilding()) {
                builder.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            }
        }

        private interface Uv {
            float[] at(float bx, float bz);
        }

        /** Paint pieces as fans of quads, the sprite laid by the block. */
        private static void fan(BufferBuilder builder, List<LineTop.Piece> pieces, Sprite sprite, BlockPos pos, float ox, float y, float oz, int light,
                float wear) {
            for (LineTop.Piece piece : pieces) {
                // A fan of quads; a piece with an odd number of corners ends in a quad with its last corner repeated.
                int n = piece.x().length;
                for (int start = 1; start < n - 1; start += 2) {
                    int[] corners = {0, start, start + 1, StrictMath.min(start + 2, n - 1)};
                    for (int corner : corners) {
                        float x = (float) piece.x()[corner];
                        float z = (float) piece.z()[corner];
                        float shade = PaintWear.brightness(pos.getX() + x, pos.getZ() + z, wear);
                        start(builder);
                        builder.vertex(ox + x, y, oz + z, shade, shade, shade, 1, org.mtr.atr.compat.ClientCompat.spriteU(sprite, x), org.mtr.atr.compat.ClientCompat.spriteV(sprite, z),
                                OverlayTexture.DEFAULT_UV, light, 0, 1, 0);
                    }
                }
            }
        }

        private void close() {
            if (this.buffer != null) {
                this.buffer.close();
                this.buffer = null;
            }
        }
    }
}
