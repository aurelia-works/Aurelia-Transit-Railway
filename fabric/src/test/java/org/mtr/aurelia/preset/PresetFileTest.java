package org.mtr.aurelia.preset;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PresetFileTest {
	@TempDir Path root;

	private Path file() {
		return root.resolve("train_presets.json");
	}

	private TrainPreset train(String name) {
		return new TrainPreset(name, "TRAIN", List.of(new PresetCar("a", 20, 3, -5, 5, 1, 2)));
	}

	private String valid(String name) {
		final PresetLibrary library = new PresetLibrary();
		library.put(train(name));
		return PresetJson.write(library);
	}

	private List<Path> backups() throws IOException {
		try (var paths = Files.list(root)) {
			return paths.filter(p -> p.getFileName().toString().startsWith("train_presets.json.bad-")).toList();
		}
	}

	@Test
	void malformedFilesKeepTheirOwnRecoveryCopies() throws Exception {
		final Path earlier = Files.writeString(root.resolve("train_presets.json.bad"), "earlier recovery");
		final byte[] old = "broken first".getBytes(StandardCharsets.UTF_8);
		Files.write(file(), old);
		final PresetFile first = new PresetFile(file());
		assertEquals(0, first.library().size());
		assertArrayEquals(old, Files.readAllBytes(file()), "load must not remove the input");
		assertEquals("earlier recovery", Files.readString(earlier));
		assertEquals(1, backups().size());
		assertArrayEquals(old, Files.readAllBytes(backups().get(0)));
		first.library().put(train("first"));
		assertTrue(first.save(), first.lastError());

		final byte[] second = "broken second".getBytes(StandardCharsets.UTF_8);
		Files.write(file(), second);
		final PresetFile later = new PresetFile(file());
		later.library();
		assertEquals(2, backups().size());
		assertTrue(backups().stream().anyMatch(p -> contents(p, old)));
		assertTrue(backups().stream().anyMatch(p -> contents(p, second)));
		assertEquals("earlier recovery", Files.readString(earlier));
	}

	@Test
	void partialAndDuplicatePresetsAreBackedUpBeforeRepair() throws Exception {
		final String good = valid("kept");
		// Add one malformed entry and a duplicate of the existing preset.
		final com.google.gson.JsonObject parsed = com.google.gson.JsonParser.parseString(good).getAsJsonObject();
		parsed.getAsJsonArray("presets").add(parsed.getAsJsonArray("presets").get(0).deepCopy());
		parsed.getAsJsonArray("presets").add(42);
		final byte[] original = parsed.toString().getBytes(StandardCharsets.UTF_8);
		Files.write(file(), original);
		final PresetFile store = new PresetFile(file());
		assertEquals(1, store.library().size());
		assertEquals(train("kept"), store.library().get("kept"));
		assertArrayEquals(original, Files.readAllBytes(backups().get(0)));
		assertTrue(store.lastError().contains("2 unusable or duplicate"));
		store.library().put(train("added"));
		assertTrue(store.save(), store.lastError());
		assertEquals(2, new PresetFile(file()).library().size());
		assertArrayEquals(original, Files.readAllBytes(backups().get(0)));
	}

	@Test
	void unknownNewerFormatCannotBeDestructivelyDowngraded() throws Exception {
		final String original = valid("future").replace("\"version\":" + PresetJson.VERSION,
				"\"version\":" + (PresetJson.VERSION + 1));
		Files.writeString(file(), original);
		final PresetFile store = new PresetFile(file());
		assertEquals(0, store.library().size());
		store.library().put(train("new"));
		assertFalse(store.save());
		assertTrue(store.lastError().contains("unsupported file version"));
		assertEquals(original, Files.readString(file()));
		assertTrue(backups().isEmpty());
	}

	@Test
	void firstAndSubsequentSavesRoundTripWithoutBackups() throws Exception {
		final PresetFile store = new PresetFile(file());
		store.library().put(train("one"));
		assertTrue(store.save(), store.lastError());
		store.library().put(train("two"));
		assertTrue(store.save(), store.lastError());
		final PresetFile reopened = new PresetFile(file());
		assertEquals(List.of(train("one"), train("two")), reopened.library().all());
		assertNull(reopened.lastError());
		assertTrue(backups().isEmpty());
	}

	@Test
	void saveBeforeAccessLoadsExistingPresetsInsteadOfEmptyingThem() throws Exception {
		Files.writeString(file(), valid("kept"));
		final PresetFile store = new PresetFile(file());
		assertTrue(store.save());
		assertNotNull(new PresetFile(file()).library().get("kept"));
	}

	@Test
	void externalModificationIsNeverSilentlyOverwritten() throws Exception {
		Files.writeString(file(), valid("existing"));
		final PresetFile store = new PresetFile(file());
		store.library().put(train("from UI"));
		final String changed = valid("external");
		Files.writeString(file(), changed);
		assertFalse(store.save());
		assertEquals(changed, Files.readString(file()));
		assertTrue(store.lastError().contains("changed outside"));
	}

	@Test
	void newExternalFileIsNotOverwrittenByInitiallyEmptyStore() throws Exception {
		final PresetFile store = new PresetFile(file());
		store.library().put(train("local"));
		final String changed = valid("external");
		Files.writeString(file(), changed);
		assertFalse(store.save());
		assertEquals(changed, Files.readString(file()));
	}

	@Test
	void invalidUtf8RecoveryCopyIsByteExact() throws Exception {
		final byte[] original = {(byte) 0xc3, (byte) 0x28, (byte) 0xff};
		Files.write(file(), original);
		final PresetFile store = new PresetFile(file());
		assertEquals(0, store.library().size());
		assertArrayEquals(original, Files.readAllBytes(backups().get(0)));
		assertArrayEquals(original, Files.readAllBytes(file()));
	}

	@Test
	void failedBackupBlocksSaveAndLeavesOriginal() throws Exception {
		assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
		final byte[] original = "broken presets".getBytes(StandardCharsets.UTF_8);
		Files.write(file(), original);
		final Set<PosixFilePermission> perms = Files.getPosixFilePermissions(root);
		try {
			Files.setPosixFilePermissions(root, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));
			assumeTrue(!Files.isWritable(root), "directory permissions not enforced");
			final PresetFile store = new PresetFile(file());
			store.library().put(train("new"));
			assertFalse(store.save());
			assertTrue(store.lastError().contains("Saving is blocked"));
			assertArrayEquals(original, Files.readAllBytes(file()));
		} finally {
			Files.setPosixFilePermissions(root, perms);
		}
	}

	@Test
	void unreadableFileCannotBeReplaced() throws Exception {
		assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
		final byte[] original = valid("existing").getBytes(StandardCharsets.UTF_8);
		Files.write(file(), original);
		final Set<PosixFilePermission> perms = Files.getPosixFilePermissions(file());
		try {
			Files.setPosixFilePermissions(file(), Set.of());
			assumeTrue(!Files.isReadable(file()), "file permissions not enforced");
			final PresetFile store = new PresetFile(file());
			store.library().put(train("new"));
			assertFalse(store.save());
			assertTrue(store.lastError().contains("original was left untouched"));
		} finally {
			Files.setPosixFilePermissions(file(), perms);
		}
		assertArrayEquals(original, Files.readAllBytes(file()));
	}

	private static boolean contents(Path path, byte[] expected) {
		try {
			return java.util.Arrays.equals(Files.readAllBytes(path), expected);
		} catch (IOException e) {
			return false;
		}
	}
}
