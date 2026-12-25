package org.mtr.atr.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.dashboard.Dashboard41;
import org.mtr.aurelia.dashboard.Dashboard41Access;
import org.mtr.aurelia.dashboard.DashboardCameraAccess;
import org.mtr.aurelia.dashboard.NetworkPanel;
import org.mtr.aurelia.dashboard.WidgetMapCameraAccess;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TexturedButtonWidgetExtension;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardScreen;
import org.mtr.mod.screen.WidgetColorSelector;
import org.mtr.mod.screen.WidgetMap;
import org.mtr.mod.screen.WorldMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

/**
 * Lays MTR's dashboard out as ATR's ({@link Dashboard41}) when the "Dashboard layout" Look switch is on: the map
 * over the whole window and ATR's panel floating on it, with MTR's own list and fields in it while something is edited. It only moves and hides MTR's widgets after MTR has placed them; MTR's
 * methods are unchanged.
 */
@Mixin(value = DashboardScreen.class, remap = false)
public abstract class Dashboard41Mixin implements Dashboard41Access {

	@Shadow
	@Final
	private WidgetMap widgetMap;
	@Shadow
	@Final
	private DashboardList dashboardList;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabStations;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabRoutes;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabDepots;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddStation;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddRoute;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddDepot;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingStation;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingRoute;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingRouteDestination;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonZoomIn;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonZoomOut;
	@Shadow
	@Final
	private TexturedButtonWidgetExtension buttonMapTopView;
	@Shadow
	@Final
	private TexturedButtonWidgetExtension buttonMapCurrentY;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonRailActions;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonOptions;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTransportSystemMap;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonResourcePackCreator;
	@Shadow
	@Final
	private TextFieldWidgetExtension textFieldName;
	@Shadow
	@Final
	private TextFieldWidgetExtension textFieldCustomDestination;
	@Shadow
	@Final
	private WidgetColorSelector colorSelector;

	@Shadow
	private void onEdit(DashboardListItem dashboardListItem, int index) {
	}

	@Shadow
	private void onDrawArea(DashboardListItem dashboardListItem, int index) {
	}

	@Shadow
	private void onDelete(DashboardListItem dashboardListItem, int index) {
	}

	/** MTR's private {@code DashboardScreen.COLOR_WIDTH}. */
	@Unique
	private static final int COLOR_WIDTH = 48;

	// No field initialisers: with MAGIC also mixing into DashboardScreen they were left unrun (see AureliaDashboardMixin).
	@Unique
	private int atr$pinTab;

	@Inject(method = "init2", at = @At("TAIL"))
	private void atr$layout41(CallbackInfo ci) {
		if (!Dashboard41.active()) {
			atr$pinTab = Dashboard41.PINS_NONE;
			dashboardList.setChromeHidden(false);
			atr$showReplaced(true);
			return;
		}
		final MinecraftClient client = MinecraftClient.getInstance();
		final int width = client.getWindow().getScaledWidth();
		final int height = client.getWindow().getScaledHeight();
		final Box panel = Dashboard41.panelBox(width, height);

		widgetMap.setPositionAndSize(0, 0, width, height);
		dashboardList.x = panel.x() + 4;
		dashboardList.width = panel.w() - 8;
		// the map has ATR's own buttons ({@code NetworkPanel}), which work these
		atr$showReplaced(false);

		final int doneY = panel.bottom() - 7 - IGui.SQUARE_SIZE;
		for (final ClickableWidget button : atr$addButtons()) {
			button.setX(panel.x() + 7);
			button.setY(doneY);
			button.setWidth(panel.w() - 14);
		}
		final int fieldY = doneY - IGui.SQUARE_SIZE - 6;
		IDrawing.setPositionAndWidth(textFieldName, panel.x() + 8, fieldY, panel.w() - 16 - COLOR_WIDTH - 4);
		IDrawing.setPositionAndWidth(textFieldCustomDestination, panel.x() + 8, fieldY, panel.w() - 16);
		IDrawing.setPositionAndWidth(colorSelector, panel.right() - 7 - COLOR_WIDTH, fieldY, COLOR_WIDTH);
		atr$fitList();
	}

	/** MTR's map buttons and those that moved into the menu. */
	@Unique
	private void atr$showReplaced(boolean visible) {
		for (final ButtonWidget button : atr$menuButtons()) {
			button.visible = visible;
		}
		for (final ButtonWidget button : new ButtonWidget[]{buttonTabStations, buttonTabRoutes, buttonTabDepots, buttonMapCurrentY, buttonMapTopView, buttonZoomIn, buttonZoomOut}) {
			button.visible = visible;
		}
	}

	/** MTR shows its own list again on every tab change. */
	@Inject(method = "toggleButtons", at = @At("TAIL"))
	private void atr$fitListAfterToggle(CallbackInfo ci) {
		atr$fitList();
	}

	@Unique
	private void atr$fitList() {
		if (Dashboard41.active()) {
			dashboardList.setChromeHidden(!atr$editing());
			// the panel has one list for everything, and its Add menu presses these
			buttonTabStations.visible = false;
			buttonTabRoutes.visible = false;
			buttonTabDepots.visible = false;
			buttonAddStation.visible = false;
			buttonAddRoute.visible = false;
			buttonAddDepot.visible = false;
			dashboardList.height = buttonDoneEditingStation.getY2() - dashboardList.y - (textFieldName.visible || textFieldCustomDestination.visible ? IGui.SQUARE_SIZE + 10 : 4);
		}
	}

	/** The panel, drawn over the map and under everything on it. */
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/mapper/GuiDrawing;finishDrawingRectangle()V", shift = At.Shift.AFTER))
	private void atr$drawBars(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (Dashboard41.active()) {
			final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
			NetworkPanel.drawFace(context);
		}
	}

	/** ATR's list ({@code NetworkPanel}) takes the place of MTR's, except while MTR edits an area or a line. */
	@Redirect(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/DashboardList;render(Lorg/mtr/mapping/mapper/GraphicsHolder;)V"))
	private void atr$listOrPins(DashboardList list, GraphicsHolder graphicsHolder, GraphicsHolder same, int mouseX, int mouseY, float delta) {
		if (!Dashboard41.active() || atr$editing()) {
			list.render(graphicsHolder);
			if (Dashboard41.active() && list.isOnePage()) {
				((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext().drawText(AureliaFont.strong(), Text.translatable(!buttonTabRoutes.active ? "gui.aurelia.network.editing.stops" : !buttonTabDepots.active ? "gui.aurelia.rows.sidings_heading" : "gui.aurelia.rows.platforms_heading"), dashboardList.x + 4, Dashboard41.MARGIN + 9, AureliaPalette.TEXT_DIM, false);
			}
		}
	}

	/** Picking Stations, Routes or Depots closes Places. */
	@Inject(method = "onSelectTab", at = @At("HEAD"))
	private void atr$closePins(CallbackInfo ci) {
		atr$pinTab = Dashboard41.PINS_NONE;
	}

	@Unique
	private boolean atr$editing() {
		return ((DashboardCameraAccess) (Object) this).atr$isEditing();
	}

	@Override
	public int atr$pinTab() {
		return atr$pinTab;
	}

	@Override
	public void atr$setPinTab(int pinTab) {
		atr$pinTab = pinTab;
		if (pinTab != Dashboard41.PINS_NONE) {
			// none of MTR's tabs is the open one now
			buttonTabStations.active = true;
			buttonTabRoutes.active = true;
			buttonTabDepots.active = true;
		}
		atr$fitList();
	}

	@Override
	public List<ButtonWidget> atr$menuButtons() {
		return List.of(buttonTransportSystemMap, buttonRailActions, buttonResourcePackCreator, buttonOptions);
	}

	@Override
	public List<ClickableWidget> atr$addButtons() {
		return List.of(buttonAddStation, buttonAddRoute, buttonAddDepot, buttonDoneEditingStation, buttonDoneEditingRoute, buttonDoneEditingRouteDestination);
	}

	@Override
	public int atr$openTab() {
		if (atr$pinTab != Dashboard41.PINS_NONE) {
			return Dashboard41.TAB_PLACES;
		}
		// MTR greys out the button of the open tab
		return !buttonTabRoutes.active ? Dashboard41.TAB_ROUTES : !buttonTabDepots.active ? Dashboard41.TAB_DEPOTS : Dashboard41.TAB_STATIONS;
	}

	@Override
	public void atr$openTab(int tab) {
		switch (tab) {
			case Dashboard41.TAB_STATIONS -> buttonTabStations.onPress();
			case Dashboard41.TAB_ROUTES -> buttonTabRoutes.onPress();
			case Dashboard41.TAB_DEPOTS -> buttonTabDepots.onPress();
			default -> atr$setPinTab(Dashboard41.PINS_PLACES);
		}
	}

	@Override
	public boolean atr$levelView() {
		return widgetMap.isMapOverlayMode(WorldMap.MapOverlayMode.CURRENT_Y);
	}

	@Override
	public void atr$setLevelView(boolean level) {
		widgetMap.setMapOverlayMode(level ? WorldMap.MapOverlayMode.CURRENT_Y : WorldMap.MapOverlayMode.TOP_VIEW);
	}

	@Override
	public WidgetMapCameraAccess atr$camera() {
		return (WidgetMapCameraAccess) (Object) widgetMap;
	}

	@Override
	public boolean atr$mapMenuOpen() {
		return atr$camera().atr$menuOpen();
	}

	@Override
	public Consumer<DashboardListItem> atr$edit() {
		return item -> onEdit(item, 0);
	}

	@Override
	public Consumer<DashboardListItem> atr$redraw() {
		return item -> onDrawArea(item, 0);
	}

	@Override
	public Consumer<DashboardListItem> atr$delete() {
		return item -> onDelete(item, 0);
	}

	@Override
	public DashboardList atr$dashboardList() {
		return dashboardList;
	}

	/** With Shift held a clicked platform becomes the first stop of the line instead of the last, as in MTR 4.1. */
	@Redirect(method = "onClickAddPlatformToRoute", at = @At(value = "INVOKE", target = "Lorg/mtr/libraries/it/unimi/dsi/fastutil/objects/ObjectArrayList;add(Ljava/lang/Object;)Z"))
	private boolean atr$addFirst(ObjectArrayList<Object> stops, Object stop) {
		stops.add(Screen.hasShiftDown() ? 0 : stops.size(), stop);
		return true;
	}
}
