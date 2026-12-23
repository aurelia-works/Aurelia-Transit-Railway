package com.aureliatransit.architecture.station.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Saving 大阪駅 used to replace 東京駅: a name without Latin letters leaves nothing for the file name, so all of them shared one file. */
class StationFilesTest {

	private static final String TOKYO = "\u6771\u4eac\u99c5";
	private static final String OSAKA = "\u5927\u962a\u99c5";

	@TempDir
	Path dir;

	@Test
	void stationsWhoseNamesMakeTheSameFileNameKeepTheirOwnFiles() throws IOException {
		final StationFiles files = new StationFiles(dir);
		final String[] names = {TOKYO, OSAKA, "St. Johns", "St Johns"};
		final String[] saved = new String[names.length];
		for (int i = 0; i < names.length; i++) {
			saved[i] = files.write(Map.of("name", names[i], "tracks", Integer.toString(i + 1)));
		}
		assertEquals(names.length, files.list().size());
		for (int i = 0; i < names.length; i++) {
			assertEquals(Map.of("name", names[i], "tracks", Integer.toString(i + 1)), files.read(saved[i]));
		}
	}

	@Test
	void savingAStationAgainReplacesItsOwnFile() throws IOException {
		final StationFiles files = new StationFiles(dir);
		// as 1.2.0 left it: the one file every such name went to
		Files.writeString(dir.resolve("station.json"), StationFiles.encode(Map.of("name", TOKYO, "tracks", "2")), StandardCharsets.UTF_8);
		final String osaka = files.write(Map.of("name", OSAKA, "tracks", "4"));
		assertNotEquals("station", osaka);
		assertEquals("station", files.write(Map.of("name", TOKYO, "tracks", "6")));
		assertEquals(osaka, files.write(Map.of("name", OSAKA, "tracks", "8")));
		assertEquals("6", files.read("station").get("tracks"));
		assertEquals("8", files.read(osaka).get("tracks"));
		// its own file is still found when the one before it is gone
		Files.delete(dir.resolve("station.json"));
		assertEquals(osaka, files.write(Map.of("name", OSAKA, "tracks", "10")));
		assertEquals(1, files.list().size());
	}

	@Test
	void aFileThatIsNotAStationIsLeftAlone() throws IOException {
		Files.writeString(dir.resolve("station.json"), "notes", StandardCharsets.UTF_8);
		assertEquals("station-2", new StationFiles(dir).write(Map.of("name", OSAKA)));
		assertEquals("notes", Files.readString(dir.resolve("station.json"), StandardCharsets.UTF_8));
	}
}
