package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.map.MapPins;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.mod.screen.DashboardScreen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * MTR 4.1's dashboard layout, behind the Look switch "Dashboard layout". {@code Dashboard41Mixin} moves MTR's own widgets;
 * this class adds ATR's Homes and Landmarks tabs, draws the two bars and the pin lists, and puts ATR's buttons (the mode
 * tabs and the panel and architecture icons) into the bottom bar. With MAGIC loaded the classic layout stays, because
 * MAGIC places its own button in the old top row.
 */
public final class Dashboard41 {

	/** Height of the top and bottom bars. */
	public static final int BAR = 20;
	public static final int PINS_NONE = 0;
	public static final int PINS_HOMES = 1;
	public static final int PINS_LANDMARKS = 2;

	private static final int PANEL = DashboardLayout.PANEL_WIDTH;
	private static final int ROW = 20;
	private static final int PAD = 6;
	private static final Text TELEPORT = Text.translatable("gui.aurelia.dashboard41.teleport");
	private static final String PANEL_BUTTON_KEY = "gui.aurelia.dashboard_button";
	private static final String ARCHITECTURE_BUTTON_KEY = "gui.aurelia.panel.tab.architecture";
	/** The bottom bar's buttons from left to right: the system map, operations, the resource pack creator, options. */
	private static final String[] BOTTOM_NAMES = {"gui.mtr.transport_system_map", "gui.mtr.rail_actions_button", "gui.mtr.resource_pack_creator", "menu.options"};
	private static final String[] BOTTOM_SHORT_NAMES = {"gui.aurelia.dashboard41.map", "gui.aurelia.dashboard41.operations", "gui.aurelia.dashboard41.packs", "gui.aurelia.dashboard41.options"};

	/** Last bottom-bar placement. The next frame skips font measurement when these still match. */
	private static Screen placedScreen;
	private static int placedLimit = Integer.MIN_VALUE;
	private static int placedHeight = Integer.MIN_VALUE;
	private static int placedButtons = Integer.MIN_VALUE;
	private static String placedLanguage = "";

	private Dashboard41() {
	}

	public static boolean active() {
		return AureliaUiSettings.enabled(AureliaUiSettings.ScreenId.DASHBOARD_LAYOUT);
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof DashboardScreen) || !(screen instanceof Dashboard41Access access) || !active()) {
				return;
			}
			// a re-init makes new buttons and MAGIC puts its button back on the map, so the bottom bar is placed again
			placedScreen = null;
			final ButtonWidget homes = pinTab(access, PINS_HOMES, "gui.aurelia.dashboard41.homes", 0);
			final ButtonWidget landmarks = pinTab(access, PINS_LANDMARKS, "gui.aurelia.dashboard41.landmarks", 0);
			Screens.getButtons(screen).add(homes);
			Screens.getButtons(screen).add(landmarks);
			access.atr$placeTopTabs(homes, landmarks);

			ScreenEvents.beforeRender(screen).register((renderedScreen, context, mouseX, mouseY, delta) -> {
				final boolean editing = renderedScreen instanceof DashboardCameraAccess camera && camera.atr$isEditing();
				homes.active = !editing && access.atr$pinTab() != PINS_HOMES;
				landmarks.active = !editing && access.atr$pinTab() != PINS_LANDMARKS;
				placeBottomLeft(renderedScreen, access.atr$bottomRight());
			});

			ScreenMouseEvents.allowMouseClick(screen).register((clickedScreen, mouseX, mouseY, button) -> {
				final MapPins.Pin pin = pinAt(access.atr$pinTab(), mouseX, mouseY, clickedScreen.height);
				if (pin == null) {
					return true;
				}
				if (access.atr$pinTab() == PINS_LANDMARKS && onTeleport(mouseX)) {
					MapPins.teleport(pin);
				} else {
					access.atr$centerMap(pin.x() + 0.5, pin.z() + 0.5);
				}
				return false;
			});
		});
	}

	private static ButtonWidget pinTab(Dashboard41Access access, int tab, String key, int x) {
		final Text label = Text.translatable(key);
		return ButtonWidget.builder(label, button -> access.atr$setPinTab(tab))
				.dimensions(x, 0, textWidth(label) + PAD * 2, BAR)
				.build();
	}

	/**
	 * The mode tabs, then the panel and architecture icons and MAGIC's menu button, from the left of the bottom bar up to
	 * MTR's buttons. MAGIC opens its menu above its button.
	 */
	private static void placeBottomLeft(Screen screen, int limit) {
		final List<ClickableWidget> buttons = Screens.getButtons(screen);
		final String language = MinecraftClient.getInstance().getLanguageManager().getLanguage();
		if (screen == placedScreen && limit == placedLimit && screen.height == placedHeight
				&& buttons.size() == placedButtons && language != null && language.equals(placedLanguage)) {
			return;
		}
		final List<ClickableWidget> modes = new ArrayList<>();
		final List<ClickableWidget> icons = new ArrayList<>();
		for (final ClickableWidget widget : buttons) {
			if (widget instanceof UnifiedDashboardClient.ModeTabButton) {
				modes.add(widget);
			} else if (hasKey(widget, PANEL_BUTTON_KEY) || hasKey(widget, ARCHITECTURE_BUTTON_KEY)) {
				icons.add(widget);
			}
		}
		final ClickableWidget magic = AureliaClient.magicMenuButton(screen);
		if (magic != null) {
			icons.add(magic);
		}
		final int y = screen.height - BAR;
		final int[] ideal = new int[modes.size()];
		for (int i = 0; i < ideal.length; i++) {
			ideal[i] = textWidth(modes.get(i).getMessage()) + PAD * 2;
		}
		final int[] widths = fit(Math.max(0, limit - icons.size() * BAR), ideal);
		int x = 0;
		for (int i = 0; i < widths.length; i++) {
			place(modes.get(i), x, y, widths[i]);
			x += widths[i];
		}
		for (final ClickableWidget icon : icons) {
			place(icon, x, y, BAR);
			x += BAR;
		}
		placedScreen = screen;
		placedLimit = limit;
		placedHeight = screen.height;
		placedButtons = buttons.size();
		placedLanguage = language == null ? "" : language;
	}

	/** Gives the bottom bar's buttons, in the order of {@link #BOTTOM_NAMES}, MTR's own names. */
	public static void nameBottom(ClickableWidget... buttons) {
		for (int i = 0; i < buttons.length; i++) {
			buttons[i].setMessage(Text.translatable(BOTTOM_NAMES[i]));
			buttons[i].setTooltip(null);
		}
	}

	/** Widths for the bottom bar's buttons. When MTR's names don't fit they get short ones, with the full name on hover. */
	public static int[] fitBottom(int budget, ClickableWidget... buttons) {
		nameBottom(buttons);
		if (Arrays.stream(buttons).mapToInt(Dashboard41::labelWidth).sum() > budget) {
			for (int i = 0; i < buttons.length; i++) {
				buttons[i].setTooltip(Tooltip.of(buttons[i].getMessage()));
				buttons[i].setMessage(Text.translatable(BOTTOM_SHORT_NAMES[i]));
			}
		}
		return fit(budget, Arrays.stream(buttons).mapToInt(Dashboard41::labelWidth).toArray());
	}

	/** Width left for the top tabs once the panel and the map controls have taken their columns. */
	private static int topBudget(int screenWidth, int controls) {
		return Math.max(0, screenWidth - BAR * controls - DashboardLayout.PANEL_WIDTH);
	}

	/** Whether the tabs' names fit beside all four map controls. */
	public static boolean topFits(int screenWidth, ClickableWidget... tabs) {
		return Arrays.stream(tabs).mapToInt(Dashboard41::labelWidth).sum() <= topBudget(screenWidth, 4);
	}

	/** Places {@code tabs} from the panel edge up to the map controls and returns the right edge. */
	public static int placeTop(int screenWidth, int controls, ClickableWidget... tabs) {
		final int[] ideal = new int[tabs.length];
		for (int i = 0; i < tabs.length; i++) {
			ideal[i] = labelWidth(tabs[i]);
		}
		final int[] widths = fit(topBudget(screenWidth, controls), ideal);
		int x = DashboardLayout.PANEL_WIDTH;
		for (int i = 0; i < tabs.length; i++) {
			place(tabs[i], x, 0, widths[i]);
			x += widths[i];
		}
		return x;
	}

	private static void place(ClickableWidget widget, int x, int y, int width) {
		widget.setX(x);
		widget.setY(y);
		widget.setWidth(width);
	}

	private static boolean hasKey(ClickableWidget widget, String key) {
		return widget.getMessage().getContent() instanceof TranslatableTextContent content && key.equals(content.getKey());
	}

	/**
	 * Widths that fit in {@code budget}. Unchanged when the ideals already fit. Otherwise shrunk in proportion.
	 * Each width stays at least {@code floor} when that many floors still fit in the budget. The result never sums
	 * to more than the budget, so a floor cannot push a later button into its neighbour.
	 */
	public static int[] fit(int budget, int... ideal) {
		return fit(budget, BAR, ideal);
	}

	static int[] fit(int budget, int floor, int[] ideal) {
		final int n = ideal.length;
		final int[] widths = new int[n];
		if (n == 0) {
			return widths;
		}
		final int[] weights = new int[n];
		long sum = 0;
		for (int i = 0; i < n; i++) {
			weights[i] = Math.max(0, ideal[i]);
			sum += weights[i];
		}
		if (budget < 0) {
			budget = 0;
		}
		if (sum <= budget) {
			return weights;
		}
		final int usedFloor = (long) n * Math.max(0, floor) <= budget ? Math.max(0, floor) : 0;
		if (usedFloor > 0) {
			final int[] extra = new int[n];
			long extraSum = 0;
			for (int i = 0; i < n; i++) {
				extra[i] = Math.max(0, weights[i] - usedFloor);
				extraSum += extra[i];
				widths[i] = usedFloor;
			}
			final int extraBudget = budget - n * usedFloor;
			if (extraBudget > 0 && extraSum > 0) {
				apportion(widths, extra, extraBudget, extraSum);
			}
			return widths;
		}
		apportion(widths, weights, budget, sum);
		return widths;
	}

	/** Adds an exact split of {@code budget} onto {@code dest}, weighted by {@code weights}. */
	private static void apportion(int[] dest, int[] weights, int budget, long weightSum) {
		final long[] remainder = new long[weights.length];
		final boolean[] given = new boolean[weights.length];
		int used = 0;
		for (int i = 0; i < weights.length; i++) {
			final long product = (long) weights[i] * budget;
			final int share = (int) (product / weightSum);
			dest[i] += share;
			used += share;
			remainder[i] = product % weightSum;
		}
		int left = budget - used;
		while (left > 0) {
			int best = -1;
			for (int i = 0; i < weights.length; i++) {
				if (weights[i] == 0 || given[i]) {
					continue;
				}
				if (best < 0 || remainder[i] > remainder[best]) {
					best = i;
				}
			}
			if (best < 0) {
				boolean any = false;
				for (int i = 0; i < weights.length; i++) {
					if (weights[i] != 0) {
						any = true;
						given[i] = false;
					}
				}
				if (!any) {
					break;
				}
				continue;
			}
			dest[best]++;
			given[best] = true;
			left--;
		}
	}

	public static int labelWidth(ClickableWidget widget) {
		return textWidth(widget.getMessage()) + PAD * 2;
	}

	private static int textWidth(Text text) {
		return MinecraftClient.getInstance().textRenderer.getWidth(text);
	}

	/** Both bars, the mode name over the left panel, and the version where the top bar has room for it. */
	public static void drawBars(DrawContext context, Screen screen, int tabsEnd) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final int width = screen.width;
		final int height = screen.height;
		context.fill(0, 0, width, BAR, AureliaPalette.SURFACE);
		context.fill(0, BAR - 1, width, BAR, AureliaPalette.LINE);
		context.fill(0, height - BAR, width, height, AureliaPalette.SURFACE);
		context.fill(0, height - BAR, width, height - BAR + 1, AureliaPalette.LINE);
		context.fill(PANEL - 1, BAR, PANEL, height - BAR, AureliaPalette.LINE);

		final Text mode = Text.translatable(UnifiedDashboardClient.modeOfDashboardScreen(screen).labelKey());
		context.drawTextWithShadow(font, font.trimToWidth(mode, PANEL - PAD * 2).getString(), PAD, (BAR - 8) / 2, AureliaPalette.TEXT);

		final Text version = Text.translatable("gui.aurelia.dashboard41.version", version());
		final int versionX = width - BAR * 4 - PAD - textWidth(version);
		if (versionX > tabsEnd + PAD) {
			context.drawTextWithShadow(font, version, versionX, (BAR - 8) / 2, AureliaPalette.TEXT_DIM);
		}
	}

	private static String version() {
		return FabricLoader.getInstance().getModContainer("mtr").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	/** The home or the landmarks, in the left panel where MTR's list goes. */
	public static void drawPins(DrawContext context, int tab, int mouseX, int mouseY, int screenHeight) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final List<MapPins.Pin> pins = pins(tab);
		final Text title = tab == PINS_HOMES ? Text.translatable("gui.aurelia.dashboard41.home")
				: Text.translatable("gui.aurelia.dashboard41.landmarks_count", pins.size());
		context.drawTextWithShadow(font, title, PAD, BAR + PAD, AureliaPalette.TEXT);

		final int top = rowsTop();
		if (pins.isEmpty()) {
			final Text hint = Text.translatable(tab == PINS_HOMES ? "gui.aurelia.dashboard41.no_home" : "gui.aurelia.dashboard41.no_landmarks");
			context.drawTextWrapped(font, hint, PAD, top + PAD, PANEL - PAD * 2, AureliaPalette.TEXT_DIM);
			return;
		}
		final int shown = shownPins(pins.size(), screenHeight);
		final MapPins.Pin hovered = pinAt(tab, mouseX, mouseY, screenHeight);
		for (int i = 0; i < shown; i++) {
			final MapPins.Pin pin = pins.get(i);
			final int y = top + i * ROW;
			if (pin == hovered) {
				context.fill(0, y, PANEL - 1, y + ROW, AureliaPalette.RAISED_HOVER);
			}
			final String coords = pin.x() + ", " + pin.z();
			final String name = pin.name().isEmpty() ? coords : pin.name();
			// a hovered landmark trades its coordinates for a Teleport chip; a click there teleports, anywhere else centres the map
			if (pin == hovered && tab == PINS_LANDMARKS && MapPins.canTeleport()) {
				final int chipLeft = teleportLeft();
				context.fill(chipLeft, y + 3, PANEL - PAD, y + ROW - 3, onTeleport(mouseX) ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.ACCENT);
				context.drawTextWithShadow(font, TELEPORT, chipLeft + PAD / 2, y + (ROW - 8) / 2, onTeleport(mouseX) ? AureliaPalette.FIELD : AureliaPalette.TEXT);
				context.drawTextWithShadow(font, font.trimToWidth(name, chipLeft - PAD * 2), PAD, y + (ROW - 8) / 2, AureliaPalette.TEXT);
				continue;
			}
			final int coordsWidth = font.getWidth(coords);
			context.drawTextWithShadow(font, font.trimToWidth(name, PANEL - PAD * 3 - coordsWidth), PAD, y + (ROW - 8) / 2, AureliaPalette.TEXT);
			if (!pin.name().isEmpty()) {
				context.drawTextWithShadow(font, coords, PANEL - PAD - coordsWidth, y + (ROW - 8) / 2, AureliaPalette.TEXT_DIM);
			}
		}
		if (shown < pins.size()) {
			context.drawTextWithShadow(font, Text.translatable("gui.aurelia.dashboard41.more", pins.size() - shown), PAD, top + shown * ROW + (ROW - 8) / 2, AureliaPalette.TEXT_DIM);
		}
	}

	/** Left edge of a row's Teleport chip, which ends {@link #PAD} before the panel's edge. */
	private static int teleportLeft() {
		return PANEL - PAD - textWidth(TELEPORT) - PAD;
	}

	/** Whether {@code mouseX} is over the Teleport chip of a landmark row (the row itself is checked by {@link #pinAt}). */
	private static boolean onTeleport(double mouseX) {
		return MapPins.canTeleport() && mouseX >= teleportLeft() && mouseX < PANEL - PAD;
	}

	private static int rowsTop() {
		return BAR + ROW;
	}

	/** Rows between the title and the panel's bottom button. */
	static int rowsThatFit(int screenHeight) {
		return Math.max(0, (screenHeight - BAR * 2 - rowsTop()) / ROW);
	}

	/** Pins drawn as rows. The last row is the "+ more" line when the list is longer than the panel. */
	static int shownPins(int pinCount, int screenHeight) {
		if (pinCount <= 0) {
			return 0;
		}
		final int rows = rowsThatFit(screenHeight);
		return pinCount > rows ? Math.max(0, rows - 1) : pinCount;
	}

	/** Index of the pin under the cursor, or -1 when the cursor is not on a pin row. */
	static int pinIndex(int pinCount, double mouseX, double mouseY, int screenHeight) {
		if (pinCount <= 0 || !Double.isFinite(mouseX) || !Double.isFinite(mouseY)) {
			return -1;
		}
		if (mouseX < 0 || mouseX >= PANEL - 1 || mouseY < rowsTop()) {
			return -1;
		}
		final int shown = shownPins(pinCount, screenHeight);
		final int index = (int) ((mouseY - rowsTop()) / ROW);
		return index >= 0 && index < shown ? index : -1;
	}

	private static List<MapPins.Pin> pins(int tab) {
		if (tab == PINS_HOMES) {
			final MapPins.Pin home = MapPins.home();
			return home == null ? Collections.emptyList() : Collections.singletonList(home);
		}
		return tab == PINS_LANDMARKS ? MapPins.landmarks() : Collections.emptyList();
	}

	private static MapPins.Pin pinAt(int tab, double mouseX, double mouseY, int screenHeight) {
		if (tab == PINS_NONE) {
			return null;
		}
		final List<MapPins.Pin> pins = pins(tab);
		final int index = pinIndex(pins.size(), mouseX, mouseY, screenHeight);
		return index < 0 ? null : pins.get(index);
	}
}
