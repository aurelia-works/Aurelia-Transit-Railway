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
import net.minecraft.util.math.BlockPos;

import java.io.ByteArrayOutputStream;
import java.util.List;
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
	private static final int MAX_ID = 256;
	/** Vanilla drops a custom payload over 1 MiB; the plan is compressed well below it or not sent. */
	private static final int MAX_PAYLOAD = 1_000_000;

	private StationHologram() {
	}

	/** Sends {@code pending}'s blocks to {@code player}; replaces any hologram the player already had. */
	public static void show(ServerPlayerEntity player, StationSessions.Pending pending) {
		if (player.networkHandler == null) {
			return;
		}
		final MinecraftServer server = player.getServer();
		final ServerWorld world = server == null ? null : server.getWorld(pending.dimension());
		if (world == null || player.getServerWorld() != world) {
			return;
		}
		show(player, world, pending.frame(), pending.plan().blocks());
	}

	/** Sends {@code blocks}, placed in {@code frame}; replaces any hologram the player already had. */
	public static void show(ServerPlayerEntity player, ServerWorld world, LocalFrame frame, List<PlannedBlock> blocks) {
		final byte[] raw = encode(world.getRegistryKey().getValue().toString(), frame, blocks, world);
		final byte[] compressed = deflate(raw);
		if (compressed.length > MAX_PAYLOAD) {
			clear(player);
			AureliaTransitArchitecture.LOGGER.warn("Station hologram for {} is {} compressed bytes; not sent", blocks.size(), compressed.length);
			return;
		}
		final PacketByteBuf out = PacketByteBufs.create();
		out.writeByte(TYPE_PLAN);
		out.writeVarInt(raw.length);
		out.writeByteArray(compressed);
		ServerPlayNetworking.send(player, ModPackets.STATION_HOLOGRAM, out);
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
