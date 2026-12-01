package net.minecraft.client.font;
import net.minecraft.text.Text;
import java.awt.*;
import java.awt.image.BufferedImage;
/** Stand-in for the game's font: measures with the stand-in Java font, in GUI pixels. */
public class TextRenderer {
	public final int fontHeight = 9;
	public static int SCALE = 3;
	public static Font FONT;
	private static final Graphics2D G = new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB).createGraphics();
	public int getWidth(String s){ G.setFont(FONT); return (int)Math.ceil(G.getFontMetrics().stringWidth(s)/(double)SCALE); }
	public int getWidth(Text t){ return getWidth(t.getString()); }
}
