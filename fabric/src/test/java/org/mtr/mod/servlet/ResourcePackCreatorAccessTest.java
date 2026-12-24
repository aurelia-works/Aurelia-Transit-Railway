package org.mtr.mod.servlet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mtr.core.servlet.Webserver;
import org.mtr.libraries.javax.servlet.http.HttpServletRequest;
import org.mtr.libraries.javax.servlet.http.HttpServletResponse;
import org.mtr.libraries.okhttp3.OkHttpClient;
import org.mtr.libraries.okhttp3.Request;
import org.mtr.libraries.okhttp3.Response;
import org.mtr.libraries.org.eclipse.jetty.servlet.ServletHolder;

import java.net.ServerSocket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guests in a world and websites in the player's browser could read and change the player's resources. Loopback only. */
class ResourcePackCreatorAccessTest {

	private final AtomicInteger answered = new AtomicInteger();
	private Webserver webserver;
	private String address;

	@BeforeEach
	void start() throws Exception {
		final int port;
		try (ServerSocket serverSocket = new ServerSocket(0)) {
			port = serverSocket.getLocalPort();
		}
		address = "http://localhost:" + port;
		webserver = new Webserver(port);
		webserver.addServlet(new ServletHolder(new AbstractResourcePackCreatorServlet() {
			@Override
			protected void doGet(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
				answered.incrementAndGet();
			}
		}), "/mtr/api/creator/operation/*");
		webserver.start();
	}

	@AfterEach
	void stop() {
		webserver.stop();
	}

	@Test
	void whatTheServerFetchesForAGuestIsRefused() throws Exception {
		// Jetty reads %u0063 as "c", the HTTP client does not
		for (final String path : new String[]{"/mtr/api/creator/operation/x", "/mtr/api/%u0063reator/operation/x", "/mtr/api\\creator/operation/x"}) {
			final CountDownLatch done = new CountDownLatch(1);
			new RequestHelper().sendRequest(address + path, null, (content, file) -> done.countDown());
			assertTrue(done.await(5, TimeUnit.SECONDS), path);
			assertEquals(0, answered.get(), path);
		}
	}

	@Test
	void onlyTheCreatorsOwnPageIsAnswered() throws Exception {
		assertEquals(403, get("Sec-Fetch-Site", "cross-site"));
		assertEquals(403, get("Sec-Fetch-Site", "same-site"));
		assertEquals(403, get("Origin", "https://example.com"));
		assertEquals(403, get("Origin", "null"));
		assertEquals(403, get("Host", "example.com"));
		assertEquals(0, answered.get());
		assertEquals(200, get("Sec-Fetch-Site", "same-origin"));
		assertEquals(200, get("Sec-Fetch-Site", "none"));
		assertEquals(200, get("Origin", address));
		assertEquals(3, answered.get());
	}

	private int get(String header, String value) throws Exception {
		try (Response response = new OkHttpClient().newCall(new Request.Builder().url(address + "/mtr/api/creator/operation/x").header(header, value).build()).execute()) {
			return response.code();
		}
	}
}
