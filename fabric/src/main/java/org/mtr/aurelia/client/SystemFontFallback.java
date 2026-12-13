package org.mtr.aurelia.client;

import org.mtr.libraries.it.unimi.dsi.fastutil.chars.Char2ObjectOpenHashMap;

import javax.annotation.Nullable;
import java.awt.*;

/**
 * The installed font that draws a character the bundled fonts cannot, for sign and PIDS text. MTR asked AWT for every
 * installed font and tested each one, for every such character of every texture. Windows often has several hundred font
 * faces, so a sign with Korean text or an emoji cost a full scan per character. Here the font list is read once and each
 * character's answer, "none" included, is remembered. The answer is the same font the scan found: the first one, in
 * {@link GraphicsEnvironment#getAllFonts()} order, that can display the character.
 */
public final class SystemFontFallback {

	/** Remembered for a character no installed font can draw. Compared by identity and never returned. */
	private static final Font NONE = new Font(Font.DIALOG, Font.PLAIN, 1);

	@Nullable
	private Font[] fonts;
	private final Char2ObjectOpenHashMap<Font> fontByCharacter = new Char2ObjectOpenHashMap<>();

	/** The first installed font that can display the character, at size 1, or {@code null} when none can. */
	@Nullable
	public synchronized Font find(char character) {
		Font font = fontByCharacter.get(character);
		if (font == null) {
			if (fonts == null) {
				fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts();
			}
			font = NONE;
			for (final Font testFont : fonts) {
				if (testFont.canDisplay(character)) {
					font = testFont;
					break;
				}
			}
			fontByCharacter.put(character, font);
		}
		return font == NONE ? null : font;
	}

	/** Forgets the font list and every answer, so fonts installed since are found (resource reload). */
	public synchronized void clear() {
		fonts = null;
		fontByCharacter.clear();
	}
}
