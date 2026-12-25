package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.mod.screen.DashboardScreen;

import javax.annotation.Nullable;
import java.util.List;

/**
 * ATR's dashboard, behind the Look switch "Dashboard layout": the map fills the window, {@link NetworkPanel} floats over its
 * left side, and two small menus stand in its corner: the kind of transport, and everything that is not about the map.
 * {@code Dashboard41Mixin} moves MTR's own widgets; the buttons this layout replaces stay on the screen, hidden, and the
 * new ones press them.
 */
public final class Dashboard41 {

	/** Height of the menus over the map. */
	public static final int BAR = 18;
	/** Between what floats over the map and the edge of the window. */
	public static final int MARGIN = 6;
	public static final int PINS_NONE = 0;
	/** The player's home and landmarks. */
	public static final int PINS_PLACES = 1;
	public static final int TAB_STATIONS = 0;
	public static final int TAB_ROUTES = 1;
	public static final int TAB_DEPOTS = 2;
	public static final int TAB_PLACES = 3;

	private static final int LEAST_PANEL = 134;
	private static final int MAX_PANEL = 210;
	private static final String PANEL_BUTTON_KEY = "gui.aurelia.dashboard_button";
	private static final String ARCHITECTURE_BUTTON_KEY = "gui.aurelia.panel.tab.architecture";

	private Dashboard41() {
	}

	public static boolean active() {
		return AureliaUiSettings.enabled(AureliaUiSettings.ScreenId.DASHBOARD_LAYOUT);
	}

	/** Width of the panel beside or over a map: a third of a small window, less of a large one. */
	public static int panel(int screenWidth) {
		return Math.max(LEAST_PANEL, Math.min(MAX_PANEL, screenWidth * 3 / 10));
	}

	/** Where the panel floats, at its full height. */
	public static Box panelBox(int screenWidth, int screenHeight) {
		return new Box(MARGIN, MARGIN, panel(screenWidth), screenHeight - 2 * MARGIN);
	}

	public static void register() {
		// after everyone who adds a button to MTR's dashboard, so the menu finds them all
		final Identifier last = new Identifier(AureliaClient.MOD_ID, "dashboard");
		ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, last);
		ScreenEvents.AFTER_INIT.register(last, (client, screen, scaledWidth, scaledHeight) -> {
			if (screen instanceof DashboardScreen && screen instanceof Dashboard41Access access && screen instanceof DashboardCameraAccess camera && active()) {
				addMenus(screen, access, camera);
			}
		});
	}

	private static void addMenus(Screen screen, Dashboard41Access access, DashboardCameraAccess camera) {
		final DashboardMode now = UnifiedDashboardClient.modeOfDashboardScreen(screen);
		final DashboardMenu mode = new DashboardMenu(Text.translatable(now.labelKey()));
		for (final Object raw : camera.atr$modeTabs()) {
			if (raw instanceof UnifiedDashboardClient.ModeTabButton tab) {
				mode.row(tab.getMessage(), () -> tab.mode() == now, tab::onPress);
				tab.visible = false;
			}
		}
		final DashboardMenu more = new DashboardMenu(Text.translatable("gui.aurelia.dashboard41.more"));
		final List<ClickableWidget> buttons = Screens.getButtons(screen);
		replaced(more, find(buttons, PANEL_BUTTON_KEY), "gui.aurelia.dashboard41.tools");
		replaced(more, find(buttons, ARCHITECTURE_BUTTON_KEY), ARCHITECTURE_BUTTON_KEY);
		for (final ButtonWidget button : access.atr$menuButtons()) {
			more.row(button.getMessage(), () -> false, button::onPress);
			button.visible = false;
		}
		final int right = screen.width - MARGIN - more.width();
		more.place(right, MARGIN, screen.width);
		mode.place(right - 4 - mode.width(), MARGIN, screen.width);

		final DashboardMenu add = NetworkPanel.add(screen, access);
		buttons.addAll(more.widgets());
		buttons.addAll(mode.widgets());
		menusFirst(screen, more, mode, add);
		final Runnable sync = () -> {
			final boolean free = !AureliaClient.isMagicMenuOpen(screen);
			mode.show(!camera.atr$isEditing() && !mode.isEmpty(), free);
			more.show(true, free);
		};
		sync.run();
		ScreenEvents.beforeRender(screen).register((shown, context, mouseX, mouseY, delta) -> sync.run());
		ScreenKeyboardEvents.allowKeyPress(screen).register((shown, key, scancode, modifiers) -> {
			if (key != GLFW.GLFW_KEY_ESCAPE || !more.isOpen() && !mode.isOpen() && !add.isOpen()) {
				return true;
			}
			more.open(false);
			mode.open(false);
			add.open(false);
			return false;
		});
	}

	/** The menu's own row for a button that had only a picture. */
	private static void replaced(DashboardMenu menu, @Nullable ClickableWidget button, String key) {
		if (button instanceof ButtonWidget pressed) {
			menu.row(Text.translatable(key), () -> false, pressed::onPress);
			pressed.visible = false;
		}
	}

	/** A menu that is open takes the click before anything under it. */
	static void menusFirst(Screen screen, DashboardMenu... menus) {
		ScreenMouseEvents.allowMouseClick(screen).register((shown, mouseX, mouseY, button) -> {
			for (final DashboardMenu menu : menus) {
				if (menu.click(mouseX, mouseY, button)) {
					for (final DashboardMenu other : menus) {
						if (other != menu) {
							other.open(false);
						}
					}
					return false;
				}
			}
			return true;
		});
	}

	@Nullable
	private static ClickableWidget find(List<ClickableWidget> widgets, String key) {
		return widgets.stream().filter(widget -> widget.getMessage().getContent() instanceof TranslatableTextContent content && key.equals(content.getKey())).findFirst().orElse(null);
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
}
