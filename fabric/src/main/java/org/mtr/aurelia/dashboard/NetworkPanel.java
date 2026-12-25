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
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.MapButton;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.MapPins;
import org.mtr.aurelia.client.screen.DepotHealthScreen;
import org.mtr.aurelia.client.screen.NetworkRows;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.SavedRailBase;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The dashboard's own way through the network: a searchable list down the left for each tab, the map's buttons, and at the
 * foot of the map a card about the picked thing with what can be done with it. Picking in the list moves the map there;
 * clicking a station, a line or a depot on the map picks it, whichever tab is open; the coloured names on the card lead from
 * a station to its lines and from a line to its depots. MTR's list and fields come back while an area or a line is being
 * edited, and every action goes through MTR's own handlers ({@link Dashboard41Access}).
 */
public final class NetworkPanel {

	private static final int BAR = Dashboard41.BAR;
	private static final int SEARCH = 16;
	private static final int MARGIN = 4;
	private static final int PAD = 6;
	private static final int BUTTON = 18;
	private static final int CARD_WIDTH = 300;
	private static final int REFRESH_TICKS = 20;
	private static final int CHIP = 13;
	/** How long the map takes to move to a picked thing. */
	private static final int FLIGHT_MILLIS = 260;
	private static final int RISE_MILLIS = 160;
	/** The colours of the player's pins on the map. */
	private static final int HOME = 0xFFFF7A45;
	private static final int LANDMARK = 0xFFFFC23D;
	/** The map never moves in closer than this when it goes to a picked thing. */
	private static final double CLOSEST = 8;

	/** What was picked last on each tab, so coming back from an editor or a resize finds the same card: an id, or a pin. */
	private static final Map<Integer, Object> PICKED = new HashMap<>();
	private static String searched = "";
	/** The dashboard those belong to; a newly opened one starts without a picked thing. */
	private static WeakReference<Screen> last = new WeakReference<>(null);
	@Nullable
	private static NameColorDataBase onMap;
	private static boolean cardShown;
	private static long readAt = Long.MIN_VALUE / 2;

	private final int panel;
	private final Dashboard41Access access;
	private final Screen screen;
	private final TextFieldWidget search;
	private final PickList<Object> list;
	private final Canvas card = new Canvas(this::drawCard);
	private final AureliaButton edit = button("gui.aurelia.network.edit", true, () -> act(access().atr$edit()));
	private final AureliaButton shape = button("gui.aurelia.network.area", false, this::shape);
	private final AureliaButton go = button("gui.aurelia.dashboard41.teleport", false, this::teleport);
	private final AureliaButton delete = new AureliaButton(new Box(0, 0, BUTTON, BUTTON), Text.translatable("gui.aurelia.network.delete").styled(style -> style.withColor(AureliaPalette.DANGER & 0xFFFFFF)), false, this::delete);
	private final AureliaButton close = button("gui.aurelia.network.close", false, () -> pick(null, false));
	private final Map<Object, DashboardListItem> items = new HashMap<>();
	private final List<Fact> facts = new ArrayList<>();
	/** The lines or depots of the picked thing, as coloured names to go on to. */
	private final List<Chip> chips = new ArrayList<>();
	private final List<MapButton> mapButtons;
	private int tab = Integer.MIN_VALUE;
	private int ticks;
	private boolean open = true;
	private double pressX = Double.NaN;
	private double pressY;
	/** Whether this dashboard has shown the whole network once; not before the server has sent one. */
	private boolean shownWhole;
	private long cardSince;
	/** The way the map is going: from and to as centre x, centre z and scale. Null when it stands still. */
	@Nullable
	private double[] flight;
	private long flightStart;

	private record Fact(Text text, int colour) {
	}

	private static final class Chip {

		private final String name;
		private final int colour;
		private final int tab;
		private final long id;
		private Box box = new Box(0, 0, 0, 0);

		private Chip(String name, int colour, int tab, long id) {
			this.name = name;
			this.colour = colour;
			this.tab = tab;
			this.id = id;
		}
	}

	private NetworkPanel(Screen screen, Dashboard41Access access) {
		this.screen = screen;
		this.access = access;
		panel = Dashboard41.panel(screen.width);
		mapButtons = List.of(
				new MapButton(MapButton.IN, Text.translatable("gui.aurelia.network.zoom_in"), () -> false, () -> zoom(2)),
				new MapButton(MapButton.OUT, Text.translatable("gui.aurelia.network.zoom_out"), () -> false, () -> zoom(0.5)),
				new MapButton(MapButton.WHOLE, Text.translatable("gui.aurelia.network.whole"), () -> false, () -> showWhole(true)),
				new MapButton(MapButton.ME, Text.translatable("gui.aurelia.network.me"), () -> false, this::showMe),
				new MapButton(MapButton.LEVEL, Text.translatable("gui.aurelia.network.level"), access::atr$levelView, () -> access.atr$setLevelView(!access.atr$levelView())));
		int y = BAR + MARGIN;
		for (final MapButton button : mapButtons) {
			place(button, screen.width - MARGIN - MapButton.SIZE, y, MapButton.SIZE);
			// zoom, then where to look, then what to see
			y += MapButton.SIZE + (button == mapButtons.get(1) || button == mapButtons.get(3) ? 5 : 1);
		}
		search = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, 2, BAR + 3, panel - 5, SEARCH - 2, Text.translatable("gui.aurelia.kit.search"));
		search.setMaxLength(40);
		search.setText(searched);
		list = new PickList<>(new Box(0, BAR + SEARCH + 4, panel - 1, 40), AureliaPalette.LINE_BUILD, key -> pick(key, true));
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
		widgets.addAll(panel.mapButtons);
		widgets.addAll(List.of(panel.search, panel.list, panel.card, panel.edit, panel.shape, panel.go, panel.delete, panel.close));
		panel.sync();
		ScreenEvents.beforeRender(screen).register((shown, context, mouseX, mouseY, delta) -> panel.sync());
		ScreenEvents.afterTick(screen).register(shown -> {
			if (++panel.ticks % REFRESH_TICKS == 0) {
				panel.refresh();
			}
		});
		ScreenEvents.remove(screen).register(shown -> {
			onMap = null;
			cardShown = false;
		});
		ScreenMouseEvents.allowMouseClick(screen).register((shown, mouseX, mouseY, button) -> panel.click(mouseX, mouseY, button));
		ScreenMouseEvents.beforeMouseScroll(screen).register((shown, mouseX, mouseY, horizontal, vertical) -> panel.flight = null);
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

	static boolean cardShown() {
		return cardShown;
	}

	/** For MTR's own layout, where no panel reads the network for the map: at most once a second. */
	public static void readForMap() {
		final long now = AureliaMotion.now();
		if (now - readAt > 1000 && MinecraftClient.getInstance().currentScreen instanceof DashboardCameraAccess camera) {
			readAt = now;
			DashboardMapLayers.read(camera.atr$transportMode());
		}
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
		fly();
		if (!shownWhole && !DashboardMapLayers.lines().isEmpty()) {
			shownWhole = true;
			final WidgetMapCameraAccess map = access.atr$camera();
			final var player = MinecraftClient.getInstance().player;
			// only when the map still stands where MTR opens it: another mode or an editor may have handed over its view
			if (player != null && map.atr$scale() == DashboardMapState.DEFAULT_SCALE && Math.abs(map.atr$centerX() - player.getX()) < 2 && Math.abs(map.atr$centerZ() - player.getZ()) < 2) {
				showWhole(false);
			}
		}
		final int bottom = screen.height - (access.atr$hasAddButton() || AureliaClient.magicMenuButton(screen) != null ? BAR : 0);
		if (list.getHeight() != bottom - list.getY()) {
			list.place(new Box(0, BAR + SEARCH + 4, panel - 1, bottom - list.getY()));
		}
		placeCard();
	}

	/** Reads the list again: the server may have sent changes. */
	private void refresh() {
		items.clear();
		DashboardMapLayers.read(screen instanceof DashboardCameraAccess camera ? camera.atr$transportMode() : TransportMode.TRAIN);
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		if (tab == Dashboard41.TAB_PLACES) {
			for (final MapPins.Pin pin : pins()) {
				rows.add(new PickList.Row<>(pin, pinName(pin), Text.literal(pin.x() + ", " + pin.z()), pin == MapPins.home() ? HOME : LANDMARK, PickList.State.NONE));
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
			default -> "places";
		};
	}

	private Text empty() {
		if (tab == Dashboard41.TAB_PLACES) {
			return Text.translatable("gui.aurelia.dashboard41.no_places");
		}
		return Text.translatable("gui.aurelia.network.none." + name() + (MinecraftClientData.hasPermission() ? "" : ".view"));
	}

	/** The home first, then the landmarks. */
	private static List<MapPins.Pin> pins() {
		final List<MapPins.Pin> pins = new ArrayList<>(MapPins.landmarks());
		if (MapPins.home() != null) {
			pins.add(0, MapPins.home());
		}
		return pins;
	}

	private static Text pinName(MapPins.Pin pin) {
		return pin.name().isEmpty() ? Text.translatable("gui.aurelia.dashboard41.home") : Text.literal(pin.name());
	}

	private void pick(@Nullable Object key, boolean goThere) {
		if (key == null) {
			PICKED.remove(tab);
		} else {
			if (!key.equals(PICKED.put(tab, key))) {
				cardSince = AureliaMotion.now();
			}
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
		chips.clear();
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		onMap = item == null ? null : item.data;
		shape.setMessage(Text.translatable(item != null && item.data instanceof Route ? "gui.aurelia.network.stops" : "gui.aurelia.network.area"));
		if (pin != null) {
			facts.add(new Fact(Text.literal(pin.x() + ", " + pin.z()), AureliaPalette.TEXT_DIM));
		} else if (item != null && item.data instanceof Station station) {
			facts.add(new Fact(NetworkRows.platforms(station).copy().append(" · " + TranslationProvider.GUI_MTR_ZONE_NUMBER.getString(station.getZone1())), AureliaPalette.TEXT_DIM));
			final Set<String> names = new HashSet<>();
			station.savedRails.forEach(platform -> platform.routes.stream().sorted().forEach(route -> {
				// the two directions of a line are one line here
				if (names.add(route.getName() + route.getColor())) {
					chips.add(new Chip(MtrBridge.displayName(route.getName()), route.getColor(), Dashboard41.TAB_ROUTES, route.getId()));
				}
			}));
			if (chips.isEmpty()) {
				facts.add(new Fact(Text.translatable("gui.aurelia.network.no_lines"), AureliaPalette.CAUTION));
			}
		} else if (item != null && item.data instanceof Route route) {
			facts.add(new Fact(NetworkRows.route(route).detail(), AureliaPalette.TEXT_DIM));
			route.depots.forEach(depot -> chips.add(new Chip(MtrBridge.displayName(depot.getName()), depot.getColor(), Dashboard41.TAB_DEPOTS, depot.getId())));
			if (chips.isEmpty()) {
				facts.add(new Fact(Text.translatable("gui.aurelia.network.no_depot"), AureliaPalette.CAUTION));
			}
		} else if (item != null && item.data instanceof Depot depot) {
			facts.add(new Fact(Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.rows.siding" : "gui.aurelia.rows.sidings", depot.savedRails.size()), AureliaPalette.TEXT_DIM));
			DepotHealth.check(MtrBridge.depotInfo(depot)).stream().min(Comparator.comparing(problem -> problem.severity() != DepotHealth.Severity.ERROR))
					.ifPresent(worst -> facts.add(new Fact(DepotHealthScreen.describe(worst), worst.severity() == DepotHealth.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION)));
			depot.routes.forEach(route -> chips.add(new Chip(MtrBridge.displayName(route.getName()), route.getColor(), Dashboard41.TAB_ROUTES, route.getId())));
		}
	}

	private void placeCard() {
		final boolean show = open && (item() != null || pin() != null) && !access.atr$mapMenuOpen();
		card.visible = show;
		close.visible = show;
		cardShown = show;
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
		final int width = Math.min(CARD_WIDTH, screen.width - panel - 2 * MARGIN);
		final int inside = width - 2 * PAD - 2;
		final int columns = shown.isEmpty() ? 1 : inside / shown.size() < 52 ? (shown.size() + 1) / 2 : shown.size();
		final int lines = (shown.size() + columns - 1) / columns;
		final int title = titleScale(width) == 2 ? 20 : 12;
		final int text = title + facts.size() * 10 + (chips.isEmpty() ? 0 : CHIP + 4);
		final int height = PAD + text + (lines == 0 ? 0 : 3 + lines * (BUTTON + 2)) + PAD - 2;
		final int left = panel + MARGIN;
		final int rise = Math.round((1 - AureliaMotion.easeOut(AureliaMotion.progress(cardSince, RISE_MILLIS))) * 8);
		final int top = screen.height - MARGIN - height + rise;
		card.place(new Box(left, top, width, height));
		final int each = (inside - (columns - 1) * 3) / columns;
		int at = 0;
		for (final AureliaButton button : shown) {
			place(button, left + PAD + 2 + at % columns * (each + 3), top + PAD + text + 3 + at / columns * (BUTTON + 2), each);
			at++;
		}
		place(close, left + width - 17, top + 4, 13);
		placeChips(left + PAD + 2, top + PAD + title + facts.size() * 10 + 1, left + width - PAD);
	}

	/** In one row; the ones it has no room for are counted at its end. */
	private void placeChips(int x, int y, int right) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final int more = 24;
		for (int i = 0; i < chips.size(); i++) {
			final Chip chip = chips.get(i);
			final int width = Math.min(font.getWidth(chip.name), 110) + 13;
			final boolean fits = x + width + (i == chips.size() - 1 ? 0 : more) <= right;
			chip.box = fits ? new Box(x, y, width, CHIP) : new Box(x, y, 0, 0);
			x = fits ? x + width + 3 : x;
			if (!fits) {
				right = 0;
			}
		}
	}

	/** Twice as large where the name fits, so the card is read from the top down. */
	private int titleScale(int width) {
		return MinecraftClient.getInstance().textRenderer.getWidth(title()) * 2 <= width - 2 * PAD - 20 ? 2 : 1;
	}

	private String title() {
		final DashboardListItem item = item();
		return item == null ? pinName(pin()).getString() : NetworkRows.title(item.data).getString();
	}

	private static void place(ClickableWidget widget, int x, int y, int width) {
		widget.setX(x);
		widget.setY(y);
		widget.setWidth(width);
	}

	private void drawCard(DrawContext context, Box box, Text name, int mouseX, int mouseY) {
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		if (item == null && pin == null) {
			return;
		}
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		context.fill(box.x(), box.y(), box.right(), box.bottom(), AureliaPalette.SURFACE);
		AureliaChrome.frame(context, box.x(), box.y(), box.w(), box.h(), AureliaPalette.OUTLINE);
		context.fill(box.x(), box.y(), box.x() + 4, box.bottom(), item == null ? pin == MapPins.home() ? HOME : LANDMARK : AureliaPalette.visible(item.data.getColor()));
		final int left = box.x() + PAD + 2;
		final int scale = titleScale(box.w());
		context.getMatrices().push();
		context.getMatrices().translate(left, box.y() + PAD, 0);
		context.getMatrices().scale(scale, scale, 1);
		context.drawText(font, OptionList.fitted(font, title(), (box.w() - 2 * PAD - 18) / scale), 0, 0, AureliaPalette.TEXT, false);
		context.getMatrices().pop();
		int y = box.y() + PAD + (scale == 2 ? 20 : 12);
		for (final Fact fact : facts) {
			context.drawText(font, OptionList.fitted(font, fact.text().getString(), box.w() - 2 * PAD - 2), left, y, fact.colour(), false);
			y += 10;
		}
		int hidden = 0;
		int end = left;
		for (final Chip chip : chips) {
			if (chip.box.w() == 0) {
				hidden++;
				continue;
			}
			final Box at = chip.box;
			final boolean hovered = at.contains(mouseX, mouseY);
			context.fill(at.x(), at.y(), at.right(), at.bottom(), hovered ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.OUTLINE);
			context.fill(at.x() + 1, at.y() + 1, at.right() - 1, at.bottom() - 1, hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
			context.fill(at.x() + 1, at.y() + 1, at.x() + 5, at.bottom() - 1, AureliaPalette.visible(chip.colour));
			context.drawText(font, OptionList.fitted(font, chip.name, at.w() - 12), at.x() + 8, at.y() + 3, AureliaPalette.TEXT, false);
			end = at.right() + 3;
		}
		if (hidden > 0) {
			context.drawText(font, "+" + hidden, end + 1, chips.get(0).box.y() + 3, AureliaPalette.TEXT_DIM, false);
		}
	}

	private void act(Consumer<DashboardListItem> action) {
		final DashboardListItem item = item();
		if (item != null) {
			action.accept(item);
		}
	}

	/** A line opens with all of it in view; the map then moves in on the station that is clicked ({@link #release}). */
	private void shape() {
		act(access.atr$redraw());
		if (item() != null && item().data instanceof Route) {
			sync();
			showOnMap();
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
		if (pin == MapPins.home()) {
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
		final int mapWidth = screen.width - panel;
		// in a wide window the card stands beside what it is about, not over it
		final int covered = card.visible && card.getWidth() * 2 > mapWidth ? card.getHeight() + MARGIN : 0;
		final double room = Math.min(mapWidth * 0.75 / Math.max(1, maxX - minX), (screen.height - BAR - covered) * 0.7 / Math.max(1, maxZ - minZ));
		// whole steps of MTR's zoom, which doubles
		final double scale = Math.min(closest, Math.pow(2, Math.floor(Math.log(room) / Math.log(2))));
		flyTo((minX + maxX) / 2, (minZ + maxZ) / 2 + covered / 2.0 / scale, scale);
	}

	/** The whole network, as large as the map has room for; the names under the lowest stations stay in view too. */
	private void showWhole(boolean fly) {
		final double[] box = DashboardMapLayers.lines().bounds();
		if (box == null) {
			showMe();
			return;
		}
		final double scale = Math.max(DashboardMapState.MIN_MTR_SCALE, Math.min(2, Math.min((screen.width - panel - 90) / Math.max(1, box[2] - box[0]), (screen.height - BAR - 50) / Math.max(1, box[3] - box[1]))));
		if (fly) {
			flyTo((box[0] + box[2]) / 2, (box[1] + box[3]) / 2, scale);
		} else {
			access.atr$camera().atr$setView((box[0] + box[2]) / 2, (box[1] + box[3]) / 2, scale);
		}
	}

	private void showMe() {
		final var player = MinecraftClient.getInstance().player;
		if (player != null) {
			flyTo(player.getX(), player.getZ(), Math.max(1, access.atr$camera().atr$scale()));
		}
	}

	private void zoom(double factor) {
		final WidgetMapCameraAccess map = access.atr$camera();
		final double from = flight == null ? map.atr$scale() : flight[5];
		flyTo(flight == null ? map.atr$centerX() : flight[3], flight == null ? map.atr$centerZ() : flight[4], Math.max(DashboardMapState.MIN_MTR_SCALE, Math.min(DashboardMapState.MAX_MTR_SCALE, from * factor)));
	}

	private void flyTo(double x, double z, double scale) {
		final WidgetMapCameraAccess map = access.atr$camera();
		flight = new double[]{map.atr$centerX(), map.atr$centerZ(), map.atr$scale(), x, z, scale};
		flightStart = AureliaMotion.now();
	}

	/** One step of the way to where the map is going; a hand on the map stops it ({@link #click}, the wheel). */
	private void fly() {
		if (flight == null) {
			return;
		}
		final float part = AureliaMotion.progress(flightStart, FLIGHT_MILLIS);
		final double t = AureliaMotion.easeInOut(part);
		access.atr$camera().atr$setView(flight[0] + (flight[3] - flight[0]) * t, flight[1] + (flight[4] - flight[1]) * t, flight[2] * Math.pow(flight[5] / flight[2], t));
		if (part >= 1) {
			access.atr$camera().atr$setView(flight[3], flight[4], flight[5]);
			flight = null;
		}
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
					return false;
				}
			}
			if (button == 0) {
				chips.stream().filter(chip -> chip.box.contains(mouseX, mouseY)).findFirst().ifPresent(chip -> {
					card.playDownSound(MinecraftClient.getInstance().getSoundManager());
					goTo(chip.tab, chip.id, true);
				});
			}
			return false;
		}
		for (final MapButton each : mapButtons) {
			if (each.mouseClicked(mouseX, mouseY, button)) {
				return false;
			}
		}
		if (mouseX >= panel) {
			flight = null;
		}
		if (button == 0 && (open || addingStops()) && !access.atr$mapMenuOpen() && mouseX >= panel && mouseY >= BAR) {
			pressX = mouseX;
			pressY = mouseY;
		}
		return true;
	}

	/** Picks something on another tab and opens that tab. */
	private void goTo(int to, long id, boolean show) {
		if (tab != to) {
			access.atr$openTab(to);
			tab = to;
		}
		pick(id, show);
	}

	/**
	 * A click on the map that was not a drag: the home or a landmark, then a station's dot, then the smallest station or depot
	 * area under it, then a coloured line. Clicking a line again goes on to the next one that runs there.
	 */
	private void release(double mouseX, double mouseY, int button) {
		list.release();
		if (button != 0 || !open && !addingStops() || !(Math.hypot(mouseX - pressX, mouseY - pressY) < 3)) {
			return;
		}
		final WidgetMapCameraAccess camera = access.atr$camera();
		final LineMap.View view = new LineMap.View(panel, BAR, screen.width - panel, screen.height - BAR, camera.atr$centerX(), camera.atr$centerZ(), camera.atr$scale());
		if (!open) {
			final Station clicked = stationAt(view, mouseX, mouseY);
			if (clicked != null && AreaBase.validCorners(clicked)) {
				look(clicked.getMinX(), clicked.getMaxX() + 1, clicked.getMinZ(), clicked.getMaxZ() + 1, CLOSEST);
				flight[5] = Math.max(DashboardMapLayers.PLATFORMS_FROM, flight[5]);
			}
			return;
		}
		final int pin = MapPinLayer.hit(mouseX, mouseY, view.left(), view.top(), view.width(), view.height(), view.centerX(), view.centerZ(), view.scale());
		if (pin != MapPinLayer.NONE) {
			access.atr$openTab(Dashboard41.TAB_PLACES);
			tab = Dashboard41.TAB_PLACES;
			pick(pin == MapPinLayer.HOME ? MapPins.home() : MapPins.landmarks().get(pin), false);
			return;
		}
		if (tab == Dashboard41.TAB_DEPOTS) {
			final Depot depot = smallest(MinecraftClientData.getDashboardInstance().depots, worldX(view, mouseX), worldZ(view, mouseY));
			if (depot != null) {
				pick(depot.getId(), false);
			}
			return;
		}
		final Station station = stationAt(view, mouseX, mouseY);
		if (station != null) {
			goTo(Dashboard41.TAB_STATIONS, station.getId(), false);
			return;
		}
		final List<Long> routes = DashboardMapLayers.lines().routesAt(view, mouseX, mouseY);
		if (!routes.isEmpty()) {
			final int now = tab == Dashboard41.TAB_ROUTES && PICKED.get(tab) instanceof Long id ? routes.indexOf(id) : -1;
			goTo(Dashboard41.TAB_ROUTES, routes.get((now + 1) % routes.size()), false);
		}
	}

	/** Whether stops are being added to a line on a map too far out to click a platform. */
	private boolean addingStops() {
		return !open && tab == Dashboard41.TAB_ROUTES && access.atr$camera().atr$scale() < DashboardMapLayers.PLATFORMS_FROM;
	}

	@Nullable
	private static Station stationAt(LineMap.View view, double x, double y) {
		final Station dot = DashboardMapLayers.lines().stationAt(view, x, y);
		return dot == null ? smallest(MinecraftClientData.getDashboardInstance().stations, worldX(view, x), worldZ(view, y)) : dot;
	}

	private static double worldX(LineMap.View view, double x) {
		return (x - view.left() - view.width() / 2.0) / view.scale() + view.centerX();
	}

	private static double worldZ(LineMap.View view, double y) {
		return (y - view.top() - view.height() / 2.0) / view.scale() + view.centerZ();
	}

	@Nullable
	private static <T extends AreaBase<T, S>, S extends SavedRailBase<S, T>> T smallest(Iterable<T> areas, double x, double z) {
		T best = null;
		double smallest = Double.MAX_VALUE;
		for (final T area : areas) {
			if (AreaBase.validCorners(area) && x >= area.getMinX() && x <= area.getMaxX() + 1 && z >= area.getMinZ() && z <= area.getMaxZ() + 1) {
				final double size = (double) (area.getMaxX() - area.getMinX() + 1) * (area.getMaxZ() - area.getMinZ() + 1);
				if (size < smallest) {
					smallest = size;
					best = area;
				}
			}
		}
		return best;
	}

	/** Something drawn among the screen's widgets that takes no input of its own. */
	static final class Canvas extends ClickableWidget {

		/** Draws into the widget's box. */
		interface Painter {
			void paint(DrawContext context, Box box, Text name, int mouseX, int mouseY);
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
			painter.paint(context, box(), getMessage(), mouseX, mouseY);
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		}
	}
}
