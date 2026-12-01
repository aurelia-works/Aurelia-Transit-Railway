package net.minecraft.client.gui;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.Text;
import java.awt.*;
import java.awt.image.BufferedImage;
/** Draws fills and text into an image at GUI scale TextRenderer.SCALE, alpha-blended like the game's fill. */
public class DrawContext {
	public final BufferedImage image; private final Graphics2D g; private final int s = TextRenderer.SCALE;
	public DrawContext(int w, int h){ image=new BufferedImage(w*s,h*s,BufferedImage.TYPE_INT_ARGB); g=image.createGraphics(); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); }
	public Graphics2D graphics(){return g;}
	public void fill(int x1,int y1,int x2,int y2,int c){ if(x1>x2){int t=x1;x1=x2;x2=t;} if(y1>y2){int t=y1;y1=y2;y2=t;} g.setColor(new Color(c,true)); g.fillRect(x1*s,y1*s,(x2-x1)*s,(y2-y1)*s); }
	public int drawText(TextRenderer r, String t, int x, int y, int c, boolean shadow){
		g.setFont(TextRenderer.FONT); final int base = y*s + (int)Math.round(7.0*s);
		if((c & 0xFC000000)==0) c |= 0xFF000000;
		if(shadow){ int sc = (c & 0xFCFCFC) >> 2 | (c & 0xFF000000); g.setColor(new Color(sc,true)); g.drawString(t, x*s+s, base+s); }
		g.setColor(new Color(c,true)); g.drawString(t, x*s, base); return x + r.getWidth(t);
	}
	public int drawText(TextRenderer r, Text t, int x, int y, int c, boolean shadow){ return drawText(r,t.getString(),x,y,c,shadow); }
	public int drawTextWithShadow(TextRenderer r, Text t, int x, int y, int c){ return drawText(r,t,x,y,c,true); }
	public int drawTextWithShadow(TextRenderer r, String t, int x, int y, int c){ return drawText(r,t,x,y,c,true); }
	public void drawCenteredTextWithShadow(TextRenderer r, Text t, int cx, int y, int c){ drawText(r,t,cx-r.getWidth(t)/2,y,c,true); }
	public void drawCenteredTextWithShadow(TextRenderer r, String t, int cx, int y, int c){ drawText(r,t,cx-r.getWidth(t)/2,y,c,true); }
	public void enableScissor(int a,int b,int c,int d){} public void disableScissor(){}
}
