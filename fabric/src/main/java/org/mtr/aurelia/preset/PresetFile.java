package org.mtr.aurelia.preset;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;

/** Local, render-thread-only train preset persistence. Never discard the original during repair. */
public final class PresetFile {
	private final Path file;
	private final PresetLibrary library = new PresetLibrary();
	private boolean loaded;
	private byte[] expectedContents;
	private String lastError;
	private boolean writeBlocked;

	public PresetFile(Path file) {
		this.file = file.toAbsolutePath().normalize();
	}

	public PresetLibrary library() {
		if (!loaded) {
			loaded = true;
			load();
		}
		return library;
	}

	public String lastError() {
		return lastError;
	}

	private void load() {
		if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
			return;
		}
		try {
			expectedContents = readRegularFile();
		} catch (IOException e) {
			block("Could not read train presets; the original was left untouched: " + e.getMessage());
			return;
		}

		try {
			final String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(expectedContents)).toString();
			final JsonElement root = JsonParser.parseString(json);
			if (root.isJsonObject() && root.getAsJsonObject().has("version")) {
				final int version = root.getAsJsonObject().get("version").getAsBigDecimal().intValueExact();
				if (version < 1 || version > PresetJson.VERSION) {
					block("Train presets use unsupported file version " + version + "; open them in a compatible ATR version. Original kept.");
					return;
				}
			}
			final PresetJson.LoadResult result = PresetJson.read(json, library);
			// Repeated names are consolidated by the library. Preserve those
			// original entries as well as explicitly skipped entries.
			final int discarded = result.skipped() + result.loaded() - library.size();
			if (discarded > 0) {
				preserve(discarded + " unusable or duplicate preset(s)");
			}
		} catch (IOException | RuntimeException e) {
			preserve("Train presets could not be decoded");
		}
	}

	private byte[] readRegularFile() throws IOException {
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
			throw new IOException("Not a regular file: " + file);
		}
		return Files.readAllBytes(file);
	}

	private void block(String explanation) {
		writeBlocked = true;
		lastError = explanation;
	}

	/** Make a unique, byte-exact recovery copy before allowing a repair. */
	private void preserve(String reason) {
		Path backup = null;
		try {
			backup = Files.createTempFile(file.getParent(), file.getFileName() + ".bad-", ".json");
			Files.write(backup, expectedContents);
			lastError = reason + "; recovery copy: " + backup.getFileName();
		} catch (IOException e) {
			if (backup != null) {
				try {
					Files.deleteIfExists(backup);
				} catch (IOException cleanup) {
					e.addSuppressed(cleanup);
				}
			}
			block(reason + "; could not create a recovery copy. Saving is blocked to preserve the original.");
		}
	}

	private void checkUnchanged() throws IOException {
		final byte[] actual = Files.notExists(file, LinkOption.NOFOLLOW_LINKS) ? null : readRegularFile();
		if (!Arrays.equals(actual, expectedContents)) {
			throw new IOException("The preset file changed outside this session. Reopen Minecraft before saving.");
		}
	}

	public boolean save() {
		library();
		if (writeBlocked) {
			return false;
		}
		Path temp = null;
		try {
			checkUnchanged();
			Files.createDirectories(file.getParent());
			final byte[] updated = PresetJson.write(library).getBytes(StandardCharsets.UTF_8);
			temp = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".tmp");
			Files.write(temp, updated);
			checkUnchanged();
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			expectedContents = updated;
			lastError = null;
			return true;
		} catch (IOException e) {
			lastError = "Could not save train presets: " + e.getMessage();
			return false;
		} finally {
			if (temp != null) {
				try {
					Files.deleteIfExists(temp);
				} catch (IOException ignored) {
					// A uniquely named temporary file cannot replace the preset file.
				}
			}
		}
	}
}
