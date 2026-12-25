package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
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
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.mod.screen.DashboardScreen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * MTR 4.1's dashboard layout, behind the Look switch "Dashboard layout". {@code Dashboard41Mixin} moves MTR's own widgets;
 * this class adds ATR's Homes and Landmarks tabs, draws the two bars, adds the list and the card about the picked thing ({@link NetworkPanel}), and puts ATR's buttons (the mode
 * tabs and the panel and architecture icons) into the bottom bar. With MAGIC loaded the classic layout stays, because
 * MAGIC places its own button in the old top row.
 */
public final class Dashboard41 {

	/** Height of the top and bottom bars. */
	public static final int BAR = 20;
	public static final int PINS_NONE = 0;
	public static final int PINS_HOMES = 1;
	public static final int PINS_LANDMARKS = 2;
	public static final int TAB_STATIONS = 0;
	public static final int TAB_ROUTES = 1;
	public static final int TAB_DEPOTS = 2;
	public static final int TAB_HOMES = 3;
	public static final int TAB_LANDMARKS = 4;

	private static final int PANEL = DashboardLayout.PANEL_WIDTH;
	private static final int PAD = 6;
	/** Below this width the bottom bar has room for its names only with less space round them. */
	private static final int TIGHT = 400;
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
			NetworkPanel.add(screen, access);
			// over the tabs: MTR greys the open one out, which reads as "not available"
			final NetworkPanel.Canvas openTab = new NetworkPanel.Canvas(Dashboard41::drawOpenTab);
			Screens.getButtons(screen).add(openTab);

			ScreenEvents.beforeRender(screen).register((renderedScreen, context, mouseX, mouseY, delta) -> {
				final boolean editing = renderedScreen instanceof DashboardCameraAccess camera && camera.atr$isEditing();
				homes.active = !editing && access.atr$pinTab() != PINS_HOMES;
				landmarks.active = !editing && access.atr$pinTab() != PINS_LANDMARKS;
				final ClickableWidget tab = access.atr$openTabButton() != null ? access.atr$openTabButton() : access.atr$pinTab() == PINS_HOMES ? homes : landmarks;
				openTab.place(new Box(tab.getX(), 0, tab.getWidth(), BAR));
				openTab.setMessage(tab.getMessage());
				placeBottomLeft(renderedScreen, access.atr$bottomRight());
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
			ideal[i] = textWidth(modes.get(i).getMessage()) + 2 * bottomPad(screen.width);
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

	private static int bottomPad(int screenWidth) {
		return screenWidth < TIGHT ? 3 : PAD;
	}

	/** Gives the bottom bar's buttons, in the order of {@link #BOTTOM_NAMES}, MTR's own names. */
	public static void nameBottom(ClickableWidget... buttons) {
		for (int i = 0; i < buttons.length; i++) {
			buttons[i].setMessage(Text.translatable(BOTTOM_NAMES[i]));
			buttons[i].setTooltip(null);
		}
	}

	/** Widths for the bottom bar's buttons. When MTR's names don't fit they get short ones, with the full name on hover. */
	public static int[] fitBottom(int screenWidth, ClickableWidget... buttons) {
		final int budget = screenWidth / 2;
		nameBottom(buttons);
		if (Arrays.stream(buttons).mapToInt(Dashboard41::labelWidth).sum() > budget) {
			for (int i = 0; i < buttons.length; i++) {
				buttons[i].setTooltip(Tooltip.of(buttons[i].getMessage()));
				buttons[i].setMessage(Text.translatable(screenWidth < TIGHT && i == 1 ? "gui.aurelia.dashboard41.operations_tiny" : BOTTOM_SHORT_NAMES[i]));
			}
		}
		return fit(budget, Arrays.stream(buttons).mapToInt(button -> textWidth(button.getMessage()) + 2 * bottomPad(screenWidth)).toArray());
	}

	/** Width left for the top tabs once the map controls have taken theirs. */
	private static int topBudget(int screenWidth, int controls) {
		return Math.max(0, screenWidth - BAR * controls);
	}

	/** Whether the tabs' names fit beside all four map controls. */
	public static boolean topFits(int screenWidth, ClickableWidget... tabs) {
		return Arrays.stream(tabs).mapToInt(Dashboard41::labelWidth).sum() <= topBudget(screenWidth, 4);
	}

	/** Places {@code tabs} from the left edge up to the map controls and returns the right edge. */
	public static int placeTop(int screenWidth, int controls, ClickableWidget... tabs) {
		final int[] ideal = new int[tabs.length];
		for (int i = 0; i < tabs.length; i++) {
			ideal[i] = labelWidth(tabs[i]);
		}
		final int[] widths = fit(topBudget(screenWidth, controls), ideal);
		int x = 0;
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

	/** Both bars, and the version where the top bar has room for it. */
	public static void drawBars(DrawContext context, Screen screen, int tabsEnd) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final int width = screen.width;
		final int height = screen.height;
		context.fill(0, 0, width, BAR, AureliaPalette.SURFACE);
		context.fill(0, BAR - 1, width, BAR, AureliaPalette.LINE);
		context.fill(0, height - BAR, width, height, AureliaPalette.SURFACE);
		context.fill(0, height - BAR, width, height - BAR + 1, AureliaPalette.LINE);
		context.fill(PANEL - 1, BAR, PANEL, height - BAR, AureliaPalette.LINE);

		final Text version = Text.translatable("gui.aurelia.dashboard41.version", version());
		final int versionX = width - BAR * 4 - PAD - textWidth(version);
		if (versionX > tabsEnd + PAD) {
			context.drawTextWithShadow(font, version, versionX, (BAR - 8) / 2, AureliaPalette.TEXT_DIM);
		}
	}

	private static String version() {
		return FabricLoader.getInstance().getModContainer("mtr").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	private static void drawOpenTab(DrawContext context, Box box, Text name) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		// in front of the tab's own label, whichever of the two is drawn first
		context.getMatrices().push();
		context.getMatrices().translate(0, 0, 10);
		context.fill(box.x(), box.y(), box.right(), box.bottom(), AureliaPalette.RAISED_HOVER);
		context.fill(box.x(), box.bottom() - 2, box.right(), box.bottom(), AureliaPalette.LINE_BUILD);
		context.drawText(font, name, box.x() + (box.w() - font.getWidth(name)) / 2, box.y() + (BAR - 8) / 2, AureliaPalette.TEXT, false);
		context.getMatrices().pop();
	}
}
