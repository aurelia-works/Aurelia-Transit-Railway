import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import java.awt.*;
import java.io.File;
import java.util.List;

/** Shared by the three renders: the stand-in world, the font, and the parts the PR does not change (field, lists). */
public final class Common {
	public static final int W = 640, H = 360; // GUI pixels of a 1920x1080 window at GUI scale 3
	public interface ButtonPainter { void paint(DrawContext c, ButtonWidget b); }
	public static final class Field { public int x, y, w, h; public String placeholder; public boolean focused, hovered; public Field(int x,int y,int w,int h,String p){this.x=x;this.y=y;this.w=w;this.h=h;placeholder=p;} }
	public static final class ListBox { public int x, y, w, h; public List<String> rows; public List<Integer> colors; public int selected = -1; public ListBox(int x,int y,int w,int h,List<String> r,List<Integer> c){this.x=x;this.y=y;this.w=w;this.h=h;rows=r;colors=c;} }

	public static void setup() throws Exception {
		TextRenderer.FONT = Font.createFont(Font.TRUETYPE_FONT, new File("/usr/share/fonts/opentype/inter/Inter-SemiBold.otf")).deriveFont(27f);
		Text.LANG.putAll(java.util.Map.of("gui.aurelia.dwell.title", "Platform dwell times", "gui.aurelia.dwell.all", "All", "gui.aurelia.dwell.none", "None", "gui.aurelia.dwell.set", "Set dwell", "gui.aurelia.stops.regenerate", "Regenerate depots", "gui.aurelia.dwell.field", "e.g. 30 or 1:30"));
	}

	/** Stands in for the game world seen behind a screen: sky, hills, ground. */
	public static void world(DrawContext c) {
		final Graphics2D g = c.graphics(); final int s = TextRenderer.SCALE;
		g.setPaint(new GradientPaint(0, 0, new Color(0x7FA6E0), 0, H * s * 0.55f, new Color(0xC4D8F0))); g.fillRect(0, 0, W * s, H * s);
		g.setColor(new Color(0x5E8A46)); g.fillPolygon(new int[]{0, 180 * s, 330 * s, 470 * s, W * s, W * s, 0}, new int[]{200 * s, 150 * s, 185 * s, 140 * s, 190 * s, H * s, H * s}, 7);
		g.setColor(new Color(0x4C7536)); g.fillRect(0, 230 * s, W * s, H * s);
		g.setColor(new Color(0x8A8F98)); g.fillRect(0, 250 * s, W * s, 10 * s); // a railway
	}

	/** Vanilla 1.20.1 drawScrollableText for a label that fits: centred, with shadow. */
	public static void label(DrawContext c, Text t, int left, int top, int right, int bottom, int color) {
		c.drawCenteredTextWithShadow(MinecraftClient.getInstance().textRenderer, t, (left + right) / 2, (top + bottom - 9) / 2 + 1, color);
	}

	/** Vanilla TextFieldWidget background, then AureliaFieldMixin's border (unchanged by the PR). */
	public static void field(DrawContext c, Field f) {
		c.fill(f.x - 1, f.y - 1, f.x + f.w + 1, f.y + f.h + 1, f.focused ? -1 : -6250336);
		c.fill(f.x, f.y, f.x + f.w, f.y + f.h, -16777216);
		c.drawTextWithShadow(MinecraftClient.getInstance().textRenderer, f.placeholder, f.x + 4, f.y + (f.h - 8) / 2, -8355712);
		final int color = f.focused ? AureliaPalette.FOCUS : f.hovered ? AureliaPalette.TEXT_DIM : AureliaPalette.CONTROL_BORDER;
		AureliaChrome.frame(c, f.x - 1, f.y - 1, f.w + 2, f.h + 2, color);
	}

	/** SimpleListWidget (unchanged by the PR): a field-coloured box, rows 12 high, the selected row boxed as vanilla does. */
	public static void list(DrawContext c, ListBox l) {
		c.fill(l.x, l.y, l.x + l.w, l.y + l.h, AureliaPalette.FIELD);
		AureliaChrome.frame(c, l.x, l.y, l.w, l.h, AureliaPalette.OUTLINE);
		final int rowWidth = l.w - 12; final int left = l.x + l.w / 2 - rowWidth / 2 + 2;
		for (int i = 0; i < l.rows.size(); i++) {
			final int top = l.y + 4 + i * 12;
			if (top + 12 > l.y + l.h) break;
			if (i == l.selected) { c.fill(left - 2, top - 2, left + rowWidth - 2, top + 12 - 2, -8355712); c.fill(left - 1, top - 1, left + rowWidth - 3, top + 12 - 3, -16777216); }
			c.drawText(MinecraftClient.getInstance().textRenderer, l.rows.get(i), left + 2, top + 1, l.colors.get(i), false);
		}
	}

	public static void paintChildren(DrawContext c, List<Object> children, ButtonPainter buttons) {
		for (Object o : children) {
			if (o instanceof ButtonWidget b) buttons.paint(c, b);
			else if (o instanceof Field f) field(c, f);
			else if (o instanceof ListBox l) list(c, l);
		}
	}

	public static void save(DrawContext c, String path) throws Exception { javax.imageio.ImageIO.write(c.image, "png", new File(path)); }

	/** The sample data shown in the lists (made up; the layout is PlatformDwellScreen's). */
	public static final List<String> SCOPES = List.of("All platforms", "■ Central", "■ Harbour Street", "■ Riverside", "■ West Gate", "→ Line 1", "→ Line 2 Express");
	public static final List<Integer> SCOPE_COLORS = List.of(AureliaPalette.TEXT, AureliaPalette.TEXT, AureliaPalette.TEXT, AureliaPalette.TEXT, AureliaPalette.TEXT, AureliaPalette.TEXT_DIM, AureliaPalette.TEXT_DIM);
	public static final List<String> PLATFORMS = List.of("[x] 30 s   Riverside  Platform 1", "[x] 30 s   Riverside  Platform 2", "[ ] 45 s   Riverside  Platform 3", "[x] 1:00   Riverside  Platform 4");
	public static final List<Integer> PLATFORM_COLORS = List.of(AureliaPalette.TEXT, AureliaPalette.TEXT, AureliaPalette.TEXT_DIM, AureliaPalette.TEXT);
}
