package com.aureliatransit.architecture.station.world;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.PlanCodec;
import com.aureliatransit.architecture.station.PlannedBlock;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;

/**
 * Sends a pending plan to its planning player as a client-side hologram: every planned block's real state, the frame it is
 * placed in, and whether it would replace a block that already stands there. The plan is one compressed packet, so a big
 * station does not trickle block by block, and only the planning player receives it. The client builds the mesh once and
 * draws it; nothing is placed in the world.
 */
public final class StationHologram {

	/** Bumped when the packet layout changes; a client from another build drops the packet. */
	public static final int PROTOCOL = 2;
	/** Outer message types of {@link ModPackets#STATION_HOLOGRAM}. */
	public static final int TYPE_CLEAR = 0;
	public static final int TYPE_PLAN = 1;
	public static final int TYPE_PLAN_PART = 2;
	private static final int MAX_ID = 256;
	/** Vanilla drops a custom payload over 1 MiB; compressed plans larger than this are split into parts. */
	public static final int MAX_CHUNK = 900_000;
	/** Matches {@code StationHologramRenderer.MAX_COMPRESSED} (16 MiB). */
	public static final int MAX_COMPRESSED = 16 << 20;
	/** Matches {@code StationHologramRenderer.MAX_RAW} (64 MiB). */
	public static final int MAX_RAW = 64 << 20;
	private static final AtomicInteger TRANSFERS = new AtomicInteger();

	private StationHologram() {
	}

	/** Sends {@code pending}'s blocks to {@code player}; replaces any hologram the player already had. True when sent. */
	public static boolean show(ServerPlayerEntity player, StationSessions.Pending pending) {
		if (player.networkHandler == null) {
			return false;
		}
		final MinecraftServer server = player.getServer();
		final ServerWorld world = server == null ? null : server.getWorld(pending.dimension());
		if (world == null || player.getServerWorld() != world) {
			return false;
		}
		return show(player, world, pending.frame(), pending.plan().blocks());
	}

	/** Sends {@code blocks}, placed in {@code frame}; replaces any hologram the player already had. True when sent. */
	public static boolean show(ServerPlayerEntity player, ServerWorld world, LocalFrame frame, List<PlannedBlock> blocks) {
		final byte[] raw = encode(world.getRegistryKey().getValue().toString(), frame, blocks, world);
		final byte[] compressed = deflate(raw);
		return sendCompressed(player, blocks.size(), raw.length, compressed, MAX_CHUNK, MAX_COMPRESSED);
	}

	/** Sends compressed hologram bytes, splitting across packets when needed, or clears and tells the player if too large. */
	public static boolean sendCompressed(ServerPlayerEntity player, int blockCount, int rawLength, byte[] compressed, int maxChunk, int maxCompressed) {
		if (rawLength > MAX_RAW || compressed.length > maxCompressed) {
			clear(player);
			AureliaTransitArchitecture.LOGGER.warn("Station hologram for {} is {} compressed bytes ({} raw); not sent", blockCount, compressed.length, rawLength);
			player.sendMessage(Text.literal("This station plan is too large to show as a preview (" + blockCount
					+ " blocks). You can still confirm or cancel it.").formatted(Formatting.YELLOW), false);
			return false;
		}
		for (final PacketByteBuf out : pack(rawLength, compressed, maxChunk)) {
			ServerPlayNetworking.send(player, ModPackets.STATION_HOLOGRAM, out);
		}
		return true;
	}

	/** Packs compressed hologram bytes into one {@link #TYPE_PLAN} packet, or several {@link #TYPE_PLAN_PART} packets. */
	public static List<PacketByteBuf> pack(int rawLength, byte[] compressed, int maxChunk) {
		if (compressed.length <= maxChunk) {
			final PacketByteBuf out = PacketByteBufs.create();
			out.writeByte(TYPE_PLAN);
			out.writeVarInt(rawLength);
			out.writeByteArray(compressed);
			return List.of(out);
		}
		final int transfer = TRANSFERS.incrementAndGet();
		final int parts = (compressed.length + maxChunk - 1) / maxChunk;
		final List<PacketByteBuf> buffers = new ArrayList<>(parts);
		for (int part = 0; part < parts; part++) {
			final int from = part * maxChunk;
			final int len = Math.min(maxChunk, compressed.length - from);
			final PacketByteBuf out = PacketByteBufs.create();
			out.writeByte(TYPE_PLAN_PART);
			out.writeVarInt(transfer);
			out.writeVarInt(part);
			out.writeVarInt(parts);
			out.writeVarInt(rawLength);
			out.writeByteArray(Arrays.copyOfRange(compressed, from, from + len));
			buffers.add(out);
		}
		return buffers;
	}

	/** Tells {@code player} to stop drawing the hologram. */
	public static void clear(ServerPlayerEntity player) {
		if (player.networkHandler == null) {
			return;
		}
		final PacketByteBuf out = PacketByteBufs.create();
		out.writeByte(TYPE_CLEAR);
		ServerPlayNetworking.send(player, ModPackets.STATION_HOLOGRAM, out);
	}

	private static byte[] encode(String dimension, LocalFrame frame, List<PlannedBlock> blocks, ServerWorld world) {
		final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
		try {
			buf.writeVarInt(PROTOCOL);
			buf.writeString(dimension, MAX_ID);
			buf.writeInt(frame.ox());
			buf.writeInt(frame.oy());
			buf.writeInt(frame.oz());
			buf.writeVarInt(frame.forward().ordinal());
			buf.writeByteArray(PlanCodec.encode(blocks, block -> replaces(world, frame.x(block.u(), block.v()), frame.y(block.y()), frame.z(block.u(), block.v()))));
			final byte[] bytes = new byte[buf.readableBytes()];
			buf.readBytes(bytes);
			return bytes;
		} finally {
			buf.release();
		}
	}

	/** True when the cell already holds something, so the plan would replace it; unloaded cells are left unmarked. */
	private static boolean replaces(ServerWorld world, int x, int y, int z) {
		if (!world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
			return false;
		}
		return !world.getBlockState(new BlockPos(x, y, z)).isAir();
	}

	private static byte[] deflate(byte[] raw) {
		final Deflater deflater = new Deflater();
		try {
			deflater.setInput(raw);
			deflater.finish();
			final ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, raw.length / 4));
			final byte[] buffer = new byte[8192];
			while (!deflater.finished()) {
				final int written = deflater.deflate(buffer);
				out.write(buffer, 0, written);
			}
			return out.toByteArray();
		} finally {
			deflater.end();
		}
	}

}
