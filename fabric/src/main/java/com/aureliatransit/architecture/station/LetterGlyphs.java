package com.aureliatransit.architecture.station;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The characters a station letter block carries, and a name spelled in them. The glyphs are Alphaes Letters' (Apache License
 * 2.0, Copyright 2022, Ortodontalio), with 0, the full stop and the ampersand added; the models are made by
 * {@code tools/blocks/station_letters.py}, whose {@code ORDER} is {@link #NAMES}.
 */
public final class LetterGlyphs {

	/** The block's {@code letter} values, in the order the brush steps through them. */
	public static final List<String> NAMES = names();

	private LetterGlyphs() {
	}

	private static List<String> names() {
		final List<String> names = new ArrayList<>();
		for (char c = 'a'; c <= 'z'; c++) {
			names.add(String.valueOf(c));
		}
		for (char c = '0'; c <= '9'; c++) {
			names.add(String.valueOf(c));
		}
		names.add("apostrophe");
		names.add("dash");
		names.add("dot");
		names.add("ampersand");
		return Collections.unmodifiableList(names);
	}

	/** The character a letter value shows, upper case: what the brush reports when it changes a letter. */
	public static String shown(String name) {
		return switch (name) {
			case "apostrophe" -> "'";
			case "dash" -> "-";
			case "dot" -> ".";
			case "ampersand" -> "&";
			default -> name.toUpperCase(Locale.ROOT);
		};
	}

	/**
	 * {@code name} as letter values, one per character: null for a space or a character with no glyph, which is left as a
	 * gap. Accents are dropped (Zürich spells ZURICH) and the typographic apostrophe is the plain one.
	 */
	public static List<String> spell(String name) {
		final String plain = Normalizer.normalize(name.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		final List<String> letters = new ArrayList<>();
		for (int i = 0; i < plain.length(); i++) {
			letters.add(letter(plain.charAt(i)));
		}
		return letters;
	}

	private static String letter(char c) {
		final char lower = Character.toLowerCase(c);
		if (lower >= 'a' && lower <= 'z' || c >= '0' && c <= '9') {
			return String.valueOf(lower);
		}
		return switch (c) {
			case '\'', '’' -> "apostrophe";
			case '-', '‐', '–' -> "dash";
			case '.' -> "dot";
			case '&' -> "ampersand";
			default -> null;
		};
	}
}
