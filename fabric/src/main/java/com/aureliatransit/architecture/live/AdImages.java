package com.aureliatransit.architecture.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.network.EditValidation;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

/**
 * Pictures uploaded for ad screens. A client sends a PNG in parts; the server checks it (size, PNG header, picture
 * size, SHA-256) and stores it as {@code <world>/aurelia_ads/<sha256>.png}. Clients ask for a picture by its hash and
 * get it back in parts. Nothing here decodes the picture, so a dedicated server needs no client classes.
 */
public final class AdImages {

	public static final Identifier UPLOAD_PART = AureliaTransitArchitecture.id("ad_upload_part");
	public static final Identifier REQUEST = AureliaTransitArchitecture.id("ad_image_request");
	public static final Identifier IMAGE_PART = AureliaTransitArchitecture.id("ad_image_part");

	public static final int MAX_BYTES = 2 * 1024 * 1024;
	public static final int MAX_PIXELS = 2048;
	/** Client-to-server packets are capped at 32 KiB in 1.20.1; leave room for the header. */
	public static final int UPLOAD_CHUNK = 30_000;
	public static final int DOWNLOAD_CHUNK = 512 * 1024;
	private static final long REQUEST_COOLDOWN_MS = 5_000;
	/** New pictures one player may add per hour; repeats of a stored picture don't count. */
	private static final int UPLOADS_PER_HOUR = 32;
	/** Bytes the server sends one player per minute; a full screen's worth of pictures fits many times over. */
	private static final long SEND_BUDGET_PER_MINUTE = 64L * 1024 * 1024;
	private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();
	private static final Map<UUID, Map<String, Long>> LAST_REQUEST = new ConcurrentHashMap<>();
	private static final Map<UUID, Window> UPLOADS = new ConcurrentHashMap<>();
	private static final Map<UUID, Window> SENT = new ConcurrentHashMap<>();

	/** A count that resets when its window runs out. */
	private static final class Window {
		long start;
		long used;

		boolean take(long amount, long limit, long windowMs) {
			final long now = System.currentTimeMillis();
			if (now - start >= windowMs) {
				start = now;
				used = 0;
			}
			if (used + amount > limit) {
				return false;
			}
			used += amount;
			return true;
		}
	}

	private AdImages() {
	}

	private record Pending(String hash, int total, BlockPos pos, ByteArrayOutputStream data) {
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(UPLOAD_PART, (server, player, handler, buf, responseSender) -> {
			final String hash;
			final int total;
			final int offset;
			final BlockPos pos;
			final byte[] bytes;
			try {
				hash = buf.readString(64);
				total = buf.readVarInt();
				offset = buf.readVarInt();
				pos = buf.readBlockPos();
				bytes = buf.readByteArray(UPLOAD_CHUNK);
			} catch (RuntimeException malformed) {
				return;
			}
			server.execute(() -> receivePart(server, player, hash, total, offset, pos, bytes));
		});
		ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buf, responseSender) -> {
			final String hash;
			try {
				hash = buf.readString(64);
			} catch (RuntimeException malformed) {
				return;
			}
			server.execute(() -> serve(server, player, hash));
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			PENDING.remove(handler.player.getUuid());
			LAST_REQUEST.remove(handler.player.getUuid());
			SENT.remove(handler.player.getUuid());
		});
	}

	public static PacketByteBuf writeUploadPart(String hash, int total, int offset, BlockPos pos, byte[] bytes) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeString(hash, 64);
		buf.writeVarInt(total);
		buf.writeVarInt(offset);
		buf.writeBlockPos(pos);
		buf.writeByteArray(bytes);
		return buf;
	}

	public static PacketByteBuf writeRequest(String hash) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeString(hash, 64);
		return buf;
	}

	private static Path folder(MinecraftServer server) {
		return server.getSavePath(WorldSavePath.ROOT).resolve("aurelia_ads");
	}

	private static void receivePart(MinecraftServer server, ServerPlayerEntity player, String hash, int total, int offset, BlockPos pos, byte[] bytes) {
		final UUID id = player.getUuid();
		if (!AdScreenConfig.validHash(hash) || total <= 0 || total > MAX_BYTES || !EditValidation.canEdit(player, pos)
				|| !(player.getServerWorld().getBlockEntity(pos) instanceof AdScreenBlockEntity)) {
			PENDING.remove(id);
			return;
		}
		Pending pending = PENDING.get(id);
		if (offset == 0) {
			pending = new Pending(hash, total, pos, new ByteArrayOutputStream(total));
			PENDING.put(id, pending);
		}
		if (pending == null || !pending.hash.equals(hash) || pending.total != total || pending.data.size() != offset || offset + bytes.length > total) {
			PENDING.remove(id);
			return;
		}
		pending.data.writeBytes(bytes);
		if (pending.data.size() < total) {
			return;
		}
		PENDING.remove(id);
		final byte[] png = pending.data.toByteArray();
		if (!hash.equals(sha256(png)) || !acceptablePng(png)) {
			AureliaTransitArchitecture.LOGGER.warn("Ad screen upload from {} rejected (not a PNG within {}x{} or hash mismatch)", player.getName().getString(), MAX_PIXELS, MAX_PIXELS);
			return;
		}
		try {
			final Path folder = folder(server);
			Files.createDirectories(folder);
			final Path target = folder.resolve(hash + ".png");
			if (!Files.exists(target)) {
				// UPLOADS is kept across reconnects on purpose, so leaving and rejoining does not reset the quota
				if (!UPLOADS.computeIfAbsent(id, key -> new Window()).take(1, UPLOADS_PER_HOUR, 3_600_000L)) {
					AureliaTransitArchitecture.LOGGER.warn("Ad screen upload from {} refused: more than {} new pictures this hour", player.getName().getString(), UPLOADS_PER_HOUR);
					return;
				}
				// write beside it, then move into place, so a crash never leaves a half-written picture under the hash
				final Path temporary = folder.resolve(hash + ".png.part");
				Files.write(temporary, png);
				Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			}
		} catch (IOException e) {
			AureliaTransitArchitecture.LOGGER.warn("Could not store an ad screen picture", e);
		}
	}

	private static void serve(MinecraftServer server, ServerPlayerEntity player, String hash) {
		if (!AdScreenConfig.validHash(hash)) {
			return;
		}
		final long now = System.currentTimeMillis();
		final Map<String, Long> recent = LAST_REQUEST.computeIfAbsent(player.getUuid(), uuid -> new HashMap<>());
		final Long last = recent.get(hash);
		if (last != null && now - last < REQUEST_COOLDOWN_MS) {
			return;
		}
		if (recent.size() > 256) {
			recent.clear();
		}
		recent.put(hash, now);
		final Path file = folder(server).resolve(hash + ".png");
		final byte[] png;
		try {
			if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) {
				return;
			}
			png = Files.readAllBytes(file);
		} catch (IOException e) {
			return;
		}
		if (!SENT.computeIfAbsent(player.getUuid(), key -> new Window()).take(png.length, SEND_BUDGET_PER_MINUTE, 60_000L)) {
			return;
		}
		if (!hash.equals(sha256(png))) {
			AureliaTransitArchitecture.LOGGER.warn("Ad screen picture {} does not match its hash; not sent", file);
			return;
		}
		for (int offset = 0; offset < png.length; offset += DOWNLOAD_CHUNK) {
			final int length = Math.min(DOWNLOAD_CHUNK, png.length - offset);
			final byte[] part = new byte[length];
			System.arraycopy(png, offset, part, 0, length);
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeString(hash, 64);
			buf.writeVarInt(png.length);
			buf.writeVarInt(offset);
			buf.writeByteArray(part);
			ServerPlayNetworking.send(player, IMAGE_PART, buf);
		}
	}

	/** PNG signature, then an IHDR chunk whose width and height are within {@link #MAX_PIXELS}. */
	static boolean acceptablePng(byte[] png) {
		if (png.length < 33) {
			return false;
		}
		for (int i = 0; i < PNG_SIGNATURE.length; i++) {
			if (png[i] != PNG_SIGNATURE[i]) {
				return false;
			}
		}
		if (png[12] != 'I' || png[13] != 'H' || png[14] != 'D' || png[15] != 'R') {
			return false;
		}
		final long width = readInt(png, 16);
		final long height = readInt(png, 20);
		return width > 0 && height > 0 && width <= MAX_PIXELS && height <= MAX_PIXELS;
	}

	private static long readInt(byte[] bytes, int at) {
		return ((bytes[at] & 0xFFL) << 24) | ((bytes[at + 1] & 0xFFL) << 16) | ((bytes[at + 2] & 0xFFL) << 8) | (bytes[at + 3] & 0xFFL);
	}

	public static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
