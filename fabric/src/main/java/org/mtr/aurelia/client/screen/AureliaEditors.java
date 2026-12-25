package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.atr.mixin.EditNameColorScreenBaseAccessor;
import org.mtr.atr.mixin.MtrScreenBaseAccessor;
import org.mtr.aurelia.client.ui.AureliaUiSettings;
import org.mtr.aurelia.client.ui.AureliaUiSettings.ScreenId;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mod.screen.AtrScreenData;
import org.mtr.mod.screen.ConfigScreen;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.DeleteConfirmationScreen;
import org.mtr.mod.screen.DriverKeyDispenserScreen;
import org.mtr.mod.screen.EditDepotScreen;
import org.mtr.mod.screen.EditRouteScreen;
import org.mtr.mod.screen.EditStationScreen;
import org.mtr.mod.screen.EyeCandyScreen;
import org.mtr.mod.screen.LiftCustomizationScreen;
import org.mtr.mod.screen.LiftSelectionScreen;
import org.mtr.mod.screen.LiftStyleSelectorScreen;
import org.mtr.mod.screen.LiftTrackFloorScreen;
import org.mtr.mod.screen.MTRScreenBase;
import org.mtr.mod.screen.PIDSConfigScreen;
import org.mtr.mod.screen.PlatformScreen;
import org.mtr.mod.screen.RailActionsScreen;
import org.mtr.mod.screen.RailModifierScreen;
import org.mtr.mod.screen.RailStyleSelectorScreen;
import org.mtr.mod.screen.RailwaySignScreen;
import org.mtr.mod.screen.SidingScreen;
import org.mtr.mod.screen.SignalColorScreen;
import org.mtr.mod.screen.TicketMachineScreen;
import org.mtr.mod.screen.TrainAnnouncerScreen;
import org.mtr.mod.screen.TrainBasicSensorScreen;
import org.mtr.mod.screen.TrainScheduleSensorScreen;
import org.mtr.mod.screen.TrainSensorScreenBase;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which of ATR's screens opens when the game is about to show one of MTR's. MTR's screen is still made (add-ons and
 * packets know it) and comes back unchanged when its Look switch is off. Only MTR's own classes are replaced: an add-on's
 * subclass is left alone.
 */
public final class AureliaEditors {

	/** ATR's screen for an MTR screen, so going back to the MTR one returns to the same place. */
	private static final Map<Screen, Screen> OPENED = new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Screen, Screen> eldest) {
			return size() > 4;
		}
	};
	@Nullable
	private static Screen asItIs;

	private AureliaEditors() {
	}

	public static Screen replace(Screen screen) {
		if (screen == null || screen == asItIs || !(screen instanceof ScreenExtension)) {
			return screen;
		}
		Screen own = OPENED.get(screen);
		if (own == null) {
			own = make(screen);
			if (own == null) {
				return screen;
			}
			OPENED.put(screen, own);
		}
		return own;
	}

	/** MTR's own screen instead, for what an add-on put on it. */
	static Option mtrsOwn(Screen mtr, Runnable save) {
		return Option.action("gui.aurelia.edit.mtr_screen", () -> {
			save.run();
			asItIs = mtr;
			MinecraftClient.getInstance().setScreen(mtr);
		}).help("gui.aurelia.edit.mtr_screen.help").advanced().colour(org.mtr.aurelia.client.ui.AureliaPalette.TEXT_DIM);
	}

	@Nullable
	private static Screen make(Screen screen) {
		final Class<?> type = screen.getClass();
		final org.mtr.mapping.holder.Screen previous = screen instanceof MTRScreenBase ? ((MtrScreenBaseAccessor) screen).atr$previousScreen() : null;
		final Screen parent = previous == null ? null : previous.data;
		if (type == EditStationScreen.class && on(ScreenId.STATION)) {
			return new StationEditorScreen((Station) ((EditNameColorScreenBaseAccessor) screen).atr$data(), screen, parent);
		}
		if (type == EditRouteScreen.class && on(ScreenId.ROUTE)) {
			return new RouteEditorScreen((Route) ((EditNameColorScreenBaseAccessor) screen).atr$data(), screen, parent);
		}
		if (type == EditDepotScreen.class && on(ScreenId.DEPOT_WINDOW)) {
			return new DepotWindowScreen((Depot) ((EditNameColorScreenBaseAccessor) screen).atr$data(), (EditDepotScreen) screen, parent);
		}
		if (type == SidingScreen.class && on(ScreenId.SIDING)) {
			return new SidingEditorScreen((SidingScreen) screen, parent);
		}
		if (type == PlatformScreen.class && on(ScreenId.OTHER)) {
			return new PlatformEditorScreen((PlatformScreen) screen, parent);
		}
		if (type == ConfigScreen.class && on(ScreenId.OPTIONS)) {
			return new MtrOptionsScreen(parent);
		}
		if (!on(ScreenId.OTHER)) {
			return null;
		}
		if (type == DashboardListSelectorScreen.class || type == RailStyleSelectorScreen.class || type == LiftStyleSelectorScreen.class) {
			return new SelectorScreen((DashboardListSelectorScreen) screen, parent);
		}
		if (type == DeleteConfirmationScreen.class) {
			return new ConfirmDeleteScreen((DeleteConfirmationScreen) screen, parent);
		}
		if (type == TrainBasicSensorScreen.class || type == TrainScheduleSensorScreen.class || type == TrainAnnouncerScreen.class) {
			return new SensorScreen((TrainSensorScreenBase) screen, AtrScreenData.pos((TrainSensorScreenBase) screen), parent);
		}
		if (type == PIDSConfigScreen.class) {
			return new ArrivalBoardScreen((PIDSConfigScreen) screen, parent);
		}
		if (type == EyeCandyScreen.class) {
			return new SceneryScreen((EyeCandyScreen) screen, parent);
		}
		if (type == RailwaySignScreen.class && ((RailwaySignScreen) screen).atr$isSign()) {
			return new SignScreen((RailwaySignScreen) screen, parent);
		}
		if (type == DriverKeyDispenserScreen.class) {
			return new KeyDispenserScreen((DriverKeyDispenserScreen) screen, parent);
		}
		if (type == SignalColorScreen.class) {
			return new SignalScreen((SignalColorScreen) screen, parent);
		}
		if (type == TicketMachineScreen.class) {
			return new TicketScreen((TicketMachineScreen) screen, parent);
		}
		if (type == LiftCustomizationScreen.class) {
			return new LiftEditorScreen((LiftCustomizationScreen) screen, parent);
		}
		if (type == LiftSelectionScreen.class) {
			return new LiftFloorsScreen((LiftSelectionScreen) screen, parent);
		}
		if (type == LiftTrackFloorScreen.class) {
			return new FloorScreen((LiftTrackFloorScreen) screen, parent);
		}
		if (type == RailModifierScreen.class) {
			return new RailCurveScreen((RailModifierScreen) screen, parent);
		}
		if (type == RailActionsScreen.class) {
			return new TrackJobsScreen(parent);
		}
		return null;
	}

	private static boolean on(ScreenId id) {
		return AureliaUiSettings.enabled(id);
	}
}
