package com.aureliatransit.architecture.station;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Letters built of blocks, five high, to stand on the edge of a roof. Every part of a letter holds on to the rest of it by a face or
 * stands on the roof itself, which is why a B has square corners and a D has serifs.
 */
final class BigLetters {

	static final int HIGH = 5;

	private static final Map<Character, String> GLYPHS = Map.ofEntries(
			Map.entry('A', "###/#.#/###/#.#/#.#"), Map.entry('B', "###/#.#/##./#.#/###"), Map.entry('C', "###/#../#../#../###"),
			Map.entry('D', "####/.#.#/.#.#/.#.#/####"), Map.entry('E', "###/#../##./#../###"), Map.entry('F', "###/#../##./#../#.."),
			Map.entry('G', "###/#../#.#/#.#/###"), Map.entry('H', "#.#/#.#/###/#.#/#.#"), Map.entry('I', "#/#/#/#/#"),
			Map.entry('J', "..#/..#/..#/#.#/###"), Map.entry('K', "#.#/###/##./###/#.#"), Map.entry('L', "#../#../#../#../###"),
			Map.entry('M', "#####/#.#.#/#.#.#/#.#.#/#.#.#"), Map.entry('N', "#..#/##.#/####/#.##/#..#"), Map.entry('O', "###/#.#/#.#/#.#/###"),
			Map.entry('P', "###/#.#/###/#../#.."), Map.entry('Q', "###/#.#/#.#/###/..#"), Map.entry('R', "###/#.#/##./#.#/#.#"),
			Map.entry('S', "###/#../###/..#/###"), Map.entry('T', "###/.#./.#./.#./.#."), Map.entry('U', "#.#/#.#/#.#/#.#/###"),
			Map.entry('V', "#.#/#.#/#.#/###/.#."), Map.entry('W', "#.#.#/#.#.#/#.#.#/#.#.#/#####"), Map.entry('X', "#.#/###/.#./###/#.#"),
			Map.entry('Y', "#.#/#.#/###/.#./.#."), Map.entry('Z', "###/.##/.#./##./###"), Map.entry('0', "###/#.#/#.#/#.#/###"),
			Map.entry('1', "##./.#./.#./.#./###"), Map.entry('2', "###/..#/###/#../###"), Map.entry('3', "###/..#/.##/..#/###"),
			Map.entry('4', "#.#/#.#/###/..#/..#"), Map.entry('5', "###/#../###/..#/###"), Map.entry('6', "###/#../###/#.#/###"),
			Map.entry('7', "###/..#/..#/..#/..#"), Map.entry('8', "###/#.#/###/#.#/###"), Map.entry('9', "###/#.#/###/..#/###"),
			Map.entry(' ', "../../../../.."));

	private BigLetters() {
	}

	/** The cells of a text from its left, each {across, up}, or none where it has a character without a letter here. */
	static List<int[]> cells(String text) {
		final String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
		final List<int[]> out = new ArrayList<>();
		int x = 0;
		for (final char c : plain.toCharArray()) {
			final String glyph = GLYPHS.get(c);
			if (glyph == null) {
				return List.of();
			}
			final String[] rows = glyph.split("/");
			for (int row = 0; row < HIGH; row++) {
				for (int w = 0; w < rows[row].length(); w++) {
					if (rows[row].charAt(w) == '#') {
						out.add(new int[]{x + w, HIGH - 1 - row});
					}
				}
			}
			x += rows[0].length() + 1;
		}
		return out;
	}
}
