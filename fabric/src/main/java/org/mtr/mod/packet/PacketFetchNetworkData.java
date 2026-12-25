package org.mtr.mod.packet;

import com.aureliatransit.architecture.network.ModPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.mtr.core.operation.ListDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nonnull;

/**
 * Loads the network (routes, stations, depots) into the Dashboard's client copy without opening the Dashboard. ATR
 * screens that list routes, such as the signaller, send it when they open before the Dashboard has been opened.
 * Same server call and same data as {@link PacketOpenDashboardScreen}.
 */
public final class PacketFetchNetworkData extends PacketRequestResponseBase {

	/** The Dashboard's client copy that was asked for, and the one the answer is in. Joining a world or changing dimension makes a new copy. */
	private static MinecraftClientData asked;
	private static MinecraftClientData loaded;
	private static long askedMillis;
	private static final long ASK_AGAIN_MILLIS = 5000;

	public PacketFetchNetworkData(PacketBufferReceiver packetBufferReceiver) {
		super(packetBufferReceiver);
	}

	private PacketFetchNetworkData(String content) {
		super(content);
	}

	/** The request a client sends to the server. */
	public static PacketFetchNetworkData create() {
		return new PacketFetchNetworkData(new JsonObject().toString());
	}

	/**
	 * Asks for the network once per joined world and dimension, and again when no answer comes.
	 *
	 * @return whether it is here, or won't come because the server has no ATR
	 */
	public static boolean ensureLoaded() {
		final MinecraftClientData data = MinecraftClientData.getDashboardInstance();
		if (loaded == data || !ClientPlayNetworking.canSend(ModPackets.STATION_WRENCH)) {
			return true;
		}
		if (asked != data || System.currentTimeMillis() - askedMillis > ASK_AGAIN_MILLIS) {
			asked = data;
			askedMillis = System.currentTimeMillis();
			InitClient.REGISTRY_CLIENT.sendPacketToServer(create());
		}
		return false;
	}

	@Override
	protected void runClientInbound(JsonReader jsonReader) {
		final MinecraftClientData data = MinecraftClientData.getDashboardInstance();
		new ListDataResponse(jsonReader, data).write();
		loaded = data;
	}

	@Override
	protected PacketRequestResponseBase getInstance(String content) {
		return new PacketFetchNetworkData(content);
	}

	@Override
	protected SerializedDataBase getDataInstance(JsonReader jsonReader) {
		return new SerializedDataBase() {
			@Override
			public void updateData(ReaderBase readerBase) {
			}

			@Override
			public void serializeData(WriterBase writerBase) {
			}
		};
	}

	@Nonnull
	@Override
	protected String getKey() {
		return OperationProcessor.LIST_DATA;
	}

	@Override
	protected ResponseType responseType() {
		return ResponseType.PLAYER;
	}
}
