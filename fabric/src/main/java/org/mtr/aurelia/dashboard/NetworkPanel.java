package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.MapPins;
import org.mtr.aurelia.client.screen.DepotHealthScreen;
import org.mtr.aurelia.client.screen.NetworkRows;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The dashboard's own way through the network: a searchable list down the left for all five tabs, and at the foot of the map
 * a card about the picked thing with what can be done with it. Picking in the list moves the map there; clicking a station
 * or depot on the map picks it. MTR's list and fields come back while an area or a line is being edited, and every action
 * goes through MTR's own handlers ({@link Dashboard41Access}).
 */
final class NetworkPanel {

	static final int PANEL = DashboardLayout.PANEL_WIDTH;
	private static final int BAR = Dashboard41.BAR;
	private static final int SEARCH = 16;
	private static final int MARGIN = 4;
	private static final int PAD = 6;
	private static final int BUTTON = 18;
	private static final int CARD_WIDTH = 300;
	private static final int REFRESH_TICKS = 20;
	/** The map never moves in closer than this when it goes to a picked thing. */
	private static final double CLOSEST = 8;

	/** What was picked last on each tab, so coming back from an editor or a resize finds the same card: an id, or a pin. */
	private static final Map<Integer, Object> PICKED = new HashMap<>();
	private static String searched = "";
	/** The dashboard those belong to; a newly opened one starts without a picked thing. */
	private static WeakReference<Screen> last = new WeakReference<>(null);
	@Nullable
	private static NameColorDataBase onMap;

	private final Dashboard41Access access;
	private final Screen screen;
	private final TextFieldWidget search;
	private final PickList<Object> list;
	private final Canvas card = new Canvas(this::drawCard);
	private final AureliaButton edit = button("gui.aurelia.network.edit", true, () -> act(access().atr$edit()));
	private final AureliaButton shape = button("gui.aurelia.network.area", false, () -> act(access().atr$redraw()));
	private final AureliaButton go = button("gui.aurelia.dashboard41.teleport", false, this::teleport);
	private final AureliaButton delete = button("gui.aurelia.network.delete", false, this::delete);
	private final AureliaButton close = button("gui.aurelia.network.close", false, () -> pick(null, false));
	private final Map<Object, DashboardListItem> items = new HashMap<>();
	private final List<Fact> facts = new ArrayList<>();
	private int tab = Integer.MIN_VALUE;
	private int ticks;
	private boolean open = true;
	private double pressX = Double.NaN;
	private double pressY;

	private record Fact(Text text, int colour) {
	}

	private NetworkPanel(Screen screen, Dashboard41Access access) {
		this.screen = screen;
		this.access = access;
		search = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, 2, BAR + 3, PANEL - 5, SEARCH - 2, Text.translatable("gui.aurelia.kit.search"));
		search.setMaxLength(40);
		search.setText(searched);
		list = new PickList<>(new Box(0, BAR + SEARCH + 4, PANEL - 1, 40), AureliaPalette.LINE_BUILD, key -> pick(key, true));
		list.search(searched);
		search.setChangedListener(text -> {
			searched = text;
			list.search(text);
		});
	}

	static void add(Screen screen, Dashboard41Access access) {
		if (last.get() != screen) {
			last = new WeakReference<>(screen);
			PICKED.clear();
			searched = "";
		}
		final NetworkPanel panel = new NetworkPanel(screen, access);
		final List<ClickableWidget> widgets = Screens.getButtons(screen);
		// the card first: its buttons are drawn over it
		widgets.addAll(List.of(panel.search, panel.list, panel.card, panel.edit, panel.shape, panel.go, panel.delete, panel.close));
		panel.sync();
		ScreenEvents.beforeRender(screen).register((shown, context, mouseX, mouseY, delta) -> panel.sync());
		ScreenEvents.afterTick(screen).register(shown -> {
			if (++panel.ticks % REFRESH_TICKS == 0) {
				panel.refresh();
			}
		});
		ScreenEvents.remove(screen).register(shown -> onMap = null);
		ScreenMouseEvents.allowMouseClick(screen).register((shown, mouseX, mouseY, button) -> panel.click(mouseX, mouseY, button));
		ScreenMouseEvents.allowMouseRelease(screen).register((shown, mouseX, mouseY, button) -> {
			panel.release(mouseX, mouseY, button);
			return true;
		});
	}

	/** The station, line or depot to mark on the dashboard's map. */
	@Nullable
	static NameColorDataBase onMap() {
		return onMap;
	}

	private Dashboard41Access access() {
		return access;
	}

	private static AureliaButton button(String key, boolean primary, Runnable press) {
		return new AureliaButton(new Box(0, 0, BUTTON, BUTTON), Text.translatable(key), primary, press);
	}

	/** Follows the tab, the editing state and MAGIC's menu, which draws over the panel. */
	private void sync() {
		final int now = access.atr$openTab();
		if (now != tab) {
			tab = now;
			refresh();
		}
		final boolean editing = screen instanceof DashboardCameraAccess camera && camera.atr$isEditing();
		if (open == editing) {
			refresh();
		}
		open = !editing;
		search.visible = open;
		list.visible = open;
		final boolean free = !AureliaClient.isMagicMenuOpen(screen);
		search.active = free;
		list.active = free;
		final int bottom = screen.height - BAR - (access.atr$hasAddButton() ? BAR : 0);
		if (list.getHeight() != bottom - list.getY()) {
			list.place(new Box(0, BAR + SEARCH + 4, PANEL - 1, bottom - list.getY()));
		}
		placeCard();
	}

	/** Reads the list again: the server may have sent changes. */
	private void refresh() {
		items.clear();
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		if (tab == Dashboard41.TAB_HOMES || tab == Dashboard41.TAB_LANDMARKS) {
			for (final MapPins.Pin pin : pins()) {
				final String at = pin.x() + ", " + pin.z();
				rows.add(PickList.Row.of(pin, pin.name().isEmpty() ? Text.translatable("gui.aurelia.dashboard41.home") : Text.literal(pin.name()), Text.literal(at)));
			}
		} else {
			final TransportMode mode = screen instanceof DashboardCameraAccess camera ? camera.atr$transportMode() : TransportMode.TRAIN;
			final MinecraftClientData data = MinecraftClientData.getDashboardInstance();
			final List<DashboardListItem> found = new ArrayList<>(tab == Dashboard41.TAB_STATIONS ? MinecraftClientData.convertDataSet(data.stations)
					: tab == Dashboard41.TAB_ROUTES ? MinecraftClientData.getFilteredDataSet(mode, data.routes) : MinecraftClientData.getFilteredDataSet(mode, data.depots));
			found.sort(null);
			for (final DashboardListItem item : found) {
				items.put(item.id, item);
				rows.add(row(item));
			}
		}
		list.whenEmpty(empty());
		search.setPlaceholder(Text.translatable("gui.aurelia.network.search." + name(), rows.size()).styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
		final Object picked = PICKED.get(tab);
		if (picked != null && rows.stream().noneMatch(row -> picked.equals(row.value()))) {
			PICKED.remove(tab);
		}
		list.set(rows, PICKED.get(tab));
		readFacts();
	}

	private static PickList.Row<Object> row(DashboardListItem item) {
		final PickList.Row<?> row;
		PickList.State state = PickList.State.NONE;
		if (item.data instanceof Station station) {
			row = NetworkRows.station(station);
		} else if (item.data instanceof Route route) {
			row = NetworkRows.route(route);
		} else {
			final Depot depot = (Depot) item.data;
			row = NetworkRows.depot(depot);
			final int rank = DepotHealth.rank(DepotHealth.check(MtrBridge.depotInfo(depot)));
			state = rank == 0 ? PickList.State.FAULT : rank == 1 ? PickList.State.WARNING : PickList.State.NONE;
		}
		return new PickList.Row<>(item.id, row.title(), row.detail(), row.colour(), state);
	}

	private String name() {
		return switch (tab) {
			case Dashboard41.TAB_STATIONS -> "stations";
			case Dashboard41.TAB_ROUTES -> "routes";
			case Dashboard41.TAB_DEPOTS -> "depots";
			case Dashboard41.TAB_HOMES -> "homes";
			default -> "landmarks";
		};
	}

	private Text empty() {
		if (tab == Dashboard41.TAB_HOMES) {
			return Text.translatable("gui.aurelia.dashboard41.no_home");
		}
		if (tab == Dashboard41.TAB_LANDMARKS) {
			return Text.translatable("gui.aurelia.dashboard41.no_landmarks");
		}
		return Text.translatable("gui.aurelia.network.none." + name() + (MinecraftClientData.hasPermission() ? "" : ".view"));
	}

	private List<MapPins.Pin> pins() {
		if (tab == Dashboard41.TAB_HOMES) {
			final MapPins.Pin home = MapPins.home();
			return home == null ? List.of() : List.of(home);
		}
		return MapPins.landmarks();
	}

	private void pick(@Nullable Object key, boolean goThere) {
		if (key == null) {
			PICKED.remove(tab);
		} else {
			PICKED.put(tab, key);
		}
		refresh();
		placeCard();
		if (goThere) {
			showOnMap();
		}
	}

	@Nullable
	private DashboardListItem item() {
		return items.get(PICKED.get(tab));
	}

	@Nullable
	private MapPins.Pin pin() {
		return PICKED.get(tab) instanceof MapPins.Pin pin ? pin : null;
	}

	/** What the card says about the picked thing. */
	private void readFacts() {
		facts.clear();
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		onMap = item == null ? null : item.data;
		shape.setMessage(Text.translatable(item != null && item.data instanceof Route ? "gui.aurelia.network.stops" : "gui.aurelia.network.area"));
		if (pin != null) {
			facts.add(new Fact(Text.literal(pin.x() + ", " + pin.z()), AureliaPalette.TEXT_DIM));
		} else if (item != null && item.data instanceof Station station) {
			facts.add(new Fact(NetworkRows.station(station).detail(), AureliaPalette.TEXT_DIM));
			final Set<String> lines = new LinkedHashSet<>();
			for (final Platform platform : station.savedRails) {
				platform.routes.forEach(route -> lines.add(MtrBridge.displayName(route.getName())));
			}
			facts.add(lines.isEmpty() ? new Fact(Text.translatable("gui.aurelia.network.no_lines"), AureliaPalette.CAUTION)
					: new Fact(Text.translatable("gui.aurelia.network.lines", String.join(", ", lines)), AureliaPalette.TEXT));
		} else if (item != null && item.data instanceof Route route) {
			facts.add(new Fact(NetworkRows.route(route).detail(), AureliaPalette.TEXT_DIM));
			facts.add(route.depots.isEmpty() ? new Fact(Text.translatable("gui.aurelia.network.no_depot"), AureliaPalette.CAUTION)
					: new Fact(Text.translatable("gui.aurelia.network.depots", String.join(", ", route.depots.stream().map(depot -> MtrBridge.displayName(depot.getName())).toList())), AureliaPalette.TEXT));
		} else if (item != null && item.data instanceof Depot depot) {
			facts.add(new Fact(NetworkRows.depot(depot).detail(), AureliaPalette.TEXT_DIM));
			final List<DepotHealth.Problem> problems = DepotHealth.check(MtrBridge.depotInfo(depot));
			if (problems.isEmpty()) {
				facts.add(new Fact(Text.translatable("gui.aurelia.network.lines", String.join(", ", depot.routes.stream().map(route -> MtrBridge.displayName(route.getName())).toList())), AureliaPalette.TEXT));
			} else {
				final DepotHealth.Problem worst = problems.stream().filter(problem -> problem.severity() == DepotHealth.Severity.ERROR).findFirst().orElse(problems.get(0));
				facts.add(new Fact(DepotHealthScreen.describe(worst), worst.severity() == DepotHealth.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION));
			}
		}
	}

	private void placeCard() {
		final boolean show = open && (item() != null || pin() != null) && !access.atr$mapMenuOpen();
		card.visible = show;
		close.visible = show;
		if (!show) {
			edit.visible = shape.visible = go.visible = delete.visible = false;
			return;
		}
		if (facts.isEmpty()) {
			readFacts();
		}
		final boolean pinned = pin() != null;
		final boolean may = MinecraftClientData.hasPermission();
		edit.visible = shape.visible = !pinned && may;
		delete.visible = pinned || may;
		go.visible = pinned ? MapPins.canTeleport() : item().data instanceof AreaBase && ClientOperators.isOperator(MinecraftClient.getInstance());
		final List<AureliaButton> shown = Stream.of(edit, shape, go, delete).filter(button -> button.visible).toList();
		// the last column of the map stays free for its zoom buttons
		final int width = Math.min(CARD_WIDTH, screen.width - PANEL - 2 * MARGIN - BAR);
		final int inside = width - 2 * PAD;
		final int columns = shown.isEmpty() ? 1 : inside / shown.size() < 52 ? (shown.size() + 1) / 2 : shown.size();
		final int lines = (shown.size() + columns - 1) / columns;
		final int height = PAD + 12 + facts.size() * 10 + (lines == 0 ? 0 : 3 + lines * (BUTTON + 2)) + PAD - 2;
		final int left = PANEL + MARGIN;
		final int top = screen.height - BAR - MARGIN - height;
		card.place(new Box(left, top, width, height));
		final int each = (inside - (columns - 1) * 3) / columns;
		int at = 0;
		for (final AureliaButton button : shown) {
			place(button, left + PAD + at % columns * (each + 3), top + PAD + 12 + facts.size() * 10 + 3 + at / columns * (BUTTON + 2), each);
			at++;
		}
		place(close, left + width - 16, top + 3, 13);
	}

	private static void place(ClickableWidget widget, int x, int y, int width) {
		widget.setX(x);
		widget.setY(y);
		widget.setWidth(width);
	}

	private void drawCard(DrawContext context, Box box, Text name) {
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		if (item == null && pin == null) {
			return;
		}
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		context.fill(box.x(), box.y(), box.right(), box.bottom(), AureliaPalette.SURFACE);
		AureliaChrome.frame(context, box.x(), box.y(), box.w(), box.h(), AureliaPalette.OUTLINE);
		context.fill(box.x(), box.y(), box.x() + 3, box.bottom(), item == null ? AureliaPalette.LINE_WORLD : 0xFF000000 | item.data.getColor());
		final int left = box.x() + PAD + 2;
		final String title = item == null ? pin.name().isEmpty() ? Text.translatable("gui.aurelia.dashboard41.home").getString() : pin.name() : NetworkRows.title(item.data).getString();
		context.drawText(font, OptionList.fitted(font, title, box.w() - 2 * PAD - 16), left, box.y() + PAD, AureliaPalette.TEXT, false);
		int y = box.y() + PAD + 12;
		for (final Fact fact : facts) {
			context.drawText(font, OptionList.fitted(font, fact.text().getString(), box.w() - 2 * PAD - 2), left, y, fact.colour(), false);
			y += 10;
		}
	}

	private void act(Consumer<DashboardListItem> action) {
		final DashboardListItem item = item();
		if (item != null) {
			action.accept(item);
		}
	}

	private void teleport() {
		final MapPins.Pin pin = pin();
		if (pin != null) {
			MapPins.teleport(pin);
		} else {
			act(item -> StationTeleport.teleport((AreaBase<?, ?>) item.data));
		}
	}

	private void delete() {
		final MapPins.Pin pin = pin();
		if (pin == null) {
			act(access.atr$delete());
			return;
		}
		if (tab == Dashboard41.TAB_HOMES) {
			MapPins.removeHome();
		} else {
			MapPins.removeLandmark(MapPins.landmarks().indexOf(pin));
		}
		pick(null, false);
	}

	/** Moves the map so that the picked thing fills most of the room above the card. */
	private void showOnMap() {
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		if (pin != null) {
			look(pin.x(), pin.x() + 1, pin.z(), pin.z() + 1, access.atr$camera().atr$scale());
		} else if (item != null && item.data instanceof AreaBase<?, ?> area) {
			if (AreaBase.validCorners(area)) {
				look(area.getMinX(), area.getMaxX() + 1, area.getMinZ(), area.getMaxZ() + 1, CLOSEST);
			}
		} else if (item != null && item.data instanceof Route route) {
			final List<Position> stops = stops(route);
			if (!stops.isEmpty()) {
				look(stops.stream().mapToLong(Position::getX).min().getAsLong(), stops.stream().mapToLong(Position::getX).max().getAsLong() + 1,
						stops.stream().mapToLong(Position::getZ).min().getAsLong(), stops.stream().mapToLong(Position::getZ).max().getAsLong() + 1, CLOSEST / 2);
			}
		}
	}

	private void look(double minX, double maxX, double minZ, double maxZ, double closest) {
		final int covered = card.visible ? card.getHeight() + MARGIN : 0;
		final double room = Math.min((screen.width - PANEL) * 0.75 / Math.max(1, maxX - minX), (screen.height - 2 * BAR - covered) * 0.7 / Math.max(1, maxZ - minZ));
		// whole steps of MTR's zoom, which doubles
		final double scale = Math.min(closest, Math.pow(2, Math.floor(Math.log(room) / Math.log(2))));
		access.atr$camera().atr$setView((minX + maxX) / 2, (minZ + maxZ) / 2 + covered / 2.0 / scale, scale);
	}

	/** Where a line stops, in order; stops whose platform is gone are left out. */
	static List<Position> stops(Route route) {
		final List<Position> stops = new ArrayList<>();
		route.getRoutePlatforms().forEach(stop -> {
			if (stop.platform != null) {
				stops.add(stop.platform.getMidPosition());
			}
		});
		return stops;
	}

	/** The card takes every click on it, before the map under it sees one. */
	private boolean click(double mouseX, double mouseY, int button) {
		pressX = Double.NaN;
		if (card.visible && card.box().contains(mouseX, mouseY)) {
			for (final AureliaButton each : List.of(edit, shape, go, delete, close)) {
				if (each.mouseClicked(mouseX, mouseY, button)) {
					break;
				}
			}
			return false;
		}
		if (button == 0 && open && tab != Dashboard41.TAB_ROUTES && !access.atr$mapMenuOpen()
				&& mouseX >= PANEL && mouseY >= BAR && mouseY < screen.height - BAR) {
			pressX = mouseX;
			pressY = mouseY;
		}
		return true;
	}

	/** A click on the map that was not a drag picks the smallest station or depot under it. */
	private void release(double mouseX, double mouseY, int button) {
		list.release();
		if (button != 0 || !open || !(Math.hypot(mouseX - pressX, mouseY - pressY) < 3)) {
			return;
		}
		final WidgetMapCameraAccess camera = access.atr$camera();
		final double x = (mouseX - PANEL - (screen.width - PANEL) / 2.0) / camera.atr$scale() + camera.atr$centerX();
		final double z = (mouseY - screen.height / 2.0) / camera.atr$scale() + camera.atr$centerZ();
		DashboardListItem best = null;
		double smallest = Double.MAX_VALUE;
		for (final DashboardListItem item : items.values()) {
			if (item.data instanceof AreaBase<?, ?> area && AreaBase.validCorners(area) && x >= area.getMinX() && x <= area.getMaxX() + 1 && z >= area.getMinZ() && z <= area.getMaxZ() + 1) {
				final double size = (double) (area.getMaxX() - area.getMinX() + 1) * (area.getMaxZ() - area.getMinZ() + 1);
				if (size < smallest) {
					smallest = size;
					best = item;
				}
			}
		}
		if (best != null) {
			pick(best.id, false);
		}
	}

	/** Something drawn among the screen's widgets that takes no input of its own. */
	static final class Canvas extends ClickableWidget {

		/** Draws into the widget's box. */
		interface Painter {
			void paint(DrawContext context, Box box, Text name);
		}

		private final Painter painter;

		Canvas(Painter painter) {
			super(0, 0, 0, 0, Text.empty());
			this.painter = painter;
			active = false;
		}

		void place(Box box) {
			NetworkPanel.place(this, box.x(), box.y(), box.w());
			height = box.h();
		}

		Box box() {
			return new Box(getX(), getY(), width, height);
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			painter.paint(context, box(), getMessage());
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		}
	}
}
