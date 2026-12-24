package org.mtr.mod.packet;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mtr.libraries.okhttp3.OkHttpClient;
import org.mtr.mod.Init;
import org.mtr.mod.servlet.RequestHelper;

import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The server fetches a page of its own system map for a player. The address used to be "http://localhost:port" with the
 * player's text stuck on the end, so "@other-host/page" made the server fetch from any host it can reach and send the
 * answer back. Loopback only.
 */
class PacketForwardClientRequestTest {

	private final BlockingQueue<String> mapRequests = new LinkedBlockingQueue<>();
	private HttpServer map;
	private int oldPort;

	@BeforeEach
	void start() throws Exception {
		map = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		// Hangs up without an answer, so nothing is sent on to a player
		map.createContext("/", exchange -> {
			mapRequests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
			exchange.close();
		});
		map.start();
		oldPort = serverPort().getInt(null);
		serverPort().setInt(null, map.getAddress().getPort());
	}

	@AfterEach
	void stop() throws Exception {
		serverPort().setInt(null, oldPort);
		map.stop(0);
	}

	@Test
	void onlyTheServersOwnMapIsFetched() throws Exception {
		final OkHttpClient client = client();
		for (final String endpoint : new String[]{"@127.0.0.1:1/secret", "@localhost:1", ":x@127.0.0.1:1/secret", "?x", ""}) {
			final long before = client.dispatcher().runningCallsCount();
			new PacketForwardClientRequest(endpoint, null, (content, path) -> {
			}).runServer(null, null);
			assertEquals(before, client.dispatcher().runningCallsCount(), () -> "a request was started for \"" + endpoint + "\": " + client.dispatcher().runningCalls().get(0).request().url());
		}
	}

	/** The Resource Pack Creator trusts this computer, and the server's own request comes from it. The client turns a backslash into a slash and leaves out tabs and line breaks. */
	@Test
	void theResourcePackCreatorIsNeverFetched() throws Exception {
		final OkHttpClient client = client();
		for (final String endpoint : new String[]{"/creator/", "/mtr/api/creator/operation/x", "//creator", "/a/../creator/", "/mtr/api/%63reator/operation/x", "/mtr/api%2fcreator/operation/x",
				"/mtr/api\\creator/operation/x", "/mtr/api/crea\ttor/operation/x", "/mtr/api/crea\ntor/operation/x?a=b", "/mtr/api/crea\rtor/operation/x", "/mtr/api/creator;x=1/operation/x"}) {
			final long before = client.dispatcher().runningCallsCount();
			new PacketForwardClientRequest(endpoint, null, (content, path) -> {
			}).runServer(null, null);
			assertEquals(before, client.dispatcher().runningCallsCount(), () -> "a request was started for \"" + endpoint + "\"");
		}
	}

	@Test
	void theSystemMapStillLoads() throws Exception {
		for (final String endpoint : new String[]{"/", "/index.html", "/mtr/api/map/stations-and-routes?dimension=0", "/assets/i18n/en.json"}) {
			new PacketForwardClientRequest(endpoint, null, (content, path) -> {
			}).runServer(null, null);
			assertEquals("GET " + endpoint, mapRequests.poll(5, TimeUnit.SECONDS));
			mapRequests.clear();
		}
		new PacketForwardClientRequest("/mtr/api/map/arrivals?dimension=0", "{}", (content, path) -> {
		}).runServer(null, null);
		assertEquals("POST /mtr/api/map/arrivals?dimension=0", mapRequests.poll(5, TimeUnit.SECONDS));
	}

	private static OkHttpClient client() throws Exception {
		final Field field = RequestHelper.class.getDeclaredField("okHttpClient");
		field.setAccessible(true);
		return (OkHttpClient) field.get(Init.REQUEST_HELPER);
	}

	private static Field serverPort() throws Exception {
		final Field field = Init.class.getDeclaredField("serverPort");
		field.setAccessible(true);
		return field;
	}
}
