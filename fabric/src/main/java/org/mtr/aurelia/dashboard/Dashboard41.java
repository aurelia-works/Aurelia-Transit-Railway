package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.mod.screen.DashboardScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * ATR's dashboard, behind the Look switch "Dashboard layout": the map from the top bar down to the foot of the window, the
 * list beside it, and one bar on top with what the list shows, the kind of transport and a menu for everything that is not
 * about the map. {@code Dashboard41Mixin} moves MTR's own widgets; the buttons this layout replaces stay on the screen,
 * hidden, and the new ones press them. {@link NetworkPanel} is the list, the card about the picked thing and the map's buttons.
 */
public final class Dashboard41 {

	/** Height of the top bar and of the button under the list. */
	public static final int BAR = 20;
	public static final int PINS_NONE = 0;
	/** The player's home and landmarks. */
	public static final int PINS_PLACES = 1;
	public static final int TAB_STATIONS = 0;
	public static final int TAB_ROUTES = 1;
	public static final int TAB_DEPOTS = 2;
	public static final int TAB_PLACES = 3;

	private static final int PAD = 6;
	private static final int MAX_PANEL = 200;
	private static final String PANEL_BUTTON_KEY = "gui.aurelia.dashboard_button";
	private static final String ARCHITECTURE_BUTTON_KEY = "gui.aurelia.panel.tab.architecture";

	private Dashboard41() {
	}

	public static boolean active() {
		return AureliaUiSettings.enabled(AureliaUiSettings.ScreenId.DASHBOARD_LAYOUT);
	}

	/** Width of the list: MTR's, and wider where the window has room for longer names. */
	public static int panel(int screenWidth) {
		return Math.max(DashboardLayout.PANEL_WIDTH, Math.min(MAX_PANEL, screenWidth * 3 / 10));
	}

	public static void register() {
		// after everyone who adds a button to MTR's dashboard, so the menu finds them all
		final Identifier last = new Identifier(AureliaClient.MOD_ID, "dashboard");
		ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, last);
		ScreenEvents.AFTER_INIT.register(last, (client, screen, scaledWidth, scaledHeight) -> {
			if (screen instanceof DashboardScreen && screen instanceof Dashboard41Access access && screen instanceof DashboardCameraAccess camera && active()) {
				new Bar(screen, access, camera);
			}
		});
	}

	/** The top bar of one opened dashboard. */
	private static final class Bar {

		private final Screen screen;
		private final Dashboard41Access access;
		private final DashboardCameraAccess camera;
		private final ButtonWidget places;
		private final ClickableWidget[] tabs;
		private final DashboardMode now;
		private final NetworkPanel.Canvas bar = new NetworkPanel.Canvas(this::drawTabs);
		private final List<ClickableWidget> modes = new ArrayList<>();
		private final DashboardMenu mode;
		private final DashboardMenu more = new DashboardMenu(Text.translatable("gui.aurelia.dashboard41.more"));
		/** Whether the kinds of transport stand in the bar as tabs; in a small window they are a list. */
		private final boolean modeTabs;

		private Bar(Screen screen, Dashboard41Access access, DashboardCameraAccess camera) {
			this.screen = screen;
			this.access = access;
			this.camera = camera;
			places = ButtonWidget.builder(Text.translatable("gui.aurelia.dashboard41.places"), button -> access.atr$setPinTab(PINS_PLACES)).dimensions(0, 0, BAR, BAR).build();

			now = UnifiedDashboardClient.modeOfDashboardScreen(screen);
			mode = new DashboardMenu(Text.translatable(now.labelKey()));
			for (final Object raw : camera.atr$modeTabs()) {
				if (raw instanceof UnifiedDashboardClient.ModeTabButton tab) {
					modes.add(tab);
					mode.row(tab.getMessage(), () -> tab.mode() == now, tab::onPress);
				}
			}
			final List<ClickableWidget> buttons = Screens.getButtons(screen);
			replaced(find(buttons, PANEL_BUTTON_KEY), "gui.aurelia.dashboard41.tools");
			replaced(find(buttons, ARCHITECTURE_BUTTON_KEY), ARCHITECTURE_BUTTON_KEY);
			final List<ButtonWidget> mtr = access.atr$menuButtons();
			for (final ButtonWidget button : mtr) {
				more.row(button.getMessage(), () -> false, button::onPress);
				button.visible = false;
			}

			tabs = access.atr$tabs(places);
			int wanted = more.width();
			for (final ClickableWidget tab : tabs) {
				wanted += labelWidth(tab);
			}
			final int modesWidth = modes.stream().mapToInt(Dashboard41::labelWidth).sum();
			modeTabs = wanted + modesWidth + 3 * BAR <= screen.width;
			more.place(screen.width - more.width(), screen.width);
			int right = screen.width - more.width();
			if (modeTabs) {
				int x = right - modesWidth;
				right = x;
				for (final ClickableWidget tab : modes) {
					Dashboard41.place(tab, x, labelWidth(tab));
					x += labelWidth(tab);
				}
			} else {
				modes.forEach(tab -> tab.visible = false);
				right -= mode.width();
				mode.place(right, screen.width);
			}
			placeTop(right, tabs);
			placeMagic();

			buttons.add(places);
			menusFirst(screen, more, mode);
			NetworkPanel.add(screen, access);
			// over the tabs, which keep taking the clicks
			bar.place(new Box(0, 0, screen.width, BAR));
			buttons.add(bar);
			buttons.addAll(more.widgets());
			buttons.addAll(mode.widgets());
			sync();

			ScreenEvents.beforeRender(screen).register((shown, context, mouseX, mouseY, delta) -> sync());
			ScreenKeyboardEvents.allowKeyPress(screen).register((shown, key, scancode, modifiers) -> {
				if (key == GLFW.GLFW_KEY_ESCAPE && (more.isOpen() || mode.isOpen())) {
					more.open(false);
					mode.open(false);
					return false;
				}
				return true;
			});
		}

		/** The menu's own row for a button that had only a picture. */
		private void replaced(@Nullable ClickableWidget button, String key) {
			if (button instanceof ButtonWidget pressed) {
				more.row(Text.translatable(key), () -> false, pressed::onPress);
				pressed.visible = false;
			}
		}

		/** MAGIC opens its menu above its button, so that one stands at the foot of the list, beside the button that adds things. */
		private void placeMagic() {
			final ClickableWidget magic = AureliaClient.magicMenuButton(screen);
			if (magic != null) {
				final int x = panel(screen.width) - BAR;
				magic.setX(x);
				magic.setY(screen.height - BAR);
				magic.setWidth(BAR);
				access.atr$addButtons().forEach(button -> button.setWidth(x));
			}
		}

		private void sync() {
			final boolean editing = camera.atr$isEditing();
			places.active = !editing && access.atr$pinTab() == PINS_NONE;
			final boolean free = !AureliaClient.isMagicMenuOpen(screen);
			mode.show(!modeTabs, !editing && free);
			more.show(true, free);
		}

		private void drawTabs(DrawContext context, Box box, Text name, int mouseX, int mouseY) {
			final ClickableWidget open = access.atr$openTabButton() != null ? access.atr$openTabButton() : places;
			final boolean editing = camera.atr$isEditing();
			// in front of the tabs' own faces, whichever is drawn first
			context.getMatrices().push();
			context.getMatrices().translate(0, 0, 10);
			for (final ClickableWidget tab : tabs) {
				drawTab(context, new Box(tab.getX(), 0, tab.getWidth(), BAR), tab.getMessage(), tab == open, tab.active && !(editing && tab == places), true, mouseX, mouseY);
			}
			if (modeTabs) {
				for (final ClickableWidget tab : modes) {
					drawTab(context, new Box(tab.getX(), 0, tab.getWidth(), BAR), tab.getMessage(), tab instanceof UnifiedDashboardClient.ModeTabButton button && button.mode() == now, tab.active, false, mouseX, mouseY);
				}
			}
			context.getMatrices().pop();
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

	/** Places the tabs from the left edge, up to {@code room} wide. */
	private static void placeTop(int room, ClickableWidget... tabs) {
		final int[] ideal = new int[tabs.length];
		for (int i = 0; i < tabs.length; i++) {
			ideal[i] = labelWidth(tabs[i]);
		}
		final int[] widths = fit(room, ideal);
		int x = 0;
		for (int i = 0; i < tabs.length; i++) {
			place(tabs[i], x, widths[i]);
			x += widths[i];
		}
	}

	private static void place(ClickableWidget widget, int x, int width) {
		widget.setX(x);
		widget.setY(0);
		widget.setWidth(width);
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
		return MinecraftClient.getInstance().textRenderer.getWidth(widget.getMessage()) + PAD * 2;
	}

	/** The top bar and the panel's own face, which can be wider than MTR's. */
	public static void drawBars(DrawContext context, Screen screen) {
		final int panel = panel(screen.width);
		context.fill(0, BAR, panel, screen.height, AureliaPalette.SURFACE);
		context.fill(0, 0, screen.width, BAR, AureliaPalette.CHROME);
		context.fill(0, BAR - 1, screen.width, BAR, AureliaPalette.LINE);
		context.fill(panel - 1, BAR, panel, screen.height, AureliaPalette.LINE);
	}

	/** One tab of the bar: a word, lit under the pointer; the open one is marked. Buttons with borders would make the bar louder than the map. */
	private static void drawTab(DrawContext context, Box box, Text name, boolean open, boolean usable, boolean marked, int mouseX, int mouseY) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final boolean hovered = usable && !open && box.contains(mouseX, mouseY);
		context.fill(box.x(), box.y(), box.right(), box.bottom() - 1, open || hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.CHROME);
		context.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), AureliaPalette.LINE);
		if (open && marked) {
			context.fill(box.x(), box.bottom() - 2, box.right(), box.bottom(), AureliaPalette.LINE_BUILD);
		}
		final int colour = open || hovered ? AureliaPalette.TEXT : usable ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT_DISABLED;
		context.drawText(font, OptionList.fitted(font, name.getString(), box.w() - 4), box.x() + Math.max(2, (box.w() - font.getWidth(name)) / 2), box.y() + (BAR - 8) / 2, colour, false);
	}
}
