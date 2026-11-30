package org.mtr.mod.servlet;

import org.junit.jupiter.api.Test;
import org.mtr.core.generated.WebserverResources;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guards the engine jar: the 2026-11-23 rebuild left out the map website, and the Transport System Map page came up empty. */
class EngineWebMapTest {

	@Test
	void engineJarHasTheMapWebsite() {
		final String index = WebserverResources.get("index.html");
		assertNotNull(index, "libs/Transport-Simulation-Core-0.0.1.jar has no map website. Rebuild it as docs/ENGINE.md says.");
		assertTrue(index.contains("<app-root"), "The map's index.html has no Angular root");
	}
}
