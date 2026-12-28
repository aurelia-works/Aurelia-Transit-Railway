package org.mtr.aurelia.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.client.PassengerDrawSettings;
import org.mtr.aurelia.client.map.MapSettings;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.AureliaUiSettings.ScreenId;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one settings file must never lose a player's old settings: a folder it cannot write stays exactly as it was, a
 * half-readable folder keeps its working file for the next start, and a finished move is not undone by an old file that
 * comes back.
 */
public final class AureliaSettingsTest {

	/** A damaged file is kept, not written over: one typo must not silently reset ten features. */
	@Test
	public void unreadableFileIsKeptAsideInsteadOfOverwritten(@TempDir Path config) throws Exception {
		final Path dir = config.resolve("aurelia");
		Files.createDirectories(dir);
		final byte[] damaged = "{\"version\":1,\"map\":{\"size\":".getBytes(StandardCharsets.UTF_8);
		Files.write(dir.resolve("settings.json"), damaged);

		AureliaSettings.load(config);

		final Path kept = dir.resolve("settings.json.unreadable");
		assertTrue(Files.isRegularFile(kept), "the damaged bytes must survive");
		assertArrayEquals(damaged, Files.readAllBytes(kept));
		assertEquals(1, AureliaSettings.version(), "a fresh file is written once the damaged one is safe");
		assertTrue(Files.isRegularFile(dir.resolve("settings.json")));
	}

	@Test
	public void readOnlyFolderKeepsTheOldFilesAndStillUsesTheirValues(@TempDir Path config) throws Exception {
		final Path dir = config.resolve("aurelia");
		Files.createDirectories(dir);
		final byte[] existing = "{\"version\":0}".getBytes(StandardCharsets.UTF_8);
		Files.write(dir.resolve("settings.json"), existing);
		final byte[] map = "{\"railHue\":90,\"scanPerTick\":12}".getBytes(StandardCharsets.UTF_8);
		Files.write(dir.resolve("map.json"), map);
		Files.writeString(dir.resolve("passenger-draw.json"), "{\"draw\":false,\"drawDistance\":96}", StandardCharsets.UTF_8);
		final Closeable writable = denyWrites(dir);
		try {
			assertThrows(IOException.class, () -> Files.createFile(dir.resolve("probe")), "the folder must really refuse writes");
			AureliaSettings.load(config);
			assertEquals(0, AureliaSettings.version());
			assertArrayEquals(existing, Files.readAllBytes(dir.resolve("settings.json")));
			assertArrayEquals(map, Files.readAllBytes(dir.resolve("map.json")));
			assertTrue(Files.isRegularFile(dir.resolve("passenger-draw.json")));
			assertFalse(Files.exists(dir.resolve("map.json.migrated-v1")));

			MapSettings.load(config);
			assertEquals(90, MapSettings.railHue());
			assertEquals(12, MapSettings.scanPerTick());
			PassengerDrawSettings.load(config);
			assertFalse(PassengerDrawSettings.get().draw());
			assertEquals(96, PassengerDrawSettings.get().drawDistance());
		} finally {
			writable.close();
		}
	}

	/** Makes a folder refuse new and removed files, the way this system does it. Closing the result undoes it. */
	private static Closeable denyWrites(Path dir) throws IOException {
		final PosixFileAttributeView posix = Files.getFileAttributeView(dir, PosixFileAttributeView.class);
		if (posix != null) {
			final Set<PosixFilePermission> before = posix.readAttributes().permissions();
			posix.setPermissions(PosixFilePermissions.fromString("r-xr-xr-x"));
			return () -> posix.setPermissions(before);
		}
		// Windows: its read-only flag does nothing on a folder, so deny the user by name
		final AclFileAttributeView acl = Files.getFileAttributeView(dir, AclFileAttributeView.class);
		final List<AclEntry> before = acl.getAcl();
		final List<AclEntry> denied = new ArrayList<>(before);
		denied.add(0, AclEntry.newBuilder()
			.setType(AclEntryType.DENY)
			.setPrincipal(dir.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(System.getProperty("user.name")))
			.setPermissions(AclEntryPermission.ADD_FILE, AclEntryPermission.ADD_SUBDIRECTORY, AclEntryPermission.DELETE_CHILD)
			.build());
		acl.setAcl(denied);
		return () -> acl.setAcl(before);
	}

	@Test
	public void malformedOldFileLeavesItsSectionOnDefaultsAndHoldsTheVersion(@TempDir Path config) throws Exception {
		final Path dir = config.resolve("aurelia");
		Files.createDirectories(dir);
		// an old map.json may still hold the minimap's switch (removed in #154): it must still load
		Files.writeString(dir.resolve("map.json"), "{\"scanPerTick\":9,\"minimap\":false}", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("ui.json"), "{not json", StandardCharsets.UTF_8);

		AureliaSettings.load(config);
		assertEquals(0, AureliaSettings.version());

		MapSettings.load(config);
		assertEquals(9, MapSettings.scanPerTick());
		AureliaUiSettings.load(config);
		assertTrue(AureliaUiSettings.enabled(ScreenId.DASHBOARD));

		final JsonObject written = JsonParser.parseString(Files.readString(dir.resolve("settings.json"), StandardCharsets.UTF_8)).getAsJsonObject();
		assertEquals(9, written.getAsJsonObject("map").get("scanPerTick").getAsInt());
		assertFalse(written.has("ui"));
		assertTrue(Files.isRegularFile(dir.resolve("map.json.migrated-v1")));
		assertTrue(Files.isRegularFile(dir.resolve("ui.json")));
		assertFalse(Files.exists(dir.resolve("ui.json.migrated-v1")));
	}

	@Test
	public void versionOneFileWinsOverARestoredOldFile(@TempDir Path config) throws Exception {
		final Path dir = config.resolve("aurelia");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("settings.json"), "{\"version\":1,\"map\":{\"railHue\":120,\"scanPerTick\":8}}", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("map.json"), "{\"railHue\":30,\"scanPerTick\":2}", StandardCharsets.UTF_8);

		AureliaSettings.load(config);
		assertEquals(1, AureliaSettings.version());
		MapSettings.load(config);
		assertEquals(120, MapSettings.railHue());
		assertEquals(8, MapSettings.scanPerTick());

		assertTrue(Files.isRegularFile(dir.resolve("map.json")));
		assertFalse(Files.exists(dir.resolve("map.json.migrated-v1")));
	}

	/** One wrong-typed value in a hand-edited settings.json must not crash the game at start: that section falls back to its defaults. */
	@Test
	public void wrongTypedPassengerDrawValueFallsBackToDefaults(@TempDir Path config) throws Exception {
		final Path dir = config.resolve("aurelia");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("settings.json"), "{\"version\":1,\"passenger_draw\":{\"draw\":false,\"drawDistance\":\"far\"}}", StandardCharsets.UTF_8);

		PassengerDrawSettings.load(config);
		assertEquals(PassengerDrawSettings.DEFAULT, PassengerDrawSettings.get());
	}
}
