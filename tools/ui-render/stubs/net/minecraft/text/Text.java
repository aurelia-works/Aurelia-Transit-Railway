package net.minecraft.text;
import java.util.Map;
public class Text {
	public static final Map<String,String> LANG = new java.util.HashMap<>(Map.of("gui.done","Done"));
	private final String s;
	private Text(String s){this.s=s;}
	public static Text literal(String s){return new Text(s);}
	public static Text empty(){return new Text("");}
	public static Text translatable(String k, Object... a){String f=LANG.getOrDefault(k,k); return new Text(a.length==0?f:String.format(f.replace("%s","%s"),a));}
	public String getString(){return s;}
	public String toString(){return s;}
}
