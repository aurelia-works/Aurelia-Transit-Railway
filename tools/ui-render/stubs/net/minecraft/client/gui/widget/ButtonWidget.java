package net.minecraft.client.gui.widget;
import net.minecraft.text.Text;
/** Minimal stand-in: position, size, label, state. Drawing is done by the harness through ATR's own button code. */
public class ButtonWidget {
	public interface PressAction { void onPress(ButtonWidget b); }
	public interface NarrationSupplier {}
	protected static final NarrationSupplier DEFAULT_NARRATION_SUPPLIER = new NarrationSupplier(){};
	public int x,y,width,height; public Text message; public boolean active=true, visible=true, hovered, focused;
	protected ButtonWidget(int x,int y,int w,int h,Text m,PressAction p,NarrationSupplier n){this.x=x;this.y=y;width=w;height=h;message=m;}
	public static ButtonWidget plain(int x,int y,int w,int h,Text m){return new ButtonWidget(x,y,w,h,m,b->{},DEFAULT_NARRATION_SUPPLIER);}
	public static Builder builder(Text m, PressAction p){return new Builder(m);}
	public static final class Builder { private final Text m; private int x,y,w,h; Builder(Text m){this.m=m;} public Builder dimensions(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;return this;} public ButtonWidget build(){return plain(x,y,w,h,m);} }
	public int getX(){return x;} public int getY(){return y;} public int getWidth(){return width;} public int getHeight(){return height;}
	public boolean isHovered(){return hovered;} public boolean isFocused(){return focused;} public Text getMessage(){return message;}
}
