package org.mtr.aurelia.client.screen;

import com.aureliatransit.architecture.client.HologramSettings;
import com.aureliatransit.architecture.client.StationHologramRenderer;
import com.aureliatransit.architecture.client.StationPaceSlider;
import com.aureliatransit.architecture.client.StationStudioClient;
import com.aureliatransit.architecture.client.StationWrenchScreen;
import com.aureliatransit.architecture.client.WrenchSettings;
import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.station.world.WrenchMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import org.mtr.aurelia.client.Announcer;
import org.mtr.aurelia.client.AureliaExamplePack;
import org.mtr.aurelia.client.AureliaLookPack;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.DoorWarnings;
import org.mtr.aurelia.client.EngineClient;
import org.mtr.aurelia.client.LineStarterClient;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.PassengerClient;
import org.mtr.aurelia.client.PassengerDrawSettings;
import org.mtr.aurelia.client.PassengerRenderer;
import org.mtr.aurelia.client.RailToolSettings;
import org.mtr.aurelia.client.RideClient;
import org.mtr.aurelia.client.RideInfoBox;
import org.mtr.aurelia.client.ScriptingHandshake;
import org.mtr.aurelia.client.TrainLamps;
import org.mtr.aurelia.client.TrainScreens;
import org.mtr.aurelia.client.TrainView;
import org.mtr.aurelia.client.ZipClient;
import org.mtr.aurelia.client.map.MapClient;
import org.mtr.aurelia.client.map.MapSettings;
import org.mtr.aurelia.client.screen.AureliaPanelScreen.Tab;
import org.mtr.aurelia.client.screen.panel.GraphicsPresets;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.voice.AnnouncerVoice;
import org.mtr.aurelia.client.voice.NeuralVoice;
import org.mtr.aurelia.client.voice.VoiceCatalog;
import org.mtr.aurelia.client.voice.VoiceInstaller;
import org.mtr.aurelia.client.voice.VoiceSettings;
import org.mtr.aurelia.dashboard.UnifiedDashboardClient;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.overlap.Point;
import org.mtr.aurelia.pack.AureliaPacks;
import org.mtr.aurelia.pack.LoadedPack;
import org.mtr.aurelia.pack.PackDiagnostic;
import org.mtr.aurelia.pack.PackSettings;
import org.mtr.aurelia.render.FarView;
import org.mtr.aurelia.render.rail.RailDrawSettings;
import org.mtr.aurelia.road.fabric.client.hub.HubScreen;
import org.mtr.aurelia.route.RouteControlSettings;
import org.mtr.aurelia.sound.SoundProfile;
import org.mtr.aurelia.sound.SoundProfileRegistry;
import org.mtr.aurelia.sound.SoundProfileStore;
import org.mtr.aurelia.track.client.BrushToolsClient;
import org.mtr.aurelia.vehicle.RoadVehicleSettings;
import org.mtr.aurelia.vehicle.RoadVehicles;
import org.mtr.aurelia.vehicle.client.RoadVehicleClient;
import org.mtr.core.data.Position;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.TtsVolume;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;
import org.mtr.mod.engine.EngineFeature;
import org.mtr.mod.engine.EngineLag;
import org.mtr.mod.item.ItemRailBuilder;
import org.mtr.mod.packet.PacketUpdateRailBuilder;
import org.mtr.mod.passenger.PassengerNetwork;
import org.mtr.mod.passenger.PassengerService;
import org.mtr.mod.render.BlockEntityCounter;
import org.mtr.mod.resource.PantographEnd;
import org.mtr.mod.zip.ZipSettings;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/** What is on each page of the {@link AureliaPanelScreen}: options only, the panel places them. */
final class PanelPages {

	/**
	 * A tool with a screen of its own. All but the dashboard are for operators (permission level 2, or the single-player
	 * host); {@code needsEdit}: MTR edit permission too.
	 */
	private record Tool(String key, boolean needsEdit, ItemConvertible icon, Function<Screen, Screen> open) {
	}

	private final AureliaPanelScreen panel;
	private final MinecraftClient client;
	private final Client config = Config.getClient();
	/** The voice button's text looks at files on disk, so it is made again only when the download moves. */
	private Text voiceText = Text.empty();
	private int voiceState = -1;

	PanelPages(AureliaPanelScreen panel, MinecraftClient client) {
		this.panel = panel;
		this.client = client;
	}

	List<Option> of(Tab tab) {
		return switch (tab) {
			case HOME -> home();
			case ARCHITECTURE -> stations();
			case BUILDER -> track();
			case ROUTES -> lines();
			case TIMETABLE -> timetable();
			case TOOLS -> tools();
			case MAP -> map();
			case PASSENGERS -> passengers();
			case VEHICLES -> vehicles();
			case ZIP -> zip();
			case ENGINE -> engine();
			case DRIVING -> driving();
			case RENDERING -> graphics();
			case SOUND -> sound();
			case TRAIN_SOUND -> trainSound();
			case RIDING -> riding();
			case PANTOGRAPH -> pantograph();
			case LOOK -> look();
			case PACKS -> packs();
		};
	}

	// Home

	private List<Option> home() {
		final boolean canBuild = operator();
		final boolean canDashboard = UnifiedDashboardClient.canOpenDashboard(client);
		final boolean passengerOnly = !canBuild && !canDashboard;
		final List<Option> options = new ArrayList<>();
		final int broken = canBuild ? PanelHome.brokenDepots() : 0;
		if (broken > 0) {
			options.add(Option.action(() -> Text.translatable(broken == 1 ? "gui.aurelia.home.alert.one" : "gui.aurelia.home.alert.many", broken), () -> client.setScreen(new DepotHealthScreen(panel)))
					.detail("gui.aurelia.home.alert.sub").colour(AureliaPalette.CAUTION).tile(Items.REDSTONE_TORCH));
		}
		if (canDashboard) {
			options.add(Option.widget(Text::empty, new NetworkCard(Text.translatable("gui.aurelia.home.card.dashboard"), () -> UnifiedDashboardClient.requestOpen(null))).wide());
		}
		options.add(Option.heading(passengerOnly ? "gui.aurelia.home.section.passenger" : "gui.aurelia.home.section.railway"));
		if (!passengerOnly) {
			options.add(Option.action("gui.aurelia.home.card.build", this::openStationBuilder)
					.detail("gui.aurelia.home.card.build.sub").enabled(() -> canBuild).tile(ModItems.STATION_WRENCH));
		}
		options.add(openMap("gui.aurelia.home.card.map").detail("gui.aurelia.home.card.map.sub").tile(Items.FILLED_MAP));
		if (canBuild) {
			options.add(Option.action("gui.aurelia.home.roads", () -> client.setScreen(new HubScreen())).detail("gui.aurelia.home.roads.sub").tile(Items.MINECART));
		}
		if (passengerOnly) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.home.passenger.note")).colour(AureliaPalette.TEXT_DIM));
		}
		options.add(Option.heading("gui.aurelia.home.section.quick"));
		options.add(preset());
		options.add(toggle("gui.aurelia.tools.announcer", Announcer::enabled, Announcer::setEnabled));
		options.add(toggle("gui.aurelia.riding.sit", RideClient::sitWhenBoarding, RideClient::setSitWhenBoarding));
		if (canBuild && PanelSettings.homeSkipped() && MtrBridge.dashboardData().routes.isEmpty()) {
			options.add(Option.action("gui.aurelia.home.show_welcome", () -> {
				PanelSettings.setHomeSkipped(false);
				panel.refresh();
			}));
		}
		return options;
	}

	/** The first line, one step at a time: two stations, track between them, start, ride. One green button does the step at hand. */
	List<Option> firstLine() {
		final int step = PanelHome.step();
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(Text::empty, new LineProgress(step)).wide().enabled(() -> false));
		options.add(Option.info(() -> PanelHome.stepText(step)));
		if (step < 2) {
			options.add(Option.action("gui.aurelia.home.new.get_line_builder", this::giveLineBuilder).primary().enabled(this::operator));
		} else if (step == 4) {
			options.add(Option.action("gui.aurelia.home.new.ride", () -> {
				LineStarterClient.forget();
				panel.close();
			}).primary());
		} else {
			options.add(Option.action(LineStarterClient.waiting() ? "gui.aurelia.home.new.starting" : "gui.aurelia.home.new.start", () -> {
				LineStarterClient.start();
				panel.refresh();
			}).primary().enabled(() -> !LineStarterClient.waiting() && LineStarterClient.available()));
		}
		final Position gap = PanelHome.lineGap();
		if (gap != null) {
			options.add(Option.action("gui.aurelia.depots.gap.go", () -> {
				client.player.networkHandler.sendCommand(JumpTarget.command(new Point(gap.getX(), gap.getY() + 1, gap.getZ())));
				LineStarterClient.forget();
				panel.close();
			}).enabled(() -> ClientOperators.isOperator(client)));
		}
		options.add(Option.heading("gui.aurelia.home.new.other"));
		if (step < 2) {
			options.add(Option.action(heldHand() != null ? "gui.aurelia.home.new.open_wrench" : "gui.aurelia.home.new.get_wrench", this::openStationBuilder).tile(ModItems.WRENCH));
		}
		options.add(Option.action("gui.aurelia.home.new.myself", () -> UnifiedDashboardClient.requestOpen(null)).detail("gui.aurelia.home.new.myself.sub").enabled(() -> UnifiedDashboardClient.canOpenDashboard(client)).tile(org.mtr.mod.Items.RAILWAY_DASHBOARD.get().data));
		options.add(Option.action("gui.aurelia.home.new.skip", () -> {
			LineStarterClient.forget();
			PanelSettings.setHomeSkipped(true);
			panel.refresh();
		}).detail("gui.aurelia.home.new.skip.sub").tile(Items.BOOK));
		return options;
	}

	private void giveLineBuilder() {
		if (client.player != null) {
			client.player.networkHandler.sendChatCommand("atr_line_builder");
			panel.close();
		}
	}

	private void openStationBuilder() {
		final Hand hand = heldHand();
		if (hand != null) {
			// not the mode the wrench was last used in: that can be a bridge or an airport
			StationWrenchScreen.openMode(hand, WrenchMode.STATION);
		} else if (operator() && client.player != null) {
			client.player.networkHandler.sendChatCommand("atr_wrench");
			panel.close();
		} else {
			panel.show(Tab.ARCHITECTURE);
		}
	}

	private Option openMap(String key) {
		return Option.action(key, () -> {
			panel.close();
			MapClient.open(client);
		}).enabled(() -> MapClient.map() != null);
	}

	private Option preset() {
		final GraphicsPresets.Preset[] presets = GraphicsPresets.Preset.values();
		final List<Text> names = new ArrayList<>();
		for (final GraphicsPresets.Preset preset : presets) {
			names.add(Text.translatable("gui.aurelia.home.preset." + preset.key));
		}
		return Option.segments("gui.aurelia.home.section.speed", names, () -> GraphicsPresets.detect(config).ordinal(), index -> {
			if (presets[index] == GraphicsPresets.Preset.CUSTOM) {
				panel.show(Tab.RENDERING);
			} else {
				GraphicsPresets.apply(presets[index], config);
			}
		}).help("gui.aurelia.home.preset.hint");
	}

	// Build

	private List<Option> stations() {
		final List<Option> options = new ArrayList<>();
		final boolean held = heldHand() != null;
		options.add(Option.action("gui.aurelia.architecture.line_builder", this::giveLineBuilder).detail("gui.aurelia.architecture.line_builder.sub").enabled(this::operator).tile(ModItems.LINE_BUILDER));
		options.add(Option.action("gui.aurelia.architecture.studio", StationStudioClient::open).detail("gui.aurelia.architecture.studio.tooltip").tile(Items.PAINTING));
		options.add(Option.action("gui.aurelia.architecture.give", () -> {
			if (client.player != null) {
				client.player.networkHandler.sendChatCommand("atr_wrench");
			}
		}).detail("gui.aurelia.architecture.give.sub").help("gui.aurelia.architecture.give.tooltip").enabled(this::operator).tile(ModItems.STATION_WRENCH));
		options.add(Option.heading("gui.aurelia.architecture.section.wrench"));
		if (!held) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.architecture.station.hold")).colour(AureliaPalette.TEXT_DIM));
		}
		options.add(wrench("station", WrenchMode.STATION, Items.BRICKS));
		options.add(wrench("airport", WrenchMode.AIRPORT, Items.ELYTRA));
		options.add(wrench("bridge", WrenchMode.BRIDGE, Items.STONE_BRICK_WALL));
		options.add(wrench("earthworks", WrenchMode.EARTHWORKS, Items.IRON_SHOVEL));
		options.add(Option.heading("gui.aurelia.architecture.section.preview"));
		options.add(toggle("gui.aurelia.architecture.hologram", HologramSettings::enabled, HologramSettings::setEnabled));
		if (operator()) {
			options.add(Option.widget(() -> Text.translatable("gui.aurelia.architecture.pace"), new StationPaceSlider(0, 0, 100)).help("screen.aurelia_transit_architecture.station_wrench.pace.tip"));
		}
		options.add(flip("gui.aurelia.architecture.line_labels", WrenchSettings::lineLabels, WrenchSettings::toggleLineLabels));
		options.add(Option.action("gui.aurelia.architecture.line_hints", WrenchSettings::resetLineHints).advanced());
		options.add(flip("gui.aurelia.architecture.action_bar", WrenchSettings::actionBar, WrenchSettings::toggleActionBar));
		options.add(toggle("gui.aurelia.architecture.hologram.tint", HologramSettings::tint, HologramSettings::setTint).advanced());
		final int all = StationHologramRenderer.minLayer() - 1;
		options.add(Option.slider(all, Math.max(all + 1, StationHologramRenderer.maxLayer()), 1,
				() -> HologramSettings.layer() == HologramSettings.ALL_LAYERS ? all : HologramSettings.layer(),
				value -> HologramSettings.setLayer(value <= all ? HologramSettings.ALL_LAYERS : (int) Math.round(value)),
				value -> value <= all ? Text.translatable("gui.aurelia.architecture.hologram.layer", Text.translatable("gui.aurelia.architecture.hologram.layer.all"))
						: Text.translatable("gui.aurelia.architecture.hologram.layer", (int) value)).help("gui.aurelia.architecture.hologram.layer.tooltip").advanced());
		options.add(toggle("gui.aurelia.architecture.hologram.fallback", HologramSettings::particles, HologramSettings::setParticles).advanced());
		return options;
	}

	private Option wrench(String key, WrenchMode mode, ItemConvertible icon) {
		return Option.action("gui.aurelia.architecture." + key, () -> {
			final Hand hand = heldHand();
			if (hand != null) {
				StationWrenchScreen.openMode(hand, mode);
			}
		}).detail("gui.aurelia.architecture." + key + ".sub").help(() -> Text.translatable("gui.aurelia.architecture." + key + (heldHand() == null ? ".hold" : ".tooltip"))).enabled(() -> heldHand() != null).tile(icon);
	}

	/** The Rail Builder in the player's hand. Each change is written to the stack here and sent to the server. */
	private List<Option> track() {
		final List<Option> options = new ArrayList<>();
		// applies to the bridge, tunnel and tunnel wall creators too, so it shows without a Rail Builder in hand
		options.add(flip("gui.aurelia.builder.multi_node", RailToolSettings::multiNode, RailToolSettings::toggleMultiNode));
		options.add(Option.heading("gui.aurelia.builder.section"));
		final boolean offHand = !isRailBuilder(client.player.getMainHandStack()) && isRailBuilder(client.player.getOffHandStack());
		final ItemStack stack = offHand ? client.player.getOffHandStack() : client.player.getMainHandStack();
		if (!isRailBuilder(stack)) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.builder.hold")).colour(AureliaPalette.TEXT_DIM));
			return options;
		}
		final Function<UnaryOperator<ItemRailBuilder.Settings>, Runnable> change = to -> () -> {
			final ItemRailBuilder.Settings settings = to.apply(ItemRailBuilder.read(stack));
			ItemRailBuilder.write(stack, settings);
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateRailBuilder(offHand, settings));
		};
		options.add(number("gui.aurelia.builder.width", ItemRailBuilder.MIN_WIDTH, ItemRailBuilder.MAX_WIDTH, 2, () -> ItemRailBuilder.read(stack).width(),
				value -> change.apply(old -> new ItemRailBuilder.Settings(value, old.height(), old.deck(), old.clear(), old.walls())).run()));
		options.add(number("gui.aurelia.builder.height", ItemRailBuilder.MIN_HEIGHT, ItemRailBuilder.MAX_HEIGHT, 1, () -> ItemRailBuilder.read(stack).height(),
				value -> change.apply(old -> new ItemRailBuilder.Settings(old.width(), value, old.deck(), old.clear(), old.walls())).run()));
		options.add(Option.toggle("gui.aurelia.builder.deck", () -> ItemRailBuilder.read(stack).deck(),
				change.apply(old -> new ItemRailBuilder.Settings(old.width(), old.height(), !old.deck(), old.clear(), old.walls()))));
		options.add(Option.toggle("gui.aurelia.builder.clear", () -> ItemRailBuilder.read(stack).clear(),
				change.apply(old -> new ItemRailBuilder.Settings(old.width(), old.height(), old.deck(), !old.clear(), old.walls()))));
		options.add(Option.toggle("gui.aurelia.builder.walls", () -> ItemRailBuilder.read(stack).walls(),
				change.apply(old -> new ItemRailBuilder.Settings(old.width(), old.height(), old.deck(), old.clear(), !old.walls()))));
		return options;
	}

	private static boolean isRailBuilder(ItemStack stack) {
		return stack.getItem() == org.mtr.mod.Items.RAIL_BUILDER.get().data;
	}

	private List<Option> lines() {
		final List<Option> options = toolsHint();
		options.add(tool(new Tool("control", true, Items.REPEATER, RouteControlScreen::new)));
		options.add(tool(new Tool("return", true, Items.LEAD, ReturnRouteScreen::new)));
		options.add(tool(new Tool("stops", true, Items.OAK_SIGN, RouteStopsScreen::new)));
		options.add(Option.heading("gui.aurelia.control.section"));
		options.add(toggle("gui.aurelia.control.master", RouteControlSettings::fallbackMaster, RouteControlSettings::setFallbackMaster)
				.enabled(() -> ClientOperators.isOperatorOrCreative(client)));
		return options;
	}

	private List<Option> timetable() {
		final List<Option> options = toolsHint();
		options.add(tool(new Tool("departures", true, Items.CLOCK, DepartureEditorScreen::new)));
		options.add(tool(new Tool("dwell", true, Items.BELL, PlatformDwellScreen::new)));
		options.add(Option.heading("gui.aurelia.timetable.section"));
		options.add(feature(EngineFeature.TIMETABLE));
		options.add(feature(EngineFeature.BOARDING_DWELL));
		return options;
	}

	private List<Option> tools() {
		final List<Option> options = toolsHint();
		options.add(Option.heading("gui.aurelia.tools.section.check"));
		options.add(tool(new Tool("depots", false, Items.REDSTONE_TORCH, DepotHealthScreen::new)));
		options.add(tool(new Tool("trains", false, Items.SPYGLASS, TrainInspectorScreen::new)));
		options.add(tool(new Tool("speed", false, Items.COMPARATOR, SpeedAuditScreen::new)));
		options.add(tool(new Tool("overlap", true, Items.GLASS, StationOverlapScreen::new)));
		options.add(Option.heading("gui.aurelia.tools.section.change"));
		options.add(tool(new Tool("presets", true, Items.MINECART, TrainPresetScreen::new)));
		options.add(tool(new Tool("codes", true, Items.NAME_TAG, StationCodesScreen::new)));
		options.add(tool(new Tool("height", true, Items.LADDER, ZoneHeightScreen::new)));
		options.add(Option.heading("gui.aurelia.tools.section.go"));
		// /tp permission is checked by the server; the screen says so when the player lacks it
		options.add(tool(new Tool("jump", false, Items.ENDER_PEARL, JumpScreen::new)));
		final boolean canDashboard = UnifiedDashboardClient.canOpenDashboard(client);
		options.add(Option.action("gui.aurelia.tools.dashboard", () -> UnifiedDashboardClient.requestOpen(null)).detail("gui.aurelia.home.card.dashboard.sub")
				.help(canDashboard ? "gui.aurelia.menu.build.dashboard.tooltip" : "gui.aurelia.dashboard.no_permission").enabled(() -> canDashboard).tile(org.mtr.mod.Items.RAILWAY_DASHBOARD.get().data));
		return options;
	}

	private Option tool(Tool tool) {
		return Option.action("gui.aurelia.tools." + tool.key(), () -> client.setScreen(tool.open().apply(panel)))
				.detail("gui.aurelia.tools." + tool.key() + ".sub").enabled(() -> ClientOperators.isOperator(client) && (MtrBridge.canEdit() || !tool.needsEdit())).tile(tool.icon());
	}

	/** Why the tools are grey, when they are. */
	private List<Option> toolsHint() {
		final List<Option> options = new ArrayList<>();
		if (!ClientOperators.isOperator(client)) {
			options.add(warning("gui.aurelia.tools.operators"));
		} else if (!MtrBridge.canEdit()) {
			options.add(warning("gui.aurelia.no_permission"));
		}
		return options;
	}

	// World

	private List<Option> map() {
		final List<Option> options = new ArrayList<>();
		options.add(openMap("gui.aurelia.map.open").detail("gui.aurelia.home.card.map.sub").tile(Items.FILLED_MAP));
		options.add(Option.heading("gui.aurelia.map.section"));
		options.add(flip("gui.aurelia.map.lines", MapSettings::lines, MapSettings::toggleLines));
		options.add(flip("gui.aurelia.map.rails", MapSettings::rails, MapSettings::toggleRails));
		options.add(flip("gui.aurelia.map.stations", MapSettings::stations, MapSettings::toggleStations));
		options.add(flip("gui.aurelia.map.trains", MapSettings::trains, MapSettings::toggleTrains));
		options.add(flip("gui.aurelia.map.busy", MapSettings::busy, MapSettings::toggleBusy));
		options.add(number("gui.aurelia.map.rail_hue", 0, MapSettings.HUE_MAX, 10, MapSettings::railHue, MapSettings::setRailHue).advanced());
		options.add(number("gui.aurelia.map.scan", MapSettings.SCAN_MIN, MapSettings.SCAN_MAX, 1, MapSettings::scanPerTick, MapSettings::setScanPerTick).advanced());
		return options;
	}

	/** The server's caps (operators and creative mode only), then this client's drawing, then what both cost. */
	private List<Option> passengers() {
		final List<Option> options = new ArrayList<>();
		if (!operator()) {
			options.add(warning("gui.aurelia.passengers.operators"));
		}
		options.add(Option.toggle("gui.aurelia.passengers.enabled", () -> PassengerClient.settings().enabled(),
				() -> cap(old -> new PassengerNetwork.Settings(!old.enabled(), old.perPlatformPerMinute(), old.maxWaitingPerPlatform(), old.maxTotal(), old.seatsPerCar())))
				.help("gui.aurelia.passengers.tooltip").enabled(this::operator));
		options.add(cap("per_minute", 0, PassengerNetwork.Settings.MAX_PER_MINUTE, 1, PassengerNetwork.Settings::perPlatformPerMinute,
				(old, value) -> new PassengerNetwork.Settings(old.enabled(), value, old.maxWaitingPerPlatform(), old.maxTotal(), old.seatsPerCar())));
		options.add(cap("max_waiting", 0, PassengerNetwork.Settings.MAX_WAITING, 5, PassengerNetwork.Settings::maxWaitingPerPlatform,
				(old, value) -> new PassengerNetwork.Settings(old.enabled(), old.perPlatformPerMinute(), value, old.maxTotal(), old.seatsPerCar())));
		options.add(cap("max_total", 0, PassengerNetwork.Settings.MAX_TOTAL, 250, PassengerNetwork.Settings::maxTotal,
				(old, value) -> new PassengerNetwork.Settings(old.enabled(), old.perPlatformPerMinute(), old.maxWaitingPerPlatform(), value, old.seatsPerCar())));
		options.add(cap("seats", 1, PassengerNetwork.Settings.MAX_SEATS, 1, PassengerNetwork.Settings::seatsPerCar,
				(old, value) -> new PassengerNetwork.Settings(old.enabled(), old.perPlatformPerMinute(), old.maxWaitingPerPlatform(), old.maxTotal(), value)));
		options.add(Option.heading("gui.aurelia.passengers.section.draw"));
		options.add(toggle("gui.aurelia.passengers.draw", () -> PassengerDrawSettings.get().draw(), PassengerDrawSettings::setDraw));
		options.add(Option.choice(PanelPages::figures, PassengerDrawSettings::cycleLook));
		options.add(toggle("gui.aurelia.passengers.routes", () -> PassengerDrawSettings.get().routes(), PassengerDrawSettings::setRoutes));
		options.add(number("gui.aurelia.passengers.draw_distance", 0, PassengerDrawSettings.DRAW_DISTANCE_MAX, 8, () -> PassengerDrawSettings.get().drawDistance(), PassengerDrawSettings::setDrawDistance));
		options.add(number("gui.aurelia.passengers.detail_distance", 0, PassengerDrawSettings.DETAIL_DISTANCE_MAX, 4, () -> PassengerDrawSettings.get().detailDistance(), PassengerDrawSettings::setDetailDistance));
		options.add(number("gui.aurelia.passengers.max_drawn", 0, PassengerDrawSettings.MAX_PER_PLACE_MAX, 1, () -> PassengerDrawSettings.get().maxPerPlace(), PassengerDrawSettings::setMaxPerPlace));
		options.add(number("gui.aurelia.passengers.max_walkers", 0, PassengerDrawSettings.MAX_WALKERS_MAX, 4, () -> PassengerDrawSettings.get().maxWalkers(), PassengerDrawSettings::setMaxWalkers).advanced());
		options.add(number("gui.aurelia.passengers.figure_size", PassengerDrawSettings.FIGURE_SIZE_MIN, PassengerDrawSettings.FIGURE_SIZE_MAX, 10, () -> PassengerDrawSettings.get().figureSize(), PassengerDrawSettings::setFigureSize).advanced());
		options.add(number("gui.aurelia.passengers.waiting_hue", 0, PassengerDrawSettings.HUE_MAX, 10, () -> PassengerDrawSettings.get().waitingHue(), PassengerDrawSettings::setWaitingHue).advanced());
		options.add(number("gui.aurelia.passengers.riding_hue", 0, PassengerDrawSettings.HUE_MAX, 10, () -> PassengerDrawSettings.get().ridingHue(), PassengerDrawSettings::setRidingHue).advanced());
		options.add(number("gui.aurelia.passengers.walk_range", PassengerDrawSettings.WALK_RANGE_MIN, PassengerDrawSettings.WALK_RANGE_MAX, 2, () -> PassengerDrawSettings.get().walkRange(), PassengerDrawSettings::setWalkRange).advanced());
		options.add(number("gui.aurelia.passengers.max_path", PassengerDrawSettings.MAX_PATH_MIN, PassengerDrawSettings.MAX_PATH_MAX, 500, () -> PassengerDrawSettings.get().maxPath(), PassengerDrawSettings::setMaxPath).advanced());
		options.add(Option.heading("gui.aurelia.passengers.section.now"));
		options.add(Option.info(() -> {
			final PassengerService.Stats stats = PassengerClient.stats();
			return Text.translatable("gui.aurelia.passengers.stats", stats.waiting(), stats.riding(), stats.boarded(), stats.alighted());
		}));
		options.add(Option.info(() -> Text.translatable("gui.aurelia.passengers.cost", String.format("%.2f", PassengerClient.stats().costMicros() / 1000D))).colour(AureliaPalette.TEXT_DIM));
		options.add(Option.info(() -> PassengerDrawSettings.get().draw()
				? Text.translatable("gui.aurelia.passengers.draw_cost", String.format("%.2f", PassengerRenderer.renderMicros / 1000D), PassengerRenderer.lastWalkers, PassengerRenderer.lastFigures)
				: Text.translatable("gui.aurelia.passengers.draw_cost.off")).colour(AureliaPalette.TEXT_DIM));
		return options;
	}

	private interface CapChange {
		PassengerNetwork.Settings with(PassengerNetwork.Settings old, int value);
	}

	private Option cap(String key, int min, int max, int step, ToIntFunction<PassengerNetwork.Settings> get, CapChange change) {
		return number("gui.aurelia.passengers." + key, min, max, step, () -> get.applyAsInt(PassengerClient.settings()), value -> cap(old -> change.with(old, value))).enabled(this::operator);
	}

	private static void cap(UnaryOperator<PassengerNetwork.Settings> change) {
		PassengerClient.request(change.apply(PassengerClient.settings()));
	}

	private static Text figures() {
		final PassengerDrawSettings.Values values = PassengerDrawSettings.get();
		return Text.translatable("gui.aurelia.passengers.look", Text.translatable(values.people() ? "gui.aurelia.passengers.look.people" : values.solid() ? "gui.aurelia.passengers.look.solid" : "gui.aurelia.passengers.look.outlines"));
	}

	/** Hire bikes. The server owns these, so they apply to everyone. */
	private List<Option> vehicles() {
		final List<Option> options = new ArrayList<>();
		final BooleanSupplier mayEdit = () -> RoadVehicleClient.mayEdit(client);
		final Supplier<RoadVehicleSettings> now = () -> RoadVehicles.settings(true);
		if (!mayEdit.getAsBoolean()) {
			options.add(warning("gui.aurelia.vehicles.operators"));
		}
		options.add(Option.toggle("gui.aurelia.vehicles.enabled", () -> now.get().enabled(), () -> RoadVehicleClient.request(now.get().withEnabled(!now.get().enabled()))).enabled(mayEdit));
		options.add(Option.toggle("gui.aurelia.vehicles.bike_share", () -> now.get().bikeShare(), () -> RoadVehicleClient.request(now.get().withBikeShare(!now.get().bikeShare()))).enabled(mayEdit));
		options.add(number("gui.aurelia.vehicles.size", RoadVehicleSettings.SIZE_MIN, RoadVehicleSettings.SIZE_MAX, 5, () -> now.get().sizePercent(), value -> RoadVehicleClient.request(now.get().withSize(value))).enabled(mayEdit));
		options.add(number("gui.aurelia.vehicles.speed", RoadVehicleSettings.SPEED_MIN, RoadVehicleSettings.SPEED_MAX, 5, () -> now.get().maxSpeedKmh(), value -> RoadVehicleClient.request(now.get().withSpeed(value))).enabled(mayEdit));
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.vehicles.bike_colour", String.format("#%06X", now.get().bikeColour())), new ColourPickerWidget(0, 0, 100, 46, now.get().bikeColour(),
				colour -> RoadVehicles.setClientSettings(now.get().withBikeColour(colour)),
				colour -> RoadVehicleClient.request(now.get().withBikeColour(colour)))).enabled(mayEdit));
		return options;
	}

	private List<Option> zip() {
		final List<Option> options = new ArrayList<>();
		if (!operator()) {
			options.add(warning("gui.aurelia.zip.operators"));
		}
		options.add(Option.toggle("gui.aurelia.zip.enabled", () -> ZipClient.settings().enabled(), () -> zip(old -> new ZipSettings(!old.enabled(), old.speed(), old.brake(), old.sag()))).enabled(this::operator));
		options.add(Option.slider(ZipSettings.SPEED_MIN, ZipSettings.SPEED_MAX, 1, () -> ZipClient.settings().speed(), value -> zip(old -> new ZipSettings(old.enabled(), value, old.brake(), old.sag())),
				value -> Text.translatable("gui.aurelia.zip.speed", (int) value)).enabled(this::operator));
		options.add(Option.slider(0, ZipSettings.BRAKE_MAX, 0.1, () -> ZipClient.settings().brake(), value -> zip(old -> new ZipSettings(old.enabled(), old.speed(), value, old.sag())),
				value -> Text.translatable("gui.aurelia.zip.brake", String.format("%.1f", value))).enabled(this::operator));
		options.add(Option.slider(0, ZipSettings.SAG_MAX, 0.01, () -> ZipClient.settings().sag(), value -> zip(old -> new ZipSettings(old.enabled(), old.speed(), old.brake(), value)),
				value -> Text.translatable("gui.aurelia.zip.sag", String.format("%.0f", value * 100))).enabled(this::operator));
		return options;
	}

	private static void zip(UnaryOperator<ZipSettings> change) {
		ZipClient.request(change.apply(ZipClient.settings()));
	}

	/** One switch per engine feature, the signaller, and how much of its time the engine uses. The server ignores anyone but operators. */
	private List<Option> engine() {
		final List<Option> options = new ArrayList<>();
		if (!operator()) {
			options.add(warning("gui.aurelia.engine.operators"));
		}
		options.add(Option.action("gui.aurelia.signaller.open", () -> client.setScreen(new SignallerScreen(panel))).detail("gui.aurelia.signaller.open.sub").help("gui.aurelia.signaller.open.tooltip").enabled(this::operator).tile(Items.REPEATER));
		for (final EngineFeature feature : EngineFeature.values()) {
			options.add(feature(feature));
		}
		if (operator()) {
			options.add(Option.info(() -> {
				final EngineLag.Reading lag = EngineClient.lag();
				return lag == null ? Text.translatable(EngineClient.enabled(EngineFeature.LAG_READOUT) ? "gui.aurelia.engine.lag.waiting" : "gui.aurelia.engine.lag.off")
						: Text.translatable("gui.aurelia.engine.lag", String.format("%.2f", lag.averageMicros() / 1000D), String.format("%.2f", lag.worstMicros() / 1000D));
			}).colour(AureliaPalette.TEXT_DIM));
			options.add(Option.info(() -> {
				final EngineLag.Reading lag = EngineClient.lag();
				return lag == null ? Text.empty() : Text.translatable("gui.aurelia.engine.lag.busy", lag.busyPercent());
			}).colour(() -> {
				final EngineLag.Reading lag = EngineClient.lag();
				return lag == null || lag.busyPercent() < 40 ? AureliaPalette.SUCCESS : lag.busyPercent() < 80 ? AureliaPalette.CAUTION : AureliaPalette.DANGER;
			}));
		}
		return options;
	}

	private Option feature(EngineFeature feature) {
		return Option.toggle(feature.langKey(), () -> EngineClient.enabled(feature), () -> EngineClient.request(feature, !EngineClient.enabled(feature)))
				.help(feature.langKey() + ".tooltip").enabled(this::operator);
	}

	private List<Option> driving() {
		return List.of(
				flip("gui.aurelia.driving.aws", config::getDrivingAws, config::toggleDrivingAws),
				Option.slider(Client.DRIVING_AWS_SECONDS_MIN, Client.DRIVING_AWS_SECONDS_MAX, 0.5, config::getDrivingAwsSeconds, config::setDrivingAwsSeconds,
						value -> Text.translatable("gui.aurelia.driving.aws_time", String.format("%.1f", value))).help("gui.aurelia.driving.aws_time.tooltip"),
				flip("gui.aurelia.driving.tpws", config::getDrivingTpws, config::toggleDrivingTpws),
				number("gui.aurelia.driving.hud_size", (int) Math.round(Client.DRIVING_HUD_SCALE_MIN * 100), (int) Math.round(Client.DRIVING_HUD_SCALE_MAX * 100), 5,
						() -> (int) Math.round(config.getDrivingHudScale() * 100), value -> config.setDrivingHudScale(value / 100D)));
	}

	// Settings

	private List<Option> graphics() {
		return List.of(
				preset(),
				Option.heading("gui.aurelia.graphics.section.see"),
				chunks("rail_view_chunks", Client.RAIL_VIEW_CHUNKS_MAX, config::getRailViewChunks, config::setRailViewChunks),
				chunks("train_view_chunks", Client.TRAIN_VIEW_CHUNKS_MAX, config::getTrainViewChunks, config::setTrainViewChunks),
				flip("options.mtr.far_tracks_auto", config::getFarTracksAuto, config::toggleFarTracksAuto),
				Option.readout("options.mtr.far_view_detected", () -> FarView.detectedBlocks() > 0 ? Text.translatable("options.mtr.far_view_detected.blocks", FarView.detectedBlocks()) : Text.translatable("options.mtr.far_view_detected.none")),
				Option.heading("gui.aurelia.graphics.section.looks"),
				flip("options.mtr.train_lamps", TrainLamps::lamps, TrainLamps::toggleLamps),
				flip("options.mtr.cabin_glow", TrainLamps::cabin, TrainLamps::toggleCabin),
				flip("options.mtr.train_night_lights", config::getTrainNightLights, config::toggleTrainNightLights),
				flip("options.mtr.hide_rain_inside_vehicles", config::getHideRainInsideVehicles, config::toggleHideRainInsideVehicles),
				flip("options.mtr.aurelia_block_look", AureliaLookPack::enabled, AureliaLookPack::toggle),
				flip("options.mtr.brush_hover_info", BrushToolsClient::hoverInfo, BrushToolsClient::toggleHoverInfo),
				flip("options.mtr.rail_advice", BrushToolsClient::railAdvice, BrushToolsClient::toggleRailAdvice),
				Option.heading("gui.aurelia.graphics.section.speed"),
				flip("options.mtr.train_instancing", RailDrawSettings::instancing, RailDrawSettings::toggleInstancing),
				flip("options.mtr.train_lod", config::getTrainLod, config::toggleTrainLod),
				flip("options.mtr.rail_lod", config::getRailLod, config::toggleRailLod),
				flip("options.mtr.far_detail", config::getFarDetail, config::toggleFarDetail),
				flip("options.mtr.cheap_shadows", config::getCheapShadows, config::toggleCheapShadows),
				flip("options.mtr.shader_pack_fast_path", config::getShaderPackFastPath, config::toggleShaderPackFastPath),
				chunks("train_night_lights_chunks", Client.TRAIN_NIGHT_LIGHTS_CHUNKS_MAX, config::getTrainNightLightsChunks, config::setTrainNightLightsChunks).advanced(),
				chunks("rail_simple_chunks", Client.RAIL_SIMPLE_CHUNKS_MAX, config::getRailSimpleChunks, config::setRailSimpleChunks).advanced(),
				chunks("rail_far_chunks", Client.RAIL_FAR_CHUNKS_MAX, config::getRailFarChunks, config::setRailFarChunks).advanced(),
				chunks("train_interior_chunks", Client.TRAIN_INTERIOR_CHUNKS_MAX, config::getTrainInteriorChunks, config::setTrainInteriorChunks).advanced(),
				chunks("train_box_chunks", Client.TRAIN_BOX_CHUNKS_MAX, config::getTrainBoxChunks, config::setTrainBoxChunks).advanced(),
				chunks("train_gone_chunks", Client.TRAIN_GONE_CHUNKS_MAX, config::getTrainGoneChunks, config::setTrainGoneChunks).advanced(),
				flip("options.mtr.cull_off_screen", config::getCullOffScreen, config::toggleCullOffScreen).advanced(),
				flip("options.mtr.cull_hidden_trains", config::getCullHiddenTrains, config::toggleCullHiddenTrains).advanced(),
				flip("options.mtr.merge_train_parts", config::getMergeTrainParts, config::toggleMergeTrainParts).advanced(),
				flip("options.mtr.faster_door_checks", config::getFasterDoorChecks, config::toggleFasterDoorChecks).advanced(),
				flip("options.mtr.faster_model_loading", config::getFasterModelLoading, config::toggleFasterModelLoading).advanced(),
				flip("options.mtr.background_model_loading", config::getBackgroundModelLoading, config::toggleBackgroundModelLoading).advanced(),
				flip("options.mtr.free_unused_models", config::getFreeUnusedModels, config::toggleFreeUnusedModels).advanced(),
				flip("options.mtr.rail_draw_per_frame", RailDrawSettings::perFrame, RailDrawSettings::togglePerFrame).advanced(),
				flip("options.mtr.perf_on_f3", config::getPerfOnF3, config::togglePerfOnF3).advanced(),
				Option.readout("gui.aurelia.panel.block_entities", this::blocksDrawn).advanced(),
				Option.slider(0, Client.BLOCK_ENTITY_WARN_MAX, 1, config::getBlockEntityWarn, value -> config.setBlockEntityWarn((int) value), value -> line("options.mtr.block_entity_warn", (int) value)).advanced());
	}

	/** The blocks drawn in the last frame, red past the player's warning threshold. */
	private Text blocksDrawn() {
		final int count = BlockEntityCounter.lastFrame();
		final int warn = config.getBlockEntityWarn();
		final var text = Text.literal(String.valueOf(count));
		return warn > 0 && count > warn ? text.styled(style -> style.withColor(AureliaPalette.DANGER & 0xFFFFFF)) : text;
	}

	private List<Option> sound() {
		final String language = AnnouncerVoice.gameLanguage();
		return List.of(
				toggle("gui.aurelia.tools.announcer", Announcer::enabled, Announcer::setEnabled),
				toggle("gui.aurelia.tools.platform", Announcer::platformEnabled, Announcer::setPlatformEnabled),
				toggle("gui.aurelia.tools.announcer.action_bar", Announcer::actionBar, Announcer::setActionBar),
				Option.choice(() -> Text.translatable("gui.aurelia.tools.announcer.wording", Text.translatable("gui.aurelia.tools.announcer.wording." + Announcer.wording().id())), Announcer::cycleWording).help("gui.aurelia.tools.announcer.wording.tooltip"),
				Option.heading("gui.aurelia.voice.section"),
				Option.choice(() -> voiceName(language), () -> {
					cycleVoice(language);
					voiceState = -1;
				}).help("gui.aurelia.voice.tooltip").enabled(() -> language != null),
				Option.slider(VoiceSettings.MIN_SPEED, VoiceSettings.MAX_SPEED, 0.05, VoiceSettings::speed, VoiceSettings::setSpeed,
						value -> Text.translatable("gui.aurelia.voice.speed", String.format(Locale.ROOT, "%.2f", value))),
				Option.action(this::voiceActionText, this::voiceAction).help("gui.aurelia.voice.action.tooltip"),
				toggle("gui.aurelia.tools.announcer.recorded", Announcer::recorded, Announcer::setRecorded),
				toggle("gui.aurelia.tools.melodies", ScriptingHandshake::melodiesEnabled, ScriptingHandshake::setMelodies).advanced(),
				Option.info(() -> Text.translatable("gui.aurelia.voice.credits")).colour(AureliaPalette.TEXT_DIM).advanced());
	}

	/** Computer's voice, then each of our voices for the game's language, round again. */
	private static void cycleVoice(String language) {
		if (language == null) {
			return;
		}
		final List<VoiceCatalog.Voice> voices = VoiceCatalog.voices(language);
		if (!VoiceSettings.ours()) {
			VoiceSettings.setOurs(true);
			VoiceSettings.setVoice(voices.get(0));
			return;
		}
		final int index = voices.indexOf(VoiceSettings.voice(language));
		if (index + 1 < voices.size()) {
			VoiceSettings.setVoice(voices.get(index + 1));
		} else {
			VoiceSettings.setOurs(false);
		}
	}
	private static Text voiceName(String language) {
		final VoiceCatalog.Voice voice = AnnouncerVoice.current();
		return Text.translatable("gui.aurelia.voice", voice == null ? Text.translatable(language == null ? "gui.aurelia.voice.no_language" : "gui.aurelia.voice.computer") : Text.literal(voice.name()));
	}
	private Text voiceActionText() {
		final int state = VoiceInstaller.status().ordinal() * 1000 + VoiceInstaller.percent();
		if (state != voiceState) {
			voiceState = state;
			voiceText = voiceActionLabel();
		}
		return voiceText;
	}

	private static Text voiceActionLabel() {
		final VoiceCatalog.Voice voice = AnnouncerVoice.current();
		final VoiceCatalog.Download engine = NeuralVoice.engine();
		if (voice == null) {
			return Text.translatable("gui.aurelia.voice.test");
		} else if (engine == null) {
			return Text.translatable("gui.aurelia.voice.unsupported");
		} else if (VoiceInstaller.status() == VoiceInstaller.Status.DOWNLOADING) {
			return Text.translatable("gui.aurelia.voice.downloading", VoiceInstaller.percent());
		} else if (NeuralVoice.ready(voice)) {
			return Text.translatable("gui.aurelia.voice.test");
		}
		final long megabytes = Math.max(1, VoiceInstaller.bytesNeeded(NeuralVoice.root(), engine, voice) / 1_000_000);
		return Text.translatable(VoiceInstaller.status() == VoiceInstaller.Status.FAILED ? "gui.aurelia.voice.retry" : "gui.aurelia.voice.download", megabytes);
	}
	/** Downloads the voice when it is missing, otherwise says a test line in the game's language. */
	private void voiceAction() {
		final VoiceCatalog.Voice voice = AnnouncerVoice.current();
		final VoiceCatalog.Download engine = NeuralVoice.engine();
		if (voice != null && engine != null && !NeuralVoice.ready(voice)) {
			VoiceInstaller.install(NeuralVoice.root(), engine, voice);
		} else if (!TtsVolume.muted()) {
			final String language = AnnouncerVoice.gameLanguage();
			AnnouncerVoice.say(VoiceCatalog.SAMPLES.getOrDefault(language == null ? "en" : language, VoiceCatalog.SAMPLES.get("en")));
		}
		voiceState = -1;
	}
	/** The profile and part volumes of the train the player rides, or the nearest one; then what holds for every train. */
	private List<Option> trainSound() {
		final List<TrainView> near = client.player == null ? List.of() : MtrBridge.loadedTrains(client.player.getX(), client.player.getY(), client.player.getZ());
		final TrainView train = near.isEmpty() ? null : near.get(0);
		final List<Option> options = new ArrayList<>();
		options.add(Option.heading("gui.aurelia.train_sound.section.train"));
		options.add(Option.choice(() -> soundProfile(train), () -> SoundProfileStore.cycleProfile(train.id())).help("gui.aurelia.train_sound.profile.tooltip").enabled(() -> train != null));
		for (final SoundProfileStore.Part part : List.of(SoundProfileStore.Part.MOTOR, SoundProfileStore.Part.DOOR, SoundProfileStore.Part.CHIME, SoundProfileStore.Part.BRAKE, SoundProfileStore.Part.COMPRESSOR, SoundProfileStore.Part.FLANGE)) {
			options.add(Option.slider(0, 1, 0.05, () -> train == null ? 1 : SoundProfileStore.settings(train.id()).volume(part), value -> SoundProfileStore.setVolume(train.id(), part, value),
					value -> Text.translatable("gui.aurelia.train_sound.volume." + part.key, Math.round(value * 100))).enabled(() -> train != null));
		}
		options.add(Option.heading("gui.aurelia.train_sound.section.all"));
		options.add(toggle("gui.aurelia.train_sound.doors_closing_beeps", DoorWarnings::beeps, DoorWarnings::setBeeps));
		options.add(toggle("gui.aurelia.train_sound.door_lights", DoorWarnings::lights, DoorWarnings::setLights));
		options.add(Option.choice(() -> Text.translatable("gui.aurelia.train_sound.door_chime", Text.translatable("gui.aurelia.train_sound.door_chime." + config.getDoorChime())), config::cycleDoorChime).help("gui.aurelia.train_sound.door_chime.tooltip"));
		options.add(Option.slider(0, 1, 0.05, config::getDoorChimeVolume, config::setDoorChimeVolume, value -> Text.translatable("gui.aurelia.train_sound.door_chime_volume", Math.round(value * 100))));
		options.add(Option.slider(0, 1, 0.05, config::getFlangeVolume, config::setFlangeVolume,
				value -> value == 0 ? Text.translatable("gui.aurelia.train_sound.flange_volume.off") : Text.translatable("gui.aurelia.train_sound.flange_volume", Math.round(value * 100))));
		options.add(Option.choice(() -> trainDefault(train), () -> {
		}).help("gui.aurelia.train_sound.default.tooltip").enabled(() -> false).advanced());
		options.add(toggle("gui.aurelia.train_sound.use_defaults", SoundProfileStore::useTrainDefaults, SoundProfileStore::setUseTrainDefaults).advanced());
		options.add(flip("gui.aurelia.train_sound.wide_pitch", config::getSoundWidePitch, config::toggleSoundWidePitch).advanced());
		options.add(Option.slider(Client.SOUND_MAX_PITCH_MIN, Client.SOUND_MAX_PITCH_MAX, 0.25, config::getSoundMaxPitch, config::setSoundMaxPitch, value -> Text.translatable("gui.aurelia.train_sound.max_pitch", String.format("%.2f", value))).advanced());
		options.add(Option.slider(0, Client.MOTOR_PITCH_SMOOTHING_MAX, 0.05, config::getMotorPitchSmoothing, config::setMotorPitchSmoothing,
				value -> value == 0 ? Text.translatable("gui.aurelia.train_sound.motor_smoothing.off") : Text.translatable("gui.aurelia.train_sound.motor_smoothing", Math.round(value * 100))).help("gui.aurelia.train_sound.motor_smoothing.tooltip").advanced());
		return options;
	}

	private static Text soundProfile(@Nullable TrainView train) {
		final Text value;
		if (train == null) {
			value = Text.translatable("gui.aurelia.train_sound.profile.no_train");
		} else {
			final SoundProfile profile = SoundProfileStore.effectiveProfile(train.id(), train.defaultSoundProfile());
			value = profile == null ? Text.translatable("gui.aurelia.train_sound.profile.none") : Text.literal(profile.displayName());
		}
		return Text.translatable("gui.aurelia.train_sound.profile", value);
	}
	private static Text trainDefault(@Nullable TrainView train) {
		final Text value;
		if (train == null || train.defaultSoundProfile().isBlank()) {
			value = Text.translatable("gui.aurelia.train_sound.default.none");
		} else {
			final SoundProfile profile = SoundProfileRegistry.find(train.defaultSoundProfile().trim());
			value = profile == null ? Text.translatable("gui.aurelia.train_sound.default.missing", train.defaultSoundProfile().trim()) : Text.literal(profile.displayName());
		}
		return Text.translatable("gui.aurelia.train_sound.default", value);
	}
	private List<Option> riding() {
		return List.of(
				toggle("gui.aurelia.riding.sit", RideClient::sitWhenBoarding, RideClient::setSitWhenBoarding),
				toggle("gui.aurelia.riding.seats", RideClient::sitInSeats, RideClient::setSitInSeats),
				toggle("gui.aurelia.riding.seat_highlight", RideClient::seatHighlight, RideClient::setSeatHighlight),
				toggle("gui.aurelia.riding.train_screens", TrainScreens::enabled, TrainScreens::setEnabled),
				Option.slider(0, RideClient.MAX_SIT_DROP, 0.01, RideClient::sitDrop, RideClient::setSitDrop, value -> Text.translatable("gui.aurelia.riding.drop", String.format("%.2f", value))).released(RideClient::saveSitDrop).advanced(),
				Option.heading("gui.aurelia.riding.section.box"),
				toggle("gui.aurelia.riding.box", RideInfoBox::enabled, RideInfoBox::setEnabled),
				Option.choice(() -> Text.translatable(RideInfoBox.imperial() ? "gui.aurelia.riding.units.imperial" : "gui.aurelia.riding.units.metric"), () -> RideInfoBox.setImperial(!RideInfoBox.imperial())).help("gui.aurelia.riding.units.tooltip"),
				Option.slider(RideInfoBox.SCALE_AUTO, RideInfoBox.SCALE_MAX, 1, RideInfoBox::pixelScale, value -> RideInfoBox.setPixelScale((int) value),
						value -> value == RideInfoBox.SCALE_AUTO ? Text.translatable("gui.aurelia.riding.box.size.auto") : Text.translatable("gui.aurelia.riding.box.size", (int) value)).help("gui.aurelia.riding.box.size.tooltip"),
				number("gui.aurelia.riding.box.opacity", RideInfoBox.OPACITY_MIN, RideInfoBox.OPACITY_MAX, 5, RideInfoBox::opacityPercent, RideInfoBox::setOpacityPercent),
				number("gui.aurelia.riding.box.offset", 0, RideInfoBox.OFFSET_MAX, 2, RideInfoBox::offset, RideInfoBox::setOffset));
	}

	private List<Option> pantograph() {
		return List.of(
				flip("gui.aurelia.pantograph.animation", config::getPantographAnimation, config::togglePantographAnimation),
				Option.slider(0, Client.PANTOGRAPH_RAISE_SECONDS_MAX, 0.1, config::getPantographRaiseSeconds, config::setPantographRaiseSeconds, value -> Text.translatable("gui.aurelia.pantograph.raise_time", String.format("%.1f", value))),
				Option.choice(this::pantographEnd, config::cyclePantographDefaultEnd).help("gui.aurelia.pantograph.end.tooltip"),
				Option.slider(0, Client.PANTOGRAPH_STAY_UP_KILOMETERS_PER_HOUR_MAX, 5, config::getPantographStayUpKilometersPerHour, config::setPantographStayUpKilometersPerHour,
						value -> value == 0 ? Text.translatable("gui.aurelia.pantograph.speed.off") : Text.translatable("gui.aurelia.pantograph.speed", (int) value)));
	}

	private Text pantographEnd() {
		final PantographEnd end = config.getPantographDefaultEnd();
		return Text.translatable("gui.aurelia.pantograph.end", Text.translatable("gui.aurelia.pantograph.end." + (end == PantographEnd.DEFAULT ? PantographEnd.BOTH : end).name().toLowerCase(Locale.ROOT)));
	}

	/** The panel's clock and window motion, then one switch per MTR screen that ATR restyles. Off returns that screen to MTR's widgets. */
	private List<Option> look() {
		final List<Option> options = new ArrayList<>();
		options.add(flip("gui.aurelia.panel.real_clock", PanelSettings::realClock, PanelSettings::toggleRealClock));
		options.add(flip("gui.aurelia.panel.pop_in", PanelSettings::popIn, PanelSettings::togglePopIn));
		options.add(Option.heading("gui.aurelia.look.section"));
		for (final AureliaUiSettings.ScreenId id : AureliaUiSettings.ScreenId.values()) {
			if (id != AureliaUiSettings.ScreenId.PANEL) {
				options.add(Option.toggle("gui.aurelia.look." + id.key, () -> AureliaUiSettings.enabled(id), () -> AureliaUiSettings.toggle(id)).help("gui.aurelia.look.hint"));
			}
		}
		return options;
	}

	/** Private packs: the switch that reloads resources, the built-in example, and every loaded pack with what is wrong in it. */
	private List<Option> packs() {
		final List<Option> options = new ArrayList<>();
		options.add(Option.toggle("gui.aurelia.panel.pack.enabled", PackSettings::enabled, () -> {
			PackSettings.setEnabled(!PackSettings.enabled());
			client.reloadResources().thenRunAsync(panel::refresh, client);
			panel.refresh();
		}).help("gui.aurelia.panel.pack.enabled.tooltip"));
		options.add(Option.toggle("gui.aurelia.panel.pack.example", AureliaExamplePack::enabled, AureliaExamplePack::toggle).help("gui.aurelia.panel.pack.example.tooltip"));
		options.add(Option.heading("gui.aurelia.panel.pack.section"));
		if (!PackSettings.enabled()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.panel.pack.off")).colour(AureliaPalette.TEXT_DIM));
			return options;
		}
		final List<PackDiagnostic> diagnostics = AureliaPacks.diagnostics();
		if (AureliaPacks.packs().isEmpty()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.panel.pack.none")).colour(AureliaPalette.TEXT_DIM));
		} else {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.panel.pack.summary", AureliaPacks.packs().size(), AureliaPacks.entryCount(), AureliaPacks.errorCount(), AureliaPacks.warningCount())));
		}
		for (final LoadedPack pack : AureliaPacks.packs()) {
			final long errors = count(diagnostics, pack, severity -> severity == PackDiagnostic.Severity.ERROR);
			final long warnings = count(diagnostics, pack, severity -> severity != PackDiagnostic.Severity.ERROR);
			options.add(Option.info(() -> Text.translatable("gui.aurelia.panel.pack.entry", pack.name(), errors, warnings)).colour(errors > 0 ? AureliaPalette.DANGER : AureliaPalette.TEXT));
			options.add(Option.info(() -> Text.literal(pack.file() + "  ·  " + Text.translatable("gui.aurelia.panel.pack.counts", pack.operators().size(), pack.liveries().size(), pack.sounds().size(), pack.stationPresets().size(), pack.timetables().size()).getString())).colour(AureliaPalette.TEXT_DIM));
		}
		for (final PackDiagnostic diagnostic : diagnostics) {
			options.add(Option.info(() -> Text.literal(diagnostic.text())).colour(diagnostic.severity() == PackDiagnostic.Severity.ERROR ? AureliaPalette.DANGER : AureliaPalette.CAUTION));
		}
		return options;
	}

	private static long count(List<PackDiagnostic> diagnostics, LoadedPack pack, Predicate<PackDiagnostic.Severity> which) {
		return diagnostics.stream().filter(diagnostic -> diagnostic.file().equals(pack.file()) && which.test(diagnostic.severity())).count();
	}

	// Rows

	private interface BooleanConsumer {
		void accept(boolean value);
	}

	/** A switch explained by its text with ".tooltip" after the key, when there is one. */
	private static Option flip(String key, BooleanSupplier get, Runnable flip) {
		return explained(Option.toggle(key, get, flip), key);
	}

	private static Option toggle(String key, BooleanSupplier get, BooleanConsumer set) {
		return flip(key, get, () -> set.accept(!get.getAsBoolean()));
	}

	/** A whole number whose text is {@code key} with the number in it. */
	private static Option number(String key, int min, int max, int step, IntSupplier get, IntConsumer set) {
		return explained(Option.slider(min, max, step, get::getAsInt, value -> set.accept((int) Math.round(value)), value -> Text.translatable(key, (int) Math.round(value))), key);
	}

	/** A distance in chunks; 0 is off, or what the key with ".zero" after it says. */
	private static Option chunks(String key, int max, IntSupplier get, IntConsumer set) {
		return explained(Option.slider(0, max, 1, get::getAsInt, value -> set.accept((int) Math.round(value)), value -> distance("options.mtr." + key, (int) Math.round(value))), "options.mtr." + key);
	}

	private static Text distance(String key, int chunks) {
		if (chunks == 0 && !net.minecraft.util.Language.getInstance().hasTranslation(key + ".zero")) {
			return line(key, 0);
		}
		return Text.literal(Text.translatable(key).getString() + ": " + (chunks == 0 ? Text.translatable(key + ".zero") : Text.translatable("gui.aurelia.chunks", chunks)).getString());
	}

	/** "Label: 12", or "Label: Off" for 0. */
	private static Text line(String key, int value) {
		return Text.literal(Text.translatable(key).getString() + ": " + (value == 0 ? ScreenTexts.OFF.getString() : String.valueOf(value)));
	}

	private static Option explained(Option option, String key) {
		return net.minecraft.util.Language.getInstance().hasTranslation(key + ".tooltip") ? option.help(key + ".tooltip") : option;
	}

	private static Option warning(String key) {
		return Option.info(() -> Text.translatable(key)).colour(AureliaPalette.CAUTION);
	}

	private boolean operator() {
		return ClientOperators.isOperatorOrCreative(client);
	}

	@Nullable
	private Hand heldHand() {
		if (client.player == null) {
			return null;
		}
		for (final Hand hand : Hand.values()) {
			if (client.player.getStackInHand(hand).getItem() instanceof com.aureliatransit.architecture.station.world.StationWrenchItem) {
				return hand;
			}
		}
		return null;
	}
}
