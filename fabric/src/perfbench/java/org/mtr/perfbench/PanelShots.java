package org.mtr.perfbench;

import org.mtr.aurelia.client.RideInfoBox;
import org.mtr.aurelia.ride.RideInfo;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.world.GameMode;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.PresetStore;
import org.mtr.aurelia.client.RideClient;
import org.mtr.aurelia.client.screen.*;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.EditDepotScreen;
import org.mtr.mod.screen.EditRouteScreen;
import org.mtr.mod.screen.EditStationScreen;
import org.mtr.mod.screen.SidingScreen;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;
import org.mtr.mod.Items;
import org.mtr.mod.item.ItemRailBuilder;
import org.mtr.mod.screen.ConfigScreen;
import org.mtr.mod.screen.DashboardScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.text.Text;
import org.mtr.aurelia.track.ServerRails;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Dev only, {@code -Datr.panelshots=true} with the perf bench run: opens MTR's dashboard, MTR's options, every tab of the
 * Aurelia panel and every tool, screenshots each into {@code screenshots/panel-*.png}, writes panelshots.txt and quits.
 */
public final class PanelShots implements ClientModInitializer {

	static final boolean ACTIVE = Boolean.getBoolean("atr.panelshots");

	private static final Logger LOGGER = LoggerFactory.getLogger("ATR panel shots");
	private static final int START_TICKS = 20 * 20;
	private static final int SCREEN_TICKS = 2 * 20;

	private record Shot(String name, Function<Screen, Screen> open, @org.jetbrains.annotations.Nullable String size) {
		private Shot(String name, Function<Screen, Screen> open) {
			this(name, open, null);
		}
	}

	private final List<Shot> shots = new ArrayList<>();
	private final List<String> results = new ArrayList<>();
	private int ticks;
	private int index = -1;
	private int screenTicks;
	private Screen panel;
	private static Position lineAt = new Position(0, 0, 0);

	@Override
	public void onInitializeClient() {
		if (!ACTIVE) {
			return;
		}
		shots.add(new Shot("00-dashboard", parent -> new DashboardScreen(TransportMode.TRAIN)));
		shots.add(new Shot("00b-dashboard-landmarks", parent -> {
			final DashboardScreen screen = new DashboardScreen(TransportMode.TRAIN);
			((org.mtr.aurelia.dashboard.Dashboard41Access) (Object) screen).atr$setPinTab(org.mtr.aurelia.dashboard.Dashboard41.PINS_PLACES);
			return screen;
		}));
		shots.add(new Shot("00c-dashboard-station", dashboard(STATION, 0, null)));
		shots.add(new Shot("00d-dashboard-route", dashboard(LINE, 0, null)));
		shots.add(new Shot("00e-dashboard-depot", dashboard(DEPOT, 0, null)));
		// the card's buttons lie over the map, which would take the click first
		shots.add(new Shot("00f-dashboard-redraw", dashboard(STATION, 0, "gui.aurelia.network.area")));
		shots.add(new Shot("00g-dashboard-stops", dashboard(LINE, 0, "gui.aurelia.network.stops")));
		networkShots();
		shots.add(new Shot("00m-world-map", picked(parent -> new org.mtr.aurelia.client.map.WorldMapScreen(), 0)));
		shots.add(new Shot("01-mtr-options", parent -> new ConfigScreen(null)));
		shots.add(new Shot("02a-panel-home", parent -> new AureliaPanelScreen(null)));
		// For a world without lines (shots.sh with NOMTR=1): two stations joined by track become a running line
		shots.add(new Shot("02l-line-1-ready", parent -> new AureliaPanelScreen(null)));
		shots.add(new Shot("02l-line-2-started", parent -> {
			press("gui.aurelia.home.new.start");
			return MinecraftClient.getInstance().currentScreen;
		}));
		shots.add(new Shot("02l-line-3-trains", PanelShots::watchLine));
		// the running line on the maps: its bends, its trains (twice, to see them move) and what comes next at a station
		shots.add(new Shot("02l-line-4-dashboard", dashboard(LINE, 0, null)));
		shots.add(new Shot("02l-line-5-later", dashboard(LINE, 0, null)));
		shots.add(new Shot("02l-line-6-station", dashboard(STATION, 0, null)));
		shots.add(new Shot("02l-line-7-world-map", picked(parent -> new org.mtr.aurelia.client.map.WorldMapScreen(), 0)));
		shots.add(new Shot("02b-panel-timetable", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.TIMETABLE)));
		shots.add(new Shot("02c-panel-passengers", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.PASSENGERS)));
		shots.add(new Shot("02-panel-rendering", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.RENDERING)));
		shots.add(new Shot("03-panel-sound", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.SOUND)));
		shots.add(new Shot("04-panel-tools", parent -> panel = new AureliaPanelScreen(null, AureliaPanelScreen.Tab.TOOLS)));
		shots.add(new Shot("05-presets", TrainPresetScreen::new));
		shots.add(new Shot("06-stops", RouteStopsScreen::new));
		shots.add(new Shot("06-stops-picked", picked(RouteStopsScreen::new, 3)));
		shots.add(new Shot("07-return", ReturnRouteScreen::new));
		shots.add(new Shot("08-dwell", PlatformDwellScreen::new));
		shots.add(new Shot("09-departures", DepartureEditorScreen::new));
		shots.add(new Shot("10-overlap", StationOverlapScreen::new));
		shots.add(new Shot("11-height", ZoneHeightScreen::new));
		shots.add(new Shot("12-codes", StationCodesScreen::new));
		shots.add(new Shot("13-depots", DepotHealthScreen::new));
		shots.add(new Shot("13b-depots-gap", PanelShots::brokenDepot));
		shots.add(new Shot("14-speed", SpeedAuditScreen::new));
		shots.add(new Shot("15-trains", TrainInspectorScreen::new));
		shots.add(new Shot("16-jump", JumpScreen::new));
		shots.add(new Shot("17-panel-builder", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.BUILDER)));
		// No screen: the Rail Builder's work beside the player, built while the screens above were shot
		shots.add(new Shot("18-rail-builder-world", parent -> null));
		shots.add(new Shot("19-panel-riding", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.RIDING)));
		// The local player seated, seen from the front in third person
		shots.add(new Shot("20-sitting", parent -> {
			RideClient.forceSittingForScreenshots(true);
			MinecraftClient.getInstance().options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT);
			return null;
		}));
		shots.add(new Shot("21-panel-architecture", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.ARCHITECTURE)));
		shots.add(new Shot("22-panel-look", parent -> new AureliaPanelScreen(null, AureliaPanelScreen.Tab.LOOK)));
		// every page of the panel, then its search, an opened "advanced" fold and a pointed-at option
		for (final AureliaPanelScreen.Tab tab : AureliaPanelScreen.Tab.values()) {
			shots.add(new Shot("30-page-" + tab.name().toLowerCase(java.util.Locale.ROOT), parent -> new AureliaPanelScreen(null, tab)));
		}
		shots.add(new Shot("31-panel-advanced", parent -> {
			final Screen screen = new AureliaPanelScreen(null, AureliaPanelScreen.Tab.PASSENGERS);
			MinecraftClient.getInstance().setScreen(screen);
			final String fold = Text.translatable("gui.aurelia.kit.advanced", "").getString().replace("()", "").strip();
			widgets(screen).filter(widget -> widget.getMessage().getString().startsWith(fold)).findFirst().ifPresent(widget -> widget.onClick(widget.getX(), widget.getY()));
			return screen;
		}));
		shots.add(new Shot("32-panel-search", parent -> {
			final Screen screen = new AureliaPanelScreen(null);
			MinecraftClient.getInstance().setScreen(screen);
			screen.children().stream().filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance).map(net.minecraft.client.gui.widget.TextFieldWidget.class::cast).findFirst().ifPresent(field -> field.setText("door"));
			return screen;
		}));
		shots.add(new Shot("23-station-editor", parent -> {
			final Station station = MinecraftClientData.getInstance().stations.stream().findFirst().orElse(null);
			return station == null ? null : new EditStationScreen(station, null);
		}));
		shots.add(new Shot("24-route-editor", parent -> {
			final Route route = MinecraftClientData.getInstance().routes.stream().findFirst().orElse(null);
			// Show the same new-route editor as DashboardScreen when no route is loaded.
			return new EditRouteScreen(route == null ? new Route(TransportMode.TRAIN, new MinecraftClientData()) : route, null);
		}));
		shots.add(new Shot("25-depot-editor", parent -> {
			org.mtr.aurelia.client.screen.DepotWindowScreen.openOnTabForScreenshots("EDIT");
			final Depot depot = MinecraftClientData.getInstance().depots.stream().findFirst().orElse(null);
			return depot == null ? null : new EditDepotScreen(depot, TransportMode.TRAIN, null);
		}));
		for (final String tab : new String[]{"TIMETABLE"}) {
			shots.add(new Shot("25-depot-window-" + tab.toLowerCase(java.util.Locale.ROOT), parent -> {
				final Depot depot = MinecraftClientData.getInstance().depots.stream().findFirst().orElse(null);
				org.mtr.aurelia.client.screen.DepotWindowScreen.openOnTabForScreenshots(tab);
				return depot == null ? null : new EditDepotScreen(depot, TransportMode.TRAIN, null);
			}));
		}
		shots.add(new Shot("26-siding-editor", parent -> {
			final Siding siding = MinecraftClientData.getInstance().sidings.stream().findFirst().orElse(null);
			return siding == null ? null : new SidingScreen(siding, TransportMode.TRAIN, null);
		}));
		// The bench depot runs on real time; this shot shows the per-hour list on this client's copy only (nothing is sent)
		shots.add(new Shot("25-depot-window-hours", parent -> {
			final Depot depot = MinecraftClientData.getInstance().depots.stream().findFirst().orElse(null);
			if (depot == null) {
				return null;
			}
			depot.setUseRealTime(false);
			org.mtr.aurelia.client.screen.DepotWindowScreen.openOnTabForScreenshots("TIMETABLE");
			return new EditDepotScreen(depot, TransportMode.TRAIN, null);
		}));
		depotSteps();
		editorShots();
		blockShots();
		drivenShots();
		final RideInfo sampleRide = new RideInfo("Knobslobbers Central", "Route 1", 0xE2231A, 75, "", "Peckerington",
				List.of("Haverford Junction", "Marlow Docks", "Knobslobbers Central"), true, 180,
				List.of(new RideInfo.Change("Route 4", 0x1D6FE0), new RideInfo.Change("Harbour Line", 0x2AA35A)));
		shots.add(new Shot("27-ride-box-stops", parent -> {
			RideInfoBox.previewForScreenshots(sampleRide, true);
			return null;
		}));
		shots.add(new Shot("28-ride-box", parent -> {
			RideInfoBox.previewForScreenshots(sampleRide, false);
			return null;
		}));
		ScreenShots.add((name, open) -> shots.add(new Shot(name, open)));
		toolShots();
		// -Datr.panelshots.only=<text>+<text> takes only the shots whose names contain one of these
		final String only = System.getProperty("atr.panelshots.only", "");
		if (!only.startsWith("02l")) {
			shots.removeIf(shot -> shot.name().startsWith("02l")); // changes the world, so only on request
		}
		if (!only.isEmpty()) {
			final List<String> wanted = List.of(only.split("\\+"));
			shots.removeIf(shot -> wanted.stream().noneMatch(shot.name()::contains));
		}
		// -Datr.panelshots.sizes=1280x800,1920x1080/2 shoots every shot at each window size in pixels, "/n" for GUI scale n
		// (none: automatic); the names get "@1280x800" or "@1920x1080-gui2"
		final String sizes = System.getProperty("atr.panelshots.sizes", "");
		if (!sizes.isEmpty()) {
			final List<Shot> each = new ArrayList<>(shots);
			shots.clear();
			for (final String size : sizes.split(",")) {
				final String tag = size.strip().replace("/", "-gui");
				for (final Shot shot : each) {
					shots.add(new Shot(shot.name() + "@" + tag, shot.open(), size.strip()));
				}
			}
		}
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	/** The depot window at every step from an empty depot to running trains, on this client's copy only (nothing is sent). */
	private void depotSteps() {
		shots.add(new Shot("64-depot-a-no-siding", parent -> depotAt(new Depot(TransportMode.TRAIN, new MinecraftClientData()))));
		shots.add(new Shot("64-depot-b-no-train", parent -> depotAt(stepDepot(depot -> depot.savedRails.forEach(siding -> siding.setVehicleCars(new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<>()))))));
		shots.add(new Shot("64-depot-c-no-lines", parent -> depotAt(stepDepot(depot -> depot.savedRails.forEach(siding -> MinecraftClientData.getInstance().sidings.stream()
				.filter(other -> !other.getVehicleCars().isEmpty()).findFirst().ifPresent(other -> siding.setVehicleCars(new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList<>(other.getVehicleCars()))))))));
		shots.add(new Shot("64-depot-d-no-times", parent -> depotAt(stepDepot(depot -> MinecraftClientData.getDashboardInstance().routes.stream()
				.filter(route -> route.getRoutePlatforms().size() > 1).findFirst().ifPresent(route -> {
					depot.getRouteIds().clear();
					depot.getRouteIds().add(route.getId());
				})))));
		shots.add(new Shot("64-depot-e-no-path", parent -> depotAt(stepDepot(depot -> {
			for (int hour = 0; hour < 24; hour++) {
				depot.setFrequency(hour, 4);
			}
		}))));
		shots.add(new Shot("64-depot-f-ready", parent -> {
			// the bench world has no depot whose path was found, so a copy says it was
			final Depot depot = stepDepot(each -> {
			});
			if (depot == null) {
				return null;
			}
			final org.mtr.libraries.com.google.gson.JsonObject json = org.mtr.core.tool.Utilities.getJsonObjectFromData(depot);
			json.addProperty("id", depot.getId() + 1);
			json.addProperty("lastGeneratedStatus", Depot.GeneratedStatus.SUCCESSFUL.name());
			final Depot ready = new Depot(new org.mtr.core.serializer.JsonReader(json), new MinecraftClientData());
			ready.savedRails.addAll(depot.savedRails);
			return depotAt(ready);
		}));
	}

	private static Depot stepDepot(java.util.function.Consumer<Depot> change) {
		final Depot depot = MinecraftClientData.getInstance().depots.stream().filter(each -> each.getLastGeneratedStatus() != Depot.GeneratedStatus.SUCCESSFUL).findFirst().orElse(null);
		if (depot != null) {
			change.accept(depot);
		}
		return depot;
	}

	private static Screen depotAt(Depot depot) {
		org.mtr.aurelia.client.screen.DepotWindowScreen.openOnTabForScreenshots("EDIT");
		return depot == null ? null : new EditDepotScreen(depot, TransportMode.TRAIN, null);
	}

	/** The editors that stand in for MTR's screens. Names and exits are changed on this client's copy only; nothing is sent. */
	private void editorShots() {
		shots.add(new Shot("40-station-exit", parent -> {
			final Station station = MinecraftClientData.getInstance().stations.stream().findFirst().orElse(null);
			if (station == null) {
				return null;
			}
			if (station.getExits().isEmpty()) {
				for (final String name : new String[]{"A1", "A2", "B1"}) {
					final org.mtr.core.data.StationExit exit = new org.mtr.core.data.StationExit();
					exit.setName(name);
					if (!name.equals("B1")) {
						exit.getDestinations().add("High Street and the Old Market Square");
						exit.getDestinations().add("Museum of Transport");
					}
					station.getExits().add(exit);
				}
			}
			return clickList(new EditStationScreen(station, null), 0, 50);
		}));
		shots.add(new Shot("41-platform", parent -> MinecraftClientData.getDashboardInstance().platforms.stream()
				.filter(platform -> MinecraftClientData.getDashboardInstance().routes.stream().anyMatch(route -> route.getRoutePlatforms().stream().anyMatch(stop -> stop.getPlatform().getId() == platform.getId())))
				.findFirst().map(platform -> (Screen) new org.mtr.mod.screen.PlatformScreen(platform, TransportMode.TRAIN, null)).orElse(null)));
		shots.add(new Shot("42-departures-picked", picked(DepartureEditorScreen::new, 0)));
		shots.add(new Shot("43-train-picker", parent -> trainPicker()));
		shots.add(new Shot("43-train-picker-picked", parent -> clickList(trainPicker(), 0, 38)));
		shots.add(new Shot("44-selector", parent -> {
			final Depot depot = MinecraftClientData.getDashboardInstance().depots.stream().findFirst().orElse(null);
			final ObjectArrayList<org.mtr.mod.screen.DashboardListItem> routes = new ObjectArrayList<>();
			MinecraftClientData.getDashboardInstance().routes.forEach(route -> routes.add(new org.mtr.mod.screen.DashboardListItem(route)));
			return depot == null ? null : new org.mtr.mod.screen.DashboardListSelectorScreen(new org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList<>(routes),
					new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList(depot.getRouteIds()), false, true, null);
		}));
		shots.add(new Shot("45-delete", parent -> new org.mtr.mod.screen.DeleteConfirmationScreen(() -> {
		}, "Knobslobbers Central and Haverford Junction Interchange", null)));
		shots.add(new Shot("47-long-route", parent -> longRoute()));
		shots.add(new Shot("46-long-station", parent -> {
			final Station station = MinecraftClientData.getInstance().stations.stream().findFirst().orElse(null);
			if (station == null) {
				return null;
			}
			station.setName("Llanfairpwllgwyngyll Central Interchange for the Northern and Western Lines");
			return new EditStationScreen(station, null);
		}));
	}

	/** Where the first of the blocks for the block screens stands; the others follow it two apart along +x. */
	private static volatile net.minecraft.util.math.BlockPos blocksAt;

	private static final org.mtr.mapping.registry.BlockRegistryObject[] BLOCKS = {
			org.mtr.mod.Blocks.TRAIN_REDSTONE_SENSOR, org.mtr.mod.Blocks.TRAIN_SCHEDULE_SENSOR, org.mtr.mod.Blocks.TRAIN_ANNOUNCER,
			org.mtr.mod.Blocks.ARRIVAL_PROJECTOR_1_SMALL, org.mtr.mod.Blocks.EYE_CANDY, org.mtr.mod.Blocks.RAILWAY_SIGN_4_EVEN,
			org.mtr.mod.Blocks.DRIVER_KEY_DISPENSER, org.mtr.mod.Blocks.SIGNAL_LIGHT_2_ASPECT_1, org.mtr.mod.Blocks.LIFT_TRACK_FLOOR_1,
	};

	private static void placeBlocks(net.minecraft.server.world.ServerWorld world, net.minecraft.util.math.BlockPos here) {
		final net.minecraft.util.math.BlockPos first = here.add(-8, 3, -6);
		for (int i = 0; i < BLOCKS.length; i++) {
			world.setBlockState(first.add(i * 2, 0, 0), BLOCKS[i].get().data.getDefaultState());
		}
		blocksAt = first;
		// a real lift from that floor up six blocks, so the lift screens have the server's own to show
		final net.minecraft.util.math.BlockPos floor = first.add((BLOCKS.length - 1) * 2, 0, 0);
		world.setBlockState(floor.up(6), BLOCKS[BLOCKS.length - 1].get().data.getDefaultState());
		final org.mtr.core.data.Lift lift = new org.mtr.core.data.Lift(new MinecraftClientData());
		lift.setFloors(ObjectArrayList.of(
				new org.mtr.core.data.LiftFloor(new Position(floor.getX(), floor.getY(), floor.getZ())),
				new org.mtr.core.data.LiftFloor(new Position(floor.getX(), floor.getY() + 6, floor.getZ()))));
		lift.setDimensions(3, 3, 3, 0, 0, 0);
		final org.mtr.core.operation.UpdateDataRequest request = new org.mtr.core.operation.UpdateDataRequest(new MinecraftClientData());
		request.addLift(lift);
		Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(world.getServer()), new org.mtr.mapping.holder.World(world), request, response ->
				org.mtr.mod.packet.PacketUpdateData.sendDirectlyToClientDepotUpdate(new org.mtr.mapping.holder.ServerWorld(world), response), org.mtr.core.operation.UpdateDataResponse.class);
	}

	private static org.mtr.mapping.holder.BlockPos blockPos(int index) {
		return new org.mtr.mapping.holder.BlockPos(blocksAt.getX() + index * 2, blocksAt.getY(), blocksAt.getZ());
	}

	@SuppressWarnings("unchecked")
	private static <T> T blockEntity(int index) {
		return (T) (Object) MinecraftClient.getInstance().world.getBlockEntity(blocksAt.add(index * 2, 0, 0));
	}

	private void blockShots() {
		shots.add(new Shot("50-sensor", parent -> {
			final org.mtr.mod.block.BlockTrainSensorBase.BlockEntityBase sensor = blockEntity(0);
			MinecraftClientData.getInstance().simplifiedRoutes.stream().limit(3).forEach(route -> sensor.getRouteIds().add(route.getId()));
			return new org.mtr.mod.screen.TrainBasicSensorScreen(blockPos(0));
		}));
		shots.add(new Shot("51-schedule-sensor", parent -> new org.mtr.mod.screen.TrainScheduleSensorScreen(blockPos(1), blockEntity(1))));
		shots.add(new Shot("52-announcer", parent -> new org.mtr.mod.screen.TrainAnnouncerScreen(blockPos(2), blockEntity(2))));
		shots.add(new Shot("52-announcer-sound", parent -> {
			try {
				final java.lang.reflect.Constructor<?> constructor = Class.forName("org.mtr.aurelia.client.screen.SoundScreen").getDeclaredConstructors()[0];
				constructor.setAccessible(true);
				return (Screen) constructor.newInstance(parent, blockPos(2), new net.minecraft.client.gui.widget.TextFieldWidget(MinecraftClient.getInstance().textRenderer, 0, 0, 100, 16, net.minecraft.text.Text.empty()));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}));
		shots.add(new Shot("53-board", parent -> new org.mtr.mod.screen.PIDSConfigScreen(blockPos(3), 4)));
		shots.add(new Shot("54-scenery", parent -> new org.mtr.mod.screen.EyeCandyScreen(blockPos(4), blockEntity(4))));
		shots.add(new Shot("55-sign", parent -> {
			final org.mtr.mod.block.BlockRailwaySign.BlockEntity sign = blockEntity(5);
			sign.getSignIds()[0] = "platform";
			sign.getSignIds()[1] = "exit_letter";
			sign.getSignIds()[2] = "arrow_left";
			return new org.mtr.mod.screen.RailwaySignScreen(blockPos(5));
		}));
		shots.add(new Shot("56-keys", parent -> new org.mtr.mod.screen.DriverKeyDispenserScreen(blockPos(6), blockEntity(6))));
		shots.add(new Shot("57-signal", parent -> new org.mtr.mod.screen.SignalColorScreen(blockPos(7), blockEntity(7))));
		shots.add(new Shot("58-floor", parent -> new org.mtr.mod.screen.LiftTrackFloorScreen(blockPos(8), blockEntity(8))));
		shots.add(new Shot("57-signal-picked", parent -> drive(new org.mtr.mod.screen.SignalColorScreen(blockPos(7), blockEntity(7)), "TileGrid", grid -> {
			press(grid, 15, 15);
			press(grid, 41, 41);
		})));
		shots.add(new Shot("59-ticket", parent -> {
			// this client's own idea of the purse; the server is told nothing
			MinecraftClient.getInstance().player.getInventory().setStack(20, new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, 37));
			return new org.mtr.mod.screen.TicketMachineScreen(125);
		}));
		shots.add(new Shot("60-lift", parent -> MinecraftClientData.getInstance().lifts.stream().findFirst()
				.map(lift -> (Screen) new org.mtr.mod.screen.LiftCustomizationScreen(lift)).orElse(null)));
		shots.add(new Shot("60-lift-style", parent -> org.mtr.mod.screen.LiftStyleSelectorScreen.create(new org.mtr.core.data.Lift(MinecraftClientData.getInstance()), null)));
		shots.add(new Shot("61-floors", parent -> MinecraftClientData.getInstance().lifts.stream().findFirst()
				.map(lift -> (Screen) new org.mtr.mod.screen.LiftSelectionScreen(lift.getId())).orElse(null)));
		shots.add(new Shot("62-rail", parent -> MinecraftClientData.getInstance().rails.stream().findFirst()
				.map(rail -> (Screen) new org.mtr.mod.screen.RailModifierScreen(rail.getHexId())).orElse(null)));
		shots.add(new Shot("63-jobs", parent -> new org.mtr.mod.screen.RailActionsScreen((org.mtr.mapping.mapper.ScreenExtension) null)));
	}

	/** The screens after a player has dragged, pressed and typed in them, on this run's copy of the world. */
	private void drivenShots() {
		shots.add(new Shot("70-times-drawn", parent -> drive(hours(), "DayChart", chart -> {
			final double bottom = chart.getY() + chart.getHeight() - 14;
			chart.mouseClicked(chart.getX() + chart.getWidth() * 5 / 24D, bottom, 0);
			for (int i = 1; i <= 6; i++) {
				chart.mouseDragged(chart.getX() + chart.getWidth() * (5 + i * 2.8) / 24, bottom - Math.sin(i / 6D * Math.PI) * chart.getHeight() * 0.7, 0, 0, 0);
			}
			chart.mouseReleased(0, 0, 0);
		})));
		for (final String choice : new String[]{"daytime", "rush", "reset"}) {
			shots.add(new Shot("70-times-" + choice, parent -> {
				final Screen screen = drive(hours(), "DayChart", chart -> {
				});
				press("gui.aurelia.depot_window." + choice);
				return screen;
			}));
		}
		shots.add(new Shot("70-times-typed", parent -> {
			final Screen screen = drive(hours(), "DayChart", chart -> press(chart, chart.getWidth() * 12.5 / 24, chart.getHeight() / 2D));
			widgets(screen).filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance).findFirst().ifPresent(field -> {
				screen.setFocused(field);
				field.setFocused(true);
				((net.minecraft.client.gui.widget.TextFieldWidget) field).setText("");
				"4.25".chars().forEach(typed -> screen.charTyped((char) typed, 0));
			});
			return screen;
		}));
		shots.add(new Shot("70-route-held", parent -> drive(longRoute(), "LineDiagram", line -> {
			line.mouseClicked(line.getX() + 40, line.getY() + 30, 0);
			line.mouseDragged(line.getX() + 40, line.getY() + 72, 0, 0, 0);
		})));
		shots.add(new Shot("70-route-moved", parent -> {
			final Screen screen = drive(longRoute(), "LineDiagram", line -> {
				line.mouseClicked(line.getX() + 40, line.getY() + 30, 0);
				line.mouseDragged(line.getX() + 40, line.getY() + 72, 0, 0, 0);
				line.mouseReleased(line.getX() + 40, line.getY() + 72, 0);
			});
			return screen;
		}));
		shots.add(new Shot("70-route-colour", parent -> {
			final Screen screen = drive(longRoute(), "LineDiagram", line -> {
			});
			screen.render(new net.minecraft.client.gui.DrawContext(MinecraftClient.getInstance(), MinecraftClient.getInstance().getBufferBuilders().getEntityVertexConsumers()), 0, 0, 0);
			drive(screen, "Swatch", swatch -> press(swatch, 10, 5));
			screen.render(new net.minecraft.client.gui.DrawContext(MinecraftClient.getInstance(), MinecraftClient.getInstance().getBufferBuilders().getEntityVertexConsumers()), 0, 0, 0);
			drive(screen, "ColourPickerWidget", colours -> press(colours, 32, 5));
			return screen;
		}));
		shots.add(new Shot("70-picker-car", parent -> drive(clickList(trainPicker(), 0, 38), "Stage", stage -> {
			// a press goes to what the last frame drew under the pointer
			try {
				set(stage, "overCar", 1);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			stage.mouseClicked(stage.getX() + 60, stage.getY() + 24, 0);
		})));
		shots.add(new Shot("70-platform-long-wait", parent -> {
			final Screen screen = drive(MinecraftClientData.getDashboardInstance().platforms.stream().max(java.util.Comparator.comparingLong(platform -> MinecraftClientData.getDashboardInstance().routes.stream()
					.filter(route -> route.getRoutePlatforms().stream().anyMatch(stop -> stop.getPlatform().getId() == platform.getId())).count()))
					.map(platform -> (Screen) new org.mtr.mod.screen.PlatformScreen(platform, TransportMode.TRAIN, null)).orElse(null), "StopsNearby", lines -> {
			});
			final String wait = Text.translatable("gui.aurelia.edit.platform.wait", "").getString().replace(":", "").strip();
			widgets(screen).filter(widget -> widget.getMessage().getString().startsWith(wait)).findFirst().ifPresent(slider -> slider.onClick(slider.getX() + slider.getWidth() * 0.9, slider.getY() + slider.getHeight() / 2D));
			return screen;
		}));
		shots.add(new Shot("70-delete-station", parent -> delete(MinecraftClientData.getDashboardInstance().stations.stream().max(java.util.Comparator.comparingInt(station -> station.savedRails.size())).orElse(null))));
		shots.add(new Shot("70-delete-route", parent -> delete(MinecraftClientData.getDashboardInstance().routes.stream().max(java.util.Comparator.comparingInt(route -> route.depots.size())).orElse(null))));
		shots.add(new Shot("70-delete-depot", parent -> delete(MinecraftClientData.getDashboardInstance().depots.stream().max(java.util.Comparator.comparingInt(depot -> depot.getRouteIds().size())).orElse(null))));
	}

	private static Screen delete(org.mtr.core.data.NameColorDataBase data) {
		return data == null ? null : new org.mtr.mod.screen.DeleteConfirmationScreen(() -> {
		}, data.getName(), null).atr$about(data);
	}

	/** The depot window on its hours, which this client's copy counts in game time. */
	private static Screen hours() {
		final Depot depot = MinecraftClientData.getDashboardInstance().depots.stream().max(java.util.Comparator.comparingInt(each -> each.getRouteIds().size())).orElse(null);
		if (depot == null) {
			return null;
		}
		depot.setUseRealTime(false);
		for (int hour = 0; hour < 24; hour++) {
			depot.setFrequency(hour, 8);
		}
		org.mtr.aurelia.client.screen.DepotWindowScreen.openOnTabForScreenshots("TIMETABLE");
		return new EditDepotScreen(depot, TransportMode.TRAIN, null);
	}

	/** Opens a screen and does something with its first control of the class called {@code name}. */
	private static Screen drive(Screen wanted, String name, java.util.function.Consumer<net.minecraft.client.gui.widget.ClickableWidget> act) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.currentScreen != wanted) {
			client.setScreen(wanted);
		}
		final Screen screen = client.currentScreen;
		act.accept(widgets(screen).filter(widget -> widget.getClass().getSimpleName().equals(name)).findFirst().orElseThrow(() -> new IllegalStateException("no " + name + " on " + screen)));
		return screen;
	}

	private static void press(net.minecraft.client.gui.widget.ClickableWidget widget, double x, double y) {
		widget.mouseClicked(widget.getX() + x, widget.getY() + y, 0);
		widget.mouseReleased(widget.getX() + x, widget.getY() + y, 0);
	}

	private static Screen longRoute() {
		final org.mtr.core.data.Route route = MinecraftClientData.getDashboardInstance().routes.stream()
				.max(java.util.Comparator.comparingInt(each -> each.getRoutePlatforms().size())).orElse(null);
		if (route == null) {
			return null;
		}
		route.setName("Haverford Junction and Old Market Square Express||Northbound");
		return new org.mtr.mod.screen.EditRouteScreen(route, null);
	}

	private static Screen trainPicker() {
		final Siding siding = MinecraftClientData.getDashboardInstance().sidings.stream().findFirst().orElse(null);
		return siding == null ? null : new org.mtr.mod.screen.VehicleSelectorScreen(siding, new SidingScreen(siding, TransportMode.TRAIN, null));
	}

	/** Opens a screen (or what ATR opens in its place) and presses its list {@code down} pixels below the top. */
	private static Screen clickList(Screen wanted, int index, int down) {
		final MinecraftClient client = MinecraftClient.getInstance();
		client.setScreen(wanted);
		final Screen screen = client.currentScreen;
		widgets(screen).filter(org.mtr.aurelia.client.ui.PickList.class::isInstance).skip(index).findFirst().ifPresent(list -> list.mouseClicked(list.getX() + 20, list.getY() + 1 + down, 0));
		return screen;
	}

	private void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			return;
		}
		ticks++;
		if (index < 0) {
			if (ticks == START_TICKS - 5 * 20 && client.getServer() != null) {
				// Edit tools need MTR edit permission (creative or survival); the bench world's player has neither
				final UUID id = client.player.getUuid();
				client.getServer().execute(() -> {
					final ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(id);
					if (player != null) {
						player.changeGameMode(GameMode.CREATIVE);
						startRailBuilder(player);
						if (shots.stream().anyMatch(shot -> shot.name().startsWith("5"))) {
							placeBlocks((net.minecraft.server.world.ServerWorld) player.getWorld(), player.getBlockPos());
						}
					}
				});
			}
			if (ticks == START_TICKS - 15 * 20 && shots.stream().anyMatch(shot -> shot.name().startsWith("13b"))) {
				breakTrack(client);
			}
			if (ticks == START_TICKS - 3 * 20 && client.getServer() != null && shots.stream().anyMatch(shot -> shot.name().startsWith("02l"))) {
				final net.minecraft.util.math.BlockPos here = client.player.getBlockPos();
				client.getServer().execute(() -> layFirstLine(client.getServer().getOverworld(), here));
			}
			if (ticks == START_TICKS - 10 * 20) {
				org.mtr.mod.packet.PacketFetchNetworkData.ensureLoaded();
			}
			if (ticks >= START_TICKS) {
				index = 0;
				open(client);
			}
			return;
		}
		final Shot shot = shots.get(index);
		final boolean watching = shot.name().startsWith("02l-line-3");
		if (watching && screenTicks % 100 == 0) {
			results.add("trains after " + screenTicks / 20 + " s, " + MinecraftClientData.getInstance().rails.size() + " rails known, at x: " + MinecraftClientData.getInstance().vehicles.stream().map(vehicle -> Math.round(vehicle.getHeadPosition().x())).toList());
		}
		if (++screenTicks < (watching ? 60 * 20 : shot.name().startsWith("02l-line") ? 5 * 20 : SCREEN_TICKS)) {
			return;
		}
		// a gallery is photographed when the pictures in sight are there
		if (shot.name().contains("wrench")) {
			final String made = com.aureliatransit.architecture.client.StationThumbnails.report();
			if (made == null && screenTicks < 60 * 20) {
				return;
			}
			results.add(shot.name() + ": " + made);
		}
		final String screenName = client.currentScreen == null ? "none" : client.currentScreen.getClass().getSimpleName();
		ScreenshotRecorder.saveScreenshot(client.runDirectory, "panel-" + shot.name() + ".png", client.getFramebuffer(), message -> {
		});
		results.add(shot.name() + ": open " + screenName + ", canEdit " + MtrBridge.canEdit() + ", " + client.getCurrentFps() + " fps");
		index++;
		if (index >= shots.size()) {
			finish(client);
		} else {
			open(client);
		}
	}

	/**
	 * Puts a Rail Builder (stone bricks, the default settings) in the player's hand and builds along a rail that starts
	 * 6 blocks to the player's side at foot level and drops 12 blocks over 60, so it runs from the surface into the ground.
	 * The player then looks along it from above.
	 */
	private static void startRailBuilder(ServerPlayerEntity player) {
		final ItemStack itemStack = new ItemStack(Items.RAIL_BUILDER.get().data);
		ItemRailBuilder.write(itemStack, new ItemRailBuilder.Settings(5, 5, true, true, true));
		itemStack.getOrCreateNbt().putInt("block_id", net.minecraft.block.Block.getRawIdFromState(Blocks.STONE_BRICKS.getDefaultState()));
		player.setStackInHand(Hand.MAIN_HAND, itemStack);

		final int x = player.getBlockX();
		final int y = player.getBlockY();
		final int z = player.getBlockZ() + 6;
		final Rail rail = Rail.newRail(new Position(x, y, z), Angle.E, new Position(x + 60, y - 12, z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN);
		// The bench world is flat: a stone hill over the rail's far half, its near face on the rail's middle and its north half
		// cut away for the last third, so one build shows bridge, tunnel and a cutting walled on the hill side only
		for (int hillX = x + 25; hillX <= x + 60; hillX++) {
			for (int hillZ = z - 8; hillZ <= z + 8; hillZ++) {
				if (hillX > x + 45 && hillZ < z) {
					continue;
				}
				for (int hillY = -60; hillY <= y; hillY++) {
					player.getWorld().setBlockState(new net.minecraft.util.math.BlockPos(hillX, hillY, hillZ), Blocks.STONE.getDefaultState());
				}
			}
		}
		final org.mtr.mapping.holder.ServerWorld serverWorld = new org.mtr.mapping.holder.ServerWorld((net.minecraft.server.world.ServerWorld) player.getWorld());
		Init.getRailActionModule(serverWorld, module -> module.markRailForBuilder(rail, new org.mtr.mapping.holder.ServerPlayerEntity(player), 2, 5, new org.mtr.mapping.holder.BlockState(Blocks.STONE_BRICKS.getDefaultState()), true, true, true));
		player.teleport((net.minecraft.server.world.ServerWorld) player.getWorld(), x + 20, y + 14, z - 22, -40, 35);
		LOGGER.info("Rail Builder started at {} {} {} along +x", x, y, z);
	}

	/** Two stations, 200 blocks of winding track between them and nothing else: what a new player has before pressing Start. */
	private static void layFirstLine(net.minecraft.server.world.ServerWorld world, net.minecraft.util.math.BlockPos here) {
		// high up, clear of everything already built in the test world
		final int y = here.getY() + 80;
		final int z = here.getZ() - 12;
		final int[] xs = {-130, -86, 114, 158};
		final int[] zs = {z, z, z - 90, z - 90};
		final Position[] nodes = new Position[xs.length];
		for (int i = 0; i < xs.length; i++) {
			nodes[i] = new Position(here.getX() + xs[i], y, zs[i]);
			world.setBlockState(new net.minecraft.util.math.BlockPos(here.getX() + xs[i], y, zs[i]), org.mtr.mod.Blocks.RAIL_NODE.get().data.getDefaultState());
		}
		lineAt = nodes[1];
		final MinecraftClientData data = new MinecraftClientData();
		final org.mtr.core.operation.UpdateDataRequest request = new org.mtr.core.operation.UpdateDataRequest(data);
		for (int i = 0; i < 2; i++) {
			final Station station = new Station(data);
			station.setName(i == 0 ? "Alder" : "Birch");
			station.setCorners(new Position(here.getX() + xs[i * 2] - 2, y - 10, zs[i * 2] - 5), new Position(here.getX() + xs[i * 2 + 1] + 2, y + 10, zs[i * 2] + 5));
			request.addStation(station);
			request.addRail(Rail.newPlatformRail(nodes[i * 2], Angle.E, nodes[i * 2 + 1], Angle.W, Rail.Shape.QUADRATIC, 0, ObjectArrayList.of("default"), TransportMode.TRAIN));
		}
		request.addRail(Rail.newRail(nodes[1], Angle.E, nodes[2], Angle.W, Rail.Shape.QUADRATIC, 0, ObjectArrayList.of("default"), 80, 80, false, false, true, false, true, TransportMode.TRAIN));
		Init.sendMessageC2S("update_data", new org.mtr.mapping.holder.MinecraftServer(world.getServer()), new org.mtr.mapping.holder.World(world), request, response -> {
			org.mtr.mod.packet.PacketUpdateData.sendDirectlyToClientDepotUpdate(new org.mtr.mapping.holder.ServerWorld(world), response);
			LOGGER.info("Two joined stations laid at {}", here);
		}, org.mtr.core.operation.UpdateDataResponse.class);
	}

	/** No screen: the player looks at the first station from beside the track while the trains start. */
	private static Screen watchLine(Screen parent) {
		final MinecraftClient client = MinecraftClient.getInstance();
		client.getServer().execute(() -> client.getServer().getPlayerManager().getPlayerList().forEach(player -> {
			player.getAbilities().flying = true;
			player.sendAbilitiesUpdate();
			player.teleport(client.getServer().getOverworld(), lineAt.getX() + 14, lineAt.getY() + 9, lineAt.getZ() - 20, 45, 22);
		}));
		return null;
	}

	/** Presses the control with this text on the open screen, also one inside a list. */
	/** Opens a list screen and clicks the row that many two-line rows down in its list. */
	private static Function<Screen, Screen> picked(Function<Screen, Screen> open, int row) {
		return parent -> {
			final Screen screen = open.apply(parent);
			MinecraftClient.getInstance().setScreen(screen);
			widgets(screen).filter(org.mtr.aurelia.client.ui.PickList.class::isInstance).findFirst().ifPresent(list -> list.mouseClicked(list.getX() + 20, list.getY() + 12 + row * 24, 0));
			return screen;
		};
	}

	/** The groups of the dashboard's list, in its order. */
	private static final int LINE = 0;
	private static final int STATION = 1;
	private static final int DEPOT = 2;

	/** The dashboard with one thing picked from a group of its list, then a button of the card clicked where it is drawn; a frame between each. */
	private static Function<Screen, Screen> dashboard(int group, int row, String button) {
		return parent -> {
			final MinecraftClient client = MinecraftClient.getInstance();
			final Screen screen = new DashboardScreen(TransportMode.TRAIN);
			client.setScreen(screen);
			client.send(() -> {
				widgets(screen).filter(widget -> row >= 0 && widget instanceof org.mtr.aurelia.client.ui.PickList).findFirst().ifPresent(list -> {
					// folds the groups above, so that the row is in view in the smallest window
					for (int i = 0; i < group; i++) {
						list.mouseClicked(list.getX() + 20, list.getY() + 9 + i * 19, 0);
					}
					list.mouseClicked(list.getX() + 20, list.getY() + (group + 1) * 19 + 12 + row * 24, 0);
				});
				if (button != null) {
					client.send(() -> widgets(screen).filter(widget -> widget.visible && widget.getMessage().getString().equals(Text.translatable(button).getString())).findFirst().ifPresent(widget -> click(screen, widget.getX() + 5, widget.getY() + 5)));
				}
			});
			return screen;
		};
	}

	/** The dashboard over a made-up city network, only in this client's copy of the data: nothing is sent. */
	private void networkShots() {
		network("a-whole", LINE, -1, null);
		network("b-station", STATION, 4, null);
		network("c-long-name", STATION, 13, null);
		network("d-route", LINE, 1, null);
		network("e-depot", DEPOT, 0, null);
		network("f-more", LINE, -1, "gui.aurelia.dashboard41.more");
		network("i-add", LINE, -1, "gui.aurelia.network.add");
		network("g-mode", LINE, -1, "gui.aurelia.dashboard.mode.train");
		// Grand Central, then the first line on its card
		shots.add(new Shot("00n-h-line-from-station", parent -> network(parent, STATION, 4, null, true)));
		shots.add(new Shot("00n-z-gone", parent -> {
			CITY.remove();
			return new DashboardScreen(TransportMode.TRAIN);
		}));
	}

	private void network(String name, int group, int row, String button) {
		shots.add(new Shot("00n-" + name, parent -> network(parent, group, row, button, false)));
	}

	private static Screen network(Screen parent, int group, int row, String button, boolean chip) {
		CITY.add();
		final Screen screen = dashboard(group, row, null).apply(parent);
		final MinecraftClient client = MinecraftClient.getInstance();
		client.send(() -> client.send(() -> client.send(() -> {
			if (button != null) {
				widgets(screen).filter(widget -> widget.visible && widget.getMessage().getString().equals(Text.translatable(button).getString())).reduce((a, b) -> b).ifPresent(widget -> click(screen, widget.getX() + 5, widget.getY() + 5));
			}
			if (chip) {
				// the card's own list: a heading, then its lines
				widgets(screen).filter(widget -> widget.visible && widget instanceof org.mtr.aurelia.client.ui.PickList).findFirst().ifPresent(list -> click(screen, list.getX() + 20, list.getY() + 19 + 12));
			}
		})));
		return screen;
	}

	private static final City CITY = new City();

	private static final class City {

		private final List<Station> stations = new ArrayList<>();
		private final List<org.mtr.core.data.Platform> platforms = new ArrayList<>();
		private final List<org.mtr.core.data.Route> routes = new ArrayList<>();
		private final List<org.mtr.core.data.Depot> depots = new ArrayList<>();
		private final java.util.Map<String, Station> byName = new java.util.HashMap<>();

		private void add() {
			if (!stations.isEmpty()) {
				return;
			}
			final MinecraftClientData data = MtrBridge.dashboardData();
			station(data, "West Harbour", -1400, 0);
			station(data, "Mill Lane", -1000, 0);
			station(data, "Parkside", -650, -60);
			station(data, "Grand Central", -200, 0);
			station(data, "Market Cross", 200, 60);
			station(data, "Eastgate", 650, 60);
			station(data, "Airport Terminal 2", 1300, -250);
			station(data, "Museum Quarter", -60, -380);
			station(data, "Kings Reach", 350, -400);
			station(data, "Riverside", 420, 420);
			station(data, "Old Docks", -60, 460);
			station(data, "High Barnet Road", -150, -1100);
			station(data, "Hillcrest", -120, -740);
			station(data, "South Junction", -20, 900);
			station(data, "Saint Bartholomew-upon-the-Marshes Central Interchange", -1700, -700);
			station(data, "Fern Hollow", -1100, 420);
			station(data, "Stadium", 900, 500);
			station(data, "Fairfield", 900, -800);
			line(data, "Central Line", 0xDC241F, "West Harbour", "Mill Lane", "Parkside", "Grand Central", "Market Cross", "Eastgate", "Airport Terminal 2");
			line(data, "Circle Line", 0xFFD300, "Grand Central", "Museum Quarter", "Kings Reach", "Eastgate", "Riverside", "Old Docks", "Grand Central");
			line(data, "Northern Line", 0x101010, "High Barnet Road", "Hillcrest", "Museum Quarter", "Grand Central", "Old Docks", "South Junction");
			line(data, "Coast Express", 0x2B8FE0, "Saint Bartholomew-upon-the-Marshes Central Interchange", "Parkside", "Grand Central", "Market Cross", "Eastgate");
			line(data, "Valley Line", 0x2FA84F, "West Harbour", "Fern Hollow", "Old Docks", "Riverside", "Stadium");
			for (int i = 0; i < 2; i++) {
				final org.mtr.core.data.Depot depot = new org.mtr.core.data.Depot(TransportMode.TRAIN, data);
				depot.setName(i == 0 ? "Harbour Depot" : "Stadium Yard");
				depot.setColor(i == 0 ? 0x083A34 : 0xE07B2B);
				depot.setCorners(new Position(i == 0 ? -1650 : 1050, 0, i == 0 ? 3060 : 3560), new Position(i == 0 ? -1480 : 1190, 90, i == 0 ? 3110 : 3610));
				depots.add(depot);
			}
			data.stations.addAll(stations);
			data.platforms.addAll(platforms);
			data.routes.addAll(routes);
			data.depots.addAll(depots);
			data.sync();
		}

		private void remove() {
			final MinecraftClientData data = MtrBridge.dashboardData();
			stations.forEach(data.stations::remove);
			platforms.forEach(data.platforms::remove);
			routes.forEach(data.routes::remove);
			depots.forEach(data.depots::remove);
			data.sync();
			stations.clear();
			platforms.clear();
			routes.clear();
			depots.clear();
		}

		private void station(MinecraftClientData data, String name, int x, int z) {
			final Station station = new Station(data);
			station.setName(name);
			station.setColor(0x3E6B8F);
			// away from the world's own stations
			station.setCorners(new Position(x - 30, 60, z + 3000 - 10), new Position(x + 30, 80, z + 3000 + 10));
			stations.add(station);
			byName.put(name, station);
			for (int i = 0; i < 2; i++) {
				platforms.add(new org.mtr.core.data.Platform(new Position(x - 25, 64, z + 3000 - 4 + i * 8), new Position(x + 25, 64, z + 3000 - 4 + i * 8), TransportMode.TRAIN, data));
			}
		}

		private void line(MinecraftClientData data, String name, int colour, String... stops) {
			for (int way = 0; way < 2; way++) {
				final org.mtr.core.data.Route route = new org.mtr.core.data.Route(TransportMode.TRAIN, data);
				route.setName(name);
				route.setColor(colour);
				for (int i = 0; i < stops.length; i++) {
					final int at = stations.indexOf(byName.get(stops[way == 0 ? i : stops.length - 1 - i]));
					route.getRoutePlatforms().add(new org.mtr.core.data.RoutePlatformData(platforms.get(at * 2 + way).getId()));
				}
				routes.add(route);
			}
		}
	}

	/** A click the way the game sends one: Fabric's listeners first, then the screen. */
	private static void click(Screen screen, double x, double y) {
		if (net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).invoker().allowMouseClick(screen, x, y, 0)) {
			screen.mouseClicked(x, y, 0);
		}
	}

	private static boolean press(String key) {
		final Screen screen = MinecraftClient.getInstance().currentScreen;
		if (screen == null) {
			return false;
		}
		final String text = Text.translatable(key).getString();
		final var found = widgets(screen).filter(widget -> widget.active && widget.getMessage().getString().equals(text)).findFirst();
		found.ifPresent(widget -> widget.onClick(widget.getX(), widget.getY()));
		return found.isPresent();
	}

	static java.util.stream.Stream<net.minecraft.client.gui.widget.ClickableWidget> widgets(net.minecraft.client.gui.ParentElement parent) {
		return List.copyOf(parent.children()).stream().flatMap(child -> child instanceof net.minecraft.client.gui.ParentElement inner ? widgets(inner)
				: child instanceof net.minecraft.client.gui.widget.ClickableWidget widget ? java.util.stream.Stream.of(widget) : java.util.stream.Stream.empty());
	}

	/** Takes one rail out of the middle of a depot's path in the world copy, so the depot has a break to find. */
	private static void breakTrack(MinecraftClient client) {
		ServerRails.<String>withSimulator(client.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(client.world)), simulator -> {
			for (final Depot depot : simulator.depots) {
				final var path = depot.getPath();
				for (int i = path.size() / 3; i < path.size(); i++) {
					final Rail rail = path.get(i).getRail();
					if (!rail.isPlatform() && !rail.isSiding() && !rail.canTurnBack()) {
						final String broken = depot.getName() + ": " + path.get(i).getOrderedPosition1();
						simulator.rails.remove(rail);
						simulator.sync();
						Depot.generateDepots(simulator, ObjectArrayList.of(depot));
						return broken;
					}
				}
			}
			return "no depot with a path";
		}, broken -> LOGGER.info("Took out a rail of {}", broken));
	}

	/** The Depot health screen with the broken depot picked and the break looked for. */
	private static Screen brokenDepot(Screen parent) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final DepotHealthScreen screen = new DepotHealthScreen(parent);
		client.setScreen(screen);
		// down the list to the depot that offers the search; the test world has others with nothing to search
		for (int row = 0; row < 8; row++) {
			clickList(screen, 12 + row * 24);
			if (press("gui.aurelia.depots.gap.find")) {
				break;
			}
		}
		return screen;
	}

	/**
	 * The tool screens, each as it opens, with something picked and with very long names ("f-" for all of them). Long names,
	 * the extra station and the slow rail are only in this client's copy of the network: nothing is sent.
	 */
	private void toolShots() {
		tool("return", ReturnRouteScreen::new, 12, null);
		tool("control", RouteControlScreen::new, 12, null);
		fold("control", RouteControlScreen::new);
		tool("dwell", PlatformDwellScreen::new, 50, null);
		tool("codes", StationCodesScreen::new, 36, null);
		tool("height", ZoneHeightScreen::new, 26, null);
		tool("presets", parent -> {
			final Siding siding = MtrBridge.dashboardData().sidings.stream().findFirst().orElse(null);
			if (siding != null) {
				PresetStore.library().put(MtrBridge.toPreset("Eight car express with a long name", siding));
			}
			return new TrainPresetScreen(parent);
		}, 12, "Eight car express with a long name");
		tool("depots", DepotHealthScreen::new, 36, null);
		fold("depots", DepotHealthScreen::new);
		tool("overlap", parent -> {
			if (MtrBridge.dashboardData().stations.stream().noneMatch(station -> station.getName().equals("Second Station"))) {
				addOverlap();
			}
			return new StationOverlapScreen(parent);
		}, 12, "");
		tool("speed", parent -> {
			addSlowRail();
			return new SpeedAuditScreen(parent);
		}, 36, null);
		tool("trains", TrainInspectorScreen::new, 36, null);
		tool("jump", JumpScreen::new, -1, null);
		tool("signaller", SignallerScreen::new, -1, null);
		tool("fare", parent -> new FareZonesScreen(), -1, null);
		// zones on this client's copy only, with the pointer on the second one
		shots.add(new Shot("f-fare-4-zones", parent -> {
			longNames(false);
			int i = 0;
			for (final Station station : MtrBridge.dashboardData().stations) {
				station.setZone1(1 + i++ % 5);
			}
			final var window = MinecraftClient.getInstance().getWindow();
			pointer(window.getScaledWidth() * 3 / 4, window.getScaledHeight() / 3);
			return new FareZonesScreen();
		}));
		tool("pin", parent -> new org.mtr.aurelia.client.map.PinNameScreen(parent, 1200, -340), -1, null);
		tool("seats", parent -> seats("TRAIN"), -1, null);
		shots.add(new Shot("f-seats-2-map", parent -> seats("SEAT")));
		// the pointer on a free seat, then that seat pressed
		shots.add(new Shot("f-seats-3-pointed", parent -> seats("POINT")));
		shots.add(new Shot("f-seats-4-picked", parent -> seats("PICK")));
	}

	/** The screen with a row picked and its advanced rows open. */
	private void fold(String name, Function<Screen, Screen> open) {
		shots.add(new Shot("f-" + name + "-4-advanced", parent -> {
			longNames(false);
			final Screen screen = open.apply(parent);
			MinecraftClient.getInstance().setScreen(screen);
			clickList(screen, 36);
			pressFold(screen);
			return screen;
		}));
	}

	/**
	 * @param pickY where in the list to click for the "picked" shot, or -1 on a screen without a list
	 * @param then  the key or text of a row to press after that ("" for the first station of the overlap), or null
	 */
	private void tool(String name, Function<Screen, Screen> open, int pickY, @org.jetbrains.annotations.Nullable String then) {
		shots.add(new Shot("f-" + name + "-1", parent -> {
			longNames(false);
			return open.apply(parent);
		}));
		for (final boolean tooLong : new boolean[]{false, true}) {
			if (pickY < 0 && !tooLong) {
				continue;
			}
			shots.add(new Shot("f-" + name + (tooLong ? "-3-long" : "-2-picked"), parent -> {
				longNames(tooLong);
				final Screen screen = open.apply(parent);
				MinecraftClient.getInstance().setScreen(screen);
				if (screen != null && pickY >= 0) {
					clickList(screen, pickY);
					if ("".equals(then)) {
						// the second station's row, under the heading and the first
						widgets(screen).filter(widget -> widget.getMessage().getString().contains("Second Station")).findFirst().ifPresent(widget -> widget.onClick(widget.getX(), widget.getY()));
					} else if (then != null && !press(then)) {
						pressFold(screen);
					}
				}
				return screen;
			}));
		}
	}

	private static void clickList(Screen screen, int y) {
		widgets(screen).filter(org.mtr.aurelia.client.ui.PickList.class::isInstance).findFirst().ifPresent(list -> list.mouseClicked(list.getX() + 20, list.getY() + y, 0));
	}

	private static void pressFold(Screen screen) {
		final String fold = Text.translatable("gui.aurelia.kit.advanced", "").getString();
		widgets(screen).filter(widget -> widget.getMessage().getString().endsWith(fold)).findFirst().ifPresent(widget -> widget.onClick(widget.getX(), widget.getY()));
	}

	private static final java.util.Map<org.mtr.core.data.NameColorDataBase, String> NAMES = new java.util.HashMap<>();

	private static void longNames(boolean on) {
		if (MtrBridge.dashboardData().stations.removeIf(station -> station.getName().equals("Second Station"))) {
			MtrBridge.dashboardData().sync();
		}
		NAMES.forEach(org.mtr.core.data.NameColorDataBase::setName);
		NAMES.clear();
		if (!on) {
			return;
		}
		final var data = MtrBridge.dashboardData();
		final List<org.mtr.core.data.NameColorDataBase> all = new ArrayList<>();
		all.addAll(data.stations);
		all.addAll(data.routes);
		all.addAll(data.depots);
		for (int i = 0; i < all.size(); i++) {
			NAMES.put(all.get(i), all.get(i).getName());
			all.get(i).setName("Saint Bartholomew-upon-the-Marshes Central Interchange " + i);
		}
	}

	/** A second station zone around the first platform. */
	private static void addOverlap() {
		final var data = MtrBridge.dashboardData();
		final var platform = data.platforms.stream().findFirst().orElse(null);
		if (platform == null) {
			return;
		}
		final Position mid = platform.getMidPosition();
		final Station station = new Station(data);
		station.setName("Second Station");
		station.setCorners(new Position(mid.getX() - 8, mid.getY() - 8, mid.getZ() - 8), new Position(mid.getX() + 8, mid.getY() + 8, mid.getZ() + 8));
		data.stations.add(station);
		data.sync();
	}

	/** Three rails in a row, the middle one much slower. */
	private static void addSlowRail() {
		final MinecraftClientData data = MinecraftClientData.getInstance();
		final net.minecraft.util.math.BlockPos here = MinecraftClient.getInstance().player.getBlockPos();
		for (int i = 0; i < 3; i++) {
			final long speed = i == 1 ? 20 : 160;
			data.rails.add(Rail.newRail(new Position(here.getX() + i * 20, here.getY() + 40, here.getZ()), Angle.E, new Position(here.getX() + (i + 1) * 20, here.getY() + 40, here.getZ()), Angle.W,
					Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), speed, speed, false, false, true, false, false, TransportMode.TRAIN));
		}
		data.sync();
	}

	/** The booking screen at a station with trains due; every line takes bookings and some seats are held, on this client's copy only. */
	private static Screen seats(String step) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final var vehicles = MinecraftClientData.getInstance().vehicles;
		SeatBookingScreen screen = null;
		try {
			final Class<?> booking = org.mtr.aurelia.client.SeatBookingClient.class;
			final var lines = booking.getDeclaredField("lines");
			lines.setAccessible(true);
			lines.set(null, vehicles.stream().map(vehicle -> org.mtr.aurelia.ride.SeatBookings.lineKey(vehicle.vehicleExtraData.getThisRouteName())).collect(java.util.stream.Collectors.toSet()));
			final var seat = Class.forName(booking.getName() + "$Seat").getDeclaredConstructors()[0];
			final var held = Class.forName(booking.getName() + "$Held").getDeclaredConstructors()[0];
			seat.setAccessible(true);
			held.setAccessible(true);
			final java.util.Map<Object, Object> booked = new java.util.HashMap<>();
			for (final var vehicle : vehicles) {
				for (int car = 0; car < vehicle.vehicleExtraData.immutableVehicleCars.size(); car++) {
					for (int i = car; i < 70; i += car + 2) {
						booked.put(seat.newInstance(vehicle.getId(), car, i), held.newInstance(i == 12 ? client.player.getUuid() : new UUID(0, i), false));
					}
				}
			}
			final var field = booking.getDeclaredField("booked");
			field.setAccessible(true);
			field.set(null, booked);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		for (final Station station : MinecraftClientData.getInstance().stations) {
			final Position centre = station.getCenter();
			final var pos = new net.minecraft.util.math.BlockPos((int) centre.getX(), (int) centre.getY(), (int) centre.getZ());
			if (!org.mtr.aurelia.client.SeatBookingClient.trainsAt(pos).isEmpty()) {
				screen = new SeatBookingScreen(pos);
				break;
			}
		}
		if (screen == null) {
			return new SeatBookingScreen(client.player.getBlockPos());
		}
		client.setScreen(screen);
		if (!step.equals("TRAIN")) {
			widgets(screen).skip(1).findFirst().ifPresent(row -> row.onClick(row.getX() + 5, row.getY() + 5));
			if (!step.equals("SEAT")) {
				final Screen open = screen;
				widgets(screen).filter(widget -> widget.getClass().getSimpleName().equals("SeatMap")).findFirst().ifPresent(map -> {
					// the first free seat found going across the coach
					for (int y = map.getY(); y < map.getY() + map.getHeight(); y += 3) {
						for (int x = map.getX() + map.getWidth() / 3; x < map.getX() + map.getWidth(); x += 3) {
							map.mouseClicked(x, y, 0);
							if (widgets(open).anyMatch(widget -> widget.active && widget.getMessage().getString().matches("Book seat \\d+"))) {
								pointer(x, y);
								return;
							}
						}
					}
				});
			}
			if (step.equals("PICK")) {
				pointer(0, 0);
			}
		}
		return screen;
	}

	private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
		final var field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private void open(MinecraftClient client) {
		screenTicks = 0;
		final Shot shot = shots.get(index);
		if (shot.size() != null) {
			resize(client, shot.size());
		}
		pointer(0, 0);
		final long start = System.nanoTime();
		try {
			final Screen screen = shot.open().apply(panel);
			// a shot that has already opened and clicked its screen keeps what the click did
			if (screen == null || screen != client.currentScreen) {
				client.setScreen(screen);
			}
			results.add(String.format("%s: opened in %.1f ms", shot.name(), (System.nanoTime() - start) / 1E6));
		} catch (RuntimeException e) {
			LOGGER.error("Could not open {}", shot.name(), e);
			results.add(shot.name() + ": FAILED " + e);
			// No screenshot of whatever screen is still open
			index++;
			if (index >= shots.size()) {
				finish(client);
			} else {
				open(client);
			}
		}
	}

	/** Puts the pointer at a place of the open screen, in GUI pixels; the window is hidden, so nothing else moves it. */
	static void pointer(double x, double y) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final double scale = client.getWindow().getScaleFactor();
		try {
			for (final String axis : new String[]{"x", "y"}) {
				final java.lang.reflect.Field field = net.minecraft.client.Mouse.class.getDeclaredField(axis);
				field.setAccessible(true);
				field.setDouble(client.mouse, (axis.equals("x") ? x : y) * scale);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** "1280x800" or "1280x800/2": the window to that many pixels (GLFW takes points, so divide by the display scale), then the GUI scale. */
	private static void resize(MinecraftClient client, String size) {
		final String[] parts = size.split("/");
		final String[] wh = parts[0].split("x");
		final float[] xScale = new float[1];
		final float[] yScale = new float[1];
		org.lwjgl.glfw.GLFW.glfwGetWindowContentScale(client.getWindow().getHandle(), xScale, yScale);
		final int w = Math.round(Integer.parseInt(wh[0]) / Math.max(1, xScale[0]));
		final int h = Math.round(Integer.parseInt(wh[1]) / Math.max(1, yScale[0]));
		org.lwjgl.glfw.GLFW.glfwSetWindowSize(client.getWindow().getHandle(), w, h);
		final int gui = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
		if (client.options.getGuiScale().getValue() != gui) {
			client.options.getGuiScale().setValue(gui);
		}
		client.onResolutionChanged();
	}

	private void finish(MinecraftClient client) {
		try {
			Files.write(Path.of("panelshots.txt"), results, StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.error("Could not write panelshots.txt", e);
		}
		LOGGER.info("Panel shots done: {}", results.size());
		client.scheduleStop();
	}
}
