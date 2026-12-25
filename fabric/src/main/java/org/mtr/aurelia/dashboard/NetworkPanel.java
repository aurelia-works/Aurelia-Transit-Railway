package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.MapButton;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.MapPins;
import org.mtr.aurelia.client.map.PinNameScreen;
import org.mtr.aurelia.client.screen.DepotHealthScreen;
import org.mtr.aurelia.client.screen.NetworkRows;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFont;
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
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.SavedRailBase;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.mod.data.ArrivalsCacheClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The dashboard's one panel, floating over the map: a search over everything the railway has, grouped into lines, stations,
 * depots and places. Picking something, in the list or on the map, turns the same panel into that thing's card, with its
 * stops or lines to go on to and what can be done with it; "All" turns it back. MTR's list and fields take the panel over
 * while an area or a line is being edited, and every action goes through MTR's own handlers ({@link Dashboard41Access}).
 */
public final class NetworkPanel {

	private static final int PAD = 8;
	private static final int BUTTON = 18;
	private static final int REFRESH_TICKS = 40;
	/** How long the map takes to move to a picked thing. */
	private static final int FLIGHT_MILLIS = 320;
	private static final int TURN_MILLIS = 180;
	private static final int NEXT_TRAINS = 3;
	/** The colours of the player's pins on the map. */
	private static final int HOME = 0xFFFF7A45;
	private static final int LANDMARK = 0xFFFFC23D;
	/** The map never moves in closer than this when it goes to a picked thing. */
	private static final double CLOSEST = 8;

	/** One thing of the railway: which tab of MTR's dashboard it is on, and its id. {@code at} tells two calls of a line at one station apart. */
	private record Key(int tab, long id, int at) {
		private Key(int tab, long id) {
			this(tab, id, 0);
		}
	}

	/** What was picked last, so coming back from an editor or a resize finds the same card: a {@link Key} or a pin. */
	@Nullable
	private static Object picked;
	private static String searched = "";
	private static final Set<String> FOLDED = new HashSet<>();
	/** The dashboard those belong to; a newly opened one starts afresh. */
	private static WeakReference<Screen> last = new WeakReference<>(null);
	@Nullable
	private static NameColorDataBase onMap;
	/** What the panel covers of the map now; null while no dashboard with one is open. */
	@Nullable
	private static Box covered;
	private static long readAt = Long.MIN_VALUE / 2;

	private final Dashboard41Access access;
	private final Screen screen;
	/** The panel at its full height. */
	private final Box full;
	private final TextFieldWidget search;
	private final PickList<Object> list;
	/** What belongs to the picked thing: a line's stops, a station's or depot's lines. */
	private final PickList<Object> related;
	private final Canvas card = new Canvas(this::drawCard);
	private final Back back = new Back(() -> pick(null, false));
	private final AureliaButton edit = button("gui.aurelia.network.edit", true, () -> act(access().atr$edit()));
	private final AureliaButton shape = button("gui.aurelia.network.area", false, this::shape);
	private final AureliaButton go = button("gui.aurelia.dashboard41.teleport", false, this::teleport);
	private final AureliaButton delete = new AureliaButton(new Box(0, 0, BUTTON, BUTTON), Text.translatable("gui.aurelia.network.delete").styled(style -> style.withColor(AureliaPalette.DANGER & 0xFFFFFF)), false, this::delete);
	private final DashboardMenu add = new DashboardMenu(Text.translatable("gui.aurelia.network.add"));
	private final Map<Key, DashboardListItem> items = new HashMap<>();
	private final List<Fact> facts = new ArrayList<>();
	private final List<MapButton> mapButtons;
	private int ticks;
	private boolean open = true;
	private double pressX = Double.NaN;
	private double pressY;
	/** Whether this dashboard has shown the whole network once; not before the server has sent one. */
	private boolean shownWhole;
	private long turned;
	/** The way the map is going: from and to as centre x, centre z and scale. Null when it stands still. */
	@Nullable
	private double[] flight;
	private long flightStart;

	private record Fact(Text text, int colour) {
	}

	private NetworkPanel(Screen screen, Dashboard41Access access) {
		this.screen = screen;
		this.access = access;
		full = Dashboard41.panelBox(screen.width, screen.height);
		mapButtons = List.of(
				new MapButton(MapButton.IN, Text.translatable("gui.aurelia.network.zoom_in"), () -> false, () -> zoom(2)),
				new MapButton(MapButton.OUT, Text.translatable("gui.aurelia.network.zoom_out"), () -> false, () -> zoom(0.5)),
				new MapButton(MapButton.WHOLE, Text.translatable("gui.aurelia.network.whole"), () -> false, () -> showWhole(true)),
				new MapButton(MapButton.ME, Text.translatable("gui.aurelia.network.me"), () -> false, this::showMe),
				new MapButton(MapButton.LEVEL, Text.translatable("gui.aurelia.network.level"), access::atr$levelView, () -> access.atr$setLevelView(!access.atr$levelView())));
		int y = screen.height - Dashboard41.MARGIN - MapButton.SIZE;
		for (int i = mapButtons.size() - 1; i >= 0; i--) {
			place(mapButtons.get(i), screen.width - Dashboard41.MARGIN - MapButton.SIZE, y, MapButton.SIZE);
			// zoom, then where to look, then what to see
			y -= MapButton.SIZE + (i == 2 || i == 4 ? 5 : 1);
		}
		search = new TextFieldWidget(AureliaFont.ui(), full.x() + PAD - 1, full.y() + PAD - 1, full.w() - 2 * PAD + 2, 16, Text.translatable("gui.aurelia.network.search"));
		search.setPlaceholder(Text.literal(OptionList.fitted(AureliaFont.ui(), Text.translatable("gui.aurelia.network.search").getString(), full.w() - 2 * PAD - 8)).styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
		search.setMaxLength(40);
		search.setText(searched);
		list = new PickList<>(new Box(full.x() + 3, full.y() + 26, full.w() - 5, 40), AureliaPalette.ACCENT, key -> pick(key, true)).foldable(FOLDED);
		list.search(searched);
		related = new PickList<>(new Box(full.x() + 3, 0, full.w() - 5, 40), AureliaPalette.ACCENT, key -> {
			// a platform outside every station is a stop, but nothing of its own to go to
			if (key instanceof Key one && one.tab >= 0) {
				pick(new Key(one.tab, one.id), true);
			}
		});
		search.setChangedListener(text -> {
			searched = text;
			list.search(text);
		});
		final MinecraftClient client = MinecraftClient.getInstance();
		if (MinecraftClientData.hasPermission()) {
			final List<ClickableWidget> mtr = access.atr$addButtons();
			add.row(Text.translatable("gui.aurelia.network.add.station"), () -> false, () -> start(Dashboard41.TAB_STATIONS, mtr.get(0)));
			add.row(Text.translatable("gui.aurelia.network.add.line"), () -> false, () -> start(Dashboard41.TAB_ROUTES, mtr.get(1)));
			add.row(Text.translatable("gui.aurelia.network.add.depot"), () -> false, () -> start(Dashboard41.TAB_DEPOTS, mtr.get(2)));
		}
		if (client.player != null) {
			final int x = client.player.getBlockX();
			final int z = client.player.getBlockZ();
			add.row(Text.translatable("gui.aurelia.network.add.landmark"), () -> false, () -> client.setScreen(new PinNameScreen(screen, x, z)));
			add.row(Text.translatable("gui.aurelia.network.add.home"), () -> false, () -> {
				MapPins.setHome(x, z);
				refresh();
			});
		}
		final ClickableWidget magic = AureliaClient.magicMenuButton(screen);
		add.wide(full.x() + PAD - 1, full.bottom() - PAD - BUTTON + 1, full.w() - 2 * PAD + 2 - (magic == null ? 0 : BUTTON + 4), true);
		if (magic != null) {
			// MAGIC opens its menu above its button
			magic.setX(full.right() - PAD - BUTTON + 1);
			magic.setY(full.bottom() - PAD - BUTTON + 1);
			magic.setWidth(BUTTON);
		}
	}

	/** @return the panel's menu, for the screen to give clicks to first */
	static DashboardMenu add(Screen screen, Dashboard41Access access) {
		if (last.get() != screen) {
			last = new WeakReference<>(screen);
			picked = null;
			searched = "";
			FOLDED.clear();
		}
		final NetworkPanel panel = new NetworkPanel(screen, access);
		final List<ClickableWidget> widgets = Screens.getButtons(screen);
		// the card first: its buttons are drawn over it
		widgets.addAll(panel.mapButtons);
		widgets.addAll(List.of(panel.search, panel.list, panel.card, panel.back, panel.related, panel.edit, panel.shape, panel.go, panel.delete));
		widgets.addAll(panel.add.widgets());
		panel.refresh();
		panel.sync();
		ScreenEvents.beforeRender(screen).register((shown, context, mouseX, mouseY, delta) -> panel.sync());
		ScreenEvents.afterTick(screen).register(shown -> {
			if (++panel.ticks % REFRESH_TICKS == 0) {
				panel.refresh();
			}
		});
		ScreenEvents.remove(screen).register(shown -> {
			onMap = null;
			covered = null;
		});
		ScreenMouseEvents.allowMouseClick(screen).register((shown, mouseX, mouseY, button) -> panel.click(mouseX, mouseY, button));
		ScreenMouseEvents.beforeMouseScroll(screen).register((shown, mouseX, mouseY, horizontal, vertical) -> {
			if (!covers(mouseX, mouseY)) {
				panel.flight = null;
			}
		});
		ScreenMouseEvents.allowMouseRelease(screen).register((shown, mouseX, mouseY, button) -> {
			panel.release(mouseX, mouseY, button);
			return true;
		});
		return panel.add;
	}

	/** The station, line or depot to mark on the dashboard's map. */
	@Nullable
	static NameColorDataBase onMap() {
		return onMap;
	}

	/** Whether the panel lies over the map at a point of the screen, so the map must not take it. */
	public static boolean covers(double mouseX, double mouseY) {
		return covered != null && covered.contains(mouseX, mouseY);
	}

	/** Draws the panel's face, under everything on it. */
	public static void drawFace(DrawContext context) {
		if (covered != null) {
			AureliaChrome.panel(context, covered.x(), covered.y(), covered.w(), covered.h(), AureliaPalette.SURFACE);
		}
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

	private TransportMode mode() {
		return screen instanceof DashboardCameraAccess camera ? camera.atr$transportMode() : TransportMode.TRAIN;
	}

	/** Opens the tab of MTR's dashboard a thing is made on and presses MTR's button for it. */
	private void start(int tab, ClickableWidget button) {
		picked = null;
		access.atr$openTab(tab);
		if (button instanceof ButtonWidget pressed) {
			pressed.onPress();
		}
		refresh();
	}

	/** Follows the editing state and MAGIC's menu, which draws over the panel. */
	private void sync() {
		final boolean editing = screen instanceof DashboardCameraAccess camera && camera.atr$isEditing();
		if (open == editing) {
			open = !editing;
			turned = AureliaMotion.now();
			refresh();
		}
		final boolean free = !AureliaClient.isMagicMenuOpen(screen);
		final boolean all = open && !detail();
		search.visible = all;
		list.visible = all;
		search.active = free;
		list.active = free;
		add.show(all && !add.isEmpty(), free);
		final ClickableWidget magic = AureliaClient.magicMenuButton(screen);
		if (magic != null) {
			magic.visible = all;
		}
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
		covered = full;
		final int foot = add.isEmpty() && magic == null ? PAD : PAD + BUTTON + 5;
		if (list.getHeight() != full.bottom() - foot - list.getY()) {
			list.place(new Box(list.getX(), list.getY(), list.getWidth(), full.bottom() - foot - list.getY()));
		}
		placeCard();
	}

	/** Reads the list again: the server may have sent changes. */
	private void refresh() {
		items.clear();
		DashboardMapLayers.read(mode());
		final MinecraftClientData data = MinecraftClientData.getDashboardInstance();
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		group(rows, "gui.aurelia.rows.lines", Dashboard41.TAB_ROUTES, MinecraftClientData.getFilteredDataSet(mode(), data.routes));
		group(rows, "gui.aurelia.rows.stations", Dashboard41.TAB_STATIONS, MinecraftClientData.convertDataSet(data.stations));
		group(rows, "gui.aurelia.rows.depots", Dashboard41.TAB_DEPOTS, MinecraftClientData.getFilteredDataSet(mode(), data.depots));
		final List<MapPins.Pin> pins = pins();
		if (!pins.isEmpty()) {
			rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.dashboard41.places"), Text.literal(String.valueOf(pins.size()))));
			for (final MapPins.Pin pin : pins) {
				rows.add(new PickList.Row<>(pin, pinName(pin), Text.literal(pin.x() + ", " + pin.z()), pin == MapPins.home() ? HOME : LANDMARK, PickList.State.NONE));
			}
		}
		list.whenEmpty(Text.translatable(MinecraftClientData.hasPermission() ? "gui.aurelia.network.none" : "gui.aurelia.network.none.view"));
		if (picked instanceof Key key ? !items.containsKey(key) : picked != null && !pins.contains(picked)) {
			picked = null;
		}
		list.set(rows, null);
		readFacts();
	}

	private void group(List<PickList.Row<Object>> rows, String heading, int tab, Collection<DashboardListItem> things) {
		if (things.isEmpty()) {
			return;
		}
		rows.add(PickList.Row.heading(Text.translatable(heading), Text.literal(String.valueOf(things.size()))));
		things.stream().sorted().forEach(item -> {
			final Key key = new Key(tab, item.id);
			items.put(key, item);
			rows.add(row(item.data, key));
		});
	}

	private static PickList.Row<Object> row(NameColorDataBase data, Key key) {
		final PickList.Row<?> row;
		PickList.State state = PickList.State.NONE;
		if (data instanceof Station station) {
			row = NetworkRows.station(station);
		} else if (data instanceof Route route) {
			row = NetworkRows.route(route);
		} else {
			final Depot depot = (Depot) data;
			row = NetworkRows.depot(depot);
			final int rank = DepotHealth.rank(DepotHealth.check(MtrBridge.depotInfo(depot)));
			state = rank == 0 ? PickList.State.FAULT : rank == 1 ? PickList.State.WARNING : PickList.State.NONE;
		}
		return new PickList.Row<>(key, row.title(), row.detail(), row.colour(), state);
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

	private void pick(@Nullable Object thing, boolean goThere) {
		if (thing == null ? picked != null : !thing.equals(picked)) {
			turned = AureliaMotion.now();
			related.search("");
		}
		picked = thing;
		if (thing instanceof Key key && access.atr$openTab() != key.tab) {
			// MTR's handlers and its map ask which tab is open
			access.atr$openTab(key.tab);
		}
		refresh();
		sync();
		if (goThere) {
			showOnMap();
		}
	}

	private boolean detail() {
		return item() != null || pin() != null;
	}

	@Nullable
	private DashboardListItem item() {
		return picked instanceof Key key ? items.get(key) : null;
	}

	@Nullable
	private MapPins.Pin pin() {
		return picked instanceof MapPins.Pin pin ? pin : null;
	}

	/** What the card says about the picked thing and what it leads on to. */
	private void readFacts() {
		facts.clear();
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		final DashboardListItem item = item();
		final MapPins.Pin pin = pin();
		onMap = item == null ? null : item.data;
		related.rail(0);
		shape.setMessage(Text.translatable(item != null && item.data instanceof Route ? "gui.aurelia.network.stops" : "gui.aurelia.network.area"));
		if (pin != null) {
			facts.add(new Fact(Text.literal(pin.x() + ", " + pin.z()), AureliaPalette.TEXT_DIM));
		} else if (item != null && item.data instanceof Station station) {
			facts.add(new Fact(NetworkRows.platforms(station).copy().append(" · " + TranslationProvider.GUI_MTR_ZONE_NUMBER.getString(station.getZone1())), AureliaPalette.TEXT_DIM));
			final Set<String> names = new HashSet<>();
			station.savedRails.forEach(platform -> platform.routes.stream().sorted().forEach(route -> {
				// the two directions of a line are one line here
				if (names.add(route.getName() + route.getColor())) {
					rows.add(row(route, new Key(Dashboard41.TAB_ROUTES, route.getId())));
				}
			}));
			if (rows.isEmpty()) {
				facts.add(new Fact(Text.translatable("gui.aurelia.network.no_lines"), AureliaPalette.CAUTION));
			} else {
				rows.add(0, PickList.Row.heading(Text.translatable("gui.aurelia.rows.lines")));
				rows.addAll(0, nextTrains(station));
			}
		} else if (item != null && item.data instanceof Route route) {
			if (route.depots.isEmpty()) {
				facts.add(new Fact(Text.translatable("gui.aurelia.network.no_depot"), AureliaPalette.CAUTION));
			}
			final List<RoutePlatformData> stops = route.getRoutePlatforms();
			related.rail(AureliaPalette.visible(route.getColor()));
			for (int i = 0; i < stops.size(); i++) {
				final var platform = stops.get(i).platform;
				if (platform != null) {
					final Station station = platform.area;
					rows.add(new PickList.Row<>(station == null ? new Key(-1, platform.getId(), i) : new Key(Dashboard41.TAB_STATIONS, station.getId(), i),
							station == null ? Text.translatable("gui.aurelia.network.platform", platform.getName()) : NetworkRows.title(station), null, 0, PickList.State.NONE));
				}
			}
			facts.add(0, new Fact(Text.translatable(stops.size() == 1 ? "gui.aurelia.rows.stop" : "gui.aurelia.rows.stops", stops.size()), AureliaPalette.TEXT_DIM));
			if (!route.depots.isEmpty()) {
				rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.network.runs_from")));
				route.depots.forEach(depot -> rows.add(row(depot, new Key(Dashboard41.TAB_DEPOTS, depot.getId()))));
			}
		} else if (item != null && item.data instanceof Depot depot) {
			facts.add(new Fact(Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.rows.siding" : "gui.aurelia.rows.sidings", depot.savedRails.size()), AureliaPalette.TEXT_DIM));
			DepotHealth.check(MtrBridge.depotInfo(depot)).stream().min(Comparator.comparing(problem -> problem.severity() != DepotHealth.Severity.ERROR))
					.ifPresent(worst -> facts.add(new Fact(DepotHealthScreen.describe(worst), worst.severity() == DepotHealth.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION)));
			if (!depot.routes.isEmpty()) {
				rows.add(PickList.Row.heading(Text.translatable("gui.aurelia.rows.lines")));
				depot.routes.forEach(route -> rows.add(row(route, new Key(Dashboard41.TAB_ROUTES, route.getId()))));
			}
		}
		related.set(rows, null);
	}

	/** The next trains at a station, as AureliaMap's station panel has them: where to, from which platform and in how long. */
	private static List<PickList.Row<Object>> nextTrains(Station station) {
		final LongArrayList platforms = new LongArrayList();
		station.savedRails.forEach(platform -> platforms.add(platform.getId()));
		final long now = System.currentTimeMillis() + ArrivalsCacheClient.INSTANCE.getMillisOffset();
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		ArrivalsCacheClient.INSTANCE.requestArrivals(platforms).stream()
				.filter(arrival -> !arrival.getIsTerminating() && arrival.getDeparture() > now)
				.sorted(Comparator.comparingLong(ArrivalResponse::getArrival)).limit(NEXT_TRAINS).forEach(arrival -> {
					final long minutes = (arrival.getArrival() - now) / 60_000;
					final Text when = minutes < 1 ? Text.translatable("gui.aurelia.network.due") : Text.translatable("gui.aurelia.network.minutes", minutes);
					// the place in the list tells it from the line's own row under it
					rows.add(new PickList.Row<>(new Key(Dashboard41.TAB_ROUTES, arrival.getRouteId(), rows.size() + 1), Text.literal(MtrBridge.displayName(arrival.getDestination())),
							when.copy().append(" · ").append(Text.translatable("gui.aurelia.network.platform", arrival.getPlatformName())), 0xFF000000 | arrival.getRouteColor(), PickList.State.NONE));
				});
		if (!rows.isEmpty()) {
			rows.add(0, PickList.Row.heading(Text.translatable("gui.aurelia.network.next_trains")));
		}
		return rows;
	}

	private List<OrderedText> title() {
		final DashboardListItem item = item();
		final int room = full.w() - 2 * PAD - 9;
		final List<OrderedText> lines = AureliaFont.title().wrapLines(item == null ? pinName(pin()) : NetworkRows.title(item.data), room);
		// a third line would push what can be done off a small window
		return lines.size() <= 2 ? lines : List.of(lines.get(0), AureliaChrome.ellipsis(AureliaFont.title(), lines.get(1), room));
	}

	/** At most three lines: Depot health has the whole story, and the lines and buttons need the room. */
	private static List<OrderedText> lines(Fact fact, int room) {
		final List<OrderedText> lines = AureliaFont.ui().wrapLines(fact.text(), room);
		return lines.size() <= 3 ? lines : List.of(lines.get(0), lines.get(1), AureliaChrome.ellipsis(AureliaFont.ui(), lines.get(2), room));
	}

	/** Lays the card out from the top down, its buttons at its foot; the panel is only as tall as the card needs. */
	private void placeCard() {
		final boolean show = open && detail();
		card.visible = show;
		back.visible = show;
		related.visible = show && !related.isEmpty();
		if (!show) {
			edit.visible = shape.visible = go.visible = delete.visible = false;
			return;
		}
		final boolean pinned = pin() != null;
		final boolean may = MinecraftClientData.hasPermission();
		edit.visible = shape.visible = !pinned && may;
		delete.visible = pinned || may;
		go.visible = pinned ? MapPins.canTeleport() : item().data instanceof AreaBase && ClientOperators.isOperator(MinecraftClient.getInstance());
		int y = full.y() + 25 + title().size() * 15 + 3;
		for (final Fact fact : facts) {
			y += lines(fact, full.w() - 2 * PAD).size() * 11;
		}
		final List<AureliaButton> second = Stream.of(shape, go, delete).filter(button -> button.visible).toList();
		final int buttons = (edit.visible ? BUTTON + 3 : 0) + (second.isEmpty() ? 0 : BUTTON + 3);
		final int room = full.bottom() - PAD - buttons - y - 6;
		final int content = related.visible ? Math.max(24, Math.min(room, related.contentHeight() + 2)) : 0;
		// what is new slides in from the side it lies on
		final int slide = Math.round((1 - AureliaMotion.easeOutStrong(AureliaMotion.progress(turned, TURN_MILLIS))) * 10);
		related.place(new Box(full.x() + 3 + slide, y + 2, full.w() - 5 - slide, content));
		y += content + 7;
		if (edit.visible) {
			place(edit, full.x() + PAD - 1, y, full.w() - 2 * PAD + 2);
			y += BUTTON + 3;
		}
		if (!second.isEmpty()) {
			final int width = full.w() - 2 * PAD + 2;
			for (int i = 0; i < second.size(); i++) {
				final int left = (width + 3) * i / second.size();
				place(second.get(i), full.x() + PAD - 1 + left, y, (width + 3) * (i + 1) / second.size() - 3 - left);
			}
			y += BUTTON + 3;
		}
		covered = new Box(full.x(), full.y(), full.w(), Math.min(full.h(), y + PAD - 4 - full.y()));
		card.place(covered);
		place(back, full.x() + 4, full.y() + 4, back.wanted());
	}

	private static void place(ClickableWidget widget, int x, int y, int width) {
		widget.setX(x);
		widget.setY(y);
		widget.setWidth(width);
	}

	private void drawCard(DrawContext context, Box box, Text name, int mouseX, int mouseY) {
		final DashboardListItem item = item();
		if (item == null && pin() == null) {
			return;
		}
		final float in = AureliaMotion.easeOutStrong(AureliaMotion.progress(turned, TURN_MILLIS));
		final int left = box.x() + PAD + Math.round((1 - in) * 10);
		final List<OrderedText> title = title();
		int y = box.y() + 25;
		AureliaChrome.smooth(context, left, y - 1, 4, title.size() * 15, 2, item == null ? pin() == MapPins.home() ? HOME : LANDMARK : AureliaPalette.visible(item.data.getColor()));
		for (final OrderedText line : title) {
			context.drawText(AureliaFont.title(), line, left + 9, y + 1, AureliaPalette.TEXT, false);
			y += 15;
		}
		y += 3;
		for (final Fact fact : facts) {
			for (final OrderedText line : lines(fact, box.w() - 2 * PAD)) {
				context.drawText(AureliaFont.ui(), line, left, y, fact.colour(), false);
				y += 11;
			}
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

	/** Moves the map so that the picked thing fills most of the room beside the panel. */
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

	/** Where the middle of what the player sees of the map is, right of the middle of the whole map. */
	private double aside() {
		return (full.right() - MapButton.SIZE) / 2.0;
	}

	private int seenWidth() {
		return screen.width - full.right() - MapButton.SIZE;
	}

	private void look(double minX, double maxX, double minZ, double maxZ, double closest) {
		final double room = Math.min(seenWidth() * 0.75 / Math.max(1, maxX - minX), screen.height * 0.7 / Math.max(1, maxZ - minZ));
		// whole steps of MTR's zoom, which doubles
		final double scale = Math.min(closest, Math.pow(2, Math.floor(Math.log(room) / Math.log(2))));
		flyTo((minX + maxX) / 2 - aside() / scale, (minZ + maxZ) / 2, scale);
	}

	/** The whole network, as large as the map has room for; the names round it stay in view too. */
	private void showWhole(boolean fly) {
		final double[] box = DashboardMapLayers.lines().bounds();
		if (box == null) {
			showMe();
			return;
		}
		final double scale = Math.max(DashboardMapState.MIN_MTR_SCALE, Math.min(2, Math.min((seenWidth() - 60) / Math.max(1, box[2] - box[0]), (screen.height - 70) / Math.max(1, box[3] - box[1]))));
		final double x = (box[0] + box[2]) / 2 - aside() / scale;
		if (fly) {
			flyTo(x, (box[1] + box[3]) / 2, scale);
		} else {
			access.atr$camera().atr$setView(x, (box[1] + box[3]) / 2, scale);
		}
	}

	private void showMe() {
		final var player = MinecraftClient.getInstance().player;
		if (player != null) {
			final double scale = Math.max(1, access.atr$camera().atr$scale());
			flyTo(player.getX() - aside() / scale, player.getZ(), scale);
		}
	}

	/** Closer or further about the middle of what the player sees. */
	private void zoom(double factor) {
		final WidgetMapCameraAccess map = access.atr$camera();
		final double from = flight == null ? map.atr$scale() : flight[5];
		final double to = Math.max(DashboardMapState.MIN_MTR_SCALE, Math.min(DashboardMapState.MAX_MTR_SCALE, from * factor));
		flyTo((flight == null ? map.atr$centerX() : flight[3]) + aside() / from - aside() / to, flight == null ? map.atr$centerZ() : flight[4], to);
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

	/** The panel takes every click on it, before the map under it sees one. */
	private boolean click(double mouseX, double mouseY, int button) {
		pressX = Double.NaN;
		for (final MapButton each : mapButtons) {
			if (each.mouseClicked(mouseX, mouseY, button)) {
				return false;
			}
		}
		if (covers(mouseX, mouseY)) {
			return true;
		}
		flight = null;
		if (button == 0 && (open || addingStops()) && !access.atr$mapMenuOpen()) {
			pressX = mouseX;
			pressY = mouseY;
		}
		return true;
	}

	/**
	 * A click on the map that was not a drag: the home or a landmark, a station's dot, a depot, the station and depot areas
	 * under it from small to large, then the coloured lines. Clicking the same place again goes on to the next thing there, so
	 * nothing hides under something else; clicking the empty map closes the card.
	 */
	private void release(double mouseX, double mouseY, int button) {
		list.release();
		related.release();
		if (button != 0 || !open && !addingStops() || !(Math.hypot(mouseX - pressX, mouseY - pressY) < 3)) {
			return;
		}
		final WidgetMapCameraAccess camera = access.atr$camera();
		final LineMap.View view = new LineMap.View(0, 0, screen.width, screen.height, camera.atr$centerX(), camera.atr$centerZ(), camera.atr$scale());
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
			pick(pin == MapPinLayer.HOME ? MapPins.home() : MapPins.landmarks().get(pin), false);
			return;
		}
		final List<Key> under = new ArrayList<>();
		final Station dot = DashboardMapLayers.lines().stationAt(view, mouseX, mouseY);
		final Depot square = DashboardMapLayers.depotAt(view, mouseX, mouseY);
		if (dot != null) {
			under.add(new Key(Dashboard41.TAB_STATIONS, dot.getId()));
		}
		if (square != null) {
			under.add(new Key(Dashboard41.TAB_DEPOTS, square.getId()));
		}
		areasAt(MinecraftClientData.getDashboardInstance().stations, view, mouseX, mouseY).forEach(area -> under.add(new Key(Dashboard41.TAB_STATIONS, area.getId())));
		areasAt(MinecraftClientData.getDashboardInstance().depots, view, mouseX, mouseY).forEach(area -> under.add(new Key(Dashboard41.TAB_DEPOTS, area.getId())));
		DashboardMapLayers.lines().routesAt(view, mouseX, mouseY).forEach(id -> under.add(new Key(Dashboard41.TAB_ROUTES, id)));
		final List<Key> things = under.stream().distinct().toList();
		if (things.isEmpty()) {
			pick(null, false);
		} else {
			final int now = picked instanceof Key key ? things.indexOf(new Key(key.tab, key.id)) : -1;
			pick(things.get((now + 1) % things.size()), false);
		}
	}

	/** Whether stops are being added to a line on a map too far out to click a platform. */
	private boolean addingStops() {
		return !open && access.atr$openTab() == Dashboard41.TAB_ROUTES && access.atr$camera().atr$scale() < DashboardMapLayers.PLATFORMS_FROM;
	}

	@Nullable
	private static Station stationAt(LineMap.View view, double x, double y) {
		final Station dot = DashboardMapLayers.lines().stationAt(view, x, y);
		if (dot != null) {
			return dot;
		}
		final List<Station> areas = areasAt(MinecraftClientData.getDashboardInstance().stations, view, x, y);
		return areas.isEmpty() ? null : areas.get(0);
	}

	private static double worldX(LineMap.View view, double x) {
		return (x - view.left() - view.width() / 2.0) / view.scale() + view.centerX();
	}

	private static double worldZ(LineMap.View view, double y) {
		return (y - view.top() - view.height() / 2.0) / view.scale() + view.centerZ();
	}

	/** The areas at a point of the screen, the smallest first. */
	private static <T extends AreaBase<T, S>, S extends SavedRailBase<S, T>> List<T> areasAt(Iterable<T> areas, LineMap.View view, double x, double y) {
		final double worldX = worldX(view, x);
		final double worldZ = worldZ(view, y);
		final List<T> found = new ArrayList<>();
		for (final T area : areas) {
			if (AreaBase.validCorners(area) && worldX >= area.getMinX() && worldX <= area.getMaxX() + 1 && worldZ >= area.getMinZ() && worldZ <= area.getMaxZ() + 1) {
				found.add(area);
			}
		}
		found.sort(Comparator.comparingDouble(area -> (double) (area.getMaxX() - area.getMinX() + 1) * (area.getMaxZ() - area.getMinZ() + 1)));
		return found;
	}

	/** The station or depot area a click at a point of the map would pick, or null. */
	@Nullable
	static AreaBase<?, ?> areaAt(LineMap.View view, double x, double y) {
		if (covers(x, y)) {
			return null;
		}
		final List<Station> stations = areasAt(MinecraftClientData.getDashboardInstance().stations, view, x, y);
		if (!stations.isEmpty()) {
			return stations.get(0);
		}
		final List<Depot> depots = areasAt(MinecraftClientData.getDashboardInstance().depots, view, x, y);
		return depots.isEmpty() ? null : depots.get(0);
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

	/** The way back to the whole list: an arrow and a word. */
	private static final class Back extends ButtonWidget {

		private Back(Runnable press) {
			super(0, 0, 40, 16, Text.translatable("gui.aurelia.network.all"), button -> press.run(), DEFAULT_NARRATION_SUPPLIER);
		}

		private int wanted() {
			return AureliaFont.ui().getWidth(getMessage()) + 20;
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			if (isHovered() || isFocused()) {
				AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, AureliaPalette.RAISED);
			}
			final int colour = isHovered() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM;
			final int x = getX() + 5;
			final int y = getY() + height / 2;
			AureliaChrome.arrowRight(context, x + 1.5, y, false, colour);
			context.drawText(AureliaFont.ui(), getMessage(), x + 8, getY() + 4, colour, false);
		}
	}
}
