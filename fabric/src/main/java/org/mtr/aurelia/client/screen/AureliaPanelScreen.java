package org.mtr.aurelia.client.screen;

import com.aureliatransit.architecture.client.HologramSettings;
import com.aureliatransit.architecture.client.StationHologramRenderer;
import com.aureliatransit.architecture.client.StationPaceSlider;
import com.aureliatransit.architecture.client.StationStudioClient;
import com.aureliatransit.architecture.client.StationWrenchScreen;
import com.aureliatransit.architecture.client.WrenchSettings;
import com.aureliatransit.architecture.station.world.StationWrenchItem;
import com.aureliatransit.architecture.station.world.WrenchMode;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Language;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatScreen;
import org.mtr.aurelia.client.Announcer;
import org.mtr.aurelia.client.AureliaExamplePack;
import org.mtr.aurelia.client.screen.panel.GraphicsPresets;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.client.screen.panel.PanelWindow;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.road.fabric.client.hub.HubScreen;
import org.mtr.aurelia.dashboard.DashboardParentAccess;
import org.mtr.aurelia.dashboard.UnifiedDashboardClient;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.mod.packet.PacketFetchNetworkData;
import org.mtr.core.data.Position;
import org.mtr.aurelia.overlap.Point;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.client.LineStarterClient;
import org.mtr.aurelia.client.PassengerClient;
import org.mtr.aurelia.client.ZipClient;
import org.mtr.aurelia.client.PassengerDrawSettings;
import org.mtr.aurelia.client.PassengerRenderer;
import org.mtr.aurelia.client.RailToolSettings;
import org.mtr.aurelia.client.RideClient;
import org.mtr.aurelia.client.RideInfoBox;
import org.mtr.aurelia.client.TrainScreens;
import org.mtr.aurelia.client.DoorWarnings;
import org.mtr.aurelia.client.ScriptingHandshake;
import org.mtr.aurelia.client.TrainView;
import org.mtr.aurelia.pack.AureliaPacks;
import org.mtr.aurelia.render.rail.RailDrawSettings;
import org.mtr.aurelia.pack.LoadedPack;
import org.mtr.aurelia.pack.PackDiagnostic;
import org.mtr.aurelia.client.map.MapClient;
import org.mtr.aurelia.client.map.MapSettings;
import org.mtr.aurelia.pack.PackSettings;
import org.mtr.aurelia.route.RouteControlSettings;
import org.mtr.aurelia.sound.SoundProfile;
import org.mtr.aurelia.sound.SoundProfileRegistry;
import org.mtr.aurelia.sound.SoundProfileStore;
import org.mtr.aurelia.vehicle.RoadVehicleSettings;
import org.mtr.aurelia.vehicle.RoadVehicles;
import org.mtr.aurelia.vehicle.client.RoadVehicleClient;
import org.mtr.mod.InitClient;
import org.mtr.mod.Items;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;
import org.mtr.mod.item.ItemRailBuilder;
import org.mtr.mod.packet.PacketFetchNetworkData;
import org.mtr.mod.packet.PacketUpdateRailBuilder;
import org.mtr.mod.passenger.PassengerNetwork;
import org.mtr.mod.passenger.PassengerService;
import org.mtr.mod.render.BlockEntityCounter;
import org.mtr.mod.zip.ZipSettings;
import org.mtr.mod.resource.PantographEnd;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Signal-Box main menu: four top-level tabs ({@link Group#HOME}, {@link Group#BUILD}, {@link Group#WORLD},
 * {@link Group#SETTINGS}) with single-row sub-section chips where needed. Home adapts to new builders, experienced
 * builders, and survival passengers while keeping every existing section reachable.
 */
public final class AureliaPanelScreen extends CompatScreen implements DashboardParentAccess {

	/** Four top-level navigation tabs in the header bar. */
	public enum Group {HOME, BUILD, WORLD, SETTINGS}

	/**
	 * One section of a group. Every existing tab constant stays under its original name so {@code PanelShots},
	 * {@code VisualShots}, and add-on/internal callers keep compiling.
	 */
	public enum Tab {
		HOME(Group.HOME),
		ARCHITECTURE(Group.BUILD), BUILDER(Group.BUILD), ROUTES(Group.BUILD), TIMETABLE(Group.BUILD), TOOLS(Group.BUILD),
		MAP(Group.WORLD), PASSENGERS(Group.WORLD), VEHICLES(Group.WORLD), ZIP(Group.WORLD), ENGINE(Group.WORLD), DRIVING(Group.WORLD),
		RENDERING(Group.SETTINGS), SOUND(Group.SETTINGS), TRAIN_SOUND(Group.SETTINGS), RIDING(Group.SETTINGS), PANTOGRAPH(Group.SETTINGS), LOOK(Group.SETTINGS), PACKS(Group.SETTINGS);

		public final Group group;

		Tab(Group group) {
			this.group = group;
		}

		/** The group's sections in list order; the first is what clicking the group opens. */
		public static List<Tab> of(Group group) {
			final List<Tab> tabs = new ArrayList<>();
			for (final Tab tab : values()) {
				if (tab.group == group) {
					tabs.add(tab);
				}
			}
			return tabs;
		}
	}

	private static final int BUTTON_WIDTH = 200;
	/** How long Home waits for the server before it shows what it knows. */
	private static final int HOME_WAIT_TICKS = 5 * 20;
	private static final int VALUE_WIDTH = 80;
	private static final int ROW = 24;
	private static final int VEHICLE_SWATCH = 20;
	/** The Tools grid packs its rows closer, so two columns of tools fit on a 240 high screen. */
	private static final int TOOL_ROW = 22;
	/** The Done button and the scroll line sit in this strip at the bottom of the window. */
	private static final int FOOTER = PanelWindow.FOOTER + 4;
	private static final int ROW_STRIPE = AureliaPalette.RAISED;
	/** First row of a tab's controls, its sides, and the bottom of the window; set by {@link #init}. */
	private int top;
	private int contentLeft;
	private int contentRight;
	private int windowBottom;
	private PanelWindow.Frame window;
	private int homeBrokenDepots;
	private int homeCardsY;
	private int homeBottomY;
	private boolean homeNewPlayer;
	private boolean homePassengerOnly;
	/** The server has not said yet whether this world has a railway. */
	private boolean homeLoading;
	private int homeWaited;
	private int homeState;
	private int homeTicks;
	/** The first-line page asks for the network again each time the panel opens: a line may have been made since. */
	private boolean networkAsked;
	private boolean showClock;

	private sealed interface Row permits Toggle, Distance, Readout {
		String key();
	}

	private record Toggle(String key, BooleanSupplier get, Runnable toggle) implements Row {
	}

	private record Distance(String key, int max, IntSupplier get, IntConsumer set) implements Row {
	}

	/** A value shown where a row's switch would be, read every frame; nothing to press. */
	private record Readout(String key, Supplier<Text> value) implements Row {
	}

	/**
	 * The Tools tab is for operators (permission level 2, or the single-player host): every tool but the dashboard is greyed out for anyone else.
	 * {@code needsEdit}: also greyed out without MTR edit permission. Depot health only reads until Regenerate is pressed.
	 */
	private record Tool(String key, boolean needsEdit, Function<Screen, Screen> open) {
	}

	/** The tools that set when trains run and stop; they sit under the Timetable group, the rest under Tools. */
	private static final List<String> TIMETABLE_TOOLS = List.of("departures", "dwell", "stops", "return");

	private static final List<Tool> TOOLS = List.of(
			new Tool("dashboard", false, parent -> {
				UnifiedDashboardClient.requestOpen(null);
				return null;
			}),
			new Tool("presets", true, TrainPresetScreen::new),
			new Tool("stops", true, RouteStopsScreen::new),
			new Tool("return", true, ReturnRouteScreen::new),
			new Tool("control", true, RouteControlScreen::new),
			new Tool("dwell", true, PlatformDwellScreen::new),
			new Tool("departures", true, DepartureEditorScreen::new),
			new Tool("overlap", true, StationOverlapScreen::new),
			new Tool("height", true, ZoneHeightScreen::new),
			new Tool("codes", true, StationCodesScreen::new),
			new Tool("depots", false, DepotHealthScreen::new),
			new Tool("speed", false, SpeedAuditScreen::new),
			new Tool("trains", false, TrainInspectorScreen::new),
			// /tp permission is checked by the server; the screen says so when the player lacks it.
			new Tool("jump", false, JumpScreen::new)
	);

	@Nullable
	private final Screen parent;
	private final Client config = Config.getClient();
	private final List<Row> renderingRows = List.of(
			new Toggle("options.mtr.train_lamps", org.mtr.aurelia.client.TrainLamps::lamps, org.mtr.aurelia.client.TrainLamps::toggleLamps),
			new Toggle("options.mtr.cabin_glow", org.mtr.aurelia.client.TrainLamps::cabin, org.mtr.aurelia.client.TrainLamps::toggleCabin),
			new Distance("options.mtr.rail_view_chunks", Client.RAIL_VIEW_CHUNKS_MAX, config::getRailViewChunks, config::setRailViewChunks),
			new Distance("options.mtr.train_view_chunks", Client.TRAIN_VIEW_CHUNKS_MAX, config::getTrainViewChunks, config::setTrainViewChunks),
			new Toggle("options.mtr.cull_off_screen", config::getCullOffScreen, config::toggleCullOffScreen),
			new Toggle("options.mtr.hide_rain_inside_vehicles", config::getHideRainInsideVehicles, config::toggleHideRainInsideVehicles),
			new Toggle("options.mtr.faster_door_checks", config::getFasterDoorChecks, config::toggleFasterDoorChecks),
			new Toggle("options.mtr.cheap_shadows", config::getCheapShadows, config::toggleCheapShadows),
			new Toggle("options.mtr.rail_lod", config::getRailLod, config::toggleRailLod),
			new Toggle("options.mtr.rail_draw_per_frame", RailDrawSettings::perFrame, RailDrawSettings::togglePerFrame),
			new Toggle("options.mtr.brush_hover_info", org.mtr.aurelia.track.client.BrushToolsClient::hoverInfo, org.mtr.aurelia.track.client.BrushToolsClient::toggleHoverInfo),
			new Distance("options.mtr.rail_simple_chunks", Client.RAIL_SIMPLE_CHUNKS_MAX, config::getRailSimpleChunks, config::setRailSimpleChunks),
			new Distance("options.mtr.rail_far_chunks", Client.RAIL_FAR_CHUNKS_MAX, config::getRailFarChunks, config::setRailFarChunks),
			new Toggle("options.mtr.shader_pack_fast_path", config::getShaderPackFastPath, config::toggleShaderPackFastPath),
			new Toggle("options.mtr.perf_on_f3", config::getPerfOnF3, config::togglePerfOnF3),
			new Toggle("options.mtr.merge_train_parts", config::getMergeTrainParts, config::toggleMergeTrainParts),
			new Toggle("options.mtr.train_lod", config::getTrainLod, config::toggleTrainLod),
			new Distance("options.mtr.train_interior_chunks", Client.TRAIN_INTERIOR_CHUNKS_MAX, config::getTrainInteriorChunks, config::setTrainInteriorChunks),
			new Distance("options.mtr.train_box_chunks", Client.TRAIN_BOX_CHUNKS_MAX, config::getTrainBoxChunks, config::setTrainBoxChunks),
			new Distance("options.mtr.train_gone_chunks", Client.TRAIN_GONE_CHUNKS_MAX, config::getTrainGoneChunks, config::setTrainGoneChunks),
			new Toggle("options.mtr.train_night_lights", config::getTrainNightLights, config::toggleTrainNightLights),
			new Distance("options.mtr.train_night_lights_chunks", Client.TRAIN_NIGHT_LIGHTS_CHUNKS_MAX, config::getTrainNightLightsChunks, config::setTrainNightLightsChunks),
			new Toggle("options.mtr.faster_model_loading", config::getFasterModelLoading, config::toggleFasterModelLoading),
			new Toggle("options.mtr.background_model_loading", config::getBackgroundModelLoading, config::toggleBackgroundModelLoading),
			new Toggle("options.mtr.free_unused_models", config::getFreeUnusedModels, config::toggleFreeUnusedModels),
			new Toggle("options.mtr.far_detail", config::getFarDetail, config::toggleFarDetail),
			new Toggle("options.mtr.cull_hidden_trains", config::getCullHiddenTrains, config::toggleCullHiddenTrains),
			new Toggle("options.mtr.far_tracks_auto", config::getFarTracksAuto, config::toggleFarTracksAuto),
			new Readout("options.mtr.far_view_detected", () -> org.mtr.aurelia.render.FarView.detectedBlocks() > 0 ? Text.translatable("options.mtr.far_view_detected.blocks", org.mtr.aurelia.render.FarView.detectedBlocks()) : Text.translatable("options.mtr.far_view_detected.none")),
			new Readout("gui.aurelia.panel.block_entities", this::blocksDrawn),
			new Distance("options.mtr.block_entity_warn", Client.BLOCK_ENTITY_WARN_MAX, config::getBlockEntityWarn, config::setBlockEntityWarn),
			new Toggle("options.mtr.aurelia_block_look", org.mtr.aurelia.client.AureliaLookPack::enabled, org.mtr.aurelia.client.AureliaLookPack::toggle)
	);

	private Tab tab;
	private int firstRow;
	/** First row shown, and how many there are, in the tabs {@link #scrollColumn} scrolls. */
	private int columnFirst;
	private int columnRows;
	private int passengerFirst;
	private int lookFirst;
	private int packsFirst;
	private static final AureliaUiSettings.ScreenId[] LOOK_IDS = AureliaUiSettings.ScreenId.values();
	/** The Screen look tab: the panel's two switches, then one row per screen. */
	private static final int PANEL_LOOK_ROWS = 2;
	private static final int LOOK_ROWS = PANEL_LOOK_ROWS + LOOK_IDS.length;
	private static final Text LOOK_HINT = Text.translatable("gui.aurelia.look.hint");
	private int trainSoundFirst;
	/** The Sound tab's download / test button, relabelled while a download runs. */
	private ButtonWidget voiceAction;
	@Nullable
	private org.mtr.aurelia.client.voice.VoiceInstaller.Status voiceShownStatus;
	private int voiceShownPercent = -1;
	private static final int TRAIN_SOUND_ROWS = 17;
	/** The Architecture tab's rows: studio, the four wrench modes, give wrench, action bar, hologram switches and build pace (operators). */
	private int architectureFirst;
	private static final int ARCHITECTURE_ROWS = 12;
	private boolean hologramMore;
	private int drivingFirst;
	private int engineFirst;
	private int mapFirst;
	private static final int MAP_ROWS = 7;
	private static final int DRIVING_ROWS = 4;
	/** Server caps, then this client's drawing switches. The tab scrolls when the window is short. */
	private static final int PASSENGER_ROWS = 17;

	public AureliaPanelScreen(@Nullable Screen parent) {
		this(parent, Tab.HOME);
	}

	public AureliaPanelScreen(@Nullable Screen parent, Tab tab) {
		super(Text.translatable("gui.aurelia.panel.title"));
		this.parent = parent;
		this.tab = tab;
	}

	@Override
	protected void init() {
		final List<Tab> sections = Tab.of(tab.group);
		window = PanelWindow.frame(width, height, sections.size() > 1);
		initTopTabs();
		contentLeft = window.x() + PanelWindow.PAD;
		contentRight = window.x() + window.w() - PanelWindow.PAD;
		top = window.contentTop();
		windowBottom = window.y() + window.h();
		if (sections.size() > 1) {
			final PanelWindow.Rect[] chips = PanelWindow.chips(textRenderer, window, sections.stream().map(AureliaPanelScreen::tabName).toList());
			for (int i = 0; i < sections.size(); i++) {
				addDrawableChild(new Chip(chips[i], sections.get(i)));
			}
		}
		switch (tab) {
			case HOME -> initHome();
			case RENDERING -> initRendering();
			case TOOLS -> initTools();
			case ROUTES -> initRoutes();
			case SOUND -> scrollColumn(this::initSound);
			case ARCHITECTURE -> initArchitecture();
			case RIDING -> scrollColumn(this::initRiding);
			case BUILDER -> initBuilder();
			case PANTOGRAPH -> initPantograph();
			case TRAIN_SOUND -> initTrainSound();
			case PASSENGERS -> initPassengers();
			case ZIP -> initZip();
			case LOOK -> initLook();
			case DRIVING -> initDriving();
			case PACKS -> initPacks();
			case MAP -> initMap();
			case VEHICLES -> initVehicles();
			case ENGINE -> initEngine();
			case TIMETABLE -> initTools();
		}
		addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> close()).dimensions(contentRight - 64, windowBottom - 20, 64, 16).build());
	}

	/** Places the four top-level tabs cleanly inside the header bar between the brand and the clock pill. */
	private void initTopTabs() {
		final Group[] groups = Group.values();
		final int[] widths = new int[groups.length];
		int total = (groups.length - 1) * 3;
		for (int i = 0; i < groups.length; i++) {
			final Text label = Text.translatable("gui.aurelia.panel.group." + groups[i].name().toLowerCase(java.util.Locale.ROOT));
			widths[i] = textRenderer.getWidth(label) + 12;
			total += widths[i];
		}
		final int brandRight = window.x() + PanelWindow.PAD + 14 + textRenderer.getWidth(Text.translatable("gui.aurelia.panel.title"));
		final int clockLeft = window.x() + window.w() - PanelWindow.PAD - 46;
		int x = Math.max(brandRight + 8, (brandRight + clockLeft - total) / 2);
		for (int i = 0; i < groups.length; i++) {
			addDrawableChild(new TopTabButton(groups[i], x, window.y() + 4, widths[i], 14));
			x += widths[i] + 3;
		}
		showClock = x <= clockLeft;
	}

	/** Adaptive Home: minimal 5-target welcome for new builders, passenger home for survival non-builders, full home otherwise. */
	private void initHome() {
		final boolean canBuild = operator();
		final boolean canDashboard = UnifiedDashboardClient.canOpenDashboard(client);
		final boolean hasStations = !org.mtr.mod.client.MinecraftClientData.getInstance().stations.isEmpty()
				|| !MtrBridge.dashboardData().stations.isEmpty();
		final boolean hasLine = !MtrBridge.dashboardData().routes.isEmpty();
		homePassengerOnly = !canBuild && !canDashboard;
		// a line is known only once the server has sent the network; without the starter, stations are enough for the full page
		homeLoading = canBuild && !hasLine && !PanelSettings.homeSkipped() && LineStarterClient.answer() == null && !PacketFetchNetworkData.ensureLoaded() && homeWaited < HOME_WAIT_TICKS;
		homeNewPlayer = canBuild && !PanelSettings.homeSkipped()
				&& (LineStarterClient.answer() != null || !hasLine && (!hasStations || LineStarterClient.available() && PacketFetchNetworkData.ensureLoaded()));
		homeBrokenDepots = countBrokenDepots();
		homeState = homeState();
		if (homeLoading) {
			return;
		}
		if (homeNewPlayer) {
			initHomeNewPlayer();
			return;
		}
		final int w = contentRight - contentLeft;
		int y = top + 2;
		if (homeBrokenDepots > 0 && canBuild) {
			addDrawableChild(new PrimaryButton(contentRight - 76, y + 3, 76, 18, Text.translatable("gui.aurelia.home.fix_now"),
					b -> client.setScreen(new DepotHealthScreen(this))));
			y += 28;
		}
		homeCardsY = y;
		final int cardY = y + 11;
		final int gap = 6;
		final int cardW = (w - gap * 2) / 3;
		if (homePassengerOnly) {
			addDrawableChild(new CardButton(contentLeft, cardY, cardW, 34, Text.translatable("gui.aurelia.home.card.map"),
					Text.translatable("gui.aurelia.home.card.map.sub"), b -> {
				close();
				MapClient.open(client);
			})).active = MapClient.map() != null;
			addDrawableChild(new CardButton(contentLeft + cardW + gap, cardY, cardW, 34, Text.translatable("gui.aurelia.panel.tab.sound"),
					Text.translatable("gui.aurelia.home.card.sound.sub"), b -> selectTab(Tab.SOUND)));
			addDrawableChild(new CardButton(contentLeft + (cardW + gap) * 2, cardY, w - (cardW + gap) * 2, 34, Text.translatable("gui.aurelia.panel.tab.riding"),
					Text.translatable("gui.aurelia.home.card.riding.sub"), b -> selectTab(Tab.RIDING)));
		} else {
			addDrawableChild(new CardButton(contentLeft, cardY, cardW, 34, Text.translatable("gui.aurelia.home.card.dashboard"),
					Text.translatable("gui.aurelia.home.card.dashboard.sub"), b -> UnifiedDashboardClient.requestOpen(null))).active = canDashboard;
			addDrawableChild(new CardButton(contentLeft + cardW + gap, cardY, cardW, 34, Text.translatable("gui.aurelia.home.card.build"),
					Text.translatable("gui.aurelia.home.card.build.sub"), b -> openStationBuilder())).active = canBuild;
			addDrawableChild(new CardButton(contentLeft + (cardW + gap) * 2, cardY, w - (cardW + gap) * 2, 34, Text.translatable("gui.aurelia.home.card.map"),
					Text.translatable("gui.aurelia.home.card.map.sub"), b -> {
				close();
				MapClient.open(client);
			})).active = MapClient.map() != null;
		}
		homeBottomY = cardY + 42;
		final int leftW = (w - gap) * 58 / 100;
		final int rightX = contentLeft + leftW + gap;
		final int rightW = contentRight - rightX;
		final GraphicsPresets.Preset currentPreset = GraphicsPresets.detect(config);
		final GraphicsPresets.Preset[] presets = GraphicsPresets.Preset.values();
		final int segGap = 3;
		final int segW = (leftW - segGap * (presets.length - 1)) / presets.length;
		for (int i = 0; i < presets.length; i++) {
			final GraphicsPresets.Preset preset = presets[i];
			final int px = contentLeft + i * (segW + segGap);
			final int pw = i == presets.length - 1 ? leftW - i * (segW + segGap) : segW;
			final Text label = Text.translatable("gui.aurelia.home.preset." + preset.key);
			addDrawableChild(new PresetButton(px, homeBottomY + 12, pw, 18, label, preset == currentPreset, b -> {
				if (preset == GraphicsPresets.Preset.CUSTOM) {
					selectTab(Tab.RENDERING);
				} else {
					GraphicsPresets.apply(preset, config);
					clearAndInit();
				}
			}));
		}
		addDrawableChild(ButtonWidget.builder(announcerLabel(), b -> {
			Announcer.setEnabled(!Announcer.enabled());
			b.setMessage(announcerLabel());
		}).dimensions(rightX, homeBottomY + 12, rightW, 18).build());
		addDrawableChild(ButtonWidget.builder(sitLabel(), b -> {
			RideClient.setSitWhenBoarding(!RideClient.sitWhenBoarding());
			b.setMessage(sitLabel());
		}).dimensions(rightX, homeBottomY + 34, rightW, 18).build())
				.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.sit.tooltip")));
		if (canBuild) {
			addDrawableChild(ButtonWidget.builder(Text.translatable(PanelSettings.homeSkipped() && !hasLine ? "gui.aurelia.home.show_welcome" : "gui.aurelia.home.roads"), b -> {
				if (PanelSettings.homeSkipped() && !hasLine) {
					PanelSettings.setHomeSkipped(false);
					clearAndInit();
				} else {
					client.setScreen(new HubScreen());
				}
			}).dimensions(contentLeft, windowBottom - 20, 86, 16).build());
		}
	}

	/** The first line, one step at a time: two stations, track between them, start, ride. One button does the step at hand. */
	private void initHomeNewPlayer() {
		final int step = homeStep();
		final Text cta;
		final Runnable action;
		if (step < 2) {
			cta = Text.translatable(heldHand() != null ? "gui.aurelia.home.new.open_wrench" : "gui.aurelia.home.new.get_wrench");
			action = this::openStationBuilder;
		} else if (step == 4) {
			cta = Text.translatable("gui.aurelia.home.new.ride");
			action = () -> {
				LineStarterClient.forget();
				close();
			};
		} else {
			cta = Text.translatable(LineStarterClient.waiting() ? "gui.aurelia.home.new.starting" : "gui.aurelia.home.new.start");
			action = () -> {
				LineStarterClient.start();
				clearAndInit();
			};
		}
		final PrimaryButton main = addDrawableChild(new PrimaryButton(centerX() - 84, top + 90, 168, 22, cta, b -> action.run()));
		main.active = step < 2 || step == 4 || !LineStarterClient.waiting() && LineStarterClient.available();
		final Position gap = lineGap();
		if (gap != null) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.depots.gap.go"), b -> {
				client.player.networkHandler.sendCommand(JumpTarget.command(new Point(gap.getX(), gap.getY() + 1, gap.getZ())));
				LineStarterClient.forget();
				close();
			}).dimensions(centerX() - 104, top + 118, 126, 18).build()).active = ClientOperators.isOperator(client);
		} else {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.home.new.myself"), b -> UnifiedDashboardClient.requestOpen(null))
					.dimensions(centerX() - 104, top + 118, 126, 18).build()).active = UnifiedDashboardClient.canOpenDashboard(client);
		}
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.panel.group.settings"), b -> selectTab(Tab.RENDERING))
				.dimensions(centerX() + 26, top + 118, 78, 18).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.home.new.skip"), b -> {
			LineStarterClient.forget();
			PanelSettings.setHomeSkipped(true);
			clearAndInit();
		}).dimensions(contentLeft, windowBottom - 20, 82, 16).build());
	}

	/** The step the player is at: 0 and 1 the stations, 2 the track, 3 start, 4 ride. */
	private static int homeStep() {
		final LineStarter.Answer answer = LineStarterClient.answer();
		if (answer != null && answer.outcome() == LineStarter.Outcome.STARTED) {
			return 4;
		}
		final int stations = Math.max((int) MtrBridge.dashboardData().stations.stream().filter(station -> !station.savedRails.isEmpty()).count(),
				(int) org.mtr.mod.client.MinecraftClientData.getInstance().stations.stream().filter(station -> !station.savedRails.isEmpty()).count());
		if (stations < 2) {
			return stations;
		}
		return answer != null && answer.outcome() == LineStarter.Outcome.NOT_JOINED ? 2 : 3;
	}

	/** Where the track between the stations stops, once the server said so. */
	@Nullable
	private static Position lineGap() {
		final LineStarter.Answer answer = LineStarterClient.answer();
		return answer == null || answer.gap() == null ? null : answer.gap().from();
	}

	/** What to do now, in one or two short sentences. */
	private static Text homeStepText(int step) {
		final LineStarter.Answer answer = LineStarterClient.answer();
		if (answer != null && answer.gap() != null) {
			return DepotHealthScreen.describeGap(answer.gap());
		}
		if (answer != null) {
			return Text.translatable("gui.aurelia.home.line." + answer.outcome().name().toLowerCase(java.util.Locale.ROOT), answer.name());
		}
		return Text.translatable("gui.aurelia.home.new.body." + (step + 1));
	}

	/** What Home shows of the railway; when it changes, the page is laid out again. */
	private static int homeState() {
		return Objects.hash(homeStep(), LineStarterClient.waiting(), LineStarterClient.answer(), MtrBridge.dashboardData().routes.isEmpty(), countBrokenDepots());
	}

	/** A paused single player world never answers, and Home asks the server about the railway. */
	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (tab == Tab.HOME) {
			if (homeNewPlayer && !networkAsked) {
				networkAsked = true;
				InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketFetchNetworkData.create());
			}
			final boolean arrived = homeLoading && (PacketFetchNetworkData.ensureLoaded() || ++homeWaited >= HOME_WAIT_TICKS);
			// once a second on the full page: the depot check looks at every depot
			if (arrived || (homeNewPlayer || ++homeTicks % 20 == 0) && homeState != homeState()) {
				clearAndInit();
			}
		}
	}

	private void openStationBuilder() {
		final Hand hand = heldHand();
		if (hand != null) {
			StationWrenchScreen.open(hand);
		} else if (operator() && client != null && client.player != null) {
			client.player.networkHandler.sendChatCommand("atr_wrench");
			close();
		} else {
			selectTab(Tab.ARCHITECTURE);
		}
	}

	private static int countBrokenDepots() {
		int broken = 0;
		for (final org.mtr.core.data.Depot depot : MtrBridge.dashboardData().depots) {
			if (!DepotHealth.check(MtrBridge.depotInfo(depot)).isEmpty()) {
				broken++;
			}
		}
		return broken;
	}

	private static Text tabName(Tab tab) {
		return Text.translatable("gui.aurelia.panel.tab." + tab.name().toLowerCase(java.util.Locale.ROOT));
	}

	private void resetScroll() {
		firstRow = 0;
		lookFirst = 0;
		architectureFirst = 0;
		trainSoundFirst = 0;
		packsFirst = 0;
		mapFirst = 0;
		columnFirst = 0;
	}

	private void selectTab(Tab target) {
		if (target == tab) {
			return;
		}
		tab = target;
		resetScroll();
		clearAndInit();
	}

	/** Centre of the window's content column. */
	private int centerX() {
		return (contentLeft + contentRight) / 2;
	}

	/** Left edge of a full-width button, centred in the content column. */
	private int columnLeft() {
		return centerX() - BUTTON_WIDTH / 2;
	}

	private int visibleRows() {
		return Math.max(1, (windowBottom - FOOTER - top) / ROW);
	}

	/** Lets a tab place all its rows from {@link #top} down, then moves them up by the scroll and hides those that do not fit. */
	private void scrollColumn(Runnable addRows) {
		final int before = children().size();
		addRows.run();
		final List<ClickableWidget> rows = children().stream().skip(before).filter(ClickableWidget.class::isInstance).map(ClickableWidget.class::cast).toList();
		columnRows = rows.stream().mapToInt(row -> (row.getY() - top) / ROW + 1).max().orElse(0);
		columnFirst = Math.max(0, Math.min(columnFirst, columnRows - visibleRows()));
		rows.forEach(row -> {
			final int shown = (row.getY() - top) / ROW - columnFirst;
			row.setY(top + shown * ROW);
			row.visible = shown >= 0 && shown < visibleRows();
		});
	}

	private void initRendering() {
		firstRow = Math.max(0, Math.min(firstRow, renderingRows.size() - visibleRows()));
		final int valueX = contentRight - VALUE_WIDTH;
		for (int i = firstRow; i < Math.min(renderingRows.size(), firstRow + visibleRows()); i++) {
			final int y = top + (i - firstRow) * ROW;
			if (renderingRows.get(i) instanceof Toggle toggle) {
				addDrawableChild(ButtonWidget.builder(ScreenTexts.onOrOff(toggle.get().getAsBoolean()), b -> {
					toggle.toggle().run();
					b.setMessage(ScreenTexts.onOrOff(toggle.get().getAsBoolean()));
				}).dimensions(valueX, y, VALUE_WIDTH, 20).build());
			} else if (renderingRows.get(i) instanceof Distance distance) {
				addDrawableChild(new DistanceSlider(valueX, y, distance));
			}
		}
	}

	private void initTools() {
		final List<Tool> tools = TOOLS.stream().filter(tool -> TIMETABLE_TOOLS.contains(tool.key()) == (tab == Tab.TIMETABLE)).toList();
		final int fit = Math.max(1, (windowBottom - FOOTER - top + 2) / TOOL_ROW);
		final int columns = Math.min(3, (tools.size() + fit - 1) / fit);
		final int buttonWidth = columns == 1 ? BUTTON_WIDTH : Math.min(BUTTON_WIDTH, (contentRight - contentLeft - (columns - 1) * 8) / columns);
		final int rows = (tools.size() + columns - 1) / columns;
		final int left = centerX() - (columns * buttonWidth + (columns - 1) * 8) / 2;
		final boolean canEdit = MtrBridge.canEdit();
		final boolean operator = ClientOperators.isOperator(client);
		final boolean canOpenDashboard = UnifiedDashboardClient.canOpenDashboard(client);
		for (int i = 0; i < tools.size(); i++) {
			final Tool tool = tools.get(i);
			final ButtonWidget button = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.tools." + tool.key()), b -> {
				final Screen next = tool.open().apply(this);
				if (next != null) {
					client.setScreen(next);
				}
			}).dimensions(left + (i / rows) * (buttonWidth + 8), top + (i % rows) * TOOL_ROW, buttonWidth, 20).build());
			if ("dashboard".equals(tool.key())) {
				button.active = canOpenDashboard;
				button.setTooltip(Tooltip.of(Text.translatable(canOpenDashboard
						? "gui.aurelia.menu.build.dashboard.tooltip"
						: "gui.aurelia.dashboard.no_permission")));
			} else {
				button.active = operator && (canEdit || !tool.needsEdit());
			}
		}
	}

	/** Route control: the fallback master switch and the per-route editor. */
	private void initRoutes() {
		final int left = columnLeft();
		final ButtonWidget master = addDrawableChild(ButtonWidget.builder(masterLabel(), b -> {
			RouteControlSettings.setFallbackMaster(!RouteControlSettings.fallbackMaster());
			b.setMessage(masterLabel());
		}).dimensions(left, top, BUTTON_WIDTH, 20).build());
		master.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.control.master.tooltip")));
		master.active = ClientOperators.isOperatorOrCreative(client);
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.tools.control"), b -> client.setScreen(new RouteControlScreen(this)))
				.dimensions(left, top + ROW, BUTTON_WIDTH, 20).build());
	}

	private static Text masterLabel() {
		return Text.translatable("gui.aurelia.control.master", ScreenTexts.onOrOff(RouteControlSettings.fallbackMaster()));
	}

	private void initSound() {
		final int left = columnLeft();
		final ButtonWidget announcer = addDrawableChild(ButtonWidget.builder(announcerLabel(), b -> {
			Announcer.setEnabled(!Announcer.enabled());
			b.setMessage(announcerLabel());
		}).dimensions(left, top, BUTTON_WIDTH, 20).build());
		announcer.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.announcer.tooltip")));
		final ButtonWidget platform = addDrawableChild(ButtonWidget.builder(platformLabel(), b -> {
			Announcer.setPlatformEnabled(!Announcer.platformEnabled());
			b.setMessage(platformLabel());
		}).dimensions(left, top + ROW, BUTTON_WIDTH, 20).build());
		platform.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.platform.tooltip")));
		final ButtonWidget actionBar = addDrawableChild(ButtonWidget.builder(actionBarLabel(), b -> {
			Announcer.setActionBar(!Announcer.actionBar());
			b.setMessage(actionBarLabel());
		}).dimensions(left, top + ROW * 3, BUTTON_WIDTH, 20).build());
		actionBar.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.announcer.action_bar.tooltip")));
		final ButtonWidget wording = addDrawableChild(ButtonWidget.builder(wordingLabel(), b -> {
			Announcer.cycleWording();
			b.setMessage(wordingLabel());
		}).dimensions(left, top + ROW * 4, BUTTON_WIDTH, 20).build());
		wording.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.announcer.wording.tooltip")));
		final ButtonWidget melodies = addDrawableChild(ButtonWidget.builder(melodiesLabel(), b -> {
			ScriptingHandshake.setMelodies(!ScriptingHandshake.melodiesEnabled());
			b.setMessage(melodiesLabel());
		}).dimensions(left, top + ROW * 2, BUTTON_WIDTH, 20).build());
		melodies.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.melodies.tooltip")));
		initVoice(left);
	}

	/** Our own announcer voice: which voice (or the computer's), how fast, and the download or a test line. */
	private void initVoice(int left) {
		final String language = org.mtr.aurelia.client.voice.AnnouncerVoice.gameLanguage();
		final ButtonWidget voice = addDrawableChild(ButtonWidget.builder(voiceLabel(language), b -> {
			cycleVoice(language);
			b.setMessage(voiceLabel(language));
			voiceAction.setMessage(voiceActionLabel());
		}).dimensions(left, top + ROW * 5, BUTTON_WIDTH, 20).build());
		voice.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.voice.tooltip")));
		voice.active = language != null;
		addDrawableChild(new RangeSlider(left, top + ROW * 6, org.mtr.aurelia.client.voice.VoiceSettings.MIN_SPEED, org.mtr.aurelia.client.voice.VoiceSettings.MAX_SPEED, 0.05,
				org.mtr.aurelia.client.voice.VoiceSettings::speed, org.mtr.aurelia.client.voice.VoiceSettings::setSpeed,
				value -> Text.translatable("gui.aurelia.voice.speed", String.format(java.util.Locale.ROOT, "%.2f", value))));
		voiceAction = addDrawableChild(ButtonWidget.builder(voiceActionLabel(), b -> voiceAction()).dimensions(left, top + ROW * 7, BUTTON_WIDTH, 20).build());
		voiceAction.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.voice.action.tooltip")));
		addDrawableChild(ButtonWidget.builder(recordedLabel(), b -> {
			Announcer.setRecorded(!Announcer.recorded());
			b.setMessage(recordedLabel());
		}).dimensions(left, top + ROW * 8, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.tools.announcer.recorded.tooltip")));
	}

	private static Text recordedLabel() {
		return Text.translatable("gui.aurelia.tools.announcer.recorded", ScreenTexts.onOrOff(Announcer.recorded()));
	}

	/** Computer's voice, then each of our voices for the game's language, round again. */
	private static void cycleVoice(String language) {
		if (language == null) {
			return;
		}
		final java.util.List<org.mtr.aurelia.client.voice.VoiceCatalog.Voice> voices = org.mtr.aurelia.client.voice.VoiceCatalog.voices(language);
		if (!org.mtr.aurelia.client.voice.VoiceSettings.ours()) {
			org.mtr.aurelia.client.voice.VoiceSettings.setOurs(true);
			org.mtr.aurelia.client.voice.VoiceSettings.setVoice(voices.get(0));
			return;
		}
		final int index = voices.indexOf(org.mtr.aurelia.client.voice.VoiceSettings.voice(language));
		if (index + 1 < voices.size()) {
			org.mtr.aurelia.client.voice.VoiceSettings.setVoice(voices.get(index + 1));
		} else {
			org.mtr.aurelia.client.voice.VoiceSettings.setOurs(false);
		}
	}

	private static Text voiceLabel(String language) {
		final org.mtr.aurelia.client.voice.VoiceCatalog.Voice voice = org.mtr.aurelia.client.voice.AnnouncerVoice.current();
		return Text.translatable("gui.aurelia.voice", voice == null ? Text.translatable(language == null ? "gui.aurelia.voice.no_language" : "gui.aurelia.voice.computer") : Text.literal(voice.name()));
	}

	private Text voiceActionLabel() {
		final org.mtr.aurelia.client.voice.VoiceCatalog.Voice voice = org.mtr.aurelia.client.voice.AnnouncerVoice.current();
		final org.mtr.aurelia.client.voice.VoiceCatalog.Download engine = org.mtr.aurelia.client.voice.NeuralVoice.engine();
		if (voice == null) {
			return Text.translatable("gui.aurelia.voice.test");
		} else if (engine == null) {
			return Text.translatable("gui.aurelia.voice.unsupported");
		} else if (org.mtr.aurelia.client.voice.VoiceInstaller.status() == org.mtr.aurelia.client.voice.VoiceInstaller.Status.DOWNLOADING) {
			return Text.translatable("gui.aurelia.voice.downloading", org.mtr.aurelia.client.voice.VoiceInstaller.percent());
		} else if (org.mtr.aurelia.client.voice.NeuralVoice.ready(voice)) {
			return Text.translatable("gui.aurelia.voice.test");
		}
		final long megabytes = Math.max(1, org.mtr.aurelia.client.voice.VoiceInstaller.bytesNeeded(org.mtr.aurelia.client.voice.NeuralVoice.root(), engine, voice) / 1_000_000);
		return Text.translatable(org.mtr.aurelia.client.voice.VoiceInstaller.status() == org.mtr.aurelia.client.voice.VoiceInstaller.Status.FAILED ? "gui.aurelia.voice.retry" : "gui.aurelia.voice.download", megabytes);
	}

	/** Downloads the voice when it is missing, otherwise says a test line in the game's language. */
	private void voiceAction() {
		final org.mtr.aurelia.client.voice.VoiceCatalog.Voice voice = org.mtr.aurelia.client.voice.AnnouncerVoice.current();
		final org.mtr.aurelia.client.voice.VoiceCatalog.Download engine = org.mtr.aurelia.client.voice.NeuralVoice.engine();
		if (voice != null && engine != null && !org.mtr.aurelia.client.voice.NeuralVoice.ready(voice)) {
			org.mtr.aurelia.client.voice.VoiceInstaller.install(org.mtr.aurelia.client.voice.NeuralVoice.root(), engine, voice);
		} else if (!org.mtr.mod.client.TtsVolume.muted()) {
			final String language = org.mtr.aurelia.client.voice.AnnouncerVoice.gameLanguage();
			org.mtr.aurelia.client.voice.AnnouncerVoice.say(org.mtr.aurelia.client.voice.VoiceCatalog.SAMPLES.getOrDefault(language == null ? "en" : language, org.mtr.aurelia.client.voice.VoiceCatalog.SAMPLES.get("en")));
		}
		voiceAction.setMessage(voiceActionLabel());
	}

	/**
	 * Whether each ride starts sitting (the sit key flips it on the way), and how far a sitting rider drops onto the seat.
	 */
	private void initRiding() {
		final int left = columnLeft();
		addDrawableChild(ButtonWidget.builder(sitLabel(), b -> {
			RideClient.setSitWhenBoarding(!RideClient.sitWhenBoarding());
			b.setMessage(sitLabel());
		}).dimensions(left, top, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.sit.tooltip")));
		addDrawableChild(new SliderWidget(left, top + ROW, BUTTON_WIDTH, 20, Text.empty(), RideClient.sitDrop() / RideClient.MAX_SIT_DROP) {
			{
				updateMessage();
			}

			@Override
			protected void updateMessage() {
				setMessage(Text.translatable("gui.aurelia.riding.drop", String.format("%.2f", value * RideClient.MAX_SIT_DROP)));
			}

			@Override
			protected void applyValue() {
				RideClient.setSitDrop(value * RideClient.MAX_SIT_DROP);
			}

			@Override
			public void onRelease(double mouseX, double mouseY) {
				super.onRelease(mouseX, mouseY);
				RideClient.saveSitDrop();
			}
		});
		addDrawableChild(ButtonWidget.builder(rideBoxLabel(), b -> {
			RideInfoBox.setEnabled(!RideInfoBox.enabled());
			b.setMessage(rideBoxLabel());
		}).dimensions(left, top + ROW * 2, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.box.tooltip")));
		addDrawableChild(new RangeSlider(left, top + ROW * 3, RideInfoBox.SCALE_AUTO, RideInfoBox.SCALE_MAX, 1, RideInfoBox::pixelScale,
				value -> RideInfoBox.setPixelScale((int) value), value -> value.intValue() == RideInfoBox.SCALE_AUTO
						? Text.translatable("gui.aurelia.riding.box.size.auto") : Text.translatable("gui.aurelia.riding.box.size", value.intValue())))
				.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.box.size.tooltip")));
		addDrawableChild(new RangeSlider(left, top + ROW * 4, RideInfoBox.OPACITY_MIN, RideInfoBox.OPACITY_MAX, 5, RideInfoBox::opacityPercent,
				value -> RideInfoBox.setOpacityPercent((int) value), value -> Text.translatable("gui.aurelia.riding.box.opacity", value.intValue())));
		addDrawableChild(new RangeSlider(left, top + ROW * 5, 0, RideInfoBox.OFFSET_MAX, 2, RideInfoBox::offset,
				value -> RideInfoBox.setOffset((int) value), value -> Text.translatable("gui.aurelia.riding.box.offset", value.intValue())));
		addDrawableChild(ButtonWidget.builder(unitsLabel(), b -> {
			RideInfoBox.setImperial(!RideInfoBox.imperial());
			b.setMessage(unitsLabel());
		}).dimensions(left, top + ROW * 6, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.units.tooltip")));
		addDrawableChild(ButtonWidget.builder(seatsLabel(), b -> {
			RideClient.setSitInSeats(!RideClient.sitInSeats());
			b.setMessage(seatsLabel());
		}).dimensions(left, top + ROW * 7, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.seats.tooltip")));
		addDrawableChild(ButtonWidget.builder(seatHighlightLabel(), b -> {
			RideClient.setSeatHighlight(!RideClient.seatHighlight());
			b.setMessage(seatHighlightLabel());
		}).dimensions(left, top + ROW * 8, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.seat_highlight.tooltip")));
		addDrawableChild(ButtonWidget.builder(trainScreensLabel(), b -> {
			TrainScreens.setEnabled(!TrainScreens.enabled());
			b.setMessage(trainScreensLabel());
		}).dimensions(left, top + ROW * 9, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.riding.train_screens.tooltip")));
	}

	private static Text seatsLabel() {
		return Text.translatable("gui.aurelia.riding.seats", ScreenTexts.onOrOff(RideClient.sitInSeats()));
	}

	private static Text seatHighlightLabel() {
		return Text.translatable("gui.aurelia.riding.seat_highlight", ScreenTexts.onOrOff(RideClient.seatHighlight()));
	}

	private static Text trainScreensLabel() {
		return Text.translatable("gui.aurelia.riding.train_screens", ScreenTexts.onOrOff(TrainScreens.enabled()));
	}

	private static Text unitsLabel() {
		return Text.translatable(RideInfoBox.imperial() ? "gui.aurelia.riding.units.imperial" : "gui.aurelia.riding.units.metric");
	}

	private static Text rideBoxLabel() {
		return Text.translatable("gui.aurelia.riding.box", ScreenTexts.onOrOff(RideInfoBox.enabled()));
	}

	/**
	 * Moving pantographs: whether they animate, how long a raise takes, which end rises when a part does not say, and the
	 * speed above which they stay up even off a route.
	 */
	private void initPantograph() {
		final int left = columnLeft();
		addDrawableChild(ButtonWidget.builder(pantographAnimationLabel(), b -> {
			config.togglePantographAnimation();
			b.setMessage(pantographAnimationLabel());
		}).dimensions(left, top, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.pantograph.animation.tooltip")));
		addDrawableChild(new PantographSlider(left, top + ROW, Client.PANTOGRAPH_RAISE_SECONDS_MAX, 0.1, config::getPantographRaiseSeconds, config::setPantographRaiseSeconds,
				seconds -> Text.translatable("gui.aurelia.pantograph.raise_time", String.format("%.1f", seconds))));
		addDrawableChild(ButtonWidget.builder(pantographEndLabel(), b -> {
			config.cyclePantographDefaultEnd();
			b.setMessage(pantographEndLabel());
		}).dimensions(left, top + ROW * 2, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.pantograph.end.tooltip")));
		addDrawableChild(new PantographSlider(left, top + ROW * 3, Client.PANTOGRAPH_STAY_UP_KILOMETERS_PER_HOUR_MAX, 5, config::getPantographStayUpKilometersPerHour, config::setPantographStayUpKilometersPerHour,
				speed -> speed == 0 ? Text.translatable("gui.aurelia.pantograph.speed.off") : Text.translatable("gui.aurelia.pantograph.speed", speed.intValue())));
	}

	/**
	 * Train sounds: the profile for the train you ride (or the nearest one) and a volume per sound part, then the pitch
	 * range past vanilla's 0.5-2, pitch bending across old-style motor steps and a door chime.
	 */
	private void initTrainSound() {
		trainSoundFirst = Math.max(0, Math.min(trainSoundFirst, TRAIN_SOUND_ROWS - visibleRows()));
		final int left = columnLeft();
		final TrainView train = trainForSound();
		if (trainSoundRow(0)) {
			final ButtonWidget profile = addDrawableChild(ButtonWidget.builder(soundProfileLabel(train), b -> {
				if (train != null) {
					SoundProfileStore.cycleProfile(train.id());
					b.setMessage(soundProfileLabel(train));
				}
			}).dimensions(left, trainSoundY(0), BUTTON_WIDTH, 20).build());
			profile.active = train != null;
			profile.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.profile.tooltip")));
		}
		if (trainSoundRow(1)) {
			final ButtonWidget fallback = addDrawableChild(ButtonWidget.builder(trainDefaultLabel(train), b -> {
			}).dimensions(left, trainSoundY(1), BUTTON_WIDTH, 20).build());
			fallback.active = false;
			fallback.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.default.tooltip")));
		}
		if (trainSoundRow(2)) {
			addDrawableChild(ButtonWidget.builder(useTrainDefaultsLabel(), b -> {
				SoundProfileStore.setUseTrainDefaults(!SoundProfileStore.useTrainDefaults());
				clearAndInit();
			}).dimensions(left, trainSoundY(2), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.use_defaults.tooltip")));
		}
		addTrainVolumeSlider(left, 3, train, SoundProfileStore.Part.MOTOR);
		addTrainVolumeSlider(left, 4, train, SoundProfileStore.Part.DOOR);
		addTrainVolumeSlider(left, 5, train, SoundProfileStore.Part.CHIME);
		addTrainVolumeSlider(left, 6, train, SoundProfileStore.Part.BRAKE);
		addTrainVolumeSlider(left, 7, train, SoundProfileStore.Part.COMPRESSOR);
		addTrainVolumeSlider(left, 8, train, SoundProfileStore.Part.FLANGE);
		if (trainSoundRow(9)) {
			addDrawableChild(ButtonWidget.builder(widePitchLabel(), b -> {
				config.toggleSoundWidePitch();
				b.setMessage(widePitchLabel());
			}).dimensions(left, trainSoundY(9), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.wide_pitch.tooltip")));
		}
		if (trainSoundRow(10)) {
			addDrawableChild(new RangeSlider(left, trainSoundY(10), Client.SOUND_MAX_PITCH_MIN, Client.SOUND_MAX_PITCH_MAX, 0.25, config::getSoundMaxPitch, config::setSoundMaxPitch,
					pitch -> Text.translatable("gui.aurelia.train_sound.max_pitch", String.format("%.2f", pitch))));
		}
		if (trainSoundRow(11)) {
			addDrawableChild(new RangeSlider(left, trainSoundY(11), 0, Client.MOTOR_PITCH_SMOOTHING_MAX, 0.05, config::getMotorPitchSmoothing, config::setMotorPitchSmoothing,
					spread -> spread == 0 ? Text.translatable("gui.aurelia.train_sound.motor_smoothing.off") : Text.translatable("gui.aurelia.train_sound.motor_smoothing", Math.round(spread * 100))))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.motor_smoothing.tooltip")));
		}
		if (trainSoundRow(12)) {
			addDrawableChild(ButtonWidget.builder(doorChimeLabel(), b -> {
				config.cycleDoorChime();
				b.setMessage(doorChimeLabel());
			}).dimensions(left, trainSoundY(12), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.door_chime.tooltip")));
		}
		if (trainSoundRow(13)) {
			addDrawableChild(new RangeSlider(left, trainSoundY(13), 0, 1, 0.05, config::getDoorChimeVolume, config::setDoorChimeVolume,
					volume -> Text.translatable("gui.aurelia.train_sound.door_chime_volume", Math.round(volume * 100))));
		}
		if (trainSoundRow(14)) {
			addDrawableChild(new RangeSlider(left, trainSoundY(14), 0, 1, 0.05, config::getFlangeVolume, config::setFlangeVolume,
					volume -> volume == 0 ? Text.translatable("gui.aurelia.train_sound.flange_volume.off") : Text.translatable("gui.aurelia.train_sound.flange_volume", Math.round(volume * 100))));
		}
		if (trainSoundRow(15)) {
			addDrawableChild(ButtonWidget.builder(doorsClosingBeepsLabel(), b -> {
				DoorWarnings.setBeeps(!DoorWarnings.beeps());
				b.setMessage(doorsClosingBeepsLabel());
			}).dimensions(left, trainSoundY(15), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.doors_closing_beeps.tooltip")));
		}
		if (trainSoundRow(16)) {
			addDrawableChild(ButtonWidget.builder(doorLightsLabel(), b -> {
				DoorWarnings.setLights(!DoorWarnings.lights());
				b.setMessage(doorLightsLabel());
			}).dimensions(left, trainSoundY(16), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.train_sound.door_lights.tooltip")));
		}
	}

	private static Text doorsClosingBeepsLabel() {
		return Text.translatable("gui.aurelia.train_sound.doors_closing_beeps", ScreenTexts.onOrOff(DoorWarnings.beeps()));
	}

	private static Text doorLightsLabel() {
		return Text.translatable("gui.aurelia.train_sound.door_lights", ScreenTexts.onOrOff(DoorWarnings.lights()));
	}

	private boolean trainSoundRow(int row) {
		return row >= trainSoundFirst && row < trainSoundFirst + visibleRows();
	}

	private int trainSoundY(int row) {
		return top + (row - trainSoundFirst) * ROW;
	}

	@Nullable
	private TrainView trainForSound() {
		if (client == null || client.player == null) {
			return null;
		}
		final List<TrainView> trains = MtrBridge.loadedTrains(client.player.getX(), client.player.getY(), client.player.getZ());
		return trains.isEmpty() ? null : trains.get(0);
	}

	private void addTrainVolumeSlider(int left, int row, @Nullable TrainView train, SoundProfileStore.Part part) {
		if (!trainSoundRow(row)) {
			return;
		}
		final RangeSlider slider = addDrawableChild(new RangeSlider(left, trainSoundY(row), 0, 1, 0.05,
				() -> train == null ? 1 : SoundProfileStore.settings(train.id()).volume(part),
				volume -> {
					if (train != null) {
						SoundProfileStore.setVolume(train.id(), part, volume);
					}
				},
				volume -> Text.translatable("gui.aurelia.train_sound.volume." + part.key, Math.round(volume * 100))));
		slider.active = train != null;
	}

	private static Text soundProfileLabel(@Nullable TrainView train) {
		final Text value;
		if (train == null) {
			value = Text.translatable("gui.aurelia.train_sound.profile.no_train");
		} else {
			final SoundProfile profile = SoundProfileStore.effectiveProfile(train.id(), train.defaultSoundProfile());
			value = profile == null ? Text.translatable("gui.aurelia.train_sound.profile.none") : Text.literal(profile.displayName());
		}
		return Text.translatable("gui.aurelia.train_sound.profile", value);
	}

	private static Text trainDefaultLabel(@Nullable TrainView train) {
		final Text value;
		if (train == null || train.defaultSoundProfile().isBlank()) {
			value = Text.translatable("gui.aurelia.train_sound.default.none");
		} else {
			final SoundProfile profile = SoundProfileRegistry.find(train.defaultSoundProfile().trim());
			value = profile == null ? Text.translatable("gui.aurelia.train_sound.default.missing", train.defaultSoundProfile().trim()) : Text.literal(profile.displayName());
		}
		return Text.translatable("gui.aurelia.train_sound.default", value);
	}

	private static Text useTrainDefaultsLabel() {
		return Text.translatable("gui.aurelia.train_sound.use_defaults", ScreenTexts.onOrOff(SoundProfileStore.useTrainDefaults()));
	}

	private Text widePitchLabel() {
		return Text.translatable("gui.aurelia.train_sound.wide_pitch", ScreenTexts.onOrOff(config.getSoundWidePitch()));
	}

	private Text doorChimeLabel() {
		return Text.translatable("gui.aurelia.train_sound.door_chime", Text.translatable("gui.aurelia.train_sound.door_chime." + config.getDoorChime()));
	}

	/** Zip lines: on/off, top speed, brake and how far the cable sags. Operators and creative mode only; the ride is shared. */
	private void initZip() {
		final int left = columnLeft();
		final boolean operator = ClientOperators.isOperatorOrCreative(client);
		final ZipSettings now = ZipClient.settings();
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.zip.enabled", ScreenTexts.onOrOff(now.enabled())), b -> {
			final ZipSettings current = ZipClient.settings();
			ZipClient.request(new ZipSettings(!current.enabled(), current.speed(), current.brake(), current.sag()));
			b.setMessage(Text.translatable("gui.aurelia.zip.enabled", ScreenTexts.onOrOff(ZipClient.settings().enabled())));
		}).dimensions(left, top, BUTTON_WIDTH, 20).build()).active = operator;
		addDrawableChild(new RangeSlider(left, top + ROW, ZipSettings.SPEED_MIN, ZipSettings.SPEED_MAX, 1, () -> ZipClient.settings().speed(), speed -> {
			final ZipSettings current = ZipClient.settings();
			ZipClient.request(new ZipSettings(current.enabled(), speed, current.brake(), current.sag()));
		}, speed -> Text.translatable("gui.aurelia.zip.speed", speed.intValue()))).active = operator;
		addDrawableChild(new RangeSlider(left, top + ROW * 2, 0, ZipSettings.BRAKE_MAX, 0.1, () -> ZipClient.settings().brake(), brake -> {
			final ZipSettings current = ZipClient.settings();
			ZipClient.request(new ZipSettings(current.enabled(), current.speed(), brake, current.sag()));
		}, brake -> Text.translatable("gui.aurelia.zip.brake", String.format("%.1f", brake)))).active = operator;
		addDrawableChild(new RangeSlider(left, top + ROW * 3, 0, ZipSettings.SAG_MAX, 0.01, () -> ZipClient.settings().sag(), sag -> {
			final ZipSettings current = ZipClient.settings();
			ZipClient.request(new ZipSettings(current.enabled(), current.speed(), current.brake(), sag));
		}, sag -> Text.translatable("gui.aurelia.zip.sag", String.format("%.0f", sag * 100)))).active = operator;
	}

	/**
	 * Hire bikes: on/off, the bike colour (a picker, with a swatch beside the switch), size, top speed and bike share.
	 * The server owns these, so they apply to everyone. Operators, the single-player host and creative mode only.
	 */
	private void initVehicles() {
		final int left = columnLeft();
		final boolean mayEdit = RoadVehicleClient.mayEdit(client);
		addDrawableChild(ButtonWidget.builder(vehiclesEnabledLabel(), b -> {
			RoadVehicleClient.request(RoadVehicles.settings(true).withEnabled(!RoadVehicles.settings(true).enabled()));
			b.setMessage(vehiclesEnabledLabel());
		}).dimensions(left, top, BUTTON_WIDTH - VEHICLE_SWATCH - 4, 20).build()).active = mayEdit;
		addDrawableChild(new ColourPickerWidget(left + 1, top + ROW + 1, BUTTON_WIDTH - 2, ROW * 2 - 6, vehicleColour(),
				colour -> RoadVehicles.setClientSettings(RoadVehicles.settings(true).withBikeColour(colour)),
				colour -> RoadVehicleClient.request(RoadVehicles.settings(true).withBikeColour(colour)))).active = mayEdit;
		addDrawableChild(new RangeSlider(left, top + ROW * 3, RoadVehicleSettings.SIZE_MIN, RoadVehicleSettings.SIZE_MAX, 5, () -> RoadVehicles.settings(true).sizePercent(),
				value -> RoadVehicleClient.request(RoadVehicles.settings(true).withSize((int) value)), value -> Text.translatable("gui.aurelia.vehicles.size", value.intValue()))).active = mayEdit;
		addDrawableChild(new RangeSlider(left, top + ROW * 4, RoadVehicleSettings.SPEED_MIN, RoadVehicleSettings.SPEED_MAX, 5, () -> RoadVehicles.settings(true).maxSpeedKmh(),
				value -> RoadVehicleClient.request(RoadVehicles.settings(true).withSpeed((int) value)), value -> Text.translatable("gui.aurelia.vehicles.speed", value.intValue()))).active = mayEdit;
		addDrawableChild(ButtonWidget.builder(bikeShareLabel(), b -> {
			RoadVehicleClient.request(RoadVehicles.settings(true).withBikeShare(!RoadVehicles.settings(true).bikeShare()));
			b.setMessage(bikeShareLabel());
		}).dimensions(left, top + ROW * 5, BUTTON_WIDTH, 20).build()).active = mayEdit;
	}

	private static int vehicleColour() {
		return RoadVehicles.settings(true).bikeColour();
	}

	private static Text bikeShareLabel() {
		return Text.translatable("gui.aurelia.vehicles.bike_share", ScreenTexts.onOrOff(RoadVehicles.settings(true).bikeShare()));
	}

	private static Text vehiclesEnabledLabel() {
		return Text.translatable("gui.aurelia.vehicles.enabled", ScreenTexts.onOrOff(RoadVehicles.settings(true).enabled()));
	}

	/** The colour swatch at the end of the switch row, with its hex code under the tab name. */
	private void renderVehicles(DrawContext context) {
		final int x = columnLeft() + BUTTON_WIDTH - VEHICLE_SWATCH;
		final int colour = vehicleColour();
		context.fill(x, top, x + VEHICLE_SWATCH, top + 20, 0xFFFFFFFF);
		context.fill(x + 1, top + 1, x + VEHICLE_SWATCH - 1, top + 19, 0xFF000000 | colour);
		final Text status = RoadVehicleClient.mayEdit(client) ? Text.translatable("gui.aurelia.vehicles.bike_colour", String.format("#%06X", colour)) : Text.translatable("gui.aurelia.vehicles.operators");
		context.drawCenteredTextWithShadow(textRenderer, status, centerX(), top - 12, RoadVehicleClient.mayEdit(client) ? AureliaPalette.TEXT_DIM : AureliaPalette.DANGER);
	}

	/** One switch per restyled screen. Off returns that screen to MTR's widgets. */
	private void initLook() {
		lookFirst = Math.max(0, Math.min(lookFirst, LOOK_ROWS - visibleRows()));
		final int left = columnLeft();
		for (int i = lookFirst; i < Math.min(LOOK_ROWS, lookFirst + visibleRows()); i++) {
			final int y = top + (i - lookFirst) * ROW;
			if (i < PANEL_LOOK_ROWS) {
				// the panel's own switches: which clock the greeting reads, and whether windows grow in
				final boolean clockRow = i == 0;
				addDrawableChild(ButtonWidget.builder(panelLookLabel(clockRow), b -> {
					if (clockRow) {
						PanelSettings.toggleRealClock();
					} else {
						PanelSettings.togglePopIn();
					}
					b.setMessage(panelLookLabel(clockRow));
				}).dimensions(left, y, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable(clockRow ? "gui.aurelia.panel.real_clock.tooltip" : "gui.aurelia.panel.pop_in.tooltip")));
				continue;
			}
			final AureliaUiSettings.ScreenId id = LOOK_IDS[i - PANEL_LOOK_ROWS];
			addDrawableChild(ButtonWidget.builder(lookLabel(id), b -> {
				AureliaUiSettings.toggle(id);
				b.setMessage(lookLabel(id));
			}).dimensions(left, y, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(LOOK_HINT));
		}
	}

	private static Text panelLookLabel(boolean clockRow) {
		return clockRow
				? Text.translatable("gui.aurelia.panel.real_clock", ScreenTexts.onOrOff(PanelSettings.realClock()))
				: Text.translatable("gui.aurelia.panel.pop_in", ScreenTexts.onOrOff(PanelSettings.popIn()));
	}

	private static Text lookLabel(AureliaUiSettings.ScreenId id) {
		return Text.translatable("gui.aurelia.look." + id.key, ScreenTexts.onOrOff(AureliaUiSettings.enabled(id)));
	}

	/**
	 * Private packs: a master switch that reloads resources when flipped, the built-in example pack, and the list drawn
	 * by {@link #renderPacks}. The list has no buttons of its own; a pack with errors is skipped by the loader, not here.
	 */
	private void initPacks() {
		final int left = columnLeft();
		addDrawableChild(ButtonWidget.builder(packsEnabledLabel(), b -> {
			PackSettings.setEnabled(!PackSettings.enabled());
			packsFirst = 0;
			b.setMessage(packsEnabledLabel());
			if (client != null) {
				client.reloadResources();
			}
		}).dimensions(left, top, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.panel.pack.enabled.tooltip")));
		addDrawableChild(ButtonWidget.builder(examplePackLabel(), b -> {
			AureliaExamplePack.toggle();
			b.setMessage(examplePackLabel());
		}).dimensions(left, top + ROW, BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.panel.pack.example.tooltip")));
	}

	private static Text packsEnabledLabel() {
		return Text.translatable("gui.aurelia.panel.pack.enabled", ScreenTexts.onOrOff(PackSettings.enabled()));
	}

	private static Text examplePackLabel() {
		return Text.translatable("gui.aurelia.panel.pack.example", ScreenTexts.onOrOff(AureliaExamplePack.enabled()));
	}

	/** One row per loaded pack, then every diagnostic. Scrolls with the mouse wheel. */
	private static List<PackLine> packLines() {
		final List<PackLine> lines = new ArrayList<>();
		final List<PackDiagnostic> diagnostics = AureliaPacks.diagnostics();
		for (final LoadedPack pack : AureliaPacks.packs()) {
			int errors = 0;
			int warnings = 0;
			for (final PackDiagnostic diagnostic : diagnostics) {
				if (diagnostic.file().equals(pack.file())) {
					if (diagnostic.severity() == PackDiagnostic.Severity.ERROR) {
						errors++;
					} else {
						warnings++;
					}
				}
			}
			lines.add(new PackLine(Text.translatable("gui.aurelia.panel.pack.entry", pack.name(), errors, warnings).getString(), errors > 0 ? AureliaPalette.DANGER : AureliaPalette.TEXT));
			lines.add(new PackLine("  " + pack.file() + "  ·  " + Text.translatable("gui.aurelia.panel.pack.counts", pack.operators().size(), pack.liveries().size(), pack.sounds().size(), pack.stationPresets().size(), pack.timetables().size()).getString(), AureliaPalette.TEXT_DIM));
		}
		if (lines.isEmpty()) {
			lines.add(new PackLine(Text.translatable("gui.aurelia.panel.pack.none").getString(), AureliaPalette.TEXT_DIM));
		}
		if (!diagnostics.isEmpty()) {
			lines.add(new PackLine("", AureliaPalette.TEXT_DIM));
			for (final PackDiagnostic diagnostic : diagnostics) {
				lines.add(new PackLine(diagnostic.text(), diagnostic.severity() == PackDiagnostic.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION));
			}
		}
		return lines;
	}

	private record PackLine(String text, int colour) {
	}

	/** The pack lines wrapped to the content column, so a long path or error reads in full. */
	private List<PackLine> wrappedPackLines() {
		final List<PackLine> wrapped = new ArrayList<>();
		for (final PackLine line : packLines()) {
			final List<StringVisitable> parts = textRenderer.getTextHandler().wrapLines(line.text(), contentRight - contentLeft - 8, Style.EMPTY);
			if (parts.isEmpty()) {
				wrapped.add(line);
			}
			for (final StringVisitable part : parts) {
				wrapped.add(new PackLine(part.getString(), line.colour()));
			}
		}
		return wrapped;
	}

	/**
	 * Passengers. The first five rows are the server caps (operators and creative mode only): on/off, how many arrive per platform per
	 * minute, the most a platform and the whole dimension may hold, and seats per car. The rest are this client's
	 * drawing switches, which anyone can change. The measured cost is drawn under the rows.
	 */
	private void initPassengers() {
		passengerFirst = Math.max(0, Math.min(passengerFirst, PASSENGER_ROWS - passengerVisible()));
		final int left = columnLeft();
		final boolean operator = ClientOperators.isOperatorOrCreative(client);
		if (passengerRow(0)) {
			final ButtonWidget enabled = addDrawableChild(ButtonWidget.builder(passengersLabel(PassengerClient.settings().enabled()), b -> {
				final PassengerNetwork.Settings now = PassengerClient.settings();
				PassengerClient.request(new PassengerNetwork.Settings(!now.enabled(), now.perPlatformPerMinute(), now.maxWaitingPerPlatform(), now.maxTotal(), now.seatsPerCar()));
				b.setMessage(passengersLabel(!now.enabled()));
			}).dimensions(left, passengerY(0), BUTTON_WIDTH, 20).build());
			enabled.active = operator;
			enabled.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.tooltip")));
		}
		if (passengerRow(1)) {
			addPassengerSlider(left, 1, operator, 0, PassengerNetwork.Settings.MAX_PER_MINUTE, 1, () -> PassengerClient.settings().perPlatformPerMinute(),
					value -> sendPassengers(s -> new PassengerNetwork.Settings(s.enabled(), (int) value, s.maxWaitingPerPlatform(), s.maxTotal(), s.seatsPerCar())),
					value -> Text.translatable("gui.aurelia.passengers.per_minute", value.intValue()));
		}
		if (passengerRow(2)) {
			addPassengerSlider(left, 2, operator, 0, PassengerNetwork.Settings.MAX_WAITING, 5, () -> PassengerClient.settings().maxWaitingPerPlatform(),
					value -> sendPassengers(s -> new PassengerNetwork.Settings(s.enabled(), s.perPlatformPerMinute(), (int) value, s.maxTotal(), s.seatsPerCar())),
					value -> Text.translatable("gui.aurelia.passengers.max_waiting", value.intValue()));
		}
		if (passengerRow(3)) {
			addPassengerSlider(left, 3, operator, 0, PassengerNetwork.Settings.MAX_TOTAL, 250, () -> PassengerClient.settings().maxTotal(),
					value -> sendPassengers(s -> new PassengerNetwork.Settings(s.enabled(), s.perPlatformPerMinute(), s.maxWaitingPerPlatform(), (int) value, s.seatsPerCar())),
					value -> Text.translatable("gui.aurelia.passengers.max_total", value.intValue()));
		}
		if (passengerRow(4)) {
			addPassengerSlider(left, 4, operator, 1, PassengerNetwork.Settings.MAX_SEATS, 1, () -> PassengerClient.settings().seatsPerCar(),
					value -> sendPassengers(s -> new PassengerNetwork.Settings(s.enabled(), s.perPlatformPerMinute(), s.maxWaitingPerPlatform(), s.maxTotal(), (int) value)),
					value -> Text.translatable("gui.aurelia.passengers.seats", value.intValue()));
		}
		if (passengerRow(5)) {
			final ButtonWidget draw = addDrawableChild(ButtonWidget.builder(drawLabel(), b -> {
				PassengerDrawSettings.setDraw(!PassengerDrawSettings.get().draw());
				b.setMessage(drawLabel());
			}).dimensions(left, passengerY(5), BUTTON_WIDTH, 20).build());
			draw.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.draw.tooltip")));
		}
		if (passengerRow(6)) {
			addPassengerSlider(left, 6, true, 0, PassengerDrawSettings.DRAW_DISTANCE_MAX, 8, () -> PassengerDrawSettings.get().drawDistance(),
					value -> PassengerDrawSettings.setDrawDistance((int) value),
					value -> Text.translatable("gui.aurelia.passengers.draw_distance", value.intValue()))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.draw_distance.tooltip")));
		}
		if (passengerRow(7)) {
			addPassengerSlider(left, 7, true, 0, PassengerDrawSettings.DETAIL_DISTANCE_MAX, 4, () -> PassengerDrawSettings.get().detailDistance(),
					value -> PassengerDrawSettings.setDetailDistance((int) value),
					value -> Text.translatable("gui.aurelia.passengers.detail_distance", value.intValue()))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.detail_distance.tooltip")));
		}
		if (passengerRow(8)) {
			addPassengerSlider(left, 8, true, 0, PassengerDrawSettings.MAX_PER_PLACE_MAX, 1, () -> PassengerDrawSettings.get().maxPerPlace(),
					value -> PassengerDrawSettings.setMaxPerPlace((int) value),
					value -> Text.translatable("gui.aurelia.passengers.max_drawn", value.intValue()))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.max_drawn.tooltip")));
		}
		if (passengerRow(9)) {
			addDrawableChild(ButtonWidget.builder(solidLabel(), b -> {
				PassengerDrawSettings.cycleLook();
				b.setMessage(solidLabel());
			}).dimensions(left, passengerY(9), BUTTON_WIDTH, 20).build());
		}
		if (passengerRow(10)) {
			addPassengerSlider(left, 10, true, PassengerDrawSettings.FIGURE_SIZE_MIN, PassengerDrawSettings.FIGURE_SIZE_MAX, 10, () -> PassengerDrawSettings.get().figureSize(),
					value -> PassengerDrawSettings.setFigureSize((int) value),
					value -> Text.translatable("gui.aurelia.passengers.figure_size", value.intValue()));
		}
		if (passengerRow(11)) {
			addPassengerSlider(left, 11, true, 0, PassengerDrawSettings.HUE_MAX, 10, () -> PassengerDrawSettings.get().waitingHue(),
					value -> PassengerDrawSettings.setWaitingHue((int) value),
					value -> Text.translatable("gui.aurelia.passengers.waiting_hue", value.intValue()));
		}
		if (passengerRow(12)) {
			addPassengerSlider(left, 12, true, 0, PassengerDrawSettings.HUE_MAX, 10, () -> PassengerDrawSettings.get().ridingHue(),
					value -> PassengerDrawSettings.setRidingHue((int) value),
					value -> Text.translatable("gui.aurelia.passengers.riding_hue", value.intValue()));
		}
		if (passengerRow(13)) {
			addPassengerSlider(left, 13, true, 0, PassengerDrawSettings.MAX_WALKERS_MAX, 4, () -> PassengerDrawSettings.get().maxWalkers(),
					value -> PassengerDrawSettings.setMaxWalkers((int) value),
					value -> Text.translatable("gui.aurelia.passengers.max_walkers", value.intValue()))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.max_walkers.tooltip")));
		}
		if (passengerRow(14)) {
			final ButtonWidget routes = addDrawableChild(ButtonWidget.builder(routesLabel(), b -> {
				PassengerDrawSettings.setRoutes(!PassengerDrawSettings.get().routes());
				b.setMessage(routesLabel());
			}).dimensions(left, passengerY(14), BUTTON_WIDTH, 20).build());
			routes.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.passengers.routes.tooltip")));
		}
		if (passengerRow(15)) {
			addPassengerSlider(left, 15, true, PassengerDrawSettings.WALK_RANGE_MIN, PassengerDrawSettings.WALK_RANGE_MAX, 2, () -> PassengerDrawSettings.get().walkRange(),
					value -> PassengerDrawSettings.setWalkRange((int) value),
					value -> Text.translatable("gui.aurelia.passengers.walk_range", value.intValue()));
		}
		if (passengerRow(16)) {
			addPassengerSlider(left, 16, true, PassengerDrawSettings.MAX_PATH_MIN, PassengerDrawSettings.MAX_PATH_MAX, 500, () -> PassengerDrawSettings.get().maxPath(),
					value -> PassengerDrawSettings.setMaxPath((int) value),
					value -> Text.translatable("gui.aurelia.passengers.max_path", value.intValue()));
		}
	}

	/** Rows left after the waiting/riding line and the server-cost line. */
	private int passengerVisible() {
		return Math.max(1, visibleRows() - 2);
	}

	private boolean passengerRow(int row) {
		return row >= passengerFirst && row < passengerFirst + passengerVisible();
	}

	private int passengerY(int row) {
		return top + (row - passengerFirst) * ROW;
	}

	private RangeSlider addPassengerSlider(int left, int row, boolean active, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, Function<Double, Text> label) {
		final RangeSlider slider = addDrawableChild(new RangeSlider(left, passengerY(row), min, max, step, get, set, label));
		slider.active = active;
		return slider;
	}

	private static void sendPassengers(UnaryOperator<PassengerNetwork.Settings> change) {
		PassengerClient.request(change.apply(PassengerClient.settings()));
	}

	private static Text routesLabel() {
		return Text.translatable("gui.aurelia.passengers.routes", ScreenTexts.onOrOff(PassengerDrawSettings.get().routes()));
	}

	private static Text passengersLabel(boolean enabled) {
		return Text.translatable("gui.aurelia.passengers.enabled", ScreenTexts.onOrOff(enabled));
	}

	private static Text drawLabel() {
		return Text.translatable("gui.aurelia.passengers.draw", ScreenTexts.onOrOff(PassengerDrawSettings.get().draw()));
	}

	private static Text solidLabel() {
		final PassengerDrawSettings.Values values = PassengerDrawSettings.get();
		return Text.translatable("gui.aurelia.passengers.look", Text.translatable(values.people() ? "gui.aurelia.passengers.look.people" : values.solid() ? "gui.aurelia.passengers.look.solid" : "gui.aurelia.passengers.look.outlines"));
	}

	private Text pantographAnimationLabel() {
		return Text.translatable("gui.aurelia.pantograph.animation", ScreenTexts.onOrOff(config.getPantographAnimation()));
	}

	private Text pantographEndLabel() {
		final PantographEnd end = config.getPantographDefaultEnd();
		return Text.translatable("gui.aurelia.pantograph.end", Text.translatable("gui.aurelia.pantograph.end." + (end == PantographEnd.DEFAULT ? PantographEnd.BOTH : end).name().toLowerCase()));
	}

	private static Text sitLabel() {
		return Text.translatable("gui.aurelia.riding.sit", ScreenTexts.onOrOff(RideClient.sitWhenBoarding()));
	}

	/**
	 * Width and height sliders and the three part switches. Each change is written to the stack here and sent to the server.
	 */
	private void initBuilder() {
		// Applies to the bridge, tunnel and tunnel wall creators too, so it shows without a Rail Builder in hand
		addDrawableChild(ButtonWidget.builder(multiNodeLabel(), b -> {
			RailToolSettings.toggleMultiNode();
			b.setMessage(multiNodeLabel());
		}).dimensions(columnLeft(), top, BUTTON_WIDTH, 20).tooltip(Tooltip.of(Text.translatable("gui.aurelia.builder.multi_node.tooltip"))).build());
		final boolean offHand = !isRailBuilder(client.player.getMainHandStack()) && isRailBuilder(client.player.getOffHandStack());
		final net.minecraft.item.ItemStack itemStack = offHand ? client.player.getOffHandStack() : client.player.getMainHandStack();
		if (!isRailBuilder(itemStack)) {
			return;
		}
		final int left = columnLeft();
		final UnaryOperator<UnaryOperator<ItemRailBuilder.Settings>> update = change -> settings -> {
			final ItemRailBuilder.Settings newSettings = change.apply(settings);
			ItemRailBuilder.write(itemStack, newSettings);
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateRailBuilder(offHand, newSettings));
			return newSettings;
		};
		addDrawableChild(new BuilderSlider(left, top + ROW, "gui.aurelia.builder.width", ItemRailBuilder.MIN_WIDTH, ItemRailBuilder.MAX_WIDTH, 2, ItemRailBuilder.read(itemStack).width(),
				value -> update.apply(settings -> new ItemRailBuilder.Settings(value, settings.height(), settings.deck(), settings.clear(), settings.walls())).apply(ItemRailBuilder.read(itemStack))));
		addDrawableChild(new BuilderSlider(left, top + ROW * 2, "gui.aurelia.builder.height", ItemRailBuilder.MIN_HEIGHT, ItemRailBuilder.MAX_HEIGHT, 1, ItemRailBuilder.read(itemStack).height(),
				value -> update.apply(settings -> new ItemRailBuilder.Settings(settings.width(), value, settings.deck(), settings.clear(), settings.walls())).apply(ItemRailBuilder.read(itemStack))));
		addBuilderToggle(left, top + ROW * 3, "gui.aurelia.builder.deck", itemStack, ItemRailBuilder.Settings::deck,
				settings -> new ItemRailBuilder.Settings(settings.width(), settings.height(), !settings.deck(), settings.clear(), settings.walls()), update);
		addBuilderToggle(left, top + ROW * 4, "gui.aurelia.builder.clear", itemStack, ItemRailBuilder.Settings::clear,
				settings -> new ItemRailBuilder.Settings(settings.width(), settings.height(), settings.deck(), !settings.clear(), settings.walls()), update);
		addBuilderToggle(left, top + ROW * 5, "gui.aurelia.builder.walls", itemStack, ItemRailBuilder.Settings::walls,
				settings -> new ItemRailBuilder.Settings(settings.width(), settings.height(), settings.deck(), settings.clear(), !settings.walls()), update);
	}

	private void addBuilderToggle(int x, int y, String key, net.minecraft.item.ItemStack itemStack, Function<ItemRailBuilder.Settings, Boolean> get, UnaryOperator<ItemRailBuilder.Settings> flip, UnaryOperator<UnaryOperator<ItemRailBuilder.Settings>> update) {
		addDrawableChild(ButtonWidget.builder(Text.translatable(key, ScreenTexts.onOrOff(get.apply(ItemRailBuilder.read(itemStack)))), b -> {
			final ItemRailBuilder.Settings settings = update.apply(flip).apply(ItemRailBuilder.read(itemStack));
			b.setMessage(Text.translatable(key, ScreenTexts.onOrOff(get.apply(settings))));
		}).dimensions(x, y, BUTTON_WIDTH, 20).build());
	}

	private static Text multiNodeLabel() {
		return Text.translatable("gui.aurelia.builder.multi_node", ScreenTexts.onOrOff(RailToolSettings.multiNode()));
	}

	private static boolean isRailBuilder(net.minecraft.item.ItemStack itemStack) {
		return itemStack.getItem() == Items.RAIL_BUILDER.get().data;
	}

	/** ATA's tools: Station Studio opens in the browser; each wrench mode button opens the wrench in the player's hand. */
	private void initArchitecture() {
		final int left = columnLeft();
		architectureFirst = Math.max(0, Math.min(architectureFirst, architectureRows() - visibleRows()));
		if (architectureRow(0)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.studio"), b -> StationStudioClient.open())
					.dimensions(left, architectureY(0), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.studio.tooltip")));
		}
		if (architectureRow(1)) {
			addWrenchButton("station", WrenchMode.STATION, architectureY(1));
		}
		if (architectureRow(2)) {
			addWrenchButton("airport", WrenchMode.AIRPORT, architectureY(2));
		}
		if (architectureRow(3)) {
			addWrenchButton("bridge", WrenchMode.BRIDGE, architectureY(3));
		}
		if (architectureRow(4)) {
			addWrenchButton("earthworks", WrenchMode.EARTHWORKS, architectureY(4));
		}
		if (architectureRow(5)) {
			final ButtonWidget give = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.give"), b -> {
				if (client != null && client.player != null) {
					client.player.networkHandler.sendChatCommand("atr_wrench");
				}
			}).dimensions(left, architectureY(5), BUTTON_WIDTH, 20).build());
			give.active = operator();
			give.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.give.tooltip")));
		}
		if (architectureRow(6)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.action_bar", ScreenTexts.onOrOff(WrenchSettings.actionBar())), b -> {
				WrenchSettings.toggleActionBar();
				b.setMessage(Text.translatable("gui.aurelia.architecture.action_bar", ScreenTexts.onOrOff(WrenchSettings.actionBar())));
			}).dimensions(left, architectureY(6), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.action_bar.tooltip")));
		}
		if (architectureRow(7)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.hologram", ScreenTexts.onOrOff(HologramSettings.enabled())), b -> {
				HologramSettings.setEnabled(!HologramSettings.enabled());
				b.setMessage(Text.translatable("gui.aurelia.architecture.hologram", ScreenTexts.onOrOff(HologramSettings.enabled())));
			}).dimensions(left, architectureY(7), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.hologram.tooltip")));
		}
		if (architectureRow(8)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.hologram.fallback", ScreenTexts.onOrOff(HologramSettings.particles())), b -> {
				HologramSettings.setParticles(!HologramSettings.particles());
				b.setMessage(Text.translatable("gui.aurelia.architecture.hologram.fallback", ScreenTexts.onOrOff(HologramSettings.particles())));
			}).dimensions(left, architectureY(8), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.hologram.fallback.tooltip")));
		}
		if (architectureRow(9)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.hologram." + (hologramMore ? "less" : "more")), b -> {
				hologramMore = !hologramMore;
				clearAndInit();
			}).dimensions(left, architectureY(9), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.hologram.more.tooltip")));
		}
		if (hologramMore && architectureRow(10)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture.hologram.tint", ScreenTexts.onOrOff(HologramSettings.tint())), b -> {
				HologramSettings.setTint(!HologramSettings.tint());
				b.setMessage(Text.translatable("gui.aurelia.architecture.hologram.tint", ScreenTexts.onOrOff(HologramSettings.tint())));
			}).dimensions(left, architectureY(10), BUTTON_WIDTH, 20).build())
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.hologram.tint.tooltip")));
		}
		if (hologramMore && architectureRow(11)) {
			final int all = StationHologramRenderer.minLayer() - 1;
			final int highest = Math.max(all + 1, StationHologramRenderer.maxLayer());
			addDrawableChild(new RangeSlider(left, architectureY(11), all, highest, 1,
					() -> HologramSettings.layer() == HologramSettings.ALL_LAYERS ? all : HologramSettings.layer(),
					value -> HologramSettings.setLayer(value <= all ? HologramSettings.ALL_LAYERS : (int) Math.round(value)),
					value -> value <= all ? Text.translatable("gui.aurelia.architecture.hologram.layer.all")
							: Text.translatable("gui.aurelia.architecture.hologram.layer", value.intValue())))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture.hologram.layer.tooltip")));
		}
		final int pace = hologramMore ? ARCHITECTURE_ROWS : ARCHITECTURE_ROWS - 2;
		if (operator() && architectureRow(pace)) {
			addDrawableChild(new StationPaceSlider(columnLeft(), architectureY(pace), BUTTON_WIDTH))
					.setTooltip(Tooltip.of(Text.translatable("screen.aurelia_transit_architecture.station_wrench.pace.tip")));
		}
	}

	private int architectureRows() {
		return (hologramMore ? ARCHITECTURE_ROWS : ARCHITECTURE_ROWS - 2) + (operator() ? 1 : 0);
	}

	private boolean operator() {
		return ClientOperators.isOperatorOrCreative(client);
	}

	private boolean architectureRow(int row) {
		return row >= architectureFirst && row < architectureFirst + visibleRows();
	}

	private int architectureY(int row) {
		return top + (row - architectureFirst) * ROW;
	}

	private void addWrenchButton(String key, WrenchMode mode, int y) {
		final Hand hand = heldHand();
		final ButtonWidget button = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.architecture." + key), b -> {
			if (hand != null) {
				StationWrenchScreen.openMode(hand, mode);
			}
		}).dimensions(columnLeft(), y, BUTTON_WIDTH, 20).build());
		button.active = hand != null;
		button.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.architecture." + key + (hand == null ? ".hold" : ".tooltip"))));
	}

	@Nullable
	private Hand heldHand() {
		if (client == null || client.player == null) {
			return null;
		}
		for (final Hand hand : Hand.values()) {
			if (client.player.getStackInHand(hand).getItem() instanceof StationWrenchItem) {
				return hand;
			}
		}
		return null;
	}

	private static Text platformLabel() {
		return Text.translatable("gui.aurelia.tools.platform", ScreenTexts.onOrOff(Announcer.platformEnabled()));
	}

	private static Text melodiesLabel() {
		return Text.translatable("gui.aurelia.tools.melodies", ScreenTexts.onOrOff(ScriptingHandshake.melodiesEnabled()));
	}

	private static Text announcerLabel() {
		return Text.translatable("gui.aurelia.tools.announcer", ScreenTexts.onOrOff(Announcer.enabled()));
	}

	private static Text actionBarLabel() {
		return Text.translatable("gui.aurelia.tools.announcer.action_bar", ScreenTexts.onOrOff(Announcer.actionBar()));
	}

	private static Text wordingLabel() {
		return Text.translatable("gui.aurelia.tools.announcer.wording", Text.translatable("gui.aurelia.tools.announcer.wording." + Announcer.wording().id()));
	}

	@Override
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		if (tab == Tab.RENDERING) {
			final int newFirstRow = Math.max(0, Math.min(renderingRows.size() - visibleRows(), firstRow - (int) Math.signum(amount)));
			if (newFirstRow != firstRow) {
				firstRow = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.SOUND || tab == Tab.RIDING) {
			if (isDragging()) {
				return true; // a new layout would drop the slider in hand before it saves
			}
			final int newFirst = Math.max(0, Math.min(columnRows - visibleRows(), columnFirst - (int) Math.signum(amount)));
			if (newFirst != columnFirst) {
				columnFirst = newFirst;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.LOOK) {
			final int newFirst = Math.max(0, Math.min(LOOK_ROWS - visibleRows(), lookFirst - (int) Math.signum(amount)));
			if (newFirst != lookFirst) {
				lookFirst = newFirst;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.ARCHITECTURE) {
			final int newFirstRow = Math.max(0, Math.min(architectureRows() - visibleRows(), architectureFirst - (int) Math.signum(amount)));
			if (newFirstRow != architectureFirst) {
				architectureFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.PASSENGERS) {
			final int newFirstRow = Math.max(0, Math.min(PASSENGER_ROWS - passengerVisible(), passengerFirst - (int) Math.signum(amount)));
			if (newFirstRow != passengerFirst) {
				passengerFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.MAP) {
			final int newFirstRow = Math.max(0, Math.min(MAP_ROWS - visibleRows(), mapFirst - (int) Math.signum(amount)));
			if (newFirstRow != mapFirst) {
				mapFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.ENGINE) {
			final int newFirstRow = Math.max(0, Math.min(engineRows() - engineVisible(), engineFirst - (int) Math.signum(amount)));
			if (newFirstRow != engineFirst) {
				engineFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.DRIVING) {
			final int newFirstRow = Math.max(0, Math.min(DRIVING_ROWS - visibleRows(), drivingFirst - (int) Math.signum(amount)));
			if (newFirstRow != drivingFirst) {
				drivingFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.TRAIN_SOUND) {
			final int newFirstRow = Math.max(0, Math.min(TRAIN_SOUND_ROWS - visibleRows(), trainSoundFirst - (int) Math.signum(amount)));
			if (newFirstRow != trainSoundFirst) {
				trainSoundFirst = newFirstRow;
				clearAndInit();
			}
			return true;
		}
		if (tab == Tab.PACKS) {
			final int visible = packsVisible();
			final int newFirst = Math.max(0, Math.min(Math.max(0, wrappedPackLines().size() - visible), packsFirst - (int) Math.signum(amount)));
			if (newFirst != packsFirst) {
				packsFirst = newFirst;
			}
			return true;
		}
		return super.onMouseScrolled(mouseX, mouseY, amount);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		if (tab == Tab.SOUND && voiceAction != null) {
			// the download's progress and its end show on the button; the label checks files on disk, so only when they change
			final org.mtr.aurelia.client.voice.VoiceInstaller.Status status = org.mtr.aurelia.client.voice.VoiceInstaller.status();
			final int percent = org.mtr.aurelia.client.voice.VoiceInstaller.percent();
			if (status != voiceShownStatus || percent != voiceShownPercent) {
				voiceShownStatus = status;
				voiceShownPercent = percent;
				voiceAction.setMessage(voiceActionLabel());
			}
		}
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		PanelWindow.draw(context, textRenderer, client, window, showClock);
		renderTab(context);
		super.render(context, mouseX, mouseY, delta);
	}

	/** What a tab draws besides its widgets: home cards, status lines, lists and scroll lines. */
	private void renderTab(DrawContext context) {
		if (tab == Tab.HOME) {
			renderHome(context);
			return;
		}
		if (tab == Tab.RENDERING) {
			final int labelRoom = contentRight - VALUE_WIDTH - contentLeft - 14;
			for (int i = firstRow; i < Math.min(renderingRows.size(), firstRow + visibleRows()); i++) {
				final int y = top + (i - firstRow) * ROW;
				if ((i & 1) == 0) {
					context.fill(contentLeft, y - 2, contentRight, y + 22, ROW_STRIPE);
				}
				context.drawTextWithShadow(textRenderer, fitted(Text.translatable(renderingRows.get(i).key()), labelRoom), contentLeft + 6, y + 6, AureliaPalette.TEXT);
				if (renderingRows.get(i) instanceof Readout readout) {
					context.drawTextWithShadow(textRenderer, fitted(readout.value().get(), VALUE_WIDTH), contentRight - VALUE_WIDTH, y + 6, AureliaPalette.TEXT_DIM);
				}
			}
			scrollLine(context, firstRow, visibleRows(), renderingRows.size());
		} else if (tab == Tab.PASSENGERS) {
			final PassengerService.Stats stats = PassengerClient.stats();
			final int statsY = top + passengerVisible() * ROW;
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.passengers.stats", stats.waiting(), stats.riding(), stats.boarded(), stats.alighted()), centerX(), statsY + 6, AureliaPalette.TEXT);
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.passengers.cost", String.format("%.2f", stats.costMicros() / 1000D)), centerX(), statsY + 18, AureliaPalette.TEXT_DIM);
			final Text drawCost = PassengerDrawSettings.get().draw()
					? Text.translatable("gui.aurelia.passengers.draw_cost", String.format("%.2f", PassengerRenderer.renderMicros / 1000D), PassengerRenderer.lastWalkers, PassengerRenderer.lastFigures)
					: Text.translatable("gui.aurelia.passengers.draw_cost.off");
			context.drawCenteredTextWithShadow(textRenderer, drawCost, centerX(), statsY + 30, AureliaPalette.TEXT_DIM);
			if (!ClientOperators.isOperatorOrCreative(client)) {
				context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.passengers.operators"), centerX(), top - 12, AureliaPalette.DANGER);
			}
		} else if (tab == Tab.VEHICLES) {
			renderVehicles(context);
		} else if (tab == Tab.ZIP && !ClientOperators.isOperatorOrCreative(client)) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.zip.operators"), centerX(), top - 12, AureliaPalette.DANGER);
		} else if (tab == Tab.TRAIN_SOUND) {
			scrollLine(context, trainSoundFirst, visibleRows(), TRAIN_SOUND_ROWS);
		} else if ((tab == Tab.TOOLS || tab == Tab.TIMETABLE) && !ClientOperators.isOperator(client)) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.tools.operators"), centerX(), top - 12, AureliaPalette.DANGER);
		} else if ((tab == Tab.TOOLS || tab == Tab.TIMETABLE) && !MtrBridge.canEdit()) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.no_permission"), centerX(), top - 12, AureliaPalette.DANGER);
		} else if (tab == Tab.DRIVING) {
			scrollLine(context, drivingFirst, visibleRows(), DRIVING_ROWS);
		} else if (tab == Tab.BUILDER && !isRailBuilder(client.player.getMainHandStack()) && !isRailBuilder(client.player.getOffHandStack())) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.builder.hold"), centerX(), top + ROW + 6, AureliaPalette.TEXT_DIM);
		} else if (tab == Tab.PACKS) {
			renderPacks(context);
		}
		switch (tab) {
			case SOUND, RIDING -> scrollLine(context, columnFirst, visibleRows(), columnRows);
			case LOOK -> scrollLine(context, lookFirst, visibleRows(), LOOK_ROWS);
			case ARCHITECTURE -> scrollLine(context, architectureFirst, visibleRows(), architectureRows());
			case PASSENGERS -> scrollLine(context, passengerFirst, passengerVisible(), PASSENGER_ROWS);
			case MAP -> scrollLine(context, mapFirst, visibleRows(), MAP_ROWS);
			case ENGINE -> {
				scrollLine(context, engineFirst, engineVisible(), engineRows());
				renderEngineLag(context);
			}
			default -> {
			}
		}
	}

	/** Packs header, then the list. A bad file and its line sit under the pack rows in red. */
	private void renderPacks(DrawContext context) {
		final int errors = AureliaPacks.errorCount();
		context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.panel.pack.summary", AureliaPacks.packs().size(), AureliaPacks.entryCount(), errors, AureliaPacks.warningCount()), centerX(), top - 12, errors > 0 ? AureliaPalette.DANGER : AureliaPalette.TEXT_DIM);
		if (!PackSettings.enabled()) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.panel.pack.off"), centerX(), top + ROW * 2 + 8, AureliaPalette.TEXT_DIM);
			return;
		}
		final List<PackLine> lines = wrappedPackLines();
		final int listTop = top + ROW * 2 + 4;
		final int visible = packsVisible();
		packsFirst = Math.max(0, Math.min(packsFirst, Math.max(0, lines.size() - visible)));
		for (int i = packsFirst; i < Math.min(lines.size(), packsFirst + visible); i++) {
			final PackLine line = lines.get(i);
			context.drawTextWithShadow(textRenderer, Text.literal(line.text()), contentLeft + 4, listTop + (i - packsFirst) * 10, line.colour());
		}
		scrollLine(context, packsFirst, visible, lines.size());
	}

	private int packsVisible() {
		return Math.max(1, (windowBottom - FOOTER - (top + ROW * 2 + 4)) / 10);
	}

	/** The blocks drawn in the last frame, red past the player's warning threshold. */
	private Text blocksDrawn() {
		final int count = BlockEntityCounter.lastFrame();
		final int warn = config.getBlockEntityWarn();
		final var text = Text.literal(String.valueOf(count));
		return warn > 0 && count > warn ? text.styled(style -> style.withColor(AureliaPalette.DANGER & 0xFFFFFF)) : text;
	}

	@Override
	public void close() {
		Config.save();
		SoundProfileStore.save();
		client.setScreen(parent);
	}

	@Override
	@Nullable
	public Screen atr$parentScreen() {
		return parent;
	}

	/**
	 * Driver aids: AWS, TPWS, how long AWS waits for an acknowledgement, and the cab HUD size. Rows read the same client
	 * config as the other tabs, so old configs keep their defaults.
	 */
	private void initDriving() {
		drivingFirst = Math.max(0, Math.min(drivingFirst, DRIVING_ROWS - visibleRows()));
		final int left = columnLeft();
		if (drivingRow(0)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.driving.aws", ScreenTexts.onOrOff(config.getDrivingAws())), b -> {
				config.toggleDrivingAws();
				b.setMessage(Text.translatable("gui.aurelia.driving.aws", ScreenTexts.onOrOff(config.getDrivingAws())));
			}).dimensions(left, drivingY(0), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.driving.aws.tooltip")));
		}
		if (drivingRow(1)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.driving.tpws", ScreenTexts.onOrOff(config.getDrivingTpws())), b -> {
				config.toggleDrivingTpws();
				b.setMessage(Text.translatable("gui.aurelia.driving.tpws", ScreenTexts.onOrOff(config.getDrivingTpws())));
			}).dimensions(left, drivingY(1), BUTTON_WIDTH, 20).build()).setTooltip(Tooltip.of(Text.translatable("gui.aurelia.driving.tpws.tooltip")));
		}
		if (drivingRow(2)) {
			addDrawableChild(new RangeSlider(left, drivingY(2), Client.DRIVING_AWS_SECONDS_MIN, Client.DRIVING_AWS_SECONDS_MAX, 0.5,
					config::getDrivingAwsSeconds, config::setDrivingAwsSeconds,
					seconds -> Text.translatable("gui.aurelia.driving.aws_time", String.format("%.1f", seconds))))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.driving.aws_time.tooltip")));
		}
		if (drivingRow(3)) {
			addDrawableChild(new RangeSlider(left, drivingY(3), Client.DRIVING_HUD_SCALE_MIN * 100, Client.DRIVING_HUD_SCALE_MAX * 100, 5,
					() -> config.getDrivingHudScale() * 100, percent -> config.setDrivingHudScale(percent / 100),
					percent -> Text.translatable("gui.aurelia.driving.hud_size", percent.intValue())))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.driving.hud_size.tooltip")));
		}
	}

	/** The big map (key N): what shows, the rail colour, the scan rate. */
	private void initMap() {
		mapFirst = Math.max(0, Math.min(mapFirst, MAP_ROWS - visibleRows()));
		final int left = columnLeft();
		mapToggle(left, 0, "gui.aurelia.map.rails", MapSettings::rails, MapSettings::toggleRails);
		mapToggle(left, 1, "gui.aurelia.map.stations", MapSettings::stations, MapSettings::toggleStations);
		mapToggle(left, 2, "gui.aurelia.map.trains", MapSettings::trains, MapSettings::toggleTrains);
		mapToggle(left, 3, "gui.aurelia.map.busy", MapSettings::busy, MapSettings::toggleBusy);
		if (mapRow(4)) {
			addDrawableChild(new RangeSlider(left, mapY(4), 0, MapSettings.HUE_MAX, 10, MapSettings::railHue,
					value -> MapSettings.setRailHue((int) value), value -> Text.translatable("gui.aurelia.map.rail_hue", value.intValue())));
		}
		if (mapRow(5)) {
			addDrawableChild(new RangeSlider(left, mapY(5), MapSettings.SCAN_MIN, MapSettings.SCAN_MAX, 1, MapSettings::scanPerTick,
					value -> MapSettings.setScanPerTick((int) value), value -> Text.translatable("gui.aurelia.map.scan", value.intValue())))
					.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.map.scan.tooltip")));
		}
		if (mapRow(6)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.map.open"), b -> {
				close();
				MapClient.open(client);
			}).dimensions(left, mapY(6), BUTTON_WIDTH, 20).build()).active = MapClient.map() != null;
		}
	}

	private void mapToggle(int left, int row, String key, BooleanSupplier get, Runnable flip) {
		if (mapRow(row)) {
			addDrawableChild(ButtonWidget.builder(Text.translatable(key, ScreenTexts.onOrOff(get.getAsBoolean())), b -> {
				flip.run();
				b.setMessage(Text.translatable(key, ScreenTexts.onOrOff(get.getAsBoolean())));
			}).dimensions(left, mapY(row), BUTTON_WIDTH, 20).build());
		}
	}

	private boolean mapRow(int row) {
		return row >= mapFirst && row < mapFirst + visibleRows();
	}

	private int mapY(int row) {
		return top + (row - mapFirst) * ROW;
	}

	/** One switch per engine feature, then the signaller. Only operators can change them; the server ignores anyone else. */
	private void initEngine() {
		final org.mtr.mod.engine.EngineFeature[] features = org.mtr.mod.engine.EngineFeature.values();
		engineFirst = Math.max(0, Math.min(engineFirst, engineRows() - engineVisible()));
		final int left = columnLeft();
		final boolean operator = ClientOperators.isOperatorOrCreative(client);
		for (int row = engineFirst; row < Math.min(features.length, engineFirst + engineVisible()); row++) {
			final org.mtr.mod.engine.EngineFeature feature = features[row];
			final ButtonWidget button = addDrawableChild(ButtonWidget.builder(engineLabel(feature, org.mtr.aurelia.client.EngineClient.enabled(feature)), b -> {
				final boolean next = !org.mtr.aurelia.client.EngineClient.enabled(feature);
				org.mtr.aurelia.client.EngineClient.request(feature, next);
				b.setMessage(engineLabel(feature, next));
			}).dimensions(left, top + (row - engineFirst) * ROW, BUTTON_WIDTH, 20).build());
			button.setTooltip(Tooltip.of(Text.translatable(feature.langKey() + ".tooltip")));
			button.active = operator;
		}
		final int signallerRow = features.length;
		if (signallerRow >= engineFirst && signallerRow < engineFirst + engineVisible()) {
			final ButtonWidget signaller = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.signaller.open"), b -> client.setScreen(new SignallerScreen(this)))
					.dimensions(left, top + (signallerRow - engineFirst) * ROW, BUTTON_WIDTH, 20).build());
			signaller.setTooltip(Tooltip.of(Text.translatable("gui.aurelia.signaller.open.tooltip")));
			signaller.active = operator;
		}
	}

	/** The feature switches and the signaller button. */
	private static int engineRows() {
		return org.mtr.mod.engine.EngineFeature.values().length + 1;
	}

	/** Switch rows, leaving two lines under them for the lag readout. */
	private int engineVisible() {
		return Math.max(1, visibleRows() - 1);
	}

	/** Under the switches: how long the engine takes per tick in this dimension, and how much of its time that is. */
	private void renderEngineLag(DrawContext context) {
		final int y = top + Math.min(engineRows(), engineVisible()) * ROW + 4;
		if (!ClientOperators.isOperatorOrCreative(client)) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.engine.operators"), centerX(), y + 2, AureliaPalette.TEXT_DIM);
			return;
		}
		final org.mtr.mod.engine.EngineLag.Reading lag = org.mtr.aurelia.client.EngineClient.lag();
		if (lag == null) {
			final boolean on = org.mtr.aurelia.client.EngineClient.enabled(org.mtr.mod.engine.EngineFeature.LAG_READOUT);
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable(on ? "gui.aurelia.engine.lag.waiting" : "gui.aurelia.engine.lag.off"), centerX(), y + 2, AureliaPalette.TEXT_DIM);
			return;
		}
		final int busy = lag.busyPercent();
		final int color = busy >= 80 ? AureliaPalette.DANGER : busy >= 40 ? 0xFFC857 : 0x55FF88;
		context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.engine.lag", String.format("%.2f", lag.averageMicros() / 1000D), String.format("%.2f", lag.worstMicros() / 1000D)), centerX(), y + 2, AureliaPalette.TEXT);
		context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.engine.lag.busy", busy), centerX(), y + 14, color);
	}

	private static Text engineLabel(org.mtr.mod.engine.EngineFeature feature, boolean on) {
		return Text.translatable(feature.langKey(), ScreenTexts.onOrOff(on));
	}

	private boolean drivingRow(int row) {
		return row >= drivingFirst && row < drivingFirst + visibleRows();
	}

	private int drivingY(int row) {
		return top + (row - drivingFirst) * ROW;
	}

	/** A Rail Builder number from {@code min} to {@code max} in steps of {@code step}. */
	private static final class BuilderSlider extends SliderWidget {

		private final String key;
		private final int min;
		private final int steps;
		private final int step;
		private final IntConsumer set;

		private BuilderSlider(int x, int y, String key, int min, int max, int step, int current, IntConsumer set) {
			super(x, y, BUTTON_WIDTH, 20, Text.empty(), (double) (current - min) / step / ((max - min) / step));
			this.key = key;
			this.min = min;
			this.steps = (max - min) / step;
			this.step = step;
			this.set = set;
			updateMessage();
		}

		private int current() {
			return min + (int) Math.round(value * steps) * step;
		}

		@Override
		protected void updateMessage() {
			setMessage(Text.translatable(key, current()));
		}

		@Override
		protected void applyValue() {
			set.accept(current());
		}
	}

	/** Whole chunks from 0 (off, shown as "-") to the row's maximum. */
	private static final class DistanceSlider extends SliderWidget {

		private final Distance row;

		private DistanceSlider(int x, int y, Distance row) {
			super(x, y, VALUE_WIDTH, 20, Text.empty(), (double) row.get().getAsInt() / row.max());
			this.row = row;
			updateMessage();
		}

		private int chunks() {
			return (int) Math.round(value * row.max());
		}

		@Override
		protected void updateMessage() {
			setMessage(Text.literal(chunks() == 0 ? "-" : String.valueOf(chunks())));
		}

		@Override
		protected void applyValue() {
			row.set().accept(chunks());
		}
	}

	/** A number from 0 to {@code max} in steps of {@code step}, written to the client config as it moves. */
	private static final class PantographSlider extends SliderWidget {

		private final double max;
		private final double step;
		private final DoubleConsumer set;
		private final Function<Double, Text> label;

		private PantographSlider(int x, int y, double max, double step, DoubleSupplier get, DoubleConsumer set, Function<Double, Text> label) {
			super(x, y, BUTTON_WIDTH, 20, Text.empty(), get.getAsDouble() / max);
			this.max = max;
			this.step = step;
			this.set = set;
			this.label = label;
			updateMessage();
		}

		private double current() {
			return Math.round(value * max / step) * step;
		}

		@Override
		protected void updateMessage() {
			setMessage(label.apply(current()));
		}

		@Override
		protected void applyValue() {
			set.accept(current());
		}
	}

	/** A number from {@code min} to {@code max} in steps of {@code step}, written to the client config as it moves. */
	private static final class RangeSlider extends SliderWidget {

		private final double min;
		private final double max;
		private final double step;
		private final DoubleConsumer set;
		private final Function<Double, Text> label;

		private RangeSlider(int x, int y, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, Function<Double, Text> label) {
			super(x, y, BUTTON_WIDTH, 20, Text.empty(), (get.getAsDouble() - min) / (max - min));
			this.min = min;
			this.max = max;
			this.step = step;
			this.set = set;
			this.label = label;
			updateMessage();
		}

		private double current() {
			return min + Math.round(value * (max - min) / step) * step;
		}

		@Override
		protected void updateMessage() {
			setMessage(label.apply(current()));
		}

		@Override
		protected void applyValue() {
			set.accept(current());
		}
	}

	/** "Rows 3-8 of 20 (scroll)" in the footer, only when the tab has more rows than fit. */
	private void scrollLine(DrawContext context, int first, int visible, int total) {
		if (total > visible) {
			context.drawTextWithShadow(textRenderer, Text.translatable("gui.aurelia.panel.scroll", first + 1, Math.min(total, first + visible), total), contentLeft, windowBottom - 18, AureliaPalette.TEXT_DIM);
		}
	}

	/** The text cut to {@code room} pixels with an ellipsis, or whole when it fits. */
	private OrderedText fitted(Text text, int room) {
		if (textRenderer.getWidth(text) <= room) {
			return text.asOrderedText();
		}
		final StringVisitable cut = textRenderer.trimToWidth(text, room - textRenderer.getWidth("…"));
		return Language.getInstance().reorder(StringVisitable.concat(cut, Text.literal("…")));
	}

	private void renderHome(DrawContext context) {
		final int w = contentRight - contentLeft;
		if (homeLoading) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.home.loading"), centerX(), top + 40, AureliaPalette.TEXT_DIM);
			return;
		}
		if (homeNewPlayer) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.home.new.title"), centerX(), top + 10, AureliaPalette.TEXT);
			final int step = homeStep();
			AureliaChrome.wrapped(context, textRenderer, homeStepText(step), centerX(), top + 48, w - 24, true, AureliaPalette.TEXT);
			final int gap = 4;
			final int stepCount = 5;
			final int sw = (w - gap * (stepCount - 1)) / stepCount;
			for (int i = 0; i < stepCount; i++) {
				final int sx = contentLeft + i * (sw + gap);
				final int sy = top + 26;
				final boolean now = i == step;
				final Text label = i < step ? Text.translatable("gui.aurelia.home.step.done", Text.translatable("gui.aurelia.home.step." + (i + 1))) : Text.translatable("gui.aurelia.home.step." + (i + 1));
				context.fill(sx, sy, sx + sw, sy + 15, now ? AureliaPalette.ACCENT : AureliaPalette.LINE);
				context.fill(sx + 1, sy + 1, sx + sw - 1, sy + 14, now ? 0xFF122752 : AureliaPalette.RAISED);
				context.drawCenteredTextWithShadow(textRenderer, fitted(label, sw - 4), sx + sw / 2, sy + 4, now ? AureliaPalette.TEXT : i < step ? AureliaPalette.SUCCESS : AureliaPalette.TEXT_DIM);
			}
			return;
		}
		if (homeBrokenDepots > 0 && operator()) {
			final int y = top + 2;
			context.fill(contentLeft, y, contentRight, y + 24, 0xFF926008);
			context.fill(contentLeft + 1, y + 1, contentRight - 1, y + 23, 0xFF211808);
			context.drawTextWithShadow(textRenderer, Text.translatable(homeBrokenDepots == 1 ? "gui.aurelia.home.alert.one" : "gui.aurelia.home.alert.many", homeBrokenDepots), contentLeft + 6, y + 4, AureliaPalette.CAUTION);
			context.drawTextWithShadow(textRenderer, fitted(Text.translatable("gui.aurelia.home.alert.sub"), w - 92), contentLeft + 6, y + 13, AureliaPalette.TEXT_DIM);
		}
		AureliaChrome.sectionHeader(context, textRenderer, contentLeft, homeCardsY, Text.translatable(homePassengerOnly ? "gui.aurelia.home.section.passenger" : "gui.aurelia.home.section.railway"));
		if (homePassengerOnly) {
			context.drawText(textRenderer, fitted(Text.translatable("gui.aurelia.home.passenger.note"), w), contentLeft, homeBottomY - 8, AureliaPalette.TEXT_DIM, false);
		}
		final int gap = 6;
		final int leftW = (w - gap) * 58 / 100;
		final int rightX = contentLeft + leftW + gap;
		AureliaChrome.sectionHeader(context, textRenderer, contentLeft, homeBottomY, Text.translatable("gui.aurelia.home.section.speed"));
		context.drawText(textRenderer, fitted(Text.translatable("gui.aurelia.home.preset.hint"), leftW), contentLeft, homeBottomY + 35, AureliaPalette.TEXT_DIM, false);
		AureliaChrome.sectionHeader(context, textRenderer, rightX, homeBottomY, Text.translatable("gui.aurelia.home.section.quick"));
	}

	/** One section of the open group, as a chip under the top bar. The open one is lit. */
	private final class Chip extends ButtonWidget {

		private final Tab target;

		private Chip(PanelWindow.Rect r, Tab target) {
			super(r.x(), r.y(), r.w(), r.h(), tabName(target), b -> selectTab(target), DEFAULT_NARRATION_SUPPLIER);
			if (textRenderer.getWidth(getMessage()) > r.w() - 4) {
				setTooltip(Tooltip.of(getMessage()));
			}
			this.target = target;
		}

		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			PanelWindow.drawChip(context, textRenderer, getMessage(), new PanelWindow.Rect(getX(), getY(), getWidth(), getHeight()), target == tab, isHovered() || isFocused());
		}
	}

	/** One of the four top-level tabs inside the header bar. */
	private final class TopTabButton extends ButtonWidget {

		private final Group group;

		private TopTabButton(Group group, int x, int y, int w, int h) {
			super(x, y, w, h, Text.translatable("gui.aurelia.panel.group." + group.name().toLowerCase(java.util.Locale.ROOT)),
					button -> {
						if (group != tab.group) {
							selectTab(Tab.of(group).get(0));
						}
					}, DEFAULT_NARRATION_SUPPLIER);
			this.group = group;
		}

		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final boolean selected = tab.group == group;
			if (selected) {
				AureliaChrome.accentButton(context, getX(), getY(), getWidth(), getHeight(), isHovered(), true, isFocused());
			} else {
				AureliaChrome.button(context, getX(), getY(), getWidth(), getHeight(), isHovered(), true, isFocused());
			}
			context.drawCenteredTextWithShadow(textRenderer, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2,
					selected || isHovered() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM);
		}
	}

	/** Single green primary CTA button per screen (Minecraft menu green). */
	private final class PrimaryButton extends ButtonWidget {

		private PrimaryButton(int x, int y, int w, int h, Text message, PressAction onPress) {
			super(x, y, w, h, message, onPress, DEFAULT_NARRATION_SUPPLIER);
		}

		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			AureliaChrome.primaryButton(context, getX(), getY(), getWidth(), getHeight(), isHovered(), active, isFocused());
			context.drawCenteredTextWithShadow(textRenderer, fitted(getMessage(), getWidth() - 8), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, AureliaChrome.labelColor(active));
		}
	}

	/** Selected-state button for Fast / Balanced / Fancy / Custom graphics presets. */
	private final class PresetButton extends ButtonWidget {

		private final boolean selected;

		private PresetButton(int x, int y, int w, int h, Text message, boolean selected, PressAction onPress) {
			super(x, y, w, h, message, onPress, DEFAULT_NARRATION_SUPPLIER);
			this.selected = selected;
		}

		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			if (selected) {
				AureliaChrome.accentButton(context, getX(), getY(), getWidth(), getHeight(), isHovered(), true, isFocused());
			} else {
				AureliaChrome.button(context, getX(), getY(), getWidth(), getHeight(), isHovered(), true, isFocused());
			}
			context.drawCenteredTextWithShadow(textRenderer, fitted(getMessage(), getWidth() - 4), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2,
					selected || isHovered() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM);
		}
	}

	/** Two-line action card on Home (title + plain-English description). */
	private final class CardButton extends ButtonWidget {

		private final Text subtitle;

		private CardButton(int x, int y, int w, int h, Text title, Text subtitle, PressAction onPress) {
			super(x, y, w, h, title, onPress, DEFAULT_NARRATION_SUPPLIER);
			this.subtitle = subtitle;
		}

		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			AureliaChrome.button(context, getX(), getY(), getWidth(), getHeight(), isHovered(), active, isFocused());
			final int room = getWidth() - 10;
			context.drawTextWithShadow(textRenderer, fitted(getMessage(), room), getX() + 5, getY() + 6, AureliaChrome.labelColor(active));
			context.drawText(textRenderer, fitted(subtitle, room), getX() + 5, getY() + 19, active ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT_DISABLED, false);
		}
	}
}
