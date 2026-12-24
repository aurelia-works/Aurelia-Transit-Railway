package org.mtr.mod.packet;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectAVLTreeMap;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.function.BiConsumer;

public final class PacketForwardClientRequest extends PacketHandler {

	private final String endpoint;
	private final String content;
	private final String path;
	private final long callbackId;

	private static final Long2ObjectAVLTreeMap<BiConsumer<String, String>> CALLBACKS = new Long2ObjectAVLTreeMap<>();

	public PacketForwardClientRequest(PacketBufferReceiver packetBufferReceiver) {
		endpoint = packetBufferReceiver.readString();
		content = packetBufferReceiver.readString();
		path = packetBufferReceiver.readString();
		callbackId = packetBufferReceiver.readLong();
	}

	public PacketForwardClientRequest(String endpoint, @Nullable String content, BiConsumer<String, String> callback) {
		this.endpoint = endpoint;
		this.content = content == null ? "" : content;
		path = "";
		callbackId = new Random().nextLong();
		CALLBACKS.put(callbackId, callback);
	}

	private PacketForwardClientRequest(@Nullable String content, String path, long callbackId) {
		endpoint = "";
		this.content = content == null ? "" : content;
		this.path = path;
		this.callbackId = callbackId;
	}

	@Override
	public void write(PacketBufferSender packetBufferSender) {
		packetBufferSender.writeString(endpoint);
		packetBufferSender.writeString(content);
		packetBufferSender.writeString(path);
		packetBufferSender.writeLong(callbackId);
	}

	@Override
	public void runServer(MinecraftServer minecraftServer, ServerPlayerEntity serverPlayerEntity) {
		// Text before the first slash would become part of the address: "@other-host/page" fetches from other-host
		if (!endpoint.startsWith("/") || isCreator(endpoint)) {
			return;
		}
		Init.REQUEST_HELPER.sendRequest(
				String.format("http://localhost:%s%s", Init.getServerPort(), endpoint),
				content.isEmpty() ? null : content,
				(response, path) -> Init.REGISTRY.sendPacketToClient(serverPlayerEntity, new PacketForwardClientRequest(response, path, callbackId))
		);
	}

	/**
	 * Whether the web server would answer {@code endpoint} with the Resource Pack Creator, which is for the player at this
	 * computer only; a forwarded request looks like theirs. An address that cannot be read counts as one.
	 */
	private static boolean isCreator(String endpoint) {
		try {
			return URLDecoder.decode(endpoint.split("\\?", 2)[0], StandardCharsets.UTF_8).contains("/creator");
		} catch (IllegalArgumentException e) {
			return true;
		}
	}

	@Override
	public void runClient() {
		final BiConsumer<String, String> callback = CALLBACKS.remove(callbackId);
		if (callback != null) {
			callback.accept(content, path);
		}
	}
}
