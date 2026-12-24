package org.mtr.mod.packet;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectAVLTreeMap;
import org.mtr.libraries.okhttp3.HttpUrl;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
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
		final String url = forwardUrl(Init.getServerPort(), endpoint);
		if (url == null) {
			return;
		}
		Init.REQUEST_HELPER.sendRequest(
				url,
				content.isEmpty() ? null : content,
				(response, path) -> Init.REGISTRY.sendPacketToClient(serverPlayerEntity, new PacketForwardClientRequest(response, path, callbackId))
		);
	}

	/**
	 * The address a player's request goes to, or null if it is not theirs to ask for. The Resource Pack Creator is for the
	 * player at this computer only. It refuses forwarded requests itself, whatever the address looks like; this saves sending
	 * the plain ones. It looks at the address as it will be sent: the HTTP client turns a backslash into a slash.
	 */
	@Nullable
	private static String forwardUrl(int port, String endpoint) {
		// Text before the first slash would become part of the address: "@other-host/page" fetches from other-host
		final HttpUrl url = endpoint.startsWith("/") ? HttpUrl.parse(String.format("http://localhost:%s%s", port, endpoint)) : null;
		return url == null || String.join("/", url.pathSegments()).contains("creator") ? null : url.toString();
	}

	@Override
	public void runClient() {
		final BiConsumer<String, String> callback = CALLBACKS.remove(callbackId);
		if (callback != null) {
			callback.accept(content, path);
		}
	}
}
