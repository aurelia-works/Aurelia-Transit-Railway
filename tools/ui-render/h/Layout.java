import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.List;
import java.util.function.Consumer;
public final class Layout {
	public static final int MARGIN = 8, TOP = 32, BUTTON_WIDTH = 110;
	public static ButtonWidget set;
	/** Adds PlatformDwellScreen's controls in its order; Done is left to the caller. */
	public static void add(int width, int height, Consumer<Object> add) {
		final int leftWidth = Math.min(180, (width - MARGIN * 3) / 3);
		final int rightX = MARGIN * 2 + leftWidth;
		final int rightWidth = width - rightX - MARGIN;
		final int listBottom = height - 58;
		final int buttonsX = rightX + rightWidth - BUTTON_WIDTH;
		final Common.ListBox scopes = new Common.ListBox(MARGIN, TOP, leftWidth, listBottom - TOP, Common.SCOPES, Common.SCOPE_COLORS); scopes.selected = 3; add.accept(scopes);
		add.accept(new Common.ListBox(rightX, TOP + 14, rightWidth - BUTTON_WIDTH - 6, listBottom - TOP - 14, Common.PLATFORMS, Common.PLATFORM_COLORS));
		add.accept(ButtonWidget.builder(Text.translatable("gui.aurelia.dwell.all"), b -> {}).dimensions(buttonsX, TOP + 14, BUTTON_WIDTH / 2 - 2, 20).build());
		add.accept(ButtonWidget.builder(Text.translatable("gui.aurelia.dwell.none"), b -> {}).dimensions(buttonsX + BUTTON_WIDTH / 2 + 2, TOP + 14, BUTTON_WIDTH / 2 - 2, 20).build());
		add.accept(new Common.Field(buttonsX + 1, TOP + 44, BUTTON_WIDTH - 2, 16, "e.g. 30 or 1:30"));
		set = ButtonWidget.builder(Text.translatable("gui.aurelia.dwell.set"), b -> {}).dimensions(buttonsX, TOP + 64, BUTTON_WIDTH, 20).build(); set.active = false; add.accept(set);
		add.accept(ButtonWidget.builder(Text.literal("-5 s"), b -> {}).dimensions(buttonsX, TOP + 88, BUTTON_WIDTH / 2 - 2, 20).build());
		final ButtonWidget plus = ButtonWidget.builder(Text.literal("+5 s"), b -> {}).dimensions(buttonsX + BUTTON_WIDTH / 2 + 2, TOP + 88, BUTTON_WIDTH / 2 - 2, 20).build(); plus.hovered = true; add.accept(plus);
		add.accept(ButtonWidget.builder(Text.translatable("gui.aurelia.stops.regenerate"), b -> {}).dimensions(buttonsX, TOP + 116, BUTTON_WIDTH, 20).build());
	}
	public static String ticked() { return "3 of 4 ticked (click a row to toggle)"; }
	public static String status() { return "3 platform(s) changed (+5 s). Regenerate depots so trains use the new times."; }
}
