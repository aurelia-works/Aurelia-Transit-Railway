package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What ATR ports must be credited in a file the jar ships. New ports are found by the header {@code Ported from Name (github...}
 * or {@code (MIT...}; others need a line of their own here. v1.2.0 shipped StationSticker's and Alphaes Letters' work
 * while their notices stood only in CREDITS.md, which the jar leaves out.
 */
public final class NoticesTest {

	private static final Pattern PORT = Pattern.compile("Ported from (\\w+) \\((?:github|MIT)");

	@Test
	public void everyPortIsCreditedInTheNoticeInsideTheJar() throws IOException {
		final Set<String> ports = new TreeSet<>();
		try (final Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
			for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				final Matcher matcher = PORT.matcher(Files.readString(file));
				while (matcher.find()) {
					ports.add(matcher.group(1));
				}
			}
		}
		Assertions.assertTrue(ports.contains("StationSticker"), "the scan no longer finds the ports: " + ports);

		final String notice = Files.readString(Path.of("../NOTICE.md"));
		ports.forEach(port -> Assertions.assertTrue(notice.contains("### " + port), port + " is not credited in NOTICE.md"));
		for (final String owner : List.of("Copyright (c) 2026 Tr1nity", "THE SOFTWARE IS PROVIDED \"AS IS\"", "Copyright 2022, Ortodontalio")) {
			Assertions.assertTrue(notice.contains(owner), owner);
		}
	}

	@Test
	public void theApacheLicenceShipsWithWhatIsUnderIt() throws IOException {
		Assertions.assertTrue(Files.readString(Path.of("src/main/resources/LICENSE-APACHE-2.0.txt")).contains("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"));
	}
}
